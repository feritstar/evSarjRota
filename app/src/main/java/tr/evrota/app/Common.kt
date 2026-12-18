package tr.evrota.app

import kotlinx.coroutines.sync.withLock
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
import tr.evrota.engine.NightRisk
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Planner
import tr.evrota.engine.Terrain
import tr.evrota.engine.Replanner
import tr.evrota.engine.Site

/** Sayi ve tarih bicimi secili dile gore (Turkcede ondalik virgul, Ingilizcede nokta). */
val TR: Locale get() = tr.evrota.engine.I18n.locale()

/** Kullaniciya gorunen metin: secili dile cevrilir, {0}, {1} ... yerine argumanlar konur (bkz. engine I18n, en.tsv). */
fun L(s: String, vararg a: Any?): String = tr.evrota.engine.I18n.t(s, *a)

fun pct(x: Double) = if (tr.evrota.engine.I18n.en()) String.format(TR, "%.0f%%", x) else String.format(TR, "%%%.0f", x)
fun num(x: Double) = String.format(TR, "%.0f", x)
/** "%80'e", "%90'a": sarj ust siniri (70-100) icin Turkce yonelme eki. */
fun pctTo(x: Double): String { val n = Math.round(x).toInt(); if (tr.evrota.engine.I18n.en()) return "$n%"; return "%${n}" + (if (n == 90 || n == 30 || n == 40 || n == 60) "'a" else if (n == 100) "'e" else "'e") }
fun dateText(ms: Long): String = SimpleDateFormat("d MMM yyyy HH:mm", TR).format(Date(ms))

/** Kullaniciya gosterilecek planlama hatasi. */
class PlanException(message: String) : Exception(message)

fun hasLocationPermission(context: Context): Boolean =
    listOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { androidx.core.content.ContextCompat.checkSelfPermission(context, it) == android.content.pm.PackageManager.PERMISSION_GRANTED }

/** Yolculuk noktalarini cozer: baslangic (gerekirse GPS), ara noktalar, varis. */
suspend fun resolveTrip(state: AppState, context: Context): List<Place> {
    val dest = state.destination ?: throw PlanException(L("Varış noktasını seç."))
    val origin = if (state.originGps) {
        if (!hasLocationPermission(context)) throw PlanException(L("Başlangıç 'Mevcut konum' için konum izni gerekli."))
        val loc = currentLocation(context)
            ?: throw PlanException(L("Konum alınamadı. Konum servisini aç ya da başlangıç noktasını aramayla seç."))
        Place(L("Mevcut konum"), "", loc.latitude, loc.longitude)
    } else {
        state.origin ?: throw PlanException(L("Başlangıç noktasını seç."))
    }
    // Varis noktasi ara noktalarda da varsa (ornek: Ankara → Bursa, Bursa uzerinden) muhtemelen yanlislikla girilmistir
    state.vias.firstOrNull { tr.evrota.engine.Geo.distKm(it.lat, it.lon, dest.lat, dest.lon) < 2 }?.let {
        throw PlanException(L("Varış noktası ({0}) ara noktalarda da var. Ara noktayı kaldır ya da başka bir yer seç.", dest.name))
    }
    return listOf(origin) + state.vias + listOf(dest)
}

/**
 * Yolculugun aday rotalarini hazirlar: ayni yolculuk zaten yukluyse bir sey yapmaz; yoksa onbellek, yoksa OSRM.
 * Ornek rota icin ag yoksa gomulu yaklasik rotaya doner; diger yolculuklarda hata verir.
 */
