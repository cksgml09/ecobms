package kr.ecobms

import android.content.Context
import android.graphics.*
import android.view.View

class Theme(val name: String, val bg: String, val card: String, val accent: String, val onAccent: String,
            val text: String, val muted: String, val track: String, val ok: String)

val THEMES = listOf(
    Theme("크림슨", "#F8F1F1", "#FFFFFF", "#A6193F", "#FFFFFF", "#1F1F1F", "#6B6B6B", "#E6DADA", "#1E9E55"),
    Theme("로열 퍼플", "#F4F0E8", "#FFFDF8", "#3B2A7A", "#FFFFFF", "#1F1B2E", "#6B6780", "#E3DDCF", "#1E9E55"),
    Theme("블랙 오렌지", "#0B0B0B", "#161616", "#FF7A00", "#000000", "#F2F2F2", "#9A9A9A", "#2B2B2B", "#22C55E"),
    Theme("모노 블랙", "#F2F2F2", "#FFFFFF", "#1C1C1C", "#FFFFFF", "#111111", "#6B6B6B", "#E0E0E0", "#1E9E55"),
    Theme("코발트 블루", "#EEF3FB", "#FFFFFF", "#1553A8", "#FFFFFF", "#14213D", "#5F6F8C", "#D9E3F3", "#1E9E55"),
    Theme("레드 건", "#FFF8F6", "#FFFFFF", "#C8102E", "#FFFFFF", "#2A1A1A", "#7A6666", "#F0DEDA", "#1E9E55"),
    Theme("블랙 골드", "#080808", "#131210", "#E0B020", "#000000", "#F5EFD8", "#A39A7A", "#2A2618", "#22C55E"),
    Theme("딥 네이비", "#0B1630", "#10204A", "#9EC3FF", "#0B1630", "#E8EEFF", "#93A4CC", "#1E3266", "#34D399"),
    Theme("스카이 블루", "#EAF3FB", "#FFFFFF", "#1C5D99", "#FFFFFF", "#10263D", "#5C7690", "#D3E4F3", "#1E9E55")
)

var C_BG = Color.parseColor("#0A0F1A")
var C_CARD = Color.parseColor("#161C2B")
var C_TILE = Color.parseColor("#2A3246")
var C_ACCENT = Color.parseColor("#5B9DFF")
var C_ONACC = Color.WHITE
var C_OK = Color.parseColor("#22C55E")
val C_WARN = Color.parseColor("#F59E0B")
val C_BAD = Color.parseColor("#E5484D")
var C_TEXT = Color.parseColor("#E8ECF4")
var C_MUTED = Color.parseColor("#8B95A8")
var C_TRACK = Color.parseColor("#2A3246")

fun applyTheme(t: Theme) {
    C_BG = Color.parseColor(t.bg); C_CARD = Color.parseColor(t.card); C_ACCENT = Color.parseColor(t.accent)
    C_ONACC = Color.parseColor(t.onAccent); C_TEXT = Color.parseColor(t.text); C_MUTED = Color.parseColor(t.muted)
    C_TRACK = Color.parseColor(t.track); C_TILE = C_TRACK; C_OK = Color.parseColor(t.ok)
}

/** 로고 자리: 내 이미지, 없으면 기본 번개 또는 안내 */
class LogoSlot(c: Context) : View(c) {
    private var bmp: Bitmap? = null
    private var bolt = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    override fun onMeasure(w: Int, h: Int) { val x = MeasureSpec.getSize(w); setMeasuredDimension(x, x) }
    fun set(b: Bitmap?, bolt: Boolean) { bmp = b; this.bolt = bolt; invalidate() }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val b = bmp
        if (b != null) {
            val sc = minOf(w / b.width, h / b.height)
            val bw = b.width * sc; val bh = b.height * sc
            cv.drawBitmap(b, null, RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2), p)
        } else if (bolt) {
            p.style = Paint.Style.FILL; p.color = C_TRACK
            val r = minOf(w, h) / 2
            cv.drawCircle(w / 2, h / 2, r, p)
            p.color = C_ACCENT
            val s = r * 1.1f; val x0 = w / 2 - s / 2; val y0 = h / 2 - s / 2
            val path = Path()
            path.moveTo(x0 + s * 0.56f, y0 + s * 0.02f); path.lineTo(x0 + s * 0.20f, y0 + s * 0.56f); path.lineTo(x0 + s * 0.46f, y0 + s * 0.56f)
            path.lineTo(x0 + s * 0.36f, y0 + s * 0.98f); path.lineTo(x0 + s * 0.82f, y0 + s * 0.40f); path.lineTo(x0 + s * 0.56f, y0 + s * 0.40f); path.close()
            cv.drawPath(path, p)
        } else {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = C_MUTED
            p.pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
            cv.drawRoundRect(RectF(2 * d, 2 * d, w - 2 * d, h - 2 * d), 16 * d, 16 * d, p)
            p.pathEffect = null; p.style = Paint.Style.FILL
            tx.color = C_MUTED; tx.textSize = 12 * d
            cv.drawText("내 로고", w / 2, h / 2 - 2 * d, tx)
            cv.drawText("눌러서 선택", w / 2, h / 2 + 16 * d, tx)
        }
    }
}

