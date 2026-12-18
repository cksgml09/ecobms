package kr.ecobms

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class CarState { RUN, ISG, OFF }

class Sample(val t: Long, val v: Double, val a: Double)

/**
 * 차량 진단 기록. 앱이 켜져 있는 동안 전압/전류를 보고
 * 차 상태(엔진/ISG/시동 꺼짐), 시동 순간, 충전 급등, 시동 끈 뒤 전류, 문 열림 추정, 셀 편차를 기록한다.
 * 읽기 전용 데이터만 쓴다.
 */
class Diag(ctx: Context) {
    private val p = ctx.getSharedPreferences("diag", Context.MODE_PRIVATE)
    private val dayF = SimpleDateFormat("yyyyMMdd", Locale.US)
    private val stampF = SimpleDateFormat("MM/dd HH:mm:ss", Locale.KOREA)

    // ---- 경고 기준 (설정에서 바꿀 수 있음) ----
    var limChgA: Double
        get() = p.getFloat("lim_chg", 100f).toDouble()
        set(x) { p.edit().putFloat("lim_chg", x.toFloat()).apply() }
    var limV: Double
        get() = p.getFloat("lim_v", 14.0f).toDouble()
        set(x) { p.edit().putFloat("lim_v", x.toFloat()).apply() }
    var limDev: Double
        get() = p.getFloat("lim_dev", 0.1f).toDouble()
        set(x) { p.edit().putFloat("lim_dev", x.toFloat()).apply() }
    var limIdleA: Double
        get() = p.getFloat("lim_idle", 0.1f).toDouble()
        set(x) { p.edit().putFloat("lim_idle", x.toFloat()).apply() }

    var state = CarState.OFF
        private set
    var onEvent: ((String, Double, Double) -> Unit)? = null
    var testOn = false
        private set

    private val buf = ArrayList<Sample>()
    private var day = dayF.format(Date())
    private var lastT = 0L
    private var lastRunT = 0L
    private var nonRunSince = 0L
    private var baseInit = false
    private var base = 0.0
    private val lastAlert = HashMap<String, Long>()
    private var lastFlush = 0L

    // 오늘 누적 (메모리, 10초마다 저장)
    private var chgMax = 0.0
    private var surgeN = 0
    private var idleSum = 0.0
    private var idleN = 0
    private var idleMax = 0.0
    private var surge = false

    // 시동 순간
    private var startOn = false
    private var startT0 = 0L
    private var startMinV = 0.0
    private var startMaxA = 0.0
    private var startMinCell = 0.0
    private var startFrom = CarState.OFF

    // 문 열림 추정
    private var doorOn = false
    private var doorT0 = 0L
    private var doorBase = 0.0
    private var doorMinV = 0.0
    private var doorPeakA = 0.0
    private var doorAh = 0.0
    private var doorQuiet = 0
    private var doorFrom = CarState.OFF

    // 문 열기 테스트
    private var testT0 = 0L
    private var testBase = 0.0
    private var testMinV = 0.0
    private var testPeakA = 0.0
    private var testAh = 0.0

    // 부품별 전기 사용 테스트
    var loadOn = false
        private set
    var loadName = ""
        private set
    var loadRun = false
        private set
    var loadPhase = 0
        private set
    private var loadT0 = 0L
    private var loadBaseSum = 0.0
    private var loadBaseN = 0
    private var loadBase = 0.0
    private var loadPeak = 0.0
    private var loadMinV = 99.0
    private var loadAh = 0.0
    private var loadSumD = 0.0
    private var loadN = 0
    private var loadCur = 0.0
    private var loadT1 = 0L

    // 시동 끈 뒤 한 번의 주차 구간
    private var offSum = 0.0
    private var offN = 0
    private var offAlerted = false

    // 충전이 끝난 상태에서 셀 편차 기록
    private var fullN = 0
    private var devAlertDay = ""

    init { load() }

    private fun load() {
        chgMax = p.getFloat("cm_$day", 0f).toDouble()
        surgeN = p.getInt("sg_$day", 0)
        idleSum = p.getFloat("is_$day", 0f).toDouble()
        idleN = p.getInt("in_$day", 0)
        idleMax = p.getFloat("im_$day", 0f).toDouble()
    }

    private fun flush() {
        p.edit().putFloat("cm_$day", chgMax.toFloat()).putInt("sg_$day", surgeN)
            .putFloat("is_$day", idleSum.toFloat()).putInt("in_$day", idleN)
            .putFloat("im_$day", idleMax.toFloat()).apply()
    }