suspend fun ensureRoute(state: AppState, context: Context, points: List<Place>, force: Boolean = false) {
    RouteRepository.avoidHighways = state.avoidHighways
    RouteRepository.avoidFerries = state.avoidFerries
    val key = RouteRepository.cacheKey(points)
    if (!force && state.routeKey == key && state.routeSource != RouteSource.EMBEDDED && state.candidates != null) return
    if (!force) {
        val cached = withContext(Dispatchers.IO) { RouteRepository.loadCached(context, points) }
        if (cached != null) {
            applyCandidates(state, cached, RouteSource.CACHE, key)
            return
        }
    }
    try {
        val loaded = withContext(Dispatchers.IO) { RouteRepository.fetch(context, points) }
        applyCandidates(state, loaded, RouteSource.NETWORK, key)
    } catch (e: Exception) {
        val why = e.message ?: e.javaClass.simpleName
        if (RouteRepository.isDefault(points)) {
            state.candidates = null
            state.route = AppData.route
            state.routeSource = RouteSource.EMBEDDED
            state.routeAvgSpeedKmh = null
            state.routeFetchedAt = null
            state.routeKey = key
            state.routeMessage = L("Gerçek yol alınamadı ({0}). Yaklaşık örnek rota kullanılıyor; ücretli yol ve dağlık kesim bilgisi yok.", why)
        } else {
            throw PlanException(L("Yol alınamadı: {0}. İnternet bağlantını kontrol edip tekrar dene.", why))
        }
    }
}

fun applyCandidates(state: AppState, c: RouteRepository.Candidates, source: RouteSource, key: String) {
    state.candidates = c
    applyRoute(state, c.preferred(state.avoidTolls).first(), source, key)
    if (c.freeNote != null) state.routeMessage = listOfNotNull(state.routeMessage, c.freeNote).joinToString(" ")
}

fun applyRoute(state: AppState, loaded: RouteRepository.Loaded, source: RouteSource, key: String) {
    state.route = loaded.route
    state.routeSource = source
    state.routeAvgSpeedKmh = loaded.avgSpeedKmh
    state.routeFetchedAt = loaded.fetchedAt
    state.routeMessage = loaded.elevationNote
    state.routeKey = key
}

/** Plan sonucunun yaninda gosterilen yolculuk ozeti: ucretli yol, karanlikta daglik kesim, hava. */
class TripInfo(
    val chosen: RouteRepository.Loaded?,
    val alternativeText: String?,
    val mountains: List<Terrain.Segment>,
    val night: NightRisk.Report?,
    val departureMs: Long,
    val suggestedDepartureMs: Long?,
    val choiceNote: String?,
    /** Karsilastirilan aday rota sayisi ve bunlardan karanlikta dag yolu olanlar. */
    val candidateCount: Int = 1,
    val darkCandidateCount: Int = 0,
)

private class Evaluated(val loaded: RouteRepository.Loaded?, val route: tr.evrota.engine.Route, val result: PlanResult,
                        val mountains: List<Terrain.Segment>, val timeline: NightRisk.Timeline, val night: NightRisk.Report)

/** Plani hesaplar: yolculuk noktalari → aday rotalar → hava → istasyon verisi → duraklar → rota secimi. */
/**
 * quiet (0.62): Android uygulamayi arka planda kapattiysa son plan acilista sessizce yeniden kurulur —
 * ekran degismez, bekleme perdesi ve yolculuk gecmisi kaydi yoktur, istasyon verisi indirilmez.
 */
