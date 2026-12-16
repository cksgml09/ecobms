package kr.ecobms

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@SuppressLint("MissingPermission")
class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private val asm = FrameAssembler()
    private var scanning = false
    private var variant = 0
    private var lastRx = 0L
    private var tick = 0
    private var st: Status? = null
    private var info: Info? = null
    private var cells: List<Double> = emptyList()

    private lateinit var stats: Stats
    private lateinit var pageA: ScrollView
    private lateinit var pageB: ScrollView
    private lateinit var tab1: TextView
    private lateinit var tab2: TextView
    private lateinit var connText: TextView
    private lateinit var alert: TextView
    private lateinit var ring: SocRing
    private lateinit var tRemain: TextView
    private lateinit var tEta: TextView
    private lateinit var tVolt: TextView
    private lateinit var tAmp: TextView
    private lateinit var tWatt: TextView
    private lateinit var tPeak: TextView
    private lateinit var tPeakY: TextView
    private lateinit var tLeft: TextView
    private lateinit var tTotal: TextView
    private lateinit var tEnergy: TextView
    private lateinit var capA: TextView
    private lateinit var capW: TextView
    private lateinit var sBal: TextView
    private lateinit var sTemp: TextView
    private lateinit var sVolt: TextView
    private lateinit var sMos: TextView
    private lateinit var tempView: TempView
    private lateinit var tDelta: TextView
    private lateinit var iCycle: TextView
    private lateinit var iDate: TextView
    private lateinit var iVolt: TextView
    private lateinit var iSeq: TextView
    private lateinit var tPeaks: TextView
    private lateinit var tTemp: TextView
    private lateinit var tMos: TextView
    private lateinit var cellView: CellsView
    private lateinit var cellTitle: TextView
    private lateinit var tInfo: TextView
    private lateinit var tLog: TextView
    private lateinit var tRaw: TextView
    private lateinit var chartV: LineChartView
    private lateinit var chartA: LineChartView
    private lateinit var tIn: TextView
    private lateinit var tOut: TextView
    private lateinit var tIdle: TextView
    private lateinit var tNet: TextView
    private lateinit var days: DayBarsView
    private lateinit var gd: GestureDetector
    private lateinit var logoSlot: LogoSlot
    private var themeIdx = 0

    private val events = ArrayList<String>()
    private var prevChg: Boolean? = null
    private var prevDis: Boolean? = null
    private var wasHigh = false
    private var peakV = 0.0
    private val HIGH_V = 14.0
    private val fmt = SimpleDateFormat("MM/dd HH:mm:ss", Locale.KOREA)
    private var page = 0

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    private fun bg(color: Int, r: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(C_CARD, 20)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
    }
    private fun title(t: String) = TextView(this).apply { text = t; setTextColor(C_ACCENT); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(6)) }
    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(C_MUTED); textSize = 12f }
    private fun value(sz: Float = 22f) = TextView(this).apply { setTextColor(C_TEXT); textSize = sz; typeface = Typeface.DEFAULT_BOLD; text = "--" }
    private fun tile(t: String, v: TextView): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = bg(C_CARD, 20)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        addView(label(t)); addView(v)
    }
    private fun row(a: View, b: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
    }
    private fun cap(t: String) = TextView(this).apply { text = t; setTextColor(C_MUTED); textSize = 11f; setPadding(0, dp(2), 0, 0) }
    private fun kv(k: String, v: TextView): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        addView(TextView(context).apply { text = k; setTextColor(C_MUTED); textSize = 14f }, LinearLayout.LayoutParams(0, -2, 1f))
        v.textSize = 14f
        addView(v)
    }
    private fun rowTitle(t: String) = title(t).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(30)); gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, 0) }
    private fun bullet(v: TextView, level: Int, text: String) {
        val c = when (level) { 0 -> C_OK; 1 -> C_WARN; else -> C_BAD }
        val sp = SpannableString("● $text")
        sp.setSpan(ForegroundColorSpan(c), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        v.text = sp
    }
    private fun ageText(d: String): String {
        val p = d.split(".")
        if (p.size < 3) return d
        val y = p[0].toIntOrNull() ?: return d
        val m = p[1].toIntOrNull() ?: return d
        val c = java.util.Calendar.getInstance()
        val months = (c.get(java.util.Calendar.YEAR) - y) * 12 + (c.get(java.util.Calendar.MONTH) + 1 - m)
        return if (months < 0) d else "$d (약 ${months / 12}년 ${months % 12}개월)"
    }
    private fun scroll(content: LinearLayout) = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        addView(content.apply { setPadding(dp(16), dp(8), dp(16), dp(24)) })
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        themeIdx = getSharedPreferences("settings", MODE_PRIVATE).getInt("theme", 0).coerceIn(0, THEMES.size - 1)
        applyTheme(THEMES[themeIdx])
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        stats = Stats(this)
        loadEvents()
        gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x; val dy = e2.y - e1.y
                if (abs(dx) > dp(80) && abs(dx) > abs(dy) * 1.5f) showPage(if (dx < 0) 1 else 0)
                return false
            }
        })

        buildUi()
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG); setPadding(0, dp(40), 0, 0) }

        // 머리글: 제목 + 오른쪽 로고 자리
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
        val ttl = TextView(this).apply { text = "배터리 모니터"; setTextColor(C_TEXT); textSize = 22f; typeface = Typeface.DEFAULT_BOLD }
        top.addView(ttl, LinearLayout.LayoutParams(0, -2, 1f))
        outer.addView(top)

        // 연결 줄
        val conn = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        connText = TextView(this).apply { setTextColor(C_WARN); textSize = 14f; text = "● 연결 안 됨" }
        val scanBtn = Button(this).apply {
            text = "연결"; setTextColor(C_ONACC); isAllCaps = false; textSize = 14f
            background = bg(C_ACCENT, 20); setOnClickListener { startScan() }
        }
        val setBtn = Button(this).apply {
            text = "설정"; setTextColor(C_TEXT); isAllCaps = false; textSize = 14f
            background = bg(C_CARD, 20); setOnClickListener { showSettings() }
        }
        conn.addView(connText, LinearLayout.LayoutParams(0, -2, 1f))
        conn.addView(setBtn, LinearLayout.LayoutParams(dp(72), dp(40)).apply { rightMargin = dp(8) })
        conn.addView(scanBtn, LinearLayout.LayoutParams(dp(72), dp(40)))
        outer.addView(conn)

        // 탭
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), dp(4), dp(16), dp(4)) }
        tab1 = TextView(this).apply { text = "실시간"; gravity = Gravity.CENTER; textSize = 15f; setOnClickListener { showPage(0) } }
        tab2 = TextView(this).apply { text = "그래프·사용량"; gravity = Gravity.CENTER; textSize = 15f; setOnClickListener { showPage(1) } }
        tabs.addView(tab1, LinearLayout.LayoutParams(0, dp(40), 1f).apply { rightMargin = dp(6) })
        tabs.addView(tab2, LinearLayout.LayoutParams(0, dp(40), 1f).apply { leftMargin = dp(6) })
        outer.addView(tabs)

        alert = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER; visibility = View.GONE
            background = bg(C_BAD, 14); setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { leftMargin = dp(16); rightMargin = dp(16); topMargin = dp(6) }
        }
        outer.addView(alert)

        // ---- 1쪽: 실시간 ----
        val a = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val c0 = card()
        ring = SocRing(this)
        logoSlot = LogoSlot(this).apply { setOnClickListener { pickLogo() } }
        c0.addView(title("잔량"))
        val ringRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ringRow.addView(ring, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        ringRow.addView(logoSlot, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        c0.addView(ringRow)
        tRemain = value(19f); tLeft = value(19f); tTotal = value(19f)
        val trio = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, 0) }
        for ((t, v) in listOf("현재 충전량" to tRemain, "충전 가능" to tLeft, "전체 용량" to tTotal)) {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            v.gravity = Gravity.CENTER
            col.addView(label(t).apply { gravity = Gravity.CENTER }); col.addView(v)
            trio.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        }
        c0.addView(trio)
        tEnergy = value(14f); tEta = value(14f)
        c0.addView(kv("저장된 에너지", tEnergy)); c0.addView(kv("예상 시간", tEta))
        a.addView(c0)

        tVolt = value(24f); tAmp = value(24f); tWatt = value(24f); tPeak = value(24f)
        capA = cap("+는 충전, −는 사용"); capW = cap("지금 오가는 전력 (전압 × 전류)")
        tPeakY = cap("어제 --")
        a.addView(row(tile("전압", tVolt).apply { addView(cap("배터리 전체 전압. 13.3V 이상이면 가득 찬 상태")) }, tile("전류", tAmp).apply { addView(capA) }))
        a.addView(row(tile("출력", tWatt).apply { addView(capW) }, tile("오늘 최고 전압", tPeak).apply { addView(tPeakY) }))

        val cs = card()
        cs.addView(title("상태 한눈에"))
        sBal = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f }
        sTemp = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f }
        sVolt = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f }
        sMos = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f }
        for ((x, y) in listOf(sBal to sTemp, sVolt to sMos)) {
            val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(3), 0, dp(3)) }
            r.addView(x, LinearLayout.LayoutParams(0, -2, 1f)); r.addView(y, LinearLayout.LayoutParams(0, -2, 1f))
            cs.addView(r)
        }
        a.addView(cs)

        val cc = card().apply { setPadding(dp(14), dp(14), dp(14), dp(14)); layoutParams = LinearLayout.LayoutParams(0, -2, 1.45f).apply { topMargin = 0; rightMargin = dp(6) } }
        cellTitle = rowTitle("셀 전압")
        cellView = CellsView(this)
        tDelta = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER_VERTICAL }
        cc.addView(cellTitle); cc.addView(cellView); cc.addView(tDelta, LinearLayout.LayoutParams(-1, dp(46)))
        val ct = card().apply { setPadding(dp(14), dp(14), dp(14), dp(14)); layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = 0; leftMargin = dp(6) } }
        tempView = TempView(this)
        tMos = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER_VERTICAL }
        ct.addView(rowTitle("온도 · 스위치")); ct.addView(tempView); ct.addView(tMos, LinearLayout.LayoutParams(-1, dp(46)))
        val side = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) } }
        side.addView(cc); side.addView(ct)
        a.addView(side)

        val cl = card()
        cl.addView(title("기록 (충전 차단 · 14.0V 초과)"))
        tLog = TextView(this).apply { setTextColor(C_TEXT); textSize = 12f; typeface = Typeface.MONOSPACE }
        cl.addView(tLog)
        cl.addView(Button(this).apply { text = "기록 지우기"; isAllCaps = false; setTextColor(C_TEXT); background = bg(C_TILE, 14); setOnClickListener { events.clear(); saveEvents(); renderLog() } })
        a.addView(cl)

        val ci = card()
        ci.addView(title("배터리 정보"))
        iCycle = value(14f); iDate = value(14f); iVolt = value(14f); iSeq = value(14f)
        ci.addView(kv("사이클 (완충·방전 횟수)", iCycle)); ci.addView(kv("제조일", iDate))
        ci.addView(kv("기준 전압", iVolt)); ci.addView(kv("일련번호", iSeq))
        tRaw = TextView(this).apply { setTextColor(C_MUTED); textSize = 10f; typeface = Typeface.MONOSPACE; setPadding(0, dp(10), 0, 0) }
        ci.addView(tRaw)
        a.addView(ci)
        pageA = scroll(a)

        // ---- 2쪽: 그래프 ----
        val g = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tIn = value().apply { setTextColor(C_OK) }; tOut = value().apply { setTextColor(C_BAD) }; tIdle = value(); tNet = value()
        g.addView(row(tile("오늘 충전량", tIn).apply { addView(cap("오늘 배터리로 들어온 전기")) }, tile("오늘 사용량", tOut).apply { addView(cap("오늘 배터리에서 나간 전기")) }))
        g.addView(row(tile("대기 전류 (평균)", tIdle).apply { addView(cap("시동 끈 차가 조금씩 빼 쓰는 전류. 낮을수록 좋아요")) }, tile("오늘 순증감", tNet).apply { addView(cap("충전량 − 사용량. +면 오늘 배터리가 늘었어요")) }))
        val g1 = card()
        g1.addView(title("전압 (최근 1시간)"))
        chartV = LineChartView(this, C_ACCENT)
        g1.addView(chartV, LinearLayout.LayoutParams(-1, dp(120)))
        g.addView(g1)
        val g2 = card()
        g2.addView(title("전류 (최근 1시간, +충전 / -방전)"))
        chartA = LineChartView(this, C_OK)
        g2.addView(chartA, LinearLayout.LayoutParams(-1, dp(120)))
        g.addView(g2)
        val g3 = card()
        g3.addView(title("최근 7일  (초록=충전, 빨강=사용)"))
        days = DayBarsView(this)
        g3.addView(days)
        g.addView(g3)
        val g4 = card()
        g4.addView(title("일별 최고 전압"))
        tPeaks = TextView(this).apply { setTextColor(C_TEXT); textSize = 14f; typeface = Typeface.MONOSPACE }
        g4.addView(tPeaks)
        g.addView(g4)
        g.addView(TextView(this).apply { text = "※ 앱을 켜 둔 동안만 기록돼요. 대기 전류는 방전 1.5A 미만일 때의 평균이에요."; setTextColor(C_MUTED); textSize = 11f; setPadding(dp(4), dp(12), dp(4), 0) })
        pageB = scroll(g)

        val frame = FrameLayout(this)
        frame.addView(pageA, FrameLayout.LayoutParams(-1, -1))
        frame.addView(pageB, FrameLayout.LayoutParams(-1, -1))
        outer.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(outer)
        showPage(page)
        renderLog()
        renderStats()
        logoSlot.set(loadLogo(), themeIdx == 2)
        render()
    }

    private fun sp() = getSharedPreferences("settings", MODE_PRIVATE)

    private fun loadLogo(): Bitmap? {
        val uri = sp().getString("logo_$themeIdx", null) ?: return null
        return try {
            val u = Uri.parse(uri)
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
            var ss = 1
            while (maxOf(o.outWidth, o.outHeight) / ss > 2048) ss *= 2
            val o2 = BitmapFactory.Options().apply { inSampleSize = ss }
            contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o2) }
        } catch (e: Exception) { null }
    }

    private fun pickLogo() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i, 77)
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 77 && res == RESULT_OK) {
            val u = data?.data ?: return
            try { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            sp().edit().putString("logo_$themeIdx", u.toString()).apply()
            logoSlot.set(loadLogo(), themeIdx == 2)
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(8)); background = bg(C_BG, 24) }
        box.addView(TextView(this).apply { text = "디자인 (9가지)"; setTextColor(C_ACCENT); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(8)) })
        var dlg: AlertDialog? = null
        for (r in 0..2) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) } }
            for (c in 0..2) {
                val i = r * 3 + c
                val t = THEMES[i]
                val sel = i == themeIdx
                val b = TextView(this).apply {
                    val sp = SpannableString("●\n${t.name}")
                    sp.setSpan(ForegroundColorSpan(Color.parseColor(t.accent)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text = sp; gravity = Gravity.CENTER; textSize = 13f; setTextColor(Color.parseColor(t.text))
                    background = GradientDrawable().apply { setColor(Color.parseColor(t.bg)); cornerRadius = dp(14).toFloat(); setStroke(dp(if (sel) 3 else 1), if (sel) Color.parseColor(t.accent) else Color.parseColor(t.track)) }
                    setOnClickListener {
                        themeIdx = i
                        sp().edit().putInt("theme", i).apply()
                        applyTheme(THEMES[i])
                        dlg?.dismiss()
                        buildUi()
                    }
                }
                row.addView(b, LinearLayout.LayoutParams(0, dp(64), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
            }
            box.addView(row)
        }
        box.addView(TextView(this).apply { text = "로고 (이 디자인에 적용)"; setTextColor(C_ACCENT); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(18), 0, dp(6)) })
        val lr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        lr.addView(Button(this).apply { text = "이미지 고르기"; isAllCaps = false; setTextColor(C_ONACC); background = bg(C_ACCENT, 18); setOnClickListener { dlg?.dismiss(); pickLogo() } }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(4) })
        lr.addView(Button(this).apply { text = "지우기"; isAllCaps = false; setTextColor(C_TEXT); background = bg(C_CARD, 18); setOnClickListener { sp().edit().remove("logo_$themeIdx").apply(); logoSlot.set(null, themeIdx == 2); dlg?.dismiss() } }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(4) })
        box.addView(lr)
        box.addView(TextView(this).apply { text = "갤러리에 있는 내 이미지 파일을 그대로 써요. 배경이 투명한 PNG가 가장 깔끔해요."; setTextColor(C_MUTED); textSize = 11f; setPadding(0, dp(8), 0, dp(8)) })
        dlg = AlertDialog.Builder(this).setView(box).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.show()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { gd.onTouchEvent(ev); return super.dispatchTouchEvent(ev) }

    private fun showPage(p: Int) {
        page = p
        pageA.visibility = if (p == 0) View.VISIBLE else View.GONE
        pageB.visibility = if (p == 1) View.VISIBLE else View.GONE
        for ((i, t) in listOf(tab1, tab2).withIndex()) {
            val on = i == p
            t.setTextColor(if (on) C_ONACC else C_MUTED)
            t.background = bg(if (on) C_ACCENT else C_CARD, 20)
        }
    }

    private fun setConn(t: String, c: Int) { connText.text = "● $t"; connText.setTextColor(c) }

    private fun prefs() = getSharedPreferences("log", MODE_PRIVATE)
    private fun loadEvents() { events.clear(); prefs().getString("e", "")!!.split("\n").filter { it.isNotBlank() }.let { events.addAll(it) } }
    private fun saveEvents() { prefs().edit().putString("e", events.takeLast(40).joinToString("\n")).apply() }
    private fun addEvent(t: String) { events.add("${fmt.format(Date())}  $t"); if (events.size > 40) events.removeAt(0); saveEvents(); renderLog() }
    private fun renderLog() { tLog.text = if (events.isEmpty()) "아직 없어요" else events.reversed().take(15).joinToString("\n") }
    private fun buzz() {
        val v = getSystemService(VIBRATOR_SERVICE) as Vibrator
        v.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun need(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun startScan() {
        val missing = need().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 1); return }
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) { setConn("블루투스를 켜주세요", C_WARN); return }
        if (scanning) return
        scanning = true
        setConn("배터리 찾는 중... (VIP-BMS 앱은 꺼두세요)", C_WARN)
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(Protocol.SERVICE)).build()
        adapter.bluetoothLeScanner.startScan(listOf(filter), ScanSettings.Builder().build(), scanCb)
        ui.postDelayed({ stopScan(); if (gatt == null) setConn("배터리를 못 찾았어요. 다시 눌러주세요", C_BAD) }, 15000)
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (r.all { it == 0 }) startScan() }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter.bluetoothLeScanner.stopScan(scanCb)
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(t: Int, r: ScanResult) {
            stopScan()
            setConn("연결 중: ${r.device.name ?: r.device.address}", C_WARN)
            gatt = r.device.connectGatt(this@MainActivity, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, s: Int, n: Int) {
            if (n == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
            else if (n == BluetoothProfile.STATE_DISCONNECTED) {
                g.close(); gatt = null; writeChar = null
                ui.post { setConn("연결 끊김", C_WARN) }
            }
        }
        override fun onServicesDiscovered(g: BluetoothGatt, s: Int) {
            val svc = g.getService(Protocol.SERVICE) ?: return
            writeChar = svc.getCharacteristic(Protocol.WRITE)
            val nc = svc.getCharacteristic(Protocol.NOTIFY) ?: return
            g.setCharacteristicNotification(nc, true)
            val d = nc.getDescriptor(Protocol.CCCD)
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(d)
        }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, s: Int) {
            ui.post { setConn("연결됨: ${g.device.name}", C_OK); poll() }
        }
        @Deprecated("old api")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            lastRx = System.currentTimeMillis()
            for (f in asm.feed(c.value)) handle(f)
        }
    }

    private fun handle(f: Frame) {
        when (f.cmd) {
            Protocol.CMD_STATUS -> if (f.data.size >= 24) st = Status(f.data)
            Protocol.CMD_INFO -> if (f.data.size >= 24) info = Info(f.data)
            Protocol.CMD_CELLS_1 -> cells = parseCells(f.data)
        }
        ui.post { render() }
    }

    private fun send(cmd: Int) {
        val g = gatt ?: return
        val c = writeChar ?: return
        c.writeType = if (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        c.value = Protocol.request(cmd, variant)
        g.writeCharacteristic(c)
    }

    /** 0.5초마다 명령을 하나씩 보낸다. 응답이 한참 없으면 요청 형식을 바꿔본다. */
    private fun poll() {
        if (gatt == null) return
        if (tick > 6 && lastRx == 0L) { variant = (variant + 1) % 3; tick = 0 }
        val order = intArrayOf(Protocol.CMD_STATUS, Protocol.CMD_CELLS_1, Protocol.CMD_STATUS, Protocol.CMD_INFO)
        send(order[tick % order.size]); tick++
        ui.postDelayed({ poll() }, 500)
    }

    private fun watch(s: Status) {
        if (s.voltageV > peakV) peakV = s.voltageV
        prevChg?.let { if (it && !s.chargeMos) addEvent("충전 차단! %.2fV %.2fA".format(s.voltageV, s.currentA)); if (!it && s.chargeMos) addEvent("충전 다시 켜짐 %.2fV".format(s.voltageV)) }
        prevDis?.let { if (it && !s.dischargeMos) addEvent("방전 차단! %.2fV %.2fA".format(s.voltageV, s.currentA)); if (!it && s.dischargeMos) addEvent("방전 다시 켜짐 %.2fV".format(s.voltageV)) }
        prevChg = s.chargeMos; prevDis = s.dischargeMos
        val high = s.voltageV >= HIGH_V
        if (high && !wasHigh) { addEvent("전압 높음 %.2fV".format(s.voltageV)); buzz() }
        wasHigh = high
    }

    private fun renderStats() {
        chartV.set(stats.volts, "V"); chartA.set(stats.amps, "A")
        tIn.text = "+%.2f Ah".format(stats.todayIn)
        tOut.text = "-%.2f Ah".format(stats.todayOut)
        tNet.text = "%+.2f Ah".format(stats.todayIn - stats.todayOut)
        tIdle.text = if (stats.idleMa >= 0) "%.0f mA".format(stats.idleMa) else "측정 중"
        days.set(stats.week())
        tPeaks.text = stats.peakDays().joinToString("\n") { "%-4s %s".format(it.first, if (it.second > 0) "%.2f V".format(it.second) else "--") }
    }

    private fun render() {
        val s = st
        if (s != null) {
            watch(s)
            stats.feed(s.voltageV, s.currentA)
            val a = s.currentA
            val state = when { a > 0.05 -> "충전 중"; a < -0.05 -> "사용 중"; else -> "대기" }
            ring.set(s.soc, if (s.soc >= 50) C_OK else if (s.soc >= 20) C_WARN else C_BAD, state, if (a > 0.05 && s.chargeMos) 1 else if (!s.chargeMos) 2 else 0)
            tVolt.text = "%.2f V".format(s.voltageV)
            tVolt.setTextColor(if (s.voltageV >= HIGH_V) C_BAD else C_TEXT)
            tAmp.text = "%+.2f A".format(a)
            tAmp.setTextColor(if (a > 0.05) C_OK else if (a < -0.05) C_BAD else C_TEXT)
            capA.text = if (a > 0.05) "충전 받는 중 (+는 충전, −는 사용)" else if (a < -0.05) "사용(방전) 중 (+는 충전, −는 사용)" else "충전도 사용도 거의 없음"
            capA.setTextColor(if (a > 0.05) C_OK else if (a < -0.05) C_BAD else C_MUTED)
            tWatt.text = "%+.0f W".format(s.powerW)
            tWatt.setTextColor(if (a > 0.05) C_OK else if (a < -0.05) C_BAD else C_TEXT)
            capW.text = if (a > 0.05) "배터리로 들어오는 전력 (전압 × 전류)" else if (a < -0.05) "배터리에서 나가는 전력 (전압 × 전류)" else "지금 오가는 전력 (전압 × 전류)"
            tPeak.text = "%.2f V".format(stats.peakToday)
            tPeak.setTextColor(if (stats.peakToday >= HIGH_V) C_WARN else C_TEXT)
            val y = stats.peakDays()[1].second
            tPeakY.text = if (y > 0) "어제 %.2f V".format(y) else "어제 기록 없음"

            tempView.set(s.temps)
            tMos.text = "충전 ${if (s.chargeMos) "ON" else "OFF"}\n방전 ${if (s.dischargeMos) "ON" else "OFF"}"
            tMos.setTextColor(if (s.chargeMos && s.dischargeMos) C_OK else C_BAD)

            val tmax = s.temps.maxOrNull() ?: 0; val tmin = s.temps.minOrNull() ?: 0
            when {
                tmax >= 50 -> bullet(sTemp, 2, "온도 높음 ${tmax}℃")
                tmax >= 45 -> bullet(sTemp, 1, "온도 주의 ${tmax}℃")
                tmin <= 2 -> bullet(sTemp, 1, "온도 낮음, 충전 주의")
                else -> bullet(sTemp, 0, "온도 정상")
            }
            when {
                s.voltageV >= HIGH_V -> bullet(sVolt, 1, "전압 높음 %.1fV".format(s.voltageV))
                s.voltageV < 12.0 -> bullet(sVolt, 2, "전압 낮음")
                s.voltageV < 12.5 -> bullet(sVolt, 1, "전압 낮은 편")
                else -> bullet(sVolt, 0, "전압 정상")
            }
            when {
                !s.chargeMos -> bullet(sMos, 2, "충전 차단됨")
                !s.dischargeMos -> bullet(sMos, 2, "방전 차단됨")
                else -> bullet(sMos, 0, "충전·방전 정상")
            }
            alert.visibility = View.GONE
            val warn = when {
                !s.chargeMos -> "충전이 차단됐어요"
                s.voltageV >= HIGH_V -> "전압이 %.1fV를 넘었어요".format(HIGH_V)
                else -> null
            }
            if (warn != null) { alert.text = warn; alert.visibility = View.VISIBLE }
            tRaw.text = "원본 " + s.raw.joinToString(" ") { b -> "%02X".format(b) }

            info?.let {
                val remain = it.capacityAh * s.soc / 100.0
                tRemain.text = "%.1f Ah".format(remain)
                tLeft.text = "%.1f Ah".format(maxOf(0.0, it.capacityAh - remain))
                tTotal.text = "%.1f Ah".format(it.capacityAh)
                tEnergy.text = "약 %,.0f Wh".format(remain * it.designV)
                tEta.text = when {
                    a < -0.05 -> "사용 가능 약 %.1f시간".format(remain / -a)
                    a > 0.05 -> if (it.capacityAh - remain < 0.5) "완충 상태" else "완충까지 약 %.1f시간".format((it.capacityAh - remain) / a)
                    else -> "대기 중"
                }
            }
            if (page == 1) renderStats()
        }
        if (cells.isNotEmpty()) {
            cellView.set(cells)
            val dl = cells.max() - cells.min()
            val (lvl, word) = if (dl < 0.05) Pair(0, "양호") else if (dl < 0.1) Pair(1, "주의") else Pair(2, "점검 필요")
            tDelta.text = "셀 편차\n%.3f V %s".format(dl, word)
            tDelta.setTextColor(when (lvl) { 0 -> C_OK; 1 -> C_WARN; else -> C_BAD })
            when (lvl) { 0 -> bullet(sBal, 0, "셀 균형 양호"); 1 -> bullet(sBal, 1, "셀 균형 주의"); else -> bullet(sBal, 2, "셀 균형 점검 필요") }
        }
        info?.let {
            iCycle.text = "${it.cycles}회"; iDate.text = ageText(it.date)
            iVolt.text = "%.1f V".format(it.designV); iSeq.text = "${it.sequence}"
        }
    }

    override fun onDestroy() { super.onDestroy(); stopScan(); gatt?.close() }
}