    private fun stamp(t: Long) = stampF.format(Date(t))

    private fun addLine(key: String, line: String, max: Int) {
        val old = p.getString(key, "")!!.split("\n").filter { it.isNotBlank() }
        p.edit().putString(key, (old + line).takeLast(max).joinToString("\n")).apply()
    }

    /** 최신순으로 n개 */
    fun lines(key: String, n: Int): List<String> =
        p.getString(key, "")!!.split("\n").filter { it.isNotBlank() }.takeLast(n).reversed()

    private fun alert(out: MutableList<String>, kind: String, text: String, now: Long) {
        val last = lastAlert[kind] ?: 0L
        if (now - last >= 60000L) { lastAlert[kind] = now; out.add(text) }
    }

    private fun rollDay(now: Long) {
        val today = dayF.format(Date(now))
        if (today != day) {
            flush()
            day = today
            chgMax = 0.0; surgeN = 0; idleSum = 0.0; idleN = 0; idleMax = 0.0
            load()
        }
    }

    fun stateLabel(): String = when (state) {
        CarState.RUN -> "엔진 작동 중"
        CarState.ISG -> "ISG 정지 (추정)"
        CarState.OFF -> "시동 꺼짐"
    }

    private fun recentBase(): Double {
        val last = buf.takeLast(10)
        return if (last.isEmpty()) 0.0 else last.map { it.a }.average()
    }

    /** 새 상태값이 올 때마다 한 번 부른다. 알림으로 보여줄 글을 돌려준다. */
    fun feed(v: Double, a: Double, cells: List<Double>): List<String> {
        val now = System.currentTimeMillis()
        val out = ArrayList<String>()
        val dt = if (lastT == 0L) 0.0 else ((now - lastT) / 1000.0).coerceAtMost(5.0)
        lastT = now
        rollDay(now)
        buf.add(Sample(now, v, a))
        while (buf.isNotEmpty() && now - buf[0].t > 120000L) buf.removeAt(0)

        // 1) 차 상태 추정: 전압이 높거나 충전 중이면 엔진이 돌고 있다고 본다.
        val running = v >= 13.6 || a >= 2.0
        if (running) {
            lastRunT = now
            state = CarState.RUN
            nonRunSince = 0L
            baseInit = false
        } else {
            state = if (lastRunT != 0L && now - lastRunT < 90000L) CarState.ISG else CarState.OFF
            if (nonRunSince == 0L) nonRunSince = now
            if (!baseInit) { base = a; baseInit = true }
        }
        if (state != CarState.OFF) { offSum = 0.0; offN = 0; offAlerted = false }

        val cellMin = if (cells.isNotEmpty()) cells.min() else 0.0

        // 2) 충전 전류 급등
        if (a > chgMax) chgMax = a
        if (a >= limChgA) {
            if (!surge) {
                surge = true; surgeN++
                alert(out, "chg", "충전 전류 %.0fA (기준 %.0fA 초과)".format(a, limChgA), now)
            }
        } else if (a < limChgA * 0.8) surge = false

        // 3) 시동 순간 (큰 방전 전류)
        if (!startOn) {
            if (a <= -60.0 && !running) {
                startOn = true; startT0 = now; startMinV = v; startMaxA = a; startMinCell = cellMin; startFrom = state
            }
        } else {
            if (v < startMinV) startMinV = v
            if (a < startMaxA) startMaxA = a
            if (cellMin > 0.0 && (startMinCell == 0.0 || cellMin < startMinCell)) startMinCell = cellMin
            if (a > -30.0 || now - startT0 > 8000L) finishStart(now, out)
        }

        // 4) 문 열기 테스트
        if (testOn) {
            if (v < testMinV) testMinV = v
            if (a < testPeakA) testPeakA = a
            val draw = testBase - a
            if (draw > 0) testAh += draw * dt / 3600.0
            if (now - testT0 > 180000L) { stopTest(); out.add("문 열기 테스트를 3분 지나 자동으로 끝냈어요") }
        }

        // 4-2) 부품 테스트
        if (loadOn) {
            if (loadPhase == 1) {
                loadBaseSum += a; loadBaseN++
                if (now - loadT0 >= 10000L && loadBaseN > 0) {
                    loadBase = loadBaseSum / loadBaseN
                    loadPhase = 2; loadT1 = now; loadMinV = v
                }
            } else {
                val dd = loadBase - a
                loadCur = dd
                if (dd > loadPeak) loadPeak = dd
                if (v < loadMinV) loadMinV = v
                if (dd > 1.0) { loadSumD += dd; loadN++ }
                if (dd > 0) loadAh += dd * dt / 3600.0
                if (now - loadT0 > 300000L) { stopLoad(); out.add("부품 테스트를 5분 지나 자동으로 끝냈어요") }
            }
        }

        // 5) 시동 끈 뒤: 새는 전류 / 문 열림 추정
        if (!running && !startOn && !testOn && !loadOn) {
            if (!doorOn) {
                val quiet = now - nonRunSince
                if (quiet > 10000L && base - a >= 4.0 && a > -60.0) {
                    doorOn = true; doorT0 = now; doorBase = base; doorMinV = v; doorPeakA = a; doorAh = 0.0; doorQuiet = 0; doorFrom = state
                } else {
                    base = base * 0.9 + a * 0.1
                    if (state == CarState.OFF && a > -1.5) {
                        val leak = if (a < 0) -a else 0.0
                        idleSum += leak; idleN++
                        if (leak > idleMax) idleMax = leak
                        offSum += leak; offN++
                        if (offN >= 120 && !offAlerted && offSum / offN > limIdleA) {
                            offAlerted = true
                            alert(out, "idle", "시동 끈 뒤 전류 평균 %.2fA (기준 %.2fA 초과)".format(offSum / offN, limIdleA), now)
                        }
                    }
                }
            }
        }
        if (doorOn) {
            if (v < doorMinV) doorMinV = v
            if (a < doorPeakA) doorPeakA = a
            val extra = doorBase - a
            if (extra > 0) doorAh += extra * dt / 3600.0
            if (extra < 1.5) doorQuiet++ else doorQuiet = 0
            if (doorQuiet >= 3 || now - doorT0 > 120000L || running || testOn || loadOn) { finishDoor(now); base = a }
        }

        // 6) 충전이 끝난 상태에서 셀 편차 기록 (하루 한 번, 최근 값으로 덮어씀)
        if (cells.size >= 2 && state == CarState.RUN && a > -3.0 && a < 8.0 && v >= 13.6) fullN++ else fullN = 0
        if (fullN >= 20) {
            val d = cells.max() - cells.min()
            p.edit().putFloat("dev_$day", d.toFloat()).apply()
            if (d > limDev && devAlertDay != day) {
                devAlertDay = day
                alert(out, "dev", "셀 편차 %.3fV (기준 %.2fV 초과)".format(d, limDev), now)
            }
        }

        if (now - lastFlush >= 10000L) { lastFlush = now; flush() }
        return out
    }