suspend fun runPlan(state: AppState, context: Context, quiet: Boolean = false) {
    if (!quiet) state.busy = true
    state.planError = null
    try {
        state.busyText = L("Yolculuk hazırlanıyor…")
        val points = resolveTrip(state, context)
        state.busyText = L("Yol, ücretli kesimler ve rakım alınıyor…")
        ensureRoute(state, context, points)
        state.lastTripPoints = points
        // 0.61: acilista yuklenen onbellek tazeyse (20 saatten yeni) yeniden indirilmez; yalniz veri yoksa ya da eskiyse
        if (!quiet && (state.stationSource != StationSource.EPDK || stationsStale(context))) {
            state.busyText = L("İstasyon verisi güncelleniyor…")
            refreshStations(state, context)
        } else if (state.poi == null) {
            loadPoi(state, context, allowNetwork = !quiet)
        }
        loadPrices(state, context, allowNetwork = !quiet)
        val departMs = state.departureMs ?: System.currentTimeMillis()
        val firstRoute = state.route
        if (state.weatherMode == 0) state.busyText = L("Yolculuk günü hava tahmini alınıyor…")
        val fc = if (state.weatherMode != 0) null
            else withContext(Dispatchers.IO) { Weather.forRoute(firstRoute, departMs, state.routeAvgSpeedKmh ?: 90.0) }
        state.forecastTempC = fc?.meanC
        state.weatherText = fc?.let {
            L("Yol boyu, geçiş saatlerinde ortalama {0} ({1} … {2}). Tüketim buna göre hesaplandı.", temp(it.meanC), temp(it.minC), temp(it.maxC))
        } ?: when (state.weatherMode) {
            1 -> L("Mevsim ortalaması kullanıldı: {0}.", state.season.label.lowercase(TR))
            2 -> L("Elle girilen sıcaklık kullanıldı: {0}.", temp(state.manualTemp.toDouble()))
            else -> L("Hava tahmini yok (kalkış 15 günden uzak ya da servis yanıt vermedi); {0} ortalaması kullanıldı.", state.season.label.lowercase(TR))
        }

        state.busyText = L("Duraklar hesaplanıyor…")
        // Yeni plan: yolda yapilan dislama ve kalibrasyon sifirlanir
        state.excludedIds.clear()
        state.checkIns.clear()
        state.effectiveBufferPct = null
        state.onroadKm = null
        state.onroadText = null
        val vehicle = state.planVehicle
        val baseParams = state.params()
        val filter = state.siteFilter()
        val stations = state.stations
        val cands = state.candidates
        val options: List<RouteRepository.Loaded?> = cands?.preferred(state.avoidTolls) ?: listOf(null)
        val fallbackRoute = state.route
        val evaluated = withContext(Dispatchers.Default) {
            options.map { l ->
                val route = l?.route ?: fallbackRoute
                val p = baseParams.copy()
                l?.let { p.avgSpeedKmh = it.avgSpeedKmh }
                val sites = Site.build(route, stations, filter)
                val res = Planner(route, sites, vehicle).planWithFallback(p)
                val m = Terrain.mountainSegments(route)
                val tl = NightRisk.timeline(route, res, p.avgSpeedKmh)
                Evaluated(l, route, res, m, tl, NightRisk.analyze(route, m, tl, departMs))
            }
        }
        var pick = choose(evaluated)
        if (!pick.first.result.feasible && state.allowSlow) {
            // Plan cikmadiysa daha dusuk otoyol hiziyla dene (tuketim azalir); bulunan ilk hiz kullanilir
            val e = pick.first
            val slow = withContext(Dispatchers.Default) {
                listOf(100.0, 90.0, 80.0).filter { it < baseParams.cruiseKmh }.firstNotNullOfOrNull { kmh ->
                    val q = baseParams.copy()
                    e.loaded?.let { q.avgSpeedKmh = it.avgSpeedKmh }
                    q.cruiseKmh = kmh
                    q.avgSpeedKmh = minOf(q.avgSpeedKmh, kmh * 0.9)
                    val res = Planner(e.route, Site.build(e.route, stations, filter), vehicle).planWithFallback(q)
                    if (!res.feasible) null else {
                        val tl = NightRisk.timeline(e.route, res, q.avgSpeedKmh)
                        Evaluated(e.loaded, e.route, res, e.mountains, tl, NightRisk.analyze(e.route, e.mountains, tl, departMs)) to kmh
                    }
                }
            }
            if (slow != null) pick = slow.first to listOfNotNull(pick.second,
                L("Normal hızla plan çıkmadı: otoyolda en fazla {0} km/h ile gidersen mümkün. Klima ve ısıtmayı kıs.", num(slow.second))).joinToString(" ")
        }
        val forcedMissing = state.forcedStations.filter { fs -> pick.first.result.stops.none { it.site.containsStation(setOf(fs.first)) } }
        if (forcedMissing.isNotEmpty() && pick.first.result.feasible) pick = pick.first to listOfNotNull(pick.second,
            L("Seçtiğin şarj durağı plana alınamadı: {0} (rotadan uzak ya da güvenli plana uymuyor).", forcedMissing.joinToString { it.second })).joinToString(" ")
        val chosen = pick.first
        chosen.loaded?.let { applyRoute(state, it, state.routeSource, state.routeKey ?: "") }
        val suggestion = if (chosen.night.hasDark())
            NightRisk.suggestDeparture(chosen.route, chosen.mountains, chosen.timeline, departMs, System.currentTimeMillis(),
                java.util.TimeZone.getDefault()).takeIf { it > 0 }
        else null
        val darkAll = evaluated.filter { it.result.feasible }.count { it.night.hasDark() }
        state.tripInfo = TripInfo(chosen.loaded, alternativeText(state, cands, chosen), chosen.mountains, chosen.night,
            departMs, suggestion, pick.second, evaluated.size, darkAll)
        state.result = chosen.result
        if (!quiet) state.recordTrip(TripRecord(
            RouteRepository.key(points), state.originGps, points, state.vehicleId, state.vehicle.name,
            state.departureMs, System.currentTimeMillis(), chosen.result.feasible, chosen.result.stops.size,
            chosen.result.totalMin, chosen.route.totalKm(), false,
        ))
        state.planRoute = chosen.route
        // Rota koridoru (harita/Istasyonlar sekmesi) arka planda hazirlanir; ekran acilirken ana is parcacigi beklemez
        withContext(Dispatchers.Default) { CorridorCache.of(chosen.route, state.stations) }
        state.planOffsetKm = 0.0
        state.resultRouteSource = state.routeSource
        state.resultTab = 0
        if (!quiet) {
            state.planAt = System.currentTimeMillis().toString()
            state.screen = Screen.RESULT
        }
    } catch (e: PlanException) {
        if (!quiet) state.planError = e.message
    } finally {
        if (!quiet) state.busy = false
        state.busyText = ""
    }
}

