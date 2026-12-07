package tr.evrota.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.evrota.engine.Planner
import tr.evrota.engine.Replanner
import tr.evrota.engine.Site

val TR: Locale = Locale.forLanguageTag("tr")

fun pct(x: Double) = String.format(TR, "%%%.0f", x)
fun num(x: Double) = String.format(TR, "%.0f", x)
fun dateText(ms: Long): String = SimpleDateFormat("d MMM yyyy HH:mm", TR).format(Date(ms))

/** Kullaniciya gosterilecek planlama hatasi. */
class PlanException(message: String) : Exception(message)

fun hasLocationPermission(context: Context): Boolean =
    listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

/** Yolculuk noktalarini cozer: baslangic (gerekirse GPS), ara noktalar, varis. */
suspend fun resolveTrip(state: AppState, context: Context): List<Place> {
    val dest = state.destination ?: throw PlanException("Varış noktasını seç.")
    val origin = if (state.originGps) {
        if (!hasLocationPermission(context)) throw PlanException("Başlangıç 'Mevcut konum' için konum izni gerekli.")
        val loc = currentLocation(context)
            ?: throw PlanException("Konum alınamadı. Konum servisini aç ya da başlangıç noktasını aramayla seç.")
        Place("Mevcut konum", "", loc.latitude, loc.longitude)
    } else {
        state.origin ?: throw PlanException("Başlangıç noktasını seç.")
    }
    return listOf(origin) + state.vias + listOf(dest)
}

/**
 * Yolculugun rotasini hazirlar: ayni yolculuk zaten yukluyse bir sey yapmaz; yoksa onbellek, yoksa OSRM.
 * Ornek rota icin ag yoksa gomulu yaklasik rotaya doner; diger yolculuklarda hata verir.
 */
suspend fun ensureRoute(state: AppState, context: Context, points: List<Place>, force: Boolean = false) {
    val key = RouteRepository.key(points)
    if (!force && state.routeKey == key && state.routeSource != RouteSource.EMBEDDED) return
    if (!force) {
        val cached = withContext(Dispatchers.IO) { RouteRepository.loadCached(context, points) }
        if (cached != null) {
            applyRoute(state, cached, RouteSource.CACHE, key)
            return
        }
    }
    try {
        val loaded = withContext(Dispatchers.IO) { RouteRepository.fetch(context, points) }
        applyRoute(state, loaded, RouteSource.NETWORK, key)
    } catch (e: Exception) {
        val why = e.message ?: e.javaClass.simpleName
        if (RouteRepository.isDefault(points)) {
            state.route = AppData.route
            state.routeSource = RouteSource.EMBEDDED
            state.routeAvgSpeedKmh = null
            state.routeFetchedAt = null
            state.routeKey = key
            state.routeMessage = "Gerçek yol alınamadı ($why). Yaklaşık örnek rota kullanılıyor."
        } else {
            throw PlanException("Yol alınamadı: $why. İnternet bağlantını kontrol edip tekrar dene.")
        }
    }
}

fun applyRoute(state: AppState, loaded: RouteRepository.Loaded, source: RouteSource, key: String) {
    state.route = loaded.route
    state.routeSource = source
    state.routeAvgSpeedKmh = loaded.avgSpeedKmh
    state.routeFetchedAt = loaded.fetchedAt
    state.routeMessage = loaded.elevationNote
    state.routeKey = key
}

/** Plani hesaplar: yolculuk noktalari → rota → istasyon verisi → duraklar. */
suspend fun runPlan(state: AppState, context: Context) {
    state.busy = true
    state.planError = null
    try {
        state.busyText = "Yolculuk hazırlanıyor…"
        val points = resolveTrip(state, context)
        state.busyText = "Yol ve rakım alınıyor…"
        ensureRoute(state, context, points)
        state.lastTripPoints = points
        if (!state.stationTried || stationsStale(context)) {
            state.busyText = "İstasyon verisi güncelleniyor…"
            refreshStations(state, context)
        }
        state.busyText = "Duraklar hesaplanıyor…"
        // Yeni plan: yolda yapilan dislama ve kalibrasyon sifirlanir
        state.excludedIds.clear()
        state.checkIns.clear()
        state.effectiveBufferPct = null
        state.onroadKm = null
        state.onroadText = null
        val vehicle = state.vehicle
        val params = state.params()
        val route = state.route
        val stations = state.stations
        val r = withContext(Dispatchers.Default) {
            val sites = Site.build(route, stations, Site.Filter())
            Planner(route, sites, vehicle).planWithFallback(params)
        }
        state.result = r
        state.planRoute = route
        state.planOffsetKm = 0.0
        state.resultRouteSource = state.routeSource
        state.resultTab = 0
        state.screen = Screen.RESULT
    } catch (e: PlanException) {
        state.planError = e.message
    } finally {
        state.busy = false
        state.busyText = ""
    }
}

private fun stationsStale(context: Context): Boolean {
    val age = StationRepository.cacheAgeMs(context) ?: return true
    return age > StationRepository.REFRESH_AFTER_MS
}

