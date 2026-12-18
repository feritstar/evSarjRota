package tr.evrota.app

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import tr.evrota.engine.Route
import tr.evrota.engine.RouteBuilder

/**
 * Yolculuk icin gercek yol geometrisi (OSRM) ve rakim (Open-Meteo). Her yolculuk (nokta dizisi) icin
 * ayri onbellek tutulur; yolculuk basina en fazla iki yonlendirme istegi atilir (ucretli serbest + ucretsiz).
 * Yonlendirme: FOSSGIS Valhalla (ucretli yol bilgisi var); ulasilamazsa OSRM demo sunucusu.
 */
object RouteRepository {
    private const val USER_AGENT = "Rota2Go/0.9 (hobi projesi; github.com/feritstar/evSarjRota)"
    private const val OSRM = "https://router.project-osrm.org/route/v1/driving/"
    /** FOSSGIS Valhalla: ucretli yol bilgisi ve ucretli yoldan kacinma destekler (OSRM demo sunucusu desteklemiyor). */
    internal const val VALHALLA = "https://valhalla1.openstreetmap.de/route"
    internal const val ELEVATION = "https://api.open-meteo.com/v1/elevation?"
    private const val KEEP_TRIPS = 6
    private const val MAX_PER_KIND = 2

    /** Tek aday rota. tollKm < 0: bilinmiyor (eski onbellek ya da gomulu rota). */
    class Loaded(
        val route: Route, val avgSpeedKmh: Double, val fetchedAt: Long, val elevationNote: String?,
        val tollKm: Double = -1.0, val durationMin: Double = 0.0, val tollFree: Boolean = false, val label: String = "",
    )

    /** Yolculugun adaylari: ucretli yol serbest (fast) ve ucretli yol haric (free). */
    class Candidates(val fast: List<Loaded>, val free: List<Loaded>, val freeNote: String?) {
        val primary: Loaded get() = fast.first()
        val hasToll: Boolean get() = primary.tollKm > 0.5
        fun preferred(avoidTolls: Boolean): List<Loaded> = if (avoidTolls && hasToll && free.isNotEmpty()) free else fast
    }

    /** Rota tercihleri (Valhalla): otoyoldan / feribottan kacin. Onbellek anahtarina eklenir. */
    @Volatile var avoidHighways = false
    @Volatile var avoidFerries = false
    private fun hw(): Double? = if (avoidHighways) 0.0 else null
    private fun fe(): Double? = if (avoidFerries) 0.0 else null
    fun cacheKey(points: List<Place>): String = key(points) + (if (avoidHighways) "h" else "") + (if (avoidFerries) "f" else "")

    /** Yolculuk anahtari: noktalar ~100 m hassasiyetle. */
    fun key(points: List<Place>): String =
        Integer.toHexString(points.joinToString(";") { String.format(Locale.US, "%.3f,%.3f", it.lat, it.lon) }.hashCode())

    fun tripName(points: List<Place>): String = "${points.first().name} → ${points.last().name}" +
        if (points.size > 2) L(" ({0} üzerinden)", points.subList(1, points.size - 1).joinToString(", ") { it.name }) else ""

    fun isDefault(points: List<Place>) = key(points) == key(DefaultTrip.points)

    private fun osrmFile(ctx: Context, k: String, kind: String) = File(ctx.filesDir, "trip_${k}_${kind}_route.json")

    /** Onbellekteki yanit Valhalla mi OSRM mi: ikisi de ayni modele cevrilir. */
    private fun parseAny(json: String): List<RouteBuilder.OsrmRoute> =
        if (json.contains("\"trip\"")) RouteBuilder.parseValhalla(json) else RouteBuilder.parseOsrmAll(json)
    private fun elevFile(ctx: Context, k: String, kind: String, i: Int) = File(ctx.filesDir, "trip_${k}_${kind}${i}_elev.json")