/**
 * Aday secimi: once plani olanlar; karanlikta daglik kesim varsa en az karanlik daglik km'li aday
 * (en hizlidan en fazla %30 uzun olmak sartiyla), yoksa toplam suresi en kisa aday.
 */
private fun choose(list: List<Evaluated>): Pair<Evaluated, String?> {
    val ok = list.filter { it.result.feasible }.ifEmpty { return list.first() to null }
    val fastest = ok.minBy { it.result.totalMin }
    if (!fastest.night.hasDark()) return fastest to null
    val safer = ok.filter { it.result.totalMin <= fastest.result.totalMin * 1.3 }.minBy { it.night.darkKm }
    // Alternatife ancak belirgin kazanc varsa gecilir: en az 10 km ve en az %25 daha az karanlik dag yolu
    val gain = fastest.night.darkKm - safer.night.darkKm
    if (safer === fastest || gain < 10 || gain < fastest.night.darkKm * 0.25) return fastest to null
    return safer to String.format(TR,
        L("Daha az karanlık dağ yolu için alternatif rota seçildi: %.0f km yerine %.0f km, +%s."),
        fastest.night.darkKm, safer.night.darkKm, dur(safer.result.totalMin - fastest.result.totalMin))
}

private fun alternativeText(state: AppState, c: RouteRepository.Candidates?, chosen: Evaluated): String? {
    c ?: return null
    val p = c.primary
    if (p.tollKm < 0) return null
    if (!c.hasToll) return L("Bu rotada ücretli otoyol ya da köprü görünmüyor.")
    val free = c.free.firstOrNull()
    return if (chosen.loaded?.tollFree == true) {
        String.format(TR, L("Ücretsiz rota kullanılıyor: %.0f km, sürüş ~%s. Ücretli yollarla: %.0f km, ~%s."),
            chosen.route.totalKm(), dur(chosen.loaded.durationMin), p.route.totalKm(), dur(p.durationMin))
    } else {
        String.format(TR, L("Bu rota ~%.0f km ücretli otoyol/köprü kullanıyor."), chosen.loaded?.tollKm ?: p.tollKm) +
            (free?.let {
                val diff = it.durationMin - p.durationMin
                String.format(TR, L(" Ücretsiz alternatif: %.0f km, sürüş ~%s (%s%s)."),
                    it.route.totalKm(), dur(it.durationMin), if (diff >= 0) "+" else "−", dur(diff))
            } ?: (c.freeNote?.let { " ${it}" } ?: ""))
    }
}

/** Fiyat tablosunu yukler, kullanici duzeltmelerini uygular, istasyonlara yazar. */
suspend fun loadPrices(state: AppState, context: Context, allowNetwork: Boolean, force: Boolean = false) {
    val pr = withContext(Dispatchers.IO) { StationRepository.prices(context, allowNetwork, force) }
    pr.setOverrides(state.priceOverrides)
    state.prices = pr
    state.pricesUpdated = pr.updated
    withContext(Dispatchers.Default) { pr.annotate(state.stations) }
    state.priceVersion++
}