    private fun finishStart(now: Long, out: MutableList<String>) {
        startOn = false
        val kind = if (startFrom == CarState.ISG) "ISG 재시동" else "시동"
        var line = "%s  %s  최저 %.2fV  최대 %.0fA".format(stamp(now), kind, startMinV, startMaxA)
        if (startMinCell > 0.0) line += "  셀 최저 %.3fV".format(startMinCell)
        addLine("starts", line, 30)
        onEvent?.invoke(if (startFrom == CarState.ISG) "isg" else "start", startMinV, startMaxA)
        val e = p.edit()
        if (startMinV < p.getFloat("smv_$day", 99f)) e.putFloat("smv_$day", startMinV.toFloat())
        if (startMaxA < p.getFloat("sma_$day", 0f)) e.putFloat("sma_$day", startMaxA.toFloat())
        if (startMinCell > 0.0 && startMinCell < p.getFloat("smc_$day", 99f)) e.putFloat("smc_$day", startMinCell.toFloat())
        if (startFrom == CarState.ISG) e.putInt("isg_$day", p.getInt("isg_$day", 0) + 1)
        else e.putInt("key_$day", p.getInt("key_$day", 0) + 1)
        e.apply()
        if (startMinCell > 0.0 && startMinCell < 2.8) alert(out, "cell", "시동 때 셀 전압이 %.2fV까지 내려갔어요".format(startMinCell), now)
    }

    private fun finishDoor(now: Long) {
        doorOn = false
        val sec = ((now - doorT0) / 1000L).toInt()
        val tag = if (doorFrom == CarState.ISG) "시동 끈 직후" else "시동 꺼진 상태"
        val line = "%s  %s  최대 %.1fA  %d초  최저 %.2fV  %.3fAh".format(stamp(doorT0), tag, doorPeakA, sec, doorMinV, doorAh)
        addLine("doors", line, 30)
        p.edit().putInt("door_$day", p.getInt("door_$day", 0) + 1).apply()
    }