    fun loadCached(ctx: Context, points: List<Place>): Candidates? {
        val k = cacheKey(points)
        val of = osrmFile(ctx, k, "fast")
        if (!of.exists()) return null
        return try {
            val fast = buildAll(ctx, points, k, "fast", of.readText(), of.lastModified(), false)
            val ff = osrmFile(ctx, k, "free")
            val free = if (ff.exists()) buildAll(ctx, points, k, "free", ff.readText(), ff.lastModified(), true) else emptyList()
            Candidates(fast, free, null)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Agdan indirir ve onbellege yazar. Once ucretli yol serbest rota (iki noktali yolculukta en fazla bir alternatifle),
     * ucretli kesim varsa ikinci istekle ucretsiz rota. Rota bulunamazsa istisna firlatir.
     */
    fun fetch(ctx: Context, points: List<Place>): Candidates {
        val wps = points.map { it.toPoint() }
        val k = cacheKey(points)
        var freeNote: String? = null
        // 1) Valhalla: ucretli yol bilgili rota (+ iki noktali yolculukta alternatif). Ulasilamazsa OSRM (ucret bilgisi yok).
        val fastJson = try {
            httpPost(VALHALLA, RouteBuilder.valhallaRequest(wps, null, hw(), fe(), true)).also { RouteBuilder.parseValhalla(it) }
        } catch (e: Exception) {
            freeNote = L("Ücretli yol bilgisi alınamadı (yönlendirme servisi: {0}); ücretsiz alternatif yok.", e.message ?: e.javaClass.simpleName)
            val alt = if (points.size == 2) "&alternatives=1" else ""
            httpGet(OSRM + RouteBuilder.osrmCoordinates(wps) + "?overview=full&geometries=geojson&steps=false" + alt)
        }
        val fastRoutes = parseAny(fastJson)
        osrmFile(ctx, k, "fast").writeText(fastJson)
        fetchElevations(ctx, k, "fast", fastRoutes)
        val ff = osrmFile(ctx, k, "free")
        if (fastRoutes[0].tollKm > 0.5) {
            try {
                val freeJson = httpPost(VALHALLA, RouteBuilder.valhallaRequest(wps, 0.0, hw(), fe(), true))
                val freeRoutes = RouteBuilder.parseValhalla(freeJson)
                ff.writeText(freeJson)
                fetchElevations(ctx, k, "free", freeRoutes)
            } catch (e: Exception) {
                ff.delete()
                freeNote = L("Ücretsiz alternatif rota alınamadı ({0}).", e.message ?: e.javaClass.simpleName)
            }
        } else ff.delete()
        prune(ctx)
        val now = System.currentTimeMillis()
        val fast = buildAll(ctx, points, k, "fast", fastJson, now, false)
        val free = if (ff.exists()) buildAll(ctx, points, k, "free", ff.readText(), now, true) else emptyList()
        return Candidates(fast, free, freeNote)
    }

    private fun fetchElevations(ctx: Context, k: String, kind: String, routes: List<RouteBuilder.OsrmRoute>) {
        routes.take(MAX_PER_KIND).forEachIndexed { i, r ->
            val f = elevFile(ctx, k, kind, i)
            try {
                val samples = RouteBuilder.samplePoints(r, RouteBuilder.ELEVATION_SAMPLES)
                val json = httpGet(ELEVATION + RouteBuilder.openMeteoQuery(samples))
                RouteBuilder.parseOpenMeteoElevation(json)
                f.writeText(json)
            } catch (e: Exception) {
                f.delete()
            }
        }
    }

    private fun buildAll(ctx: Context, points: List<Place>, k: String, kind: String, osrmJson: String, time: Long,
                         tollFree: Boolean): List<Loaded> {
        val routes = parseAny(osrmJson).take(MAX_PER_KIND)
        return routes.mapIndexed { i, osrm ->
            val ef = elevFile(ctx, k, kind, i)
            var note: String? = null
            val elev: DoubleArray? = if (ef.exists()) {
                RouteBuilder.parseOpenMeteoElevation(ef.readText())
            } else if (isDefault(points) && i == 0 && !tollFree) {
                note = L("Rakım servisine ulaşılamadı; örnek rotanın tahmini rakımları kullanıldı.")
                val base = AppData.route
                RouteBuilder.samplePoints(osrm, RouteBuilder.ELEVATION_SAMPLES).map { p ->
                    base.elevAt(base.project(p[0], p[1]).km)
                }.toDoubleArray()
            } else {
                note = L("Rakım servisine ulaşılamadı; yol düz kabul edildi. Yokuşlu rotalarda tüketim düşük tahmin edilebilir; güven payını artır. Dağlık kesim kontrolü yapılamadı.")
                null
            }
            val label = (if (tollFree) L("Ücretsiz") else L("Ücretli yollar serbest")) + if (i > 0) L(" · alternatif {0}", i) else ""
            val route = RouteBuilder.build("trip-${k}-${kind}${i}", tripName(points), points.first().name, points.last().name, osrm, elev)
            Loaded(route, osrm.avgSpeedKmh(), time, note, osrm.tollKm, osrm.durationMin, tollFree, label)
        }
    }

    /** En yeni KEEP_TRIPS yolculuk disindaki onbellek dosyalarini siler. */
    private fun prune(ctx: Context) {
        val all = ctx.filesDir.listFiles { f -> f.name.startsWith("trip_") } ?: return
        // Yolculuk anahtari: "trip_<key>_..." ; en yeni KEEP_TRIPS anahtar kalir
        val byKey = all.groupBy { it.name.removePrefix("trip_").substringBefore('_') }
        byKey.entries.sortedByDescending { e -> e.value.maxOf { it.lastModified() } }.drop(KEEP_TRIPS)
            .forEach { e -> e.value.forEach { it.delete() } }
    }

    internal fun httpPost(url: String, body: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Accept", "application/json")
        try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            if (code == 400) throw IllegalStateException(L("Bu noktalar arasında araçla gidilebilir yol bulunamadı"))
            if (code != 200) throw IllegalStateException("HTTP ${code}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    internal fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        try {
            val code = c.responseCode
            if (code == 400) throw IllegalStateException(L("Bu noktalar arasında araçla gidilebilir yol bulunamadı"))
            if (code != 200) throw IllegalStateException("HTTP ${code}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
