package tr.evrota.app

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import tr.evrota.engine.FreeDrive
import tr.evrota.engine.Geo
import tr.evrota.engine.Route
import tr.evrota.engine.Site
import tr.evrota.engine.Station
import java.util.concurrent.Executors

/**
 * Serbest surus: yol tarifi (Valhalla) serbest surus rotasindan farkli bir yol secerse o yolun istasyonlari (0.66).
 * Tarif cizgisi bir rota olarak alinir, 5 km koridoru ve yon tarafi ayni kuralla hesaplanir; renk de ayni:
 * yesil gittigin yonde ve menzilde, mor karsi yonde, mavi yoldan uzak, gri menzil yetmez.
 * Ana rotada zaten gosterilen istasyonlar tekrar eklenmez. Telefon ve Android Auto ayni listeyi kullanir.
 */
object NavAlt {
    /** Tarif cizgisinin en az bu kadari ana rotadan 1 km'den uzaksa "farkli yol" sayilir. */
    private const val DIVERGE_FRAC = 0.10
    private const val DIVERGE_KM = 1.0

    @Volatile private var forPts: List<DoubleArray>? = null
    /** Farkli yolun rotasi (yoksa null: tarif ana rotayi izliyor). */
    var route: Route? = null; private set
    private var sites: List<Site> = emptyList()
    var pins by mutableStateOf<List<MapPin>>(emptyList()); private set

    private var mainIdsFor: List<Site>? = null
    private var mainIds: Set<String> = emptySet()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun reset() { forPts = null; route = null; sites = emptyList(); pins = emptyList() }

    /** Uzerine gecilen farkli yolun koridoru (yeniden temellendirmede ana koridor olur). */
    fun corridorSites(): List<Site> = sites

    /** Her konumda (ana is parcacigi): tarif degistiyse arka planda yeni koridor, sonra renkler. */
    fun update(free: FreeDrive, freeRoute: Route, stations: List<Station>, mainCorridor: List<Site>) {
        val pts = if (Nav.enabled) Nav.polyline() else null
        if (pts == null || pts.size < 2) { if (route != null || forPts != null) reset(); return }
        if (pts !== forPts) {
            forPts = pts
            worker.execute {
                val r = if (diverges(pts, freeRoute)) runCatching { toRoute(pts) }.getOrNull() else null
                val s = r?.let { runCatching { Site.corridor(it, stations, Site.CORRIDOR_KM) }.getOrNull() } ?: emptyList()
                main.post { if (forPts === pts) { route = r; sites = s; recolor(free, mainCorridor) } }
            }
        }
        recolor(free, mainCorridor)
    }

    private fun recolor(free: FreeDrive, mainCorridor: List<Site>) {
        val r = route
        val lat = Journey.carLat; val lon = Journey.carLon
        if (r == null || lat == null || lon == null) { if (pins.isNotEmpty()) pins = emptyList(); return }
        if (mainCorridor !== mainIdsFor) { mainIdsFor = mainCorridor; mainIds = mainCorridor.flatMap { s -> s.stations.map { it.id } }.toSet() }
        val carKm = r.project(lat, lon).km
        val range = free.rangeKm()
        pins = sites.filter { it.routeKm > carKm - 0.3 && it.stations.none { st -> st.id in mainIds } }.map { s ->
            val d = maxOf(0.0, s.routeKm - carKm)
            val color = if (!range.isNaN() && d + s.lateralKm > range) PIN_SHORT else sideColor(s)
            MapPin(s.lat, s.lon, s.stations.size, color, L("{0} · tarifin yolunda", prettyName(s.name)), d, s.maxKw(), siteDetailHtml(s), site = s)
        }
    }

    private fun diverges(pts: List<DoubleArray>, base: Route): Boolean {
        val step = maxOf(1, pts.size / 200)
        var n = 0; var far = 0
        var i = 0
        while (i < pts.size) {
            val p = pts[i]
            n++
            if (base.project(p[0], p[1]).lateralKm > DIVERGE_KM) far++
            i += step
        }
        return n > 0 && far.toDouble() / n >= DIVERGE_FRAC
    }

    /** Rakim alinamazsa yol duz sayilir (sarj tahmini yokuslarda iyimser olabilir). */
    var flat by mutableStateOf(false); private set

    private fun toRoute(pts: List<DoubleArray>): Route {
        // Cok sik noktalari seyrelt (~100 m): koridor hesabi hizli kalsin
        val keep = ArrayList<DoubleArray>()
        var last: DoubleArray? = null
        var km = 0.0
        for ((idx, p) in pts.withIndex()) {
            val l = last
            val d = if (l == null) 0.0 else Geo.distKm(l[0], l[1], p[0], p[1])
            if (l == null || d >= 0.1 || idx == pts.size - 1) { keep += p; km += d; last = p }
        }
        val elev = elevations(keep)
        main.post { flat = elev == null }
        val out = keep.mapIndexed { i, p -> Route.Point("", p[0], p[1], elev?.get(i) ?: 0.0) }
        return Route("nav-alt", L("Yol tarifi"), listOf(Route.Section(L("Yol tarifi"), km, "nav", out)))
    }

    /** Ana rotadaki gibi 100 ornek nokta rakim servisinden; aradaki noktalar dogrusal. Hata: null. */
    private fun elevations(p: List<DoubleArray>): DoubleArray? = try {
        val n = minOf(tr.evrota.engine.RouteBuilder.ELEVATION_SAMPLES, p.size)
        val idx = (0 until n).map { if (n == 1) 0 else Math.round(it * (p.size - 1).toDouble() / (n - 1)).toInt() }
        val samples = idx.map { p[it] }
        val e = tr.evrota.engine.RouteBuilder.parseOpenMeteoElevation(
            RouteRepository.httpGet(RouteRepository.ELEVATION + tr.evrota.engine.RouteBuilder.openMeteoQuery(samples)))
        if (e.size != n) null else DoubleArray(p.size) { i ->
            var k = 0
            while (k < n - 2 && idx[k + 1] < i) k++
            val a = idx[k]; val b = idx[minOf(k + 1, n - 1)]
            if (b == a) e[k] else e[k] + (e[minOf(k + 1, n - 1)] - e[k]) * (i - a).toDouble() / (b - a)
        }
    } catch (e: Exception) { null }
}
