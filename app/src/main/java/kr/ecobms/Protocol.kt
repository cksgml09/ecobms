package kr.ecobms

import java.util.UUID

/** VIP-BMS 계열(ECO-BMS) BLE 규격. 읽기 전용 명령만 사용한다. */
object Protocol {
    val SERVICE: UUID = UUID.fromString("0000fa00-0000-1000-8000-00805f9b34fb")
    val NOTIFY: UUID = UUID.fromString("0000fa01-0000-1000-8000-00805f9b34fb")   // 배터리 -> 폰
    val WRITE: UUID = UUID.fromString("0000fa02-0000-1000-8000-00805f9b34fb")    // 폰 -> 배터리
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val ADDR = 0x16
    const val CMD_CELLS_1 = 0x24   // 셀 1~12
    const val CMD_CELLS_2 = 0x25   // 셀 13~24
    const val CMD_STATUS = 0x2A    // 전압/전류/온도/MOS/SOC
    const val CMD_INFO = 0x2B      // 설계전압/용량/일련번호/날짜/사이클

    /** variant 0: 헤더3B + 1바이트 페이로드, 1: 헤더3B + 빈 페이로드, 2: 헤더3A + 1바이트 페이로드 */
    fun request(cmd: Int, variant: Int): ByteArray {
        val header = if (variant == 2) 0x3A else 0x3B
        val payload = if (variant == 1) ByteArray(0) else byteArrayOf(0)
        val body = ArrayList<Byte>()
        body.add(ADDR.toByte()); body.add(cmd.toByte()); body.add(payload.size.toByte())
        payload.forEach { body.add(it) }
        var sum = 0
        body.forEach { sum += it.toInt() and 0xFF }
        val out = ArrayList<Byte>()
        out.add(header.toByte()); out.addAll(body)
        out.add((sum and 0xFF).toByte()); out.add(((sum shr 8) and 0xFF).toByte())
        out.add(0x0D); out.add(0x0A)
        return out.toByteArray()
    }
}

class Frame(val cmd: Int, val data: ByteArray)

/** 알림이 20바이트씩 쪼개져 오므로 프레임이 완성될 때까지 모은다. 체크섬과 CR/LF로 검증한다. */
class FrameAssembler {
    private var buf = ByteArray(0)

    private fun plausibleStart(i: Int) =
        buf[i] == 0x3B.toByte() || buf[i] == 0x3A.toByte() || (i + 1 < buf.size && buf[i + 1] == Protocol.ADDR.toByte())

    fun feed(chunk: ByteArray): List<Frame> {
        buf += chunk
        if (buf.size > 1024) buf = buf.copyOfRange(buf.size - 256, buf.size)
        val frames = ArrayList<Frame>()
        var i = 0
        while (i + 4 <= buf.size) {
            if (!plausibleStart(i)) { i++; continue }
            val len = buf[i + 3].toInt() and 0xFF
            val total = len + 8
            if (i + total > buf.size) break            // 아직 덜 왔음
            val ok = buf[i + total - 2] == 0x0D.toByte() && buf[i + total - 1] == 0x0A.toByte() && run {
                var sum = 0
                for (k in i + 1 until i + total - 4) sum += buf[k].toInt() and 0xFF
                val chk = (buf[i + total - 4].toInt() and 0xFF) or ((buf[i + total - 3].toInt() and 0xFF) shl 8)
                chk == (sum and 0xFFFF)
            }
            if (ok) {
                frames.add(Frame(buf[i + 2].toInt() and 0xFF, buf.copyOfRange(i + 4, i + 4 + len)))
                i += total
            } else i++
        }
        buf = buf.copyOfRange(i, buf.size)
        return frames
    }
}

private fun u8(d: ByteArray, i: Int) = d[i].toInt() and 0xFF
private fun u16(d: ByteArray, i: Int) = u8(d, i) or (u8(d, i + 1) shl 8)
private fun i32(d: ByteArray, i: Int) = u8(d, i) or (u8(d, i + 1) shl 8) or (u8(d, i + 2) shl 16) or (u8(d, i + 3) shl 24)

class Status(d: ByteArray) {
    val currentA = i32(d, 0) / 1000.0
    val voltageV = (i32(d, 4).toLong() and 0xFFFFFFFFL) / 1000.0
    val temps = (8..11).map { d[it].toInt() }          // T1~T4 (℃)
    val chargeMos = (u8(d, 16) and 0x80) != 0
    val dischargeMos = (u8(d, 17) and 0x80) != 0
    val soc = u8(d, 20)
    val powerW get() = voltageV * currentA
    val raw = d
}

class Info(d: ByteArray) {
    val designV = i32(d, 4) / 1000.0
    val capacityAh = i32(d, 8) / 1000.0
    val sequence = u16(d, 18)
    val date: String
    val cycles = u16(d, 22)
    init {
        val v = u16(d, 20)
        date = "${((v shr 9) and 0x7F) + 1980}.${(v shr 5) and 0x0F}.${v and 0x1F}"
    }
}

fun parseCells(d: ByteArray): List<Double> =
    (0 until 12).map { u16(d, it * 2) / 1000.0 }.takeWhile { it > 0.0 }
