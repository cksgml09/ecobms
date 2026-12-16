package kr.ecobms

import android.content.Context
import android.graphics.*
import android.view.View

val C_BG = Color.parseColor("#0A0F1A")
val C_CARD = Color.parseColor("#161C2B")
val C_TILE = Color.parseColor("#1B2233")
val C_ACCENT = Color.parseColor("#5B9DFF")
val C_OK = Color.parseColor("#22C55E")
val C_WARN = Color.parseColor("#F59E0B")
val C_BAD = Color.parseColor("#FF4D4F")
val C_TEXT = Color.parseColor("#E8ECF4")
val C_MUTED = Color.parseColor("#8B95A8")
val C_TRACK = Color.parseColor("#2A3246")

/** 동그란 충전량 표시 */
class SocRing(c: Context) : View(c) {
    private var soc = -1
    private var color = C_OK
    private var sub = ""
    private var mode = 0
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = C_TRACK }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED; textAlign = Paint.Align.CENTER }
    fun set(soc: Int, color: Int, sub: String, mode: Int) { this.soc = soc; this.color = color; this.sub = sub; this.mode = mode; invalidate() }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val stroke = 13 * d
        track.strokeWidth = stroke; arc.strokeWidth = stroke
        val size = minOf(w, h) - stroke
        val r = RectF((w - size) / 2, (h - size) / 2, (w + size) / 2, (h + size) / 2)
        cv.drawArc(r, 135f, 270f, false, track)
        if (soc >= 0) { arc.color = color; cv.drawArc(r, 135f, 270f * soc.coerceIn(0, 100) / 100f, false, arc) }
        tp.textSize = size * 0.25f
        val cx = w / 2; val cy = h / 2
        val base = cy - size * 0.02f
        cv.drawText(if (soc >= 0) "$soc%" else "--%", cx, base, tp)
        sp.textSize = 16 * d; sp.typeface = Typeface.DEFAULT_BOLD
        cv.drawText(sub, cx, base + 28 * d, sp)
        // 아이콘: 상태 글씨 아래. 충전 중이면 번개, 아니면 마이너스
        val ih = size * 0.16f
        val top = base + 42 * d
        if (mode == 1) {
            icon.color = C_OK
            val iw = ih * 0.7f; val x0 = cx - iw / 2
            val p = Path()
            p.moveTo(x0 + iw * 0.60f, top); p.lineTo(x0, top + ih * 0.58f); p.lineTo(x0 + iw * 0.42f, top + ih * 0.58f)
            p.lineTo(x0 + iw * 0.30f, top + ih); p.lineTo(x0 + iw, top + ih * 0.38f); p.lineTo(x0 + iw * 0.58f, top + ih * 0.38f); p.close()
            cv.drawPath(p, icon)
        } else {
            icon.color = if (mode == 2) C_BAD else C_MUTED
            val iw = ih * 0.9f; val th = ih * 0.22f
            cv.drawRoundRect(RectF(cx - iw / 2, top + ih / 2 - th / 2, cx + iw / 2, top + ih / 2 + th / 2), th / 2, th / 2, icon)
        }
    }
}

/** 셀 전압 막대 */
class CellsView(c: Context) : View(c) {
    private var cells: List<Double> = emptyList()
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    private val valp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_TEXT; textAlign = Paint.Align.RIGHT; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(v: List<Double>) { val re = v.size != cells.size; cells = v; if (re) requestLayout(); invalidate() }
    override fun onMeasure(w: Int, h: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(MeasureSpec.getSize(w), (maxOf(cells.size, 1) * 32 * d).toInt())
    }
    override fun onDraw(cv: Canvas) {
        if (cells.isEmpty()) return
        val d = resources.displayMetrics.density
        val mx = cells.max(); val mn = cells.min(); val delta = mx - mn
        lab.textSize = 13 * d; valp.textSize = 12 * d
        val left = 18 * d; val right = width - 62 * d
        cells.forEachIndexed { i, v ->
            val y = i * 32 * d + 16 * d
            cv.drawText("${i + 1}", 0f, y + 5 * d, lab)
            bar.color = C_TRACK
            cv.drawRoundRect(RectF(left, y - 6 * d, right, y + 6 * d), 6 * d, 6 * d, bar)
            val f = ((v - 2.8) / (3.65 - 2.8)).coerceIn(0.02, 1.0).toFloat()
            bar.color = when {
                v >= 3.65 || v < 2.9 -> C_BAD
                delta >= 0.1 && v == mn -> C_WARN
                else -> C_OK
            }
            cv.drawRoundRect(RectF(left, y - 6 * d, left + (right - left) * f, y + 6 * d), 6 * d, 6 * d, bar)
            cv.drawText("%.3f V".format(v), width.toFloat(), y + 5 * d, valp)
        }
    }
}

