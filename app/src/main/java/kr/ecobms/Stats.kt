package kr.ecobms

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 전압/전류 기록과 하루 사용량 계산 (앱이 켜져 있는 동안) */
class Stats(ctx: Context) {
    private val p = ctx.getSharedPreferences("stats", Context.MODE_PRIVATE)
    private val f = SimpleDateFormat("yyyyMMdd", Locale.US)
    val volts = ArrayList<Float>()
    val amps = ArrayList<Float>()
    private var lastT = 0L
    private var lastSample = 0L
    private var lastSave = 0L
    private var inAh = 0.0
    private var outAh = 0.0
    private var idleSum = 0.0
    private var idleN = 0
    private var day = f.format(Date())
    var peakToday = 0.0

    init { load() }

    private fun load() {
        inAh = p.getFloat("in_$day", 0f).toDouble(); outAh = p.getFloat("out_$day", 0f).toDouble()
        idleSum = p.getFloat("is_$day", 0f).toDouble(); idleN = p.getInt("in_n_$day", 0)
        peakToday = p.getFloat("pk_$day", 0f).toDouble()
    }

    private fun save() {
        p.edit().putFloat("in_$day", inAh.toFloat()).putFloat("out_$day", outAh.toFloat())
            .putFloat("is_$day", idleSum.toFloat()).putInt("in_n_$day", idleN).putFloat("pk_$day", peakToday.toFloat()).apply()
    }

    fun feed(v: Double, a: Double) {
        val now = System.currentTimeMillis()
        val today = f.format(Date(now))
        if (today != day) { save(); day = today; load() }
        if (lastT != 0L) {
            val dt = (now - lastT) / 3600000.0
            if (dt < 10.0 / 3600) { if (a > 0) inAh += a * dt else outAh += -a * dt }
        }
        lastT = now
        if (v > peakToday) peakToday = v
        if (a < 0 && a > -1.5) { idleSum += -a; idleN++ }
        if (now - lastSample >= 5000) {
            lastSample = now
            volts.add(v.toFloat()); amps.add(a.toFloat())
            if (volts.size > 720) { volts.removeAt(0); amps.removeAt(0) }
        }
        if (now - lastSave >= 10000) { lastSave = now; save() }
    }

    val todayIn get() = inAh
    val todayOut get() = outAh
    /** 대기 전류 평균 (mA). 방전 전류가 1.5A보다 작은 순간들의 평균 */
    val idleMa get() = if (idleN > 0) idleSum / idleN * 1000 else -1.0

    fun peakDays(): List<Pair<String, Double>> {
        val c = Calendar.getInstance()
        val out = ArrayList<Pair<String, Double>>()
        for (i in 0..6) {
            val k = f.format(c.time)
            val label = if (i == 0) "오늘" else if (i == 1) "어제" else "${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.DAY_OF_MONTH)}"
            out.add(Pair(label, if (i == 0) peakToday else p.getFloat("pk_$k", 0f).toDouble()))
            c.add(Calendar.DAY_OF_MONTH, -1)
        }
        return out
    }

    fun week(): List<DayBarsView.Day> {
        val c = Calendar.getInstance()
        val out = ArrayList<DayBarsView.Day>()
        for (i in 0..6) {
            val k = f.format(c.time)
            val label = if (i == 0) "오늘" else "${c.get(Calendar.MONTH) + 1}/${c.get(Calendar.DAY_OF_MONTH)}"
            val a = if (i == 0) inAh.toFloat() else p.getFloat("in_$k", 0f)
            val b = if (i == 0) outAh.toFloat() else p.getFloat("out_$k", 0f)
            out.add(DayBarsView.Day(label, a, b))
            c.add(Calendar.DAY_OF_MONTH, -1)
        }
        return out
    }
}
