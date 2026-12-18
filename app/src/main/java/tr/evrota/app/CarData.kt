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
            else if (Journey.free != null && now - lastSyncMs > 30_000) { lastSyncMs = now; Journey.syncSoc(socPct) }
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
