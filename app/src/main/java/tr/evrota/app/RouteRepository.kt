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
 * ayri onbellek tutulur; plan basina en fazla bir OSRM istegi atilir (demo sunucusu yogun kullanima uygun degil).
 */
object RouteRepository {
    private const val USER_AGENT = "EVRota/0.5 (hobi projesi; github.com/feritstar/evSarjRota)"
    private const val OSRM = "https://router.project-osrm.org/route/v1/driving/"
    private const val ELEVATION = "https://api.open-meteo.com/v1/elevation?"
    private const val KEEP_TRIPS = 6

    class Loaded(val route: Route, val avgSpeedKmh: Double, val fetchedAt: Long, val elevationNote: String?)

    /** Yolculuk anahtari: noktalar ~100 m hassasiyetle. */
    fun key(points: List<Place>): String =
        Integer.toHexString(points.joinToString(";") { String.format(Locale.US, "%.3f,%.3f", it.lat, it.lon) }.hashCode())

    fun tripName(points: List<Place>): String = "${points.first().name} → ${points.last().name}" +
        if (points.size > 2) " (${points.subList(1, points.size - 1).joinToString(", ") { it.name }} üzerinden)" else ""

    fun isDefault(points: List<Place>) = key(points) == key(DefaultTrip.points)

    private fun osrmFile(ctx: Context, k: String) = File(ctx.filesDir, "trip_${k}_osrm.json")
    private fun elevFile(ctx: Context, k: String) = File(ctx.filesDir, "trip_${k}_elev.json")

    fun loadCached(ctx: Context, points: List<Place>): Loaded? {
        val k = key(points)
        val of = osrmFile(ctx, k)
        if (!of.exists()) return null
        return try {
            val ef = elevFile(ctx, k)
            build(points, of.readText(), if (ef.exists()) ef.readText() else null, of.lastModified())
        } catch (e: Exception) {
            null
        }
    }

    /** Agdan indirir ve onbellege yazar. Rota bulunamazsa istisna firlatir. */
    fun fetch(ctx: Context, points: List<Place>): Loaded {
        val coords = RouteBuilder.osrmCoordinates(points.map { it.toPoint() })
        val osrmJson = httpGet("$OSRM$coords?overview=full&geometries=geojson&steps=false")
        val osrm = RouteBuilder.parseOsrm(osrmJson)
        var elevJson: String? = null
        try {
            val samples = RouteBuilder.samplePoints(osrm, RouteBuilder.ELEVATION_SAMPLES)
            elevJson = httpGet(ELEVATION + RouteBuilder.openMeteoQuery(samples))
            RouteBuilder.parseOpenMeteoElevation(elevJson)
        } catch (e: Exception) {
            elevJson = null
        }
        val k = key(points)
        osrmFile(ctx, k).writeText(osrmJson)
        if (elevJson != null) elevFile(ctx, k).writeText(elevJson) else elevFile(ctx, k).delete()
        prune(ctx)
        return build(points, osrmJson, elevJson, System.currentTimeMillis())
    }

    private fun build(points: List<Place>, osrmJson: String, elevJson: String?, time: Long): Loaded {
        val osrm = RouteBuilder.parseOsrm(osrmJson)
        var note: String? = null
        val elev: DoubleArray? = if (elevJson != null) {
            RouteBuilder.parseOpenMeteoElevation(elevJson)
        } else if (isDefault(points)) {
            note = "Rakım servisine ulaşılamadı; örnek rotanın tahmini rakımları kullanıldı."
            val base = AppData.route
            RouteBuilder.samplePoints(osrm, RouteBuilder.ELEVATION_SAMPLES).map { p ->
                base.elevAt(base.project(p[0], p[1]).km)
            }.toDoubleArray()
        } else {
            note = "Rakım servisine ulaşılamadı; yol düz kabul edildi. Yokuşlu rotalarda tüketim düşük tahmin edilebilir; güven payını artır."
            null
        }
        val name = tripName(points)
        val route = RouteBuilder.build("trip-" + key(points), name, points.first().name, points.last().name, osrm, elev)
        return Loaded(route, osrm.avgSpeedKmh(), time, note)
    }

    /** En yeni KEEP_TRIPS yolculuk disindaki onbellek dosyalarini siler. */
    private fun prune(ctx: Context) {
        val files = ctx.filesDir.listFiles { f -> f.name.startsWith("trip_") && f.name.endsWith("_osrm.json") } ?: return
        files.sortedByDescending { it.lastModified() }.drop(KEEP_TRIPS).forEach { f ->
            f.delete()
            File(ctx.filesDir, f.name.replace("_osrm.json", "_elev.json")).delete()
        }
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 45000
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        try {
            val code = c.responseCode
            if (code == 400) throw IllegalStateException("Bu noktalar arasında araçla gidilebilir yol bulunamadı")
            if (code != 200) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
