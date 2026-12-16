package kr.ecobms

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.view.Gravity
import android.widget.*

@SuppressLint("MissingPermission")
class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var big: TextView
    private lateinit var body: TextView
    private lateinit var scanBtn: Button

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

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#0E1B3A")); setPadding(40, 80, 40, 40) }
        status = TextView(this).apply { setTextColor(Color.parseColor("#F5C242")); textSize = 16f; text = "연결 안 됨" }
        big = TextView(this).apply { setTextColor(Color.WHITE); textSize = 48f; gravity = Gravity.CENTER; text = "--%" }
        body = TextView(this).apply { setTextColor(Color.parseColor("#7FE3FF")); textSize = 16f; typeface = android.graphics.Typeface.MONOSPACE }
        scanBtn = Button(this).apply { text = "배터리 찾기"; setOnClickListener { startScan() } }
        root.addView(scanBtn); root.addView(status); root.addView(big)
        root.addView(ScrollView(this).apply { addView(body) })
        setContentView(root)
    }

    private fun need(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun startScan() {
        val missing = need().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 1); return }
        val adapter = (getSystemService(BLUETOOTH_SERVICE) as BluetoothManager).adapter
        if (adapter == null || !adapter.isEnabled) { status.text = "블루투스를 켜주세요"; return }
        if (scanning) return
        scanning = true
        status.text = "배터리 찾는 중... (VIP-BMS 앱은 꺼두세요)"
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(Protocol.SERVICE)).build()
        adapter.bluetoothLeScanner.startScan(listOf(filter), ScanSettings.Builder().build(), scanCb)
        ui.postDelayed({ stopScan(); if (gatt == null) status.text = "배터리를 못 찾았어요. 다시 눌러주세요" }, 15000)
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
            status.text = "연결 중: ${r.device.name ?: r.device.address}"
            gatt = r.device.connectGatt(this@MainActivity, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
    }

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, s: Int, n: Int) {
            if (n == BluetoothProfile.STATE_CONNECTED) g.discoverServices()
            else if (n == BluetoothProfile.STATE_DISCONNECTED) {
                g.close(); gatt = null; writeChar = null
                ui.post { status.text = "연결 끊김"; }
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
            ui.post { status.text = "연결됨: ${g.device.name}"; poll() }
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

    private fun render() {
        val s = st
        big.text = if (s != null) "${s.soc}%" else "--%"
        val sb = StringBuilder()
        if (s != null) {
            sb.append("전압   %.2f V\n전류   %.3f A\n출력   %.1f W\n".format(s.voltageV, s.currentA, s.powerW))
            sb.append("온도   " + s.temps.joinToString("  ") { "${it}℃" } + "\n")
            sb.append("충전MOS ${if (s.chargeMos) "ON" else "OFF"}   방전MOS ${if (s.dischargeMos) "ON" else "OFF"}\n\n")
        }
        info?.let { sb.append("용량 %.1f Ah   설계전압 %.1f V\n사이클 %d   일련번호 %d   제조일 %s\n\n".format(it.capacityAh, it.designV, it.cycles, it.sequence, it.date)) }
        if (cells.isNotEmpty()) {
            sb.append("셀 전압 (편차 %.3f V)\n".format(cells.max() - cells.min()))
            cells.forEachIndexed { i, v -> sb.append("  %02d  %.3f V\n".format(i + 1, v)) }
        }
        s?.let { sb.append("\n[확인용 원본] " + it.raw.joinToString(" ") { b -> "%02X".format(b) }) }
        body.text = sb.toString()
    }

    override fun onDestroy() { super.onDestroy(); stopScan(); gatt?.close() }
}
