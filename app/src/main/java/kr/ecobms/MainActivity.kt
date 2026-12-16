package kr.ecobms

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val C_BG = Color.parseColor("#0B1220")
val C_CARD = Color.parseColor("#131D33")
val C_OK = Color.parseColor("#2DD4BF")
val C_WARN = Color.parseColor("#F59E0B")
val C_BAD = Color.parseColor("#EF4444")
val C_TEXT = Color.parseColor("#E5E7EB")
val C_MUTED = Color.parseColor("#94A3B8")
val C_TRACK = Color.parseColor("#1F2A44")

/** 동그란 충전량 표시 */
class SocRing(c: Context) : View(c) {
    private var soc = -1
    private var color = C_OK
    private var sub = ""
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = C_TRACK }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED; textAlign = Paint.Align.CENTER }
    fun set(soc: Int, color: Int, sub: String) { this.soc = soc; this.color = color; this.sub = sub; invalidate() }
    override fun onDraw(cv: Canvas) {
        val d = resources.displayMetrics.density
        val w = width.toFloat(); val h = height.toFloat()
        val stroke = 16 * d
        track.strokeWidth = stroke; arc.strokeWidth = stroke
        val size = minOf(w, h) - stroke
        val r = RectF((w - size) / 2, (h - size) / 2, (w + size) / 2, (h + size) / 2)
        cv.drawArc(r, 135f, 270f, false, track)
        if (soc >= 0) { arc.color = color; cv.drawArc(r, 135f, 270f * soc.coerceIn(0, 100) / 100f, false, arc) }
        tp.textSize = 54 * d
        cv.drawText(if (soc >= 0) "$soc%" else "--%", w / 2, h / 2 + 8 * d, tp)
        sp.textSize = 15 * d
        cv.drawText(sub, w / 2, h / 2 + 40 * d, sp)
    }
}

