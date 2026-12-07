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

/**
 * Plani hesaplar. Gercek yol henuz denenmediyse once onu indirmeyi dener; basarisizsa gomulu rotayla devam eder.
 */
suspend fun runPlan(state: AppState, context: Context) {
    state.busy = true
    try {
        if (!state.networkTried) {
            state.busyText = "Gerçek yol ve rakım alınıyor…"
            refreshRoute(state, context)
        }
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

/** Gercek yolu agdan alir; basarisizsa mevcut rotayi korur ve nedenini kaydeder. */
suspend fun refreshRoute(state: AppState, context: Context) {
    state.networkTried = true
    try {
        val loaded = withContext(Dispatchers.IO) { RouteRepository.fetch(context) }
        state.route = loaded.route
        state.routeSource = RouteSource.NETWORK
        state.routeAvgSpeedKmh = loaded.avgSpeedKmh
        state.routeFetchedAt = loaded.fetchedAt
        state.routeMessage = loaded.elevationNote
    } catch (e: Exception) {
        state.routeMessage = "Gerçek yol alınamadı (${e.message ?: e.javaClass.simpleName}). " +
            if (state.routeSource == RouteSource.EMBEDDED) "Yaklaşık rota kullanılıyor." else "Önceki rota kullanılıyor."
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
    val waypoints = r.stops.joinToString("|") { "${it.site.lat},${it.site.lon}" }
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