/** 꺾은선 그래프 */
class LineChartView(c: Context, private val lineColor: Int) : View(c) {
    private var data: List<Float> = emptyList()
    private var unit = ""
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = lineColor }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = lineColor; alpha = 40 }
    private val grid = Paint().apply { color = Color.parseColor("#26FFFFFF"); strokeWidth = 1f }
    private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    fun set(d: List<Float>, unit: String) { data = ArrayList(d); this.unit = unit; invalidate() }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        line.strokeWidth = 2 * d; tx.textSize = 11 * d
        for (g in 0..3) cv.drawLine(0f, h * g / 3f, w, h * g / 3f, grid)
        if (data.size < 2) { cv.drawText("데이터 모으는 중...", 8 * d, h / 2, tx); return }
        var mn = data.min(); var mx = data.max()
        if (mx - mn < 0.02f) { mn -= 0.01f; mx += 0.01f }
        val pad = (mx - mn) * 0.1f; mn -= pad; mx += pad
        val path = Path(); val fp = Path()
        data.forEachIndexed { i, v ->
            val x = w * i / (data.size - 1).toFloat()
            val y = h - (v - mn) / (mx - mn) * h
            if (i == 0) { path.moveTo(x, y); fp.moveTo(x, h); fp.lineTo(x, y) } else { path.lineTo(x, y); fp.lineTo(x, y) }
        }
        fp.lineTo(w, h); fp.close()
        cv.drawPath(fp, fill); cv.drawPath(path, line)
        cv.drawText("%.2f%s".format(mx, unit), 4 * d, 13 * d, tx)
        cv.drawText("%.2f%s".format(mn, unit), 4 * d, h - 4 * d, tx)
    }
}

/** 최근 7일 충전/방전 막대 */
class DayBarsView(c: Context) : View(c) {
    class Day(val label: String, val inAh: Float, val outAh: Float)
    private var days: List<Day> = emptyList()
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_TEXT; textAlign = Paint.Align.RIGHT }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(d: List<Day>) { days = d; invalidate() }
    override fun onMeasure(w: Int, h: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(MeasureSpec.getSize(w), (maxOf(days.size, 1) * 36 * d).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        lab.textSize = 12 * d; num.textSize = 11 * d
        val mx = maxOf(0.1f, days.maxOfOrNull { maxOf(it.inAh, it.outAh) } ?: 0.1f)
        val left = 44 * d; val right = width - 92 * d
        days.forEachIndexed { i, dy ->
            val y = i * 36 * d
            cv.drawText(dy.label, 0f, y + 22 * d, lab)
            bar.color = C_OK
            cv.drawRoundRect(RectF(left, y + 8 * d, left + (right - left) * dy.inAh / mx + 2 * d, y + 16 * d), 4 * d, 4 * d, bar)
            bar.color = C_BAD
            cv.drawRoundRect(RectF(left, y + 19 * d, left + (right - left) * dy.outAh / mx + 2 * d, y + 27 * d), 4 * d, 4 * d, bar)
            cv.drawText("+%.1f / -%.1f Ah".format(dy.inAh, dy.outAh), width.toFloat(), y + 22 * d, num)
        }
    }
}

/** 온도 줄 (셀 전압 줄과 같은 간격) */
class TempView(c: Context) : View(c) {
    private var t: List<Int> = emptyList()
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    private val valp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.RIGHT; typeface = Typeface.DEFAULT_BOLD }
    fun set(v: List<Int>) { val re = v.size != t.size; t = v; if (re) requestLayout(); invalidate() }
    override fun onMeasure(w: Int, h: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(MeasureSpec.getSize(w), (maxOf(t.size, 1) * 32 * d).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        lab.textSize = 13 * d; valp.textSize = 15 * d
        t.forEachIndexed { i, v ->
            val y = i * 32 * d + 16 * d
            cv.drawText("T${i + 1}", 0f, y + 5 * d, lab)
            valp.color = when { v >= 50 -> C_BAD; v >= 45 -> C_WARN; v <= 0 -> C_ACCENT; else -> C_TEXT }
            cv.drawText("${v}℃", width.toFloat(), y + 5 * d, valp)
        }
    }
}