/** 셀 전압 막대 그래프 */
class CellsView(c: Context) : View(c) {
    private var cells: List<Double> = emptyList()
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_MUTED }
    private val valp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C_TEXT; textAlign = Paint.Align.RIGHT; typeface = Typeface.MONOSPACE }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(v: List<Double>) { val re = v.size != cells.size; cells = v; if (re) requestLayout(); invalidate() }
    override fun onMeasure(w: Int, h: Int) {
        val d = resources.displayMetrics.density
        setMeasuredDimension(MeasureSpec.getSize(w), (maxOf(cells.size, 1) * 34 * d).toInt())
    }
    override fun onDraw(cv: Canvas) {
        if (cells.isEmpty()) return
        val d = resources.displayMetrics.density
        val mx = cells.max(); val mn = cells.min(); val delta = mx - mn
        lab.textSize = 14 * d; valp.textSize = 15 * d
        val left = 26 * d; val right = width - 76 * d
        cells.forEachIndexed { i, v ->
            val y = i * 34 * d + 17 * d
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

    // 화면 부품
    private lateinit var connText: TextView
    private lateinit var scanBtn: Button
    private lateinit var alert: TextView
    private lateinit var ring: SocRing
    private lateinit var tVolt: TextView
    private lateinit var tAmp: TextView
    private lateinit var tWatt: TextView
    private lateinit var tPeak: TextView
    private lateinit var tTemp: TextView
    private lateinit var tMos: TextView
    private lateinit var cellView: CellsView
    private lateinit var cellTitle: TextView
    private lateinit var tInfo: TextView
    private lateinit var tLog: TextView
    private lateinit var tRaw: TextView

    // 기록
    private val events = ArrayList<String>()
    private var prevChg: Boolean? = null
    private var prevDis: Boolean? = null
    private var wasHigh = false
    private var peakV = 0.0
    private val HIGH_V = 14.0
    private val fmt = SimpleDateFormat("MM/dd HH:mm:ss", Locale.KOREA)

    private fun dp(x: Int) = (x * resources.displayMetrics.density).toInt()
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(C_CARD); cornerRadius = dp(18).toFloat() }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
    }
    private fun label(t: String) = TextView(this).apply { text = t; setTextColor(C_MUTED); textSize = 13f }
    private fun value(sz: Float = 22f) = TextView(this).apply { setTextColor(C_TEXT); textSize = sz; typeface = Typeface.DEFAULT_BOLD; text = "--" }
    private fun tile(title: String, v: TextView): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(C_CARD); cornerRadius = dp(18).toFloat() }
        setPadding(dp(16), dp(12), dp(16), dp(12))
        addView(label(title)); addView(v)
    }
    private fun row(a: View, b: View): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        addView(b, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(6) })
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        loadEvents()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(44), dp(16), dp(24)) }

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        connText = TextView(this).apply { setTextColor(C_WARN); textSize = 15f; text = "● 연결 안 됨" }
        scanBtn = Button(this).apply {
            text = "연결"; setTextColor(Color.BLACK); isAllCaps = false
            background = GradientDrawable().apply { setColor(C_OK); cornerRadius = dp(20).toFloat() }
            setOnClickListener { startScan() }
        }
        head.addView(connText, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(scanBtn, LinearLayout.LayoutParams(dp(90), dp(42)))
        root.addView(head)

        alert = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER; visibility = View.GONE
            background = GradientDrawable().apply { setColor(C_BAD); cornerRadius = dp(14).toFloat() }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        root.addView(alert)

        ring = SocRing(this)
        root.addView(ring, LinearLayout.LayoutParams(-1, dp(250)))

        tVolt = value(); tAmp = value(); tWatt = value(); tPeak = value()
        root.addView(row(tile("전압", tVolt), tile("전류", tAmp)))
        root.addView(row(tile("출력", tWatt), tile("최고 전압 (이번 연결)", tPeak)))

        val c1 = card()
        c1.addView(label("온도 / 충방전 스위치"))
        tTemp = value(18f); tMos = value(16f)
        c1.addView(tTemp); c1.addView(tMos)
        root.addView(c1)

        val c2 = card()
        cellTitle = label("셀 전압")
        cellView = CellsView(this)
        c2.addView(cellTitle); c2.addView(cellView)
        root.addView(c2)

        val c3 = card()
        c3.addView(label("배터리 정보"))
        tInfo = TextView(this).apply { setTextColor(C_TEXT); textSize = 15f }
        c3.addView(tInfo)
        root.addView(c3)

        val c4 = card()
        c4.addView(label("기록 (충전이 끊기거나 전압이 14.0V 넘을 때)"))
        tLog = TextView(this).apply { setTextColor(C_TEXT); textSize = 13f; typeface = Typeface.MONOSPACE }
        c4.addView(tLog)
        val clear = Button(this).apply { text = "기록 지우기"; isAllCaps = false; setOnClickListener { events.clear(); saveEvents(); renderLog() } }
        c4.addView(clear)
        root.addView(c4)

        tRaw = TextView(this).apply { setTextColor(C_MUTED); textSize = 11f; typeface = Typeface.MONOSPACE; setPadding(0, dp(12), 0, 0) }
        root.addView(tRaw)

        setContentView(ScrollView(this).apply { setBackgroundColor(C_BG); isFillViewport = true; addView(root) })
        renderLog()
    }

    private fun setConn(t: String, c: Int) { connText.text = "● $t"; connText.setTextColor(c) }

    // ---- 기록 ----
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

    private fun render() {
        val s = st
        if (s != null) {
            watch(s)
            val state = when { s.currentA > 0.05 -> "충전 중"; s.currentA < -0.05 -> "방전 중"; else -> "대기" }
            ring.set(s.soc, if (s.soc >= 50) C_OK else if (s.soc >= 20) C_WARN else C_BAD, state)
            tVolt.text = "%.2f V".format(s.voltageV)
            tVolt.setTextColor(if (s.voltageV >= HIGH_V) C_BAD else C_TEXT)
            tAmp.text = "%+.2f A".format(s.currentA)
            tWatt.text = "%+.0f W".format(s.powerW)
            tPeak.text = "%.2f V".format(peakV)
            tPeak.setTextColor(if (peakV >= HIGH_V) C_WARN else C_TEXT)
            tTemp.text = s.temps.joinToString("   ") { "${it}℃" }
            tMos.text = "충전 ${if (s.chargeMos) "ON" else "OFF"}    방전 ${if (s.dischargeMos) "ON" else "OFF"}"
            tMos.setTextColor(if (s.chargeMos && s.dischargeMos) C_OK else C_BAD)
            val warn = when {
                s.chargeMos.not() -> "충전이 차단됐어요"
                s.voltageV >= HIGH_V -> "전압이 %.1fV를 넘었어요".format(HIGH_V)
                else -> null
            }
            alert.visibility = if (warn != null) View.VISIBLE else View.GONE
            if (warn != null) alert.text = warn
            tRaw.text = "원본 " + s.raw.joinToString(" ") { b -> "%02X".format(b) }
        }
        if (cells.isNotEmpty()) {
            cellTitle.text = "셀 전압 (편차 %.3f V)".format(cells.max() - cells.min())
            cellView.set(cells)
        }
        info?.let { tInfo.text = "용량 %.1f Ah   설계전압 %.1f V\n사이클 %d   일련번호 %d\n제조일 %s".format(it.capacityAh, it.designV, it.cycles, it.sequence, it.date) }
    }

    override fun onDestroy() { super.onDestroy(); stopScan(); gatt?.close() }
}