    // ---- 문 열기 테스트 ----
    fun startTest() {
        if (testOn) return
        testOn = true
        testT0 = System.currentTimeMillis()
        testBase = recentBase()
        testMinV = if (buf.isEmpty()) 99.0 else buf[buf.size - 1].v
        testPeakA = testBase
        testAh = 0.0
        if (doorOn) doorOn = false
    }

    fun stopTest() {
        if (!testOn) return
        testOn = false
        val now = System.currentTimeMillis()
        val sec = ((now - testT0) / 1000L).toInt()
        val line = "%s  테스트  평소 %.2fA → 최대 %.1fA  %d초  최저 %.2fV  %.3fAh".format(stamp(testT0), testBase, testPeakA, sec, testMinV, testAh)
        addLine("doors", line, 30)
    }

    fun testLine(): String {
        if (!testOn) return ""
        val sec = ((System.currentTimeMillis() - testT0) / 1000L).toInt()
        return "측정 중 %d초  평소 %.2fA → 최대 %.1fA  최저 %.2fV".format(sec, testBase, testPeakA, testMinV)
    }

    // ---- 부품 테스트 ----
    fun startLoad(name: String, runMode: Boolean) {
        if (loadOn) return
        if (testOn) stopTest()
        doorOn = false
        loadOn = true; loadName = name; loadRun = runMode; loadPhase = 1
        loadT0 = System.currentTimeMillis()
        loadBaseSum = 0.0; loadBaseN = 0; loadBase = 0.0; loadPeak = 0.0
        loadMinV = 99.0; loadAh = 0.0; loadSumD = 0.0; loadN = 0; loadCur = 0.0
    }

    fun stopLoad() {
        if (!loadOn) return
        val now = System.currentTimeMillis()
        val phase = loadPhase
        loadOn = false; loadPhase = 0
        if (phase < 2) return
        val sec = ((now - loadT1) / 1000L).toInt()
        val avg = if (loadN > 0) loadSumD / loadN else 0.0
        val mode = if (loadRun) "시동 걸림" else "시동 꺼짐"
        val line = "%s  %s · %s  평소 %.2fA → 늘어난 %.1fA(평균 %.1fA)  최저 %.2fV  %.3fAh  %d초".format(
            stamp(loadT1), loadName, mode, loadBase, loadPeak, avg, loadMinV, loadAh, sec)
        addLine("loads", line, 40)
    }

    fun loadLine(): String {
        if (!loadOn) return ""
        val now = System.currentTimeMillis()
        return if (loadPhase == 1) "기준 전류 재는 중 %d초 / 10초. 아직 켜지 마세요".format(((now - loadT0) / 1000L).toInt())
        else "켜 주세요. 지금 +%.1fA · 최대 +%.1fA · 최저 %.2fV".format(loadCur.coerceAtLeast(0.0), loadPeak, loadMinV)
    }

    fun loadBaseText(): String = if (loadOn && loadPhase >= 2) "%.2f A".format(loadBase) else "--"
    fun loadDeltaText(): String = if (loadOn && loadPhase >= 2) "+%.1f A".format(loadCur.coerceAtLeast(0.0)) else "-- A"

    // ---- 충격 기록 ----
    fun markShock(cells: List<Double>): String {
        val now = System.currentTimeMillis()
        val s = ArrayList(buf)
        if (s.isEmpty()) return "기록할 데이터가 아직 없어요"
        var minV = s[0].v; var maxV = s[0].v; var minA = s[0].a; var maxA = s[0].a; var jumps = 0
        for (i in s.indices) {
            val x = s[i]
            if (x.v < minV) minV = x.v
            if (x.v > maxV) maxV = x.v
            if (x.a < minA) minA = x.a
            if (x.a > maxA) maxA = x.a
            if (i > 0 && abs(x.a - s[i - 1].a) >= 40.0) jumps++
        }
        var line = "%s  [%s]  전압 %.2f~%.2fV  전류 %.0f~%+.0fA  급변 %d회".format(stamp(now), stateLabel(), minV, maxV, minA, maxA, jumps)
        if (cells.size >= 2) line += "  셀 편차 %.3fV".format(cells.max() - cells.min())
        addLine("shocks", line, 20)
        p.edit().putInt("shock_$day", p.getInt("shock_$day", 0) + 1).apply()
        return line
    }

