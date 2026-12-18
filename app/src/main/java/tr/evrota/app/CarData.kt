package tr.evrota.app

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import tr.evrota.engine.Geo

/**
 * Android Auto uzerinden aractan okunan veriler (0.63, kullanici izniyle).
 * Her arac paylasmaz; gelmeyen deger NaN kalir ve uygulama elle girisle calismaya devam eder.
 * Veri yalniz telefonda tutulur, hicbir yere gonderilmez.
 */
object CarData {
    const val PERM_FUEL = "com.google.android.gms.permission.CAR_FUEL"
    const val PERM_SPEED = "com.google.android.gms.permission.CAR_SPEED"
    const val PERM_MILEAGE = "com.google.android.gms.permission.CAR_MILEAGE"
    /** Bu sureden eski deger "canli" sayilmaz. */
    private const val FRESH_MS = 120_000L
    /** Tunelde arac hiziyla en fazla bu kadar ileri tahmin edilir. */
    private const val DR_MAX_KM = 3.0

    var socPct by mutableStateOf(Double.NaN); private set
    var rangeKm by mutableStateOf(Double.NaN); private set
    var speedKmh by mutableStateOf(Double.NaN); private set
    var odoKm by mutableStateOf(Double.NaN); private set
    var socAtMs by mutableStateOf(0L); private set
    var speedAtMs by mutableStateOf(0L); private set
    /** Android Auto oturumu acik ve en az bir dinleyici calisiyor. */
    var connected by mutableStateOf(false)
    /** Bu yolculukta (sarj edilmeden) olculen tuketim, kWh/100 km. */
    var measuredKwh100 by mutableStateOf(Double.NaN); private set

    // ---- 0.65: tani — veri gercekten geliyor mu? ----
    /** Akis durumu: OFF kapali/baglanti yok, NO_PERM izin yok, WAITING dinleniyor ama yanit yok; digerleri CarValue durumu. */
    const val OFF = -3
    const val NO_PERM = -2
    const val WAITING = -1
    var energyStatus by mutableStateOf(OFF)
    var speedStatus by mutableStateOf(OFF)
    var mileageStatus by mutableStateOf(OFF)
    var energyAtMs by mutableStateOf(0L)
    var mileageAtMs by mutableStateOf(0L)

    /** Kullaniciya durum: "geliyor", "arac vermiyor"... */
    fun statusText(code: Int, atMs: Long): String = when (code) {
        OFF -> L("Android Auto bağlı değil")
        NO_PERM -> L("izin yok")
        WAITING -> L("bağlandı, araçtan yanıt bekleniyor")
        androidx.car.app.hardware.common.CarValue.STATUS_SUCCESS ->
            L("geliyor ✓ ({0} sn önce)", ((System.currentTimeMillis() - atMs) / 1000).coerceAtLeast(0))
        androidx.car.app.hardware.common.CarValue.STATUS_UNIMPLEMENTED -> L("araç bu veriyi Android Auto'ya vermiyor")
        androidx.car.app.hardware.common.CarValue.STATUS_UNAVAILABLE -> L("araç şu an vermiyor")
        else -> L("araçtan bilinmeyen yanıt")
    }

    private const val CH = "car_data"
    const val EXTRA_OPEN_SETTINGS = "open_car_settings"

    /** Telefona bildirim (Android Auto baglaninca izin/veri uyarisi). Dokununca Ayarlar acilir. */
    fun notifyPhone(ctx: Context, id: Int, title: String, text: String) {
        try {
            val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
            nm.createNotificationChannel(android.app.NotificationChannel(CH, L("Araç verisi"), android.app.NotificationManager.IMPORTANCE_DEFAULT))
            val i = android.content.Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN_SETTINGS, true)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pi = android.app.PendingIntent.getActivity(ctx, 30 + id, i,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
            val n = androidx.core.app.NotificationCompat.Builder(ctx, CH)
                .setSmallIcon(R.drawable.ic_battery)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            nm.notify(7100 + id, n)
        } catch (_: Exception) { }
    }

    private var baseOdo = Double.NaN
    private var baseSoc = Double.NaN
    private var lastSyncMs = 0L