/** OSM cevre dizinini yukler ve eldeki istasyonlari etiketler. */
suspend fun loadPoi(state: AppState, context: Context, allowNetwork: Boolean) {
    val idx = withContext(Dispatchers.IO) { StationRepository.poi(context, allowNetwork) } ?: return
    state.poi = idx
    withContext(Dispatchers.Default) { idx.annotate(state.stations) }
}

internal fun stationsStale(context: Context): Boolean {
    val age = StationRepository.cacheAgeMs(context) ?: return true
    return age > StationRepository.REFRESH_AFTER_MS
}

/** Istasyon indirmesi tek seferde bir kez (acilis arka plani, plan, Veri ekrani). */
private val stationLock = kotlinx.coroutines.sync.Mutex()

/** Turkiye geneli istasyon verisini indirir; basarisizsa eldeki veriyle devam eder. force: Veri ekranindan elle. */
suspend fun refreshStations(state: AppState, context: Context, force: Boolean = false) = stationLock.withLock {
    // Arka plan yenilemesi ile plan ayni anda istemesin: kilidi bekleyen, veri bu arada tazelendiyse indirmez
    if (!force && state.stationSource == StationSource.EPDK && !stationsStale(context)) return@withLock
    state.stationTried = true
    loadPoi(state, context, allowNetwork = true)
    try {
        val loaded = withContext(Dispatchers.IO) { StationRepository.fetch(context) }
        applyStations(state, loaded)
        state.stationMessage = null
    } catch (e: Exception) {
        state.stationMessage = L("İstasyon verisi güncellenemedi ({0}). ", e.message ?: e.javaClass.simpleName) +
            if (state.stationSource == StationSource.EPDK) L("Önceki EPDK verisi kullanılıyor.") else L("Gömülü koridor verisi kullanılıyor.")
    }
}

fun applyStations(state: AppState, loaded: StationRepository.Loaded) {
    state.poi?.annotate(loaded.stations)
    state.prices?.annotate(loaded.stations)
    state.stations = loaded.stations
    state.stationSource = StationSource.EPDK
    state.stationGeneratedAt = loaded.generatedAt
}

/** Son yolculugun gercek yolunu agdan yeniden alir (Veri ekrani). */
suspend fun refreshRoute(state: AppState, context: Context) {
    val pts = state.lastTripPoints ?: run {
        state.routeMessage = L("Önce bir rota planla.")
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
    state.busyText = L("Kalan yol hesaplanıyor…")
    try {
        val active = state.result
        val planKm = fullKm - state.planOffsetKm
        val cal = if (active != null && active.feasible && planKm >= 0 && planKm <= active.totalKm)
            Replanner.calibrate(active, planKm, socNow, state.bufferPct.toDouble()) else null
        if (cal != null) state.effectiveBufferPct = cal.bufferPct
        // Yolda yeniden planlama: arac zaten isinmis/sogumus, yola cikis isinma evresi sayilmaz
        val params = state.params().also { it.warmupAtStart = false }
        val vehicle = state.planVehicle
        val route = state.route
        val excluded = state.excludedIds.toSet()
        val stations = state.stations
        val rp = withContext(Dispatchers.Default) {
            Replanner.planFrom(route, stations, excluded, vehicle, params, fullKm, socNow, state.siteFilter())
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
    val uri = Uri.parse("geo:${lat},${lon}?q=${lat},${lon}(" + Uri.encode(label) + ")")
    launchIntent(context, Intent(Intent.ACTION_VIEW, uri))
}

fun openUrl(context: Context, url: String) = launchIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))

fun launchIntent(context: Context, intent: Intent) {
    try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, L("Bu bağlantıyı açacak uygulama bulunamadı."), Toast.LENGTH_LONG).show()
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
    val name = label.substringBefore(": ")
    val shown = label.substringAfter(": ", "")
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (help != null) InfoButton(name, help)
            if (shown.isNotEmpty()) ValuePill(shown)
        }
        EnergySlider(value, { onChange(Math.round(it / step) * step) }, range)
    }
}

@Composable
fun SwitchSetting(label: String, checked: Boolean, onChange: (Boolean) -> Unit, help: String? = null) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (help != null) InfoButton(label, help)
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}