    // ---- 화면에 보여줄 값 ----
    fun startMinV(): Double? { val x = p.getFloat("smv_$day", 99f); return if (x > 90f) null else x.toDouble() }
    fun startMaxA(): Double? { val x = p.getFloat("sma_$day", 0f); return if (x >= 0f) null else x.toDouble() }
    fun startMinCell(): Double? { val x = p.getFloat("smc_$day", 99f); return if (x > 90f) null else x.toDouble() }
    fun startCounts(): Pair<Int, Int> = Pair(p.getInt("key_$day", 0), p.getInt("isg_$day", 0))
    fun chargeMax(): Double? = if (chgMax <= 0.0) null else chgMax
    fun surges(): Int = surgeN
    fun devToday(): Double? { val x = p.getFloat("dev_$day", -1f); return if (x < 0f) null else x.toDouble() }
    fun idleAvgMa(): Double? = if (idleN < 30) null else idleSum / idleN * 1000.0
    fun idleMaxMa(): Double? = if (idleN < 30) null else idleMax * 1000.0
    fun doorCount(): Int = p.getInt("door_$day", 0)
    fun shockCount(): Int = p.getInt("shock_$day", 0)

    fun devDays(): List<Pair<String, Double>> {
        val c = Calendar.getInstance()
        val out = ArrayList<Pair<String, Double>>()
        for (i in 0..6) {
            val k = dayF.format(c.time)
            val label = if (i == 0) "오늘" else "${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.DAY_OF_MONTH)}"
            out.add(Pair(label, p.getFloat("dev_$k", -1f).toDouble()))
            c.add(Calendar.DAY_OF_MONTH, -1)
        }
        return out
    }

    /** A/S 문의용 요약 글 */
    fun report(head: String, cells: List<Double>): String {
        val sb = StringBuilder()
        sb.append("[배터리 진단 요약] ").append(stampF.format(Date())).append("\n")
        if (head.isNotBlank()) sb.append(head).append("\n")
        sb.append("\n■ 오늘\n")
        sb.append("- 시동 때 최저 전압: ").append(startMinV()?.let { "%.2fV".format(it) } ?: "기록 없음").append("\n")
        sb.append("- 시동 때 최대 방전 전류: ").append(startMaxA()?.let { "%.0fA".format(it) } ?: "기록 없음").append("\n")
        sb.append("- 시동 때 가장 낮은 셀 전압: ").append(startMinCell()?.let { "%.3fV".format(it) } ?: "기록 없음").append("\n")
        sb.append("- 충전 최대 전류: ").append(chargeMax()?.let { "%.0fA".format(it) } ?: "기록 없음")
        sb.append(" (기준 %.0fA 초과 %d회)\n".format(limChgA, surgeN))
        sb.append("- 시동 끈 뒤 새는 전류: ").append(idleAvgMa()?.let { "평균 %.0fmA".format(it) } ?: "측정 중")
        sb.append(idleMaxMa()?.let { ", 최대 %.0fmA".format(it) } ?: "").append("\n")
        sb.append("- 충격 기록 횟수: ").append(shockCount()).append("\n")
        if (cells.isNotEmpty()) {
            sb.append("- 지금 셀 전압: ").append(cells.mapIndexed { i, x -> "${i + 1}번 %.3fV".format(x) }.joinToString(", "))
            sb.append(" (편차 %.3fV)\n".format(cells.max() - cells.min()))
        }
        sb.append("\n■ 충전이 끝났을 때 셀 편차 (최근 7일)\n")
        for ((l, d) in devDays()) sb.append("- ").append(l).append(": ").append(if (d >= 0) "%.3fV".format(d) else "기록 없음").append("\n")
        val st = lines("starts", 5)
        if (st.isNotEmpty()) { sb.append("\n■ 최근 시동 기록\n"); st.forEach { sb.append("- ").append(it).append("\n") } }
        val ld = lines("loads", 10)
        if (ld.isNotEmpty()) { sb.append("\n■ 부품별 전기 사용 테스트\n"); ld.forEach { sb.append("- ").append(it).append("\n") } }
        val sh = lines("shocks", 5)
        if (sh.isNotEmpty()) { sb.append("\n■ 충격 기록\n"); sh.forEach { sb.append("- ").append(it).append("\n") } }
        val dr = lines("doors", 5)
        if (dr.isNotEmpty()) { sb.append("\n■ 시동 끈 뒤 전류 급증 · 문 열림 기록\n"); dr.forEach { sb.append("- ").append(it).append("\n") } }
        sb.append("\n(앱이 켜져 있는 동안 약 1초 간격으로 읽은 값이라 아주 짧은 순간은 놓칠 수 있어요)")
        return sb.toString()
    }
}