/** 동그란 충전량 표시 */
class SocRing(c: Context) : View(c) {
    private var soc = -1
    private var color = C_OK
    private var sub = ""
    private var mode = 0
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = C_TRACK }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_TEXT; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED; textAlign = Paint.Align.CENTER }
    override fun onMeasure(w: Int, h: Int) { val x = MeasureSpec.getSize(w); setMeasuredDimension(x, x) }
    fun set(soc: Int, color: Int, sub: String, mode: Int) { this.soc = soc; this.color = color; this.sub = sub; this.mode = mode; invalidate() }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val stroke = 11 * d
        track.strokeWidth = stroke; arc.strokeWidth = stroke
        val size = minOf(w, h) - stroke * 1.6f
        val r = RectF((w - size) / 2, (h - size) / 2, (w + size) / 2, (h + size) / 2)
        cv.drawArc(r, 135f, 270f, false, track)
        if (soc >= 0) { arc.color = color; cv.drawArc(r, 135f, 270f * soc.coerceIn(0, 100) / 100f, false, arc) }
        val pct = if (soc >= 0) "$soc%" else "--%"
        tp.textSize = size * 0.26f
        val tw = tp.measureText(pct)
        if (tw > size * 0.60f) tp.textSize = tp.textSize * size * 0.60f / tw
        val cx = w / 2; val cy = h / 2
        val base = cy - size * 0.03f
        cv.drawText(pct, cx, base, tp)
        sp.textSize = 13 * d; sp.typeface = Typeface.DEFAULT_BOLD
        cv.drawText(sub, cx, base + 22 * d, sp)
        val ih = size * 0.15f
        val top = base + 32 * d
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
    private val grid = Paint().apply { color = (C_MUTED and 0x00FFFFFF) or 0x44000000; strokeWidth = 1f }
    private val tx = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    fun set(d: List<Float>, unit: String) { data = ArrayList(d); this.unit = unit; invalidate() }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        line.strokeWidth = 2 * d; tx.textSize = 11 * d
        for (g in 0..3) cv.drawLine(0f, h * g / 3f, w, h * g / 3f, grid)
        if (data.size < 2) { cv.drawText("데이터 모으는 중...", 8 * d, h / 2, tx); return }
        val realMn = data.min(); val realMx = data.max()
        var mn = realMn; var mx = realMx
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
        cv.drawText("%.2f%s".format(realMx, unit), 4 * d, 13 * d, tx)
        cv.drawText("%.2f%s".format(realMn, unit), 4 * d, h - 4 * d, tx)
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

/** 날짜별 셀 편차 (충전이 끝났을 때) */
class DevBarsView(c: Context) : View(c) {
    private var rows: List<Pair<String, Double>> = emptyList()
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_TEXT; textAlign = Paint.Align.RIGHT }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(r: List<Pair<String, Double>>) { rows = r; invalidate() }
    override fun onMeasure(w: Int, h: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(MeasureSpec.getSize(w), (maxOf(rows.size, 1) * 30 * d).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        lab.textSize = 12 * d; num.textSize = 12 * d
        val left = 44 * d; val right = width - 72 * d
        rows.forEachIndexed { i, r ->
            val y = i * 30 * d
            cv.drawText(r.first, 0f, y + 19 * d, lab)
            bar.color = C_TRACK
            cv.drawRoundRect(RectF(left, y + 9 * d, right, y + 19 * d), 5 * d, 5 * d, bar)
            if (r.second >= 0) {
                val f = (r.second / 0.4).coerceIn(0.02, 1.0).toFloat()
                bar.color = if (r.second < 0.05) C_OK else if (r.second < 0.1) C_WARN else C_BAD
                cv.drawRoundRect(RectF(left, y + 9 * d, left + (right - left) * f, y + 19 * d), 5 * d, 5 * d, bar)
                cv.drawText("%.3f V".format(r.second), width.toFloat(), y + 19 * d, num)
            } else {
                cv.drawText("--", width.toFloat(), y + 19 * d, num)
            }
        }
    }
}
