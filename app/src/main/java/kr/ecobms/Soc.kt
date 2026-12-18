package kr.ecobms

import android.content.Context
import kotlin.math.roundToInt

/** BMS 잔량이 100%에 멈춰 있어서, 80Ah 기준으로 직접 계산한 잔량. 충전 중 13.95V가 1분 유지되면 100%로 맞춘다. */
class SocEst(ctx: Context) {
    companion object { const val CAP = 80.0; const val FULL_V = 13.95; const val HOLD_MS = 60000L }
    private val p = ctx.getSharedPreferences("soc", Context.MODE_PRIVATE)
    var ah = p.getFloat("ah", -1f).toDouble()
    var anchored = p.getBoolean("anc", false)
    private var lastT = 0L
    private var fullSince = 0L
    private var lastSave = 0L
    var justFull = false

    fun pct() = (ah / CAP * 100).roundToInt().coerceIn(0, 100)

    /** a: 충전 +, 사용 −. 10초 넘게 끊긴 구간은 계산에 넣지 않는다. */
    fun feed(v: Double, a: Double, bmsSoc: Int): Int {
        val now = System.currentTimeMillis()
        if (ah < 0) ah = CAP * bmsSoc / 100.0
        if (lastT != 0L) {
            val dt = now - lastT
            if (dt in 1..10000) ah = (ah + a * dt / 3600000.0).coerceIn(0.0, CAP)
        }
        lastT = now
        if (v >= FULL_V) {
            if (fullSince == 0L) fullSince = now
            else if (now - fullSince >= HOLD_MS) { if (!anchored || ah < CAP - 0.3) justFull = true; ah = CAP; anchored = true }
        } else fullSince = 0L
        if (now - lastSave >= 10000) {
            lastSave = now
            p.edit().putFloat("ah", ah.toFloat()).putBoolean("anc", anchored).apply()
        }
        return pct()
    }
}
