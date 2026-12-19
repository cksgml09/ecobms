package kr.ecobms

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.text.InputType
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
    private lateinit var diag: Diag
    private lateinit var pageC: ScrollView
    private lateinit var pageD: ScrollView
    private lateinit var tab4: TextView
    private lateinit var modeOff: TextView
    private lateinit var modeRun: TextView
    private lateinit var tLoadAuto: TextView
    private lateinit var tLoadLive: TextView
    private lateinit var tLoadBase: TextView
    private lateinit var tLoadDelta: TextView
    private lateinit var tLoadList: TextView
    private lateinit var tLoadSel: TextView
    private lateinit var btnLoad: Button
    private val loadChips = ArrayList<TextView>()
    private val loadNames = listOf("시트 열선", "시트 통풍", "에어컨 송풍기", "파워시트", "앰비언트 라이트", "윙스텝 · 문", "실내등", "헤드라이트")
    private var selLoad = ""
    private var selRun = false
    private lateinit var tab3: TextView
    private lateinit var tState: TextView
    private lateinit var chipRun: TextView
    private lateinit var chipIsg: TextView
    private lateinit var chipOff: TextView
    private lateinit var tShock: TextView
    private lateinit var dStartV: TextView
    private lateinit var dStartA: TextView
    private lateinit var dStartCap: TextView
    private lateinit var dChg: TextView
    private lateinit var dChgCap: TextView
    private lateinit var dDev: TextView
    private lateinit var dIdleAvg: TextView
    private lateinit var dIdleMax: TextView
    private lateinit var tStarts: TextView
    private lateinit var tDoor: TextView
    private lateinit var tTest: TextView
    private lateinit var btnTest: Button
    private lateinit var devBars: DevBarsView
    private lateinit var lChg: TextView
    private lateinit var lV: TextView
    private lateinit var lDev: TextView
    private lateinit var lIdle: TextView
    private lateinit var trip: TripLogger
    private lateinit var socEst: SocEst
    private var lastBms = 0
    private var askedLoc = false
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
    private val HIGH_V: Double get() = diag.limV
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
        diag = Diag(this)
        trip = TripLogger(this)
        socEst = SocEst(this)
        diag.onEvent = { k, v, a -> trip.event(k, v, a, socEst.pct(), lastBms, diag.state.name) }
        loadEvents()
        gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x; val dy = e2.y - e1.y
                if (abs(dx) > dp(80) && abs(dx) > abs(dy) * 1.5f) showPage((page + (if (dx < 0) 1 else -1)).coerceIn(0, 3))
                return false
            }
        })

        buildUi()
        if (need().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) ensureLoc()
    }

    private fun ensureLoc() {
        if (trip.hasPermission()) { trip.start(); return }
        if (!askedLoc && trip.enabled) { askedLoc = true; requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 2) }
    }

    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); buildUi() }

    private fun buildUi() {
        val land = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val outer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(C_BG); if (land) setPadding(dp(24), dp(10), dp(24), 0) else setPadding(0, dp(40), 0, 0) }

        // 머리글: 제목 + 오른쪽 로고 자리
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), 0, dp(20), 0) }
        val ttl = TextView(this).apply { text = "배터리 모니터"; setTextColor(C_TEXT); textSize = if (land) 18f else 22f; typeface = Typeface.DEFAULT_BOLD }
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
        if (land) {
            conn.removeAllViews()
            connText.textSize = 12f
            top.addView(connText, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(10) })
            top.addView(setBtn, LinearLayout.LayoutParams(dp(64), dp(34)).apply { rightMargin = dp(6) })
            top.addView(scanBtn, LinearLayout.LayoutParams(dp(64), dp(34)))
        } else outer.addView(conn)

        // 탭
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(16), dp(4), dp(16), dp(4)) }
        tab1 = TextView(this).apply { text = "실시간"; gravity = Gravity.CENTER; textSize = 13f; setOnClickListener { showPage(0) } }
        tab2 = TextView(this).apply { text = "그래프"; gravity = Gravity.CENTER; textSize = 13f; setOnClickListener { showPage(1) } }
        tab3 = TextView(this).apply { text = "진단"; gravity = Gravity.CENTER; textSize = 13f; setOnClickListener { showPage(2) } }
        tab4 = TextView(this).apply { text = "테스트"; gravity = Gravity.CENTER; textSize = 13f; setOnClickListener { showPage(3) } }
        tabs.addView(tab1, LinearLayout.LayoutParams(0, dp(if (land) 30 else 40), 1f).apply { rightMargin = dp(4) })
        tabs.addView(tab2, LinearLayout.LayoutParams(0, dp(if (land) 30 else 40), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        tabs.addView(tab3, LinearLayout.LayoutParams(0, dp(if (land) 30 else 40), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        tabs.addView(tab4, LinearLayout.LayoutParams(0, dp(if (land) 30 else 40), 1f).apply { leftMargin = dp(4) })
        if (!land) outer.addView(tabs)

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
        cl.addView(title("기록 (경고 · 충전 차단)"))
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
        if (land) {
            val kids = (0 until a.childCount).map { a.getChildAt(it) }
            a.removeAllViews()
            a.orientation = LinearLayout.HORIZONTAL
            side.orientation = LinearLayout.VERTICAL
            cc.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 0; rightMargin = 0; bottomMargin = dp(8) }
            ct.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = 0; leftMargin = 0 }
            fun col(vararg vs: View) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; vs.forEach { addView(it) } }
            a.addView(col(kids[0]), LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
            a.addView(col(kids[1], kids[2], kids[3]), LinearLayout.LayoutParams(0, -2, 1.1f).apply { leftMargin = dp(6); rightMargin = dp(6) })
            a.addView(col(kids[4], kids[5], kids[6]), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
        }
        pageA = scroll(a)

        // ---- 2쪽: 그래프 ----
        val g = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tIn = value().apply { setTextColor(C_OK) }; tOut = value().apply { setTextColor(C_BAD) }; tIdle = value(); tNet = value()
        g.addView(row(tile("오늘 충전량", tIn).apply { addView(cap("오늘 배터리로 들어온 전기")) }, tile("오늘 사용량", tOut).apply { addView(cap("오늘 배터리에서 나간 전기")) }))
        g.addView(row(tile("대기 전류 (시동 끈 뒤)", tIdle).apply { addView(cap("시동 끄고 90초 뒤부터 잰 평균. 낮을수록 좋아요")) }, tile("오늘 순증감", tNet).apply { addView(cap("충전량 − 사용량. +면 오늘 배터리가 늘었어요")) }))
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
        g.addView(TextView(this).apply { text = "※ 앱을 켜 둔 동안만 기록돼요. 대기 전류는 시동을 끈 지 90초 뒤부터 재요."; setTextColor(C_MUTED); textSize = 11f; setPadding(dp(4), dp(12), dp(4), 0) })
        pageB = scroll(g)

        // ---- 3쪽: 진단 ----
        val dg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cs1 = card()
        cs1.addView(title("지금 차 상태"))
        tState = value(18f)
        cs1.addView(tState)
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) } }
        chipRun = chip("엔진 작동"); chipIsg = chip("ISG 정지"); chipOff = chip("시동 꺼짐")
        chips.addView(chipRun, LinearLayout.LayoutParams(0, dp(36), 1f).apply { rightMargin = dp(3) })
        chips.addView(chipIsg, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(3); rightMargin = dp(3) })
        chips.addView(chipOff, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(3) })
        cs1.addView(chips)
        cs1.addView(cap("전압과 전류로 추정해요. 모든 기록이 이 상태를 기준으로 나뉘어요."))
        dg.addView(cs1)

        val cs2 = card()
        cs2.addView(title("충격 기록"))
        cs2.addView(bigBtn("방금 충격 느꼈어요", C_BAD, Color.WHITE) { onShock() })
        cs2.addView(cap("누르면 직전 2분의 전압·전류·셀 전압을 저장해요. 운전 중에는 누르지 말고, 멈춘 뒤에 눌러도 돼요."))
        tShock = TextView(this).apply { setTextColor(C_TEXT); textSize = 12f; setPadding(0, dp(8), 0, 0) }
        cs2.addView(tShock)
        dg.addView(cs2)

        dg.addView(TextView(this).apply { text = "오늘 기록"; setTextColor(C_ACCENT); textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setPadding(dp(4), dp(16), 0, 0) })
        dStartV = value(20f); dStartA = value(20f); dChg = value(20f); dDev = value(20f)
        dStartCap = cap("시동 때 가장 낮은 셀: --"); dChgCap = cap("기준 초과 0회")
        dg.addView(row(tile("시동 때 최저 전압", dStartV).apply { addView(dStartCap) }, tile("시동 때 최대 방전", dStartA).apply { addView(cap("ISG 재시동 포함")) }))
        dg.addView(row(tile("충전 최대 전류", dChg).apply { addView(dChgCap) }, tile("셀 편차 (충전 후)", dDev).apply { addView(cap("충전이 끝났을 때 값")) }))
        dIdleAvg = value(20f); dIdleMax = value(20f)
        dg.addView(row(tile("대기 전류 평균", dIdleAvg).apply { addView(cap("시동 끄고 90초 뒤부터")) }, tile("대기 전류 최대", dIdleMax).apply { addView(cap("문 열림 순간은 제외")) }))

        val cs3 = card()
        cs3.addView(title("문 열림 · 윙스텝 기록"))
        tDoor = TextView(this).apply { setTextColor(C_TEXT); textSize = 12f }
        cs3.addView(tDoor)
        btnTest = bigBtn("문 열기 테스트 시작", C_ACCENT, C_ONACC) { toggleTest() }
        cs3.addView(btnTest)
        tTest = TextView(this).apply { setTextColor(C_ACCENT); textSize = 12f; setPadding(0, dp(6), 0, 0) }
        cs3.addView(tTest)
        cs3.addView(cap("시동을 끄고 버튼을 누른 뒤 문을 열었다 닫으세요. 시동 끈 뒤 전류가 갑자기 늘어난 순간도 자동으로 기록해요 (추정)."))
        dg.addView(cs3)

        val cs7 = card()
        cs7.addView(title("시동 기록 (최근)"))
        tStarts = TextView(this).apply { setTextColor(C_TEXT); textSize = 12f }
        cs7.addView(tStarts)
        dg.addView(cs7)

        val cs4 = card()
        cs4.addView(title("셀 편차 추이 (충전 끝났을 때)"))
        devBars = DevBarsView(this)
        cs4.addView(devBars)
        dg.addView(cs4)

        val cs5 = card()
        cs5.addView(title("경고 기준 (진동 알림)"))
        lChg = value(14f); lV = value(14f); lDev = value(14f); lIdle = value(14f)
        cs5.addView(kv("충전 전류", lChg)); cs5.addView(kv("전압", lV)); cs5.addView(kv("셀 편차 (충전 후)", lDev)); cs5.addView(kv("시동 끈 뒤 전류", lIdle))
        cs5.addView(bigBtn("기준 바꾸기", C_TILE, C_TEXT) { showLimits() })
        dg.addView(cs5)

        val cs6 = card()
        cs6.addView(title("A/S용 내보내기"))
        cs6.addView(bigBtn("기록 요약 공유하기", C_ACCENT, C_ONACC) { shareReport() })
        cs6.addView(cap("시동 때 최저 전압, 최대 전류, 셀 편차, 충격·문 열림 기록을 한 장의 글로 묶어요."))
        dg.addView(cs6)
        dg.addView(TextView(this).apply { text = "※ 앱을 켜 둔 동안만 기록돼요. 약 1초 간격으로 읽어서 아주 짧은 순간은 놓칠 수 있어요."; setTextColor(C_MUTED); textSize = 11f; setPadding(dp(4), dp(12), dp(4), 0) })
        pageC = scroll(dg)

        // ---- 4쪽: 부품 테스트 ----
        val lg = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val l1 = card()
        l1.addView(title("1. 차 상태"))
        val mr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        modeOff = chip("시동 꺼짐").apply { textSize = 14f; setOnClickListener { if (!diag.loadOn) { selRun = false; renderLoad() } } }
        modeRun = chip("시동 걸림").apply { textSize = 14f; setOnClickListener { if (!diag.loadOn) { selRun = true; renderLoad() } } }
        mr.addView(modeOff, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(4) })
        mr.addView(modeRun, LinearLayout.LayoutParams(0, dp(44), 1f).apply { leftMargin = dp(4) })
        l1.addView(mr)
        tLoadAuto = cap("")
        l1.addView(tLoadAuto)
        lg.addView(l1)

        val l2 = card()
        l2.addView(title("2. 무엇을 테스트할까요"))
        var rowL: LinearLayout? = null
        for ((i, n) in loadNames.withIndex()) {
            if (i % 2 == 0) { rowL = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; l2.addView(rowL, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }) }
            val c = chip(n).apply { textSize = 13f; setOnClickListener { if (!diag.loadOn) { selLoad = n; renderLoad() } } }
            loadChips.add(c)
            rowL!!.addView(c, LinearLayout.LayoutParams(0, dp(40), 1f).apply { if (i % 2 == 0) rightMargin = dp(4) else leftMargin = dp(4) })
        }
        val customChip = chip("+ 직접 이름 정하기").apply { textSize = 13f; setOnClickListener { if (!diag.loadOn) askLoadName() } }
        loadChips.add(customChip)
        l2.addView(customChip, LinearLayout.LayoutParams(-1, dp(40)).apply { topMargin = dp(6) })
        lg.addView(l2)

        val l3 = card()
        l3.addView(title("3. 측정"))
        tLoadSel = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f }
        l3.addView(tLoadSel)
        tLoadLive = TextView(this).apply { setTextColor(C_ACCENT); textSize = 12f; setPadding(0, dp(6), 0, dp(6)) }
        l3.addView(tLoadLive)
        tLoadBase = value(20f); tLoadDelta = value(20f)
        l3.addView(row(tile("평소 전류", tLoadBase), tile("늘어난 전류", tLoadDelta)))
        btnLoad = bigBtn("측정 시작", C_ACCENT, C_ONACC) { toggleLoad() }
        l3.addView(btnLoad)
        l3.addView(cap("기준을 10초 재고, 안내가 나오면 부품을 켜세요. 다 쓴 뒤 측정 끝내기를 누르면 저장돼요. 5분이 지나면 자동으로 끝나요."))
        lg.addView(l3)

        val l4 = card()
        l4.addView(title("결과 모아보기"))
        tLoadList = TextView(this).apply { setTextColor(C_TEXT); textSize = 12f }
        l4.addView(tLoadList)
        l4.addView(cap("같은 부품을 시동 꺼짐·걸림으로 나눠 비교해 보세요. A/S용 요약 글에도 들어가요."))
        lg.addView(l4)
        pageD = scroll(lg)

        val frame = FrameLayout(this)
        frame.addView(pageA, FrameLayout.LayoutParams(-1, -1))
        frame.addView(pageB, FrameLayout.LayoutParams(-1, -1))
        frame.addView(pageC, FrameLayout.LayoutParams(-1, -1))
        frame.addView(pageD, FrameLayout.LayoutParams(-1, -1))
        outer.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        if (land) outer.addView(tabs)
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
        box.addView(TextView(this).apply { text = "주행 기록 (GPS)"; setTextColor(C_ACCENT); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(14), 0, dp(6)) })
        val tStat = TextView(this).apply { setTextColor(C_TEXT); textSize = 12f; text = trip.statusText() }
        val btnOn = Button(this).apply {
            isAllCaps = false; setTextColor(C_ONACC); background = bg(C_ACCENT, 18)
            text = if (trip.enabled) "기록 끄기" else "기록 켜기"
            setOnClickListener { trip.enabled = !trip.enabled; if (trip.enabled) { askedLoc = false; ensureLoc() }; text = if (trip.enabled) "기록 끄기" else "기록 켜기"; tStat.text = trip.statusText() }
        }
        box.addView(btnOn, LinearLayout.LayoutParams(-1, dp(44)))
        val etToken = EditText(this).apply {
            hint = "열쇠(토큰) 붙여넣기"; textSize = 12f; setTextColor(C_TEXT); setHintTextColor(C_MUTED); setSingleLine(true)
            setText(if (trip.token.isBlank()) "" else "저장됨 (바꾸려면 새로 붙여넣기)")
        }
        box.addView(etToken, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        box.addView(Button(this).apply {
            text = "열쇠 저장하고 지금 올리기"; isAllCaps = false; setTextColor(C_TEXT); background = bg(C_CARD, 18)
            setOnClickListener {
                val t = etToken.text.toString().trim()
                if (t.isNotEmpty() && !t.startsWith("저장됨")) trip.token = t
                trip.uploadNow()
                ui.postDelayed({ tStat.text = trip.statusText() }, 2500)
                tStat.text = trip.statusText()
            }
        }, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(6) })
        box.addView(tStat, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8); bottomMargin = dp(8) })
        val sv = ScrollView(this).apply { addView(box); background = bg(C_BG, 24) }
        dlg = AlertDialog.Builder(this).setView(sv).create()
        dlg?.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg?.show()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean { gd.onTouchEvent(ev); return super.dispatchTouchEvent(ev) }

    private fun showPage(p: Int) {
        page = p
        pageA.visibility = if (p == 0) View.VISIBLE else View.GONE
        pageB.visibility = if (p == 1) View.VISIBLE else View.GONE
        pageC.visibility = if (p == 2) View.VISIBLE else View.GONE
        pageD.visibility = if (p == 3) View.VISIBLE else View.GONE
        for ((i, t) in listOf(tab1, tab2, tab3, tab4).withIndex()) {
            val on = i == p
            t.setTextColor(if (on) C_ONACC else C_MUTED)
            t.background = bg(if (on) C_ACCENT else C_CARD, 20)
        }
        if (p == 2) renderDiag()
        if (p == 3) renderLoad()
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

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) {
        if (c == 2) { if (r.all { it == 0 }) trip.start(); return }
        if (r.all { it == 0 }) { startScan(); ensureLoc() }
    }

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
            Protocol.CMD_STATUS -> if (f.data.size >= 24) { val s = Status(f.data); st = s; ui.post { onStatus(s) } }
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
        val order = intArrayOf(Protocol.CMD_STATUS, Protocol.CMD_CELLS_1, Protocol.CMD_STATUS, Protocol.CMD_STATUS, Protocol.CMD_STATUS, Protocol.CMD_INFO)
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
        tIdle.text = diag.idleAvgMa()?.let { "%.0f mA".format(it) } ?: "측정 중"
        days.set(stats.week())
        tPeaks.text = stats.peakDays().joinToString("\n") { "%-4s %s".format(it.first, if (it.second > 0) "%.2f V".format(it.second) else "--") }
    }

    private fun render() {
        val s = st
        if (s != null) {
            watch(s)
            stats.feed(s.voltageV, s.currentA)
            lastBms = s.soc
            trip.sample(s.voltageV, s.currentA, socEst.pct(), s.soc, diag.state.name)
            if (socEst.justFull) { socEst.justFull = false; trip.event("full", s.voltageV, s.currentA, 100, s.soc, diag.state.name) }
            val a = s.currentA
            val pct = socEst.feed(s.voltageV, a, s.soc)
            val state = when { a > 0.05 -> "충전 중"; a < -0.05 -> "사용 중"; else -> "대기" }
            ring.set(pct, if (pct >= 50) C_OK else if (pct >= 20) C_WARN else C_BAD, state, if (a > 0.05 && s.chargeMos) 1 else if (!s.chargeMos) 2 else 0)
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
            tRaw.text = "BMS 잔량 ${s.soc}% (멈춤 의심) · 원본 " + s.raw.joinToString(" ") { b -> "%02X".format(b) }

            info?.let {
                val remain = socEst.ah
                tRemain.text = "%.1f Ah".format(remain)
                tLeft.text = "%.1f Ah".format(maxOf(0.0, SocEst.CAP - remain))
                tTotal.text = "%.1f Ah".format(SocEst.CAP)
                tEnergy.text = "약 %,.0f Wh".format(remain * it.designV)
                tEta.text = when {
                    a < -1.0 -> "사용 가능 약 %.1f시간".format(remain / -a)
                    a > 1.0 -> if (SocEst.CAP - remain < 0.5) "완충 상태" else "완충까지 약 %.1f시간".format((SocEst.CAP - remain) / a)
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

    private fun chip(t: String) = TextView(this).apply { text = t; gravity = Gravity.CENTER; textSize = 12f }

    private fun bigBtn(t: String, color: Int, tc: Int, on: () -> Unit) = Button(this).apply {
        text = t; isAllCaps = false; setTextColor(tc); textSize = 15f; background = bg(color, 24)
        layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) }
        setOnClickListener { on() }
    }

    private fun onStatus(s: Status) {
        val msgs = diag.feed(s.voltageV, s.currentA, cells)
        if (msgs.isNotEmpty()) { for (m in msgs) addEvent(m); buzz() }
        if (page == 2) renderDiag()
        if (page == 3) renderLoad()
    }

    private fun fmtOr(x: Double?, f: String): String = if (x == null) "--" else f.format(x)

    private fun renderDiag() {
        val cur = diag.state
        for ((c, s) in listOf(chipRun to CarState.RUN, chipIsg to CarState.ISG, chipOff to CarState.OFF)) {
            val on = s == cur
            val col = when (s) { CarState.RUN -> C_OK; CarState.ISG -> C_WARN; else -> C_ACCENT }
            c.background = bg(if (on) col else C_TILE, 10)
            c.setTextColor(if (on) (if (s == CarState.OFF) C_ONACC else Color.BLACK) else C_MUTED)
        }
        tState.text = diag.stateLabel()
        tShock.text = diag.lines("shocks", 5).let { if (it.isEmpty()) "아직 없어요" else it.joinToString("\n\n") }
        dStartV.text = fmtOr(diag.startMinV(), "%.2f V")
        dStartA.text = fmtOr(diag.startMaxA(), "%.0f A")
        val sc = diag.startMinCell()
        dStartCap.text = "시동 때 가장 낮은 셀: " + (if (sc == null) "--" else "%.3f V".format(sc))
        dChg.text = fmtOr(diag.chargeMax(), "+%.0f A")
        dChgCap.text = "기준 %.0fA 초과 %d회".format(diag.limChgA, diag.surges())
        val dv = diag.devToday()
        dDev.text = fmtOr(dv, "%.3f V")
        dDev.setTextColor(if (dv == null) C_TEXT else if (dv < 0.05) C_OK else if (dv < diag.limDev) C_WARN else C_BAD)
        val ia = diag.idleAvgMa()
        dIdleAvg.text = fmtOr(ia, "%.0f mA")
        dIdleAvg.setTextColor(if (ia != null && ia / 1000.0 > diag.limIdleA) C_BAD else C_TEXT)
        dIdleMax.text = fmtOr(diag.idleMaxMa(), "%.0f mA")
        tStarts.text = diag.lines("starts", 5).let { if (it.isEmpty()) "아직 없어요" else it.joinToString("\n") }
        tDoor.text = diag.lines("doors", 5).let { if (it.isEmpty()) "아직 없어요" else it.joinToString("\n\n") }
        btnTest.text = if (diag.testOn) "테스트 끝내기" else "문 열기 테스트 시작"
        tTest.text = diag.testLine()
        devBars.set(diag.devDays())
        lChg.text = "%.0f A 초과".format(diag.limChgA)
        lV.text = "%.2f V 초과".format(diag.limV)
        lDev.text = "%.2f V 초과".format(diag.limDev)
        lIdle.text = "%.2f A 초과".format(diag.limIdleA)
    }

    private fun renderLoad() {
        val auto = diag.state
        if (!diag.loadOn && !loadAutoSet) { selRun = auto == CarState.RUN; loadAutoSet = true }
        for ((c, on) in listOf(modeOff to !selRun, modeRun to selRun)) {
            c.background = bg(if (on) C_ACCENT else C_TILE, 12)
            c.setTextColor(if (on) C_ONACC else C_MUTED)
        }
        tLoadAuto.text = "지금 차 상태: " + diag.stateLabel() + " (자동 감지)"
        for ((i, c) in loadChips.withIndex()) {
            val on = if (i < loadNames.size) loadNames[i] == selLoad else (selLoad.isNotEmpty() && selLoad !in loadNames)
            c.background = bg(if (on) C_ACCENT else C_TILE, 10)
            c.setTextColor(if (on) C_ONACC else C_TEXT)
            if (i == loadNames.size) c.text = if (selLoad.isNotEmpty() && selLoad !in loadNames) selLoad else "+ 직접 이름 정하기"
        }
        val shown = if (diag.loadOn) diag.loadName else selLoad
        val modeTxt = if (diag.loadOn) (if (diag.loadRun) "시동 걸림" else "시동 꺼짐") else (if (selRun) "시동 걸림" else "시동 꺼짐")
        tLoadSel.text = if (shown.isEmpty()) "부품을 먼저 고르세요" else "$shown · $modeTxt"
        tLoadLive.text = diag.loadLine()
        tLoadBase.text = diag.loadBaseText()
        tLoadDelta.text = diag.loadDeltaText()
        btnLoad.text = if (diag.loadOn) "측정 끝내기" else "측정 시작"
        tLoadList.text = diag.lines("loads", 10).let { if (it.isEmpty()) "아직 없어요" else it.joinToString("\n\n") }
    }

    private var loadAutoSet = false

    private fun askLoadName() {
        val e = EditText(this).apply { setTextColor(C_TEXT); textSize = 16f; hint = "예: 뒷좌석 모니터"; setHintTextColor(C_MUTED) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(12)); background = bg(C_BG, 24) }
        box.addView(TextView(this).apply { text = "부품 이름"; setTextColor(C_ACCENT); textSize = 15f; typeface = Typeface.DEFAULT_BOLD })
        box.addView(e)
        var dlg: AlertDialog? = null
        box.addView(bigBtn("확인", C_ACCENT, C_ONACC) {
            val n = e.text.toString().trim()
            if (n.isNotEmpty()) { selLoad = n.take(16); renderLoad() }
            dlg?.dismiss()
        })
        dlg = AlertDialog.Builder(this).setView(box).create()
        dlg?.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg?.show()
    }

    private fun toggleLoad() {
        if (diag.loadOn) {
            val ok = diag.loadPhase >= 2
            diag.stopLoad()
            Toast.makeText(this, if (ok) "결과를 저장했어요" else "기준을 다 재기 전에 끝내서 저장하지 않았어요", Toast.LENGTH_SHORT).show()
        } else {
            if (selLoad.isEmpty()) { Toast.makeText(this, "부품을 먼저 골라 주세요", Toast.LENGTH_SHORT).show(); return }
            if (st == null) { Toast.makeText(this, "먼저 연결해 주세요", Toast.LENGTH_SHORT).show(); return }
            if (selRun != (diag.state == CarState.RUN)) Toast.makeText(this, "고른 차 상태와 지금 감지된 상태가 달라요", Toast.LENGTH_LONG).show()
            diag.startLoad(selLoad, selRun)
        }
        renderLoad()
    }

    private fun toggleTest() {
        if (diag.testOn) {
            diag.stopTest()
            Toast.makeText(this, "테스트 기록을 저장했어요", Toast.LENGTH_SHORT).show()
        } else {
            if (diag.state == CarState.RUN) Toast.makeText(this, "시동이 걸려 있어요. 끄고 하면 더 정확해요", Toast.LENGTH_LONG).show()
            diag.startTest()
        }
        renderDiag()
    }

    private fun onShock() {
        diag.markShock(cells)
        Toast.makeText(this, "충격 순간을 기록했어요", Toast.LENGTH_SHORT).show()
        renderDiag()
    }

    private fun showLimits() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(8)); background = bg(C_BG, 24) }
        box.addView(TextView(this).apply { text = "경고 기준"; setTextColor(C_ACCENT); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(8)) })
        fun field(name: String, v: Double, dec: Int): EditText {
            box.addView(label(name).apply { setPadding(0, dp(8), 0, 0) })
            val e = EditText(this).apply {
                setText("%.${dec}f".format(v)); setTextColor(C_TEXT); textSize = 16f
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            }
            box.addView(e)
            return e
        }
        val eChg = field("충전 전류가 이 값(A)을 넘으면 경고", diag.limChgA, 0)
        val eV = field("전압이 이 값(V)을 넘으면 경고", diag.limV, 2)
        val eDev = field("셀 편차가 이 값(V)을 넘으면 경고", diag.limDev, 2)
        val eIdle = field("시동 끈 뒤 전류가 이 값(A)을 넘으면 경고", diag.limIdleA, 2)
        var dlg: AlertDialog? = null
        box.addView(bigBtn("저장", C_ACCENT, C_ONACC) {
            eChg.text.toString().replace(',', '.').toDoubleOrNull()?.let { diag.limChgA = it.coerceIn(20.0, 300.0) }
            eV.text.toString().replace(',', '.').toDoubleOrNull()?.let { diag.limV = it.coerceIn(13.0, 15.0) }
            eDev.text.toString().replace(',', '.').toDoubleOrNull()?.let { diag.limDev = it.coerceIn(0.02, 0.5) }
            eIdle.text.toString().replace(',', '.').toDoubleOrNull()?.let { diag.limIdleA = it.coerceIn(0.02, 5.0) }
            dlg?.dismiss()
            renderDiag()
        })
        box.addView(TextView(this).apply { text = "처음 값: 충전 100A, 전압 14.0V, 셀 편차 0.10V, 시동 끈 뒤 0.10A"; setTextColor(C_MUTED); textSize = 11f; setPadding(0, dp(8), 0, dp(8)) })
        dlg = AlertDialog.Builder(this).setView(box).create()
        dlg?.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg?.show()
    }

    private fun shareReport() {
        val i = info
        val head = if (i != null) "에코파워팩 제논 12V · 일련번호 ${i.sequence} · 사이클 ${i.cycles}회 · 제조일 ${i.date}" else "에코파워팩 제논 12V"
        val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, diag.report(head, cells)) }
        startActivity(Intent.createChooser(send, "기록 공유"))
    }

    override fun onDestroy() { super.onDestroy(); trip.stop(); stopScan(); gatt?.close() }
}