    fun energyPerms(): List<String> = listOf(PERM_FUEL)
    fun motionPerms(): List<String> = listOf(PERM_SPEED, PERM_MILEAGE)

    fun wanted(state: AppState): List<String> =
        (if (state.carEnergy) energyPerms() else emptyList()) + (if (state.carSpeed) motionPerms() else emptyList())

    fun granted(ctx: Context, perm: String): Boolean =
        ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED

    fun missing(ctx: Context, state: AppState): List<String> = wanted(state).filterNot { granted(ctx, it) }

    fun socFresh(): Boolean = !socPct.isNaN() && System.currentTimeMillis() - socAtMs < FRESH_MS

    /** Aractan pil yuzdesi ve menzil geldi (ana is parcacigi). */
    fun onEnergy(ctx: Context, soc: Double, rangeM: Double) {
        val now = System.currentTimeMillis()
        if (!soc.isNaN()) {
            socPct = soc.coerceIn(0.0, 100.0); socAtMs = now
            val state = AppState.get(ctx)
            if (!Journey.active) state.startSoc = Math.round(socPct).toFloat().coerceIn(5f, 100f)
            else if (now - lastSyncMs > 30_000) {
                lastSyncMs = now
                if (Journey.free != null) Journey.syncSoc(socPct)
                else if (Journey.monitor != null) Journey.syncPlanned(ctx, state, socPct)
            }
            measure(state)
        }
        if (!rangeM.isNaN()) rangeKm = rangeM / 1000.0
    }

    fun onMileage(ctx: Context, odoM: Double) {
        if (odoM.isNaN()) return
        odoKm = odoM / 1000.0
        measure(AppState.get(ctx))
    }

    fun onSpeed(kmh: Double) {
        if (kmh.isNaN()) return
        speedKmh = kmh; speedAtMs = System.currentTimeMillis()
    }

    /** Pil ve kilometre birlikte geliyorsa gercek tuketim; sarj edilince (yuzde artinca) olcum yeniden baslar. */
    private fun measure(state: AppState) {
        if (socPct.isNaN() || odoKm.isNaN()) return
        if (baseSoc.isNaN() || socPct > baseSoc + 2 || odoKm < baseOdo) { baseSoc = socPct; baseOdo = odoKm; return }
        val km = odoKm - baseOdo
        val used = baseSoc - socPct
        if (km >= 15 && used > 0) measuredKwh100 = used / 100.0 * state.vehicle.usableKwh / km * 100.0
    }

    private var drKm = Double.NaN
    private var drStartKm = Double.NaN
    private var drMs = 0L

    /**
     * Saniyede bir: GPS 4 sn'dir yoksa (tunel) ve arac hizi biliniyorsa yol tarifindeki konum hizla ilerletilir.
     * En fazla 3 km; GPS gelince birakilir. Sessiz (anons yok), yalniz harita ve serit ilerler.
     */
    fun deadReckonTick() {
        val now = System.currentTimeMillis()
        val gpsOk = now - Journey.lastGpsFixMs < 4_000
        val v = speedKmh
        if (gpsOk || !Nav.enabled || v.isNaN() || v < 5 || now - speedAtMs > 5_000 || Journey.lastGpsFixMs == 0L) {
            drKm = Double.NaN; return
        }
        val pts = Nav.polyline() ?: return
        if (drKm.isNaN()) {
            val a = Nav.alongKm(); if (a.isNaN()) return
            drKm = a; drStartKm = a; drMs = now; return
        }
        drKm += v * (now - drMs) / 3_600_000.0; drMs = now
        if (drKm - drStartKm > DR_MAX_KM) return
        val p = pointAt(pts, drKm) ?: return
        Journey.carLat = p[0]; Journey.carLon = p[1]; Journey.lastFixMs = now
        Nav.onFix(p[0], p[1], 50.0, v, Double.NaN, coarse = true)
    }

    private fun pointAt(pts: List<DoubleArray>, km: Double): DoubleArray? {
        if (pts.size < 2) return null
        var acc = 0.0
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val d = Geo.distKm(a[0], a[1], b[0], b[1])
            if (acc + d >= km) {
                val t = if (d <= 0) 0.0 else (km - acc) / d
                return doubleArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
            }
            acc += d
        }
        return null
    }
}
