package kr.ecobms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 주행 기록: GPS 좌표, 속도와 배터리 값을 함께 파일에 남기고 와이파이에서 비공개 저장소로 올린다. */
class TripLogger(private val ctx: Context) {
    private val sp = ctx.getSharedPreferences("trip", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "trips").apply { mkdirs() }
    private val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private var last: Location? = null
    private var written: Location? = null
    private var running = false
    private var lastRow = 0L
    private var lastUp = 0L
    @Volatile private var upStatus = "아직 안 올렸어요"
    @Volatile private var busy = false
    var todayRows = 0

    var enabled: Boolean
        get() = sp.getBoolean("on", true)
        set(v) { sp.edit().putBoolean("on", v).apply(); if (v) start() else stop() }
    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) { sp.edit().putString("token", v.trim()).apply() }
    var repo: String
        get() = sp.getString("repo", "cksgml09/ecobms-data") ?: "cksgml09/ecobms-data"
        set(v) { sp.edit().putString("repo", v.trim()).apply() }

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) { if (!l.hasAccuracy() || l.accuracy <= 50f) last = l }
        @Deprecated("old API") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    fun hasPermission() = ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (running || !enabled || !hasPermission()) return
        try {
            val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            running = true
        } catch (e: Exception) { running = false }
    }

    fun stop() {
        try { (ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager).removeUpdates(listener) } catch (e: Exception) {}
        running = false
    }

    /** 배터리 값이 들어올 때마다 부른다. 5초에 한 번만 기록하고, 멈춰 있으면 30초에 한 번만 기록한다. */
    fun sample(v: Double, a: Double, soc: Int, bms: Int, state: String) {
        if (!running) return
        val now = System.currentTimeMillis()
        if (now - lastRow < 5000) return
        val l = last ?: return
        if (now - l.time > 10000) return
        var kmh = if (l.hasSpeed()) l.speed * 3.6 else 0.0
        if (kmh < 1.5) kmh = 0.0
        val w = written
        if (kmh == 0.0 && w != null && l.distanceTo(w) < 10f && now - lastRow < 30000) return
        lastRow = now; written = l
        write(now, l.latitude, l.longitude, kmh, v, a, soc, bms, state, "")
        if (now - lastUp > 300000) { lastUp = now; uploadNow() }
    }

    /** 시동, 만충 같은 순간을 한 줄로 남긴다. GPS가 없으면 좌표는 0으로 둔다. */
    fun event(ev: String, v: Double, a: Double, soc: Int, bms: Int, state: String) {
        if (!enabled) return
        val l = last
        write(System.currentTimeMillis(), l?.latitude ?: 0.0, l?.longitude ?: 0.0, if (l != null && l.hasSpeed()) l.speed * 3.6 else 0.0, v, a, soc, bms, state, ev)
    }

    private fun write(now: Long, lat: Double, lon: Double, kmh: Double, v: Double, a: Double, soc: Int, bms: Int, state: String, ev: String) {
        try {
            val f = File(dir, day.format(Date(now)) + ".csv")
            val fresh = !f.exists()
            f.appendText((if (fresh) "t,lat,lon,kmh,v,a,soc,bms,state,ev\n" else "") +
                "%d,%.6f,%.6f,%.1f,%.2f,%.2f,%d,%d,%s,%s\n".format(Locale.US, now, lat, lon, kmh, v, a, soc, bms, state, ev))
            todayRows++
        } catch (e: Exception) {}
    }

    private fun onWifi(): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val nc = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun statusText(): String {
        val gps = if (!hasPermission()) "위치 허용 필요" else if (!enabled) "꺼짐" else if (last == null) "GPS 찾는 중" else "기록 중 (오늘 ${todayRows}점)"
        return "상태: $gps\n올리기: $upStatus"
    }

    fun uploadNow() {
        if (busy) return
        if (token.isBlank()) { upStatus = "열쇠(토큰)를 먼저 넣어주세요"; return }
        if (!onWifi()) { upStatus = "와이파이에 연결되면 올려요"; return }
        busy = true
        Thread {
            try {
                var n = 0
                val files = dir.listFiles { x -> x.name.endsWith(".csv") }?.sortedBy { it.name } ?: emptyList()
                for (f in files) {
                    val len = f.length()
                    if (len == sp.getLong("up_" + f.name, -1L)) continue
                    val err = put("trips/" + f.name, f.readBytes())
                    if (err != null) { upStatus = "실패: $err"; busy = false; return@Thread }
                    sp.edit().putLong("up_" + f.name, len).apply(); n++
                }
                upStatus = (if (n > 0) "${n}개 올림 " else "새 기록 없음 ") + SimpleDateFormat("HH:mm", Locale.KOREA).format(Date())
            } catch (e: Exception) { upStatus = "실패: ${e.javaClass.simpleName}" }
            busy = false
        }.start()
    }

    private fun open(url: String, method: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method; connectTimeout = 15000; readTimeout = 30000
        setRequestProperty("Authorization", "Bearer $token")
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "ecobms")
    }

    private fun put(path: String, bytes: ByteArray): String? {
        val api = "https://api.github.com/repos/$repo/contents/$path"
        for (attempt in 0..1) {
            var sha: String? = null
            val g = open(api, "GET")
            val gc = g.responseCode
            if (gc == 200) sha = Regex("\"sha\"\\s*:\\s*\"([0-9a-f]+)\"").find(g.inputStream.bufferedReader().readText())?.groupValues?.get(1)
            else if (gc == 401) return "열쇠가 틀렸어요"
            else if (gc != 404) return "서버 응답 $gc"
            g.disconnect()
            val body = JSONObject().put("message", "trip $path").put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            if (sha != null) body.put("sha", sha)
            val p = open(api, "PUT"); p.doOutput = true
            p.outputStream.use { it.write(body.toString().toByteArray()) }
            val pc = p.responseCode
            p.disconnect()
            if (pc == 200 || pc == 201) return null
            if (pc == 401 || pc == 403) return "열쇠 권한이 없어요"
            if (pc != 409 && pc != 422) return "서버 응답 $pc"
        }
        return "충돌, 다음에 다시 시도"
    }
}