/** Turkiye geneli istasyon verisini indirir; basarisizsa eldeki veriyle devam eder. */
suspend fun refreshStations(state: AppState, context: Context) {
    state.stationTried = true
    try {
        val loaded = withContext(Dispatchers.IO) { StationRepository.fetch(context) }
        applyStations(state, loaded)
        state.stationMessage = null
    } catch (e: Exception) {
        state.stationMessage = "İstasyon verisi güncellenemedi (${e.message ?: e.javaClass.simpleName}). " +
            if (state.stationSource == StationSource.EPDK) "Önceki EPDK verisi kullanılıyor." else "Gömülü koridor verisi kullanılıyor."
    }
}

fun applyStations(state: AppState, loaded: StationRepository.Loaded) {
    state.stations = loaded.stations
    state.stationSource = StationSource.EPDK
    state.stationGeneratedAt = loaded.generatedAt
}

/** Son yolculugun gercek yolunu agdan yeniden alir (Veri ekrani). */
suspend fun refreshRoute(state: AppState, context: Context) {
    val pts = state.lastTripPoints ?: run {
        state.routeMessage = "Önce bir rota planla."
        return
    }
    try {
        ensureRoute(state, context, pts, force = true)
    } catch (e: PlanException) {
        state.routeMessage = e.message
    }
}

/**
 * Yolda yeniden planlama: tam rota uzerindeki konum (fullKm) ve gercek sarj ile kalan yolu planlar.
 * Aktif plana gore tuketim sapmasi olculur, guven payi gerekirse artirilir.
 */
suspend fun runReplan(state: AppState, fullKm: Double, socNow: Double) {
    state.busy = true
    state.busyText = "Kalan yol hesaplanıyor…"
    try {
        val active = state.result
        val planKm = fullKm - state.planOffsetKm
        val cal = if (active != null && active.feasible && planKm >= 0 && planKm <= active.totalKm)
            Replanner.calibrate(active, planKm, socNow, state.bufferPct.toDouble()) else null
        if (cal != null) state.effectiveBufferPct = cal.bufferPct
        val params = state.params()
        val vehicle = state.vehicle
        val route = state.route
        val excluded = state.excludedIds.toSet()
        val stations = state.stations
        val rp = withContext(Dispatchers.Default) {
            Replanner.planFrom(route, stations, excluded, vehicle, params, fullKm, socNow, Site.Filter())
        }
        state.checkIns.add(CheckIn(fullKm, cal?.predictedSoc, socNow, cal?.ratio, System.currentTimeMillis(), cal?.message))
        state.result = rp.result
        state.planRoute = rp.route
        state.planOffsetKm = fullKm
        state.resultRouteSource = state.routeSource
        state.resultTab = 0
        state.screen = Screen.RESULT
    } finally {
        state.busy = false
        state.busyText = ""
    }
}

/** Google Maps yol tarifi: baslangic (ya da mevcut konum), duraklar (ara nokta) ve varis. */
fun openGoogleMaps(context: Context, state: AppState) {
    val r = state.result ?: return
    val route = state.planRoute
    // Sarj duraklari + kullanicinin ara noktalari (kalan yolda olanlar), rota sirasina gore
    val pts = mutableListOf<Pair<Double, String>>()
    r.stops.forEach { pts.add(it.routeKm to "${it.site.lat},${it.site.lon}") }
    state.lastTripPoints?.let { tp ->
        tp.subList(1, tp.size - 1).forEach { v ->
            val pr = route.project(v.lat, v.lon)
            if (pr.lateralKm < 2 && pr.km > 1) pts.add(pr.km to "${v.lat},${v.lon}")
        }
    }
    val waypoints = pts.sortedBy { it.first }.joinToString("|") { it.second }
    val uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("origin", "${route.start().lat},${route.start().lon}")
        .appendQueryParameter("destination", "${route.end().lat},${route.end().lon}")
        .appendQueryParameter("waypoints", waypoints)
        .appendQueryParameter("travelmode", "driving")
        .build()
    launchIntent(context, Intent(Intent.ACTION_VIEW, uri))
}

fun openPoint(context: Context, lat: Double, lon: Double, label: String) {
    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(" + Uri.encode(label) + ")")
    launchIntent(context, Intent(Intent.ACTION_VIEW, uri))
}

fun openUrl(context: Context, url: String) = launchIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))

private fun launchIntent(context: Context, intent: Intent) {
    try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Bu bağlantıyı açacak uygulama bulunamadı.", Toast.LENGTH_LONG).show()
    }
}

// ---- ortak ayar bilesenleri ----
@Composable
fun SliderSetting(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
    help: String? = null
) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Slider(
            value = value,
            onValueChange = { onChange((Math.round(it / step) * step)) },
            valueRange = range
        )
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun SwitchSetting(label: String, checked: Boolean, onChange: (Boolean) -> Unit, help: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(checked = checked, onCheckedChange = onChange)
        }
        if (help != null) Text(help, style = MaterialTheme.typography.bodySmall)
    }
}
