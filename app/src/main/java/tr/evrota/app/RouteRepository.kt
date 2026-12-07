package tr.evrota.app

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import tr.evrota.engine.Route
import tr.evrota.engine.RouteBuilder

/**
 * Gercek yol geometrisi (OSRM) ve rakim (Open-Meteo) indirir, uygulama klasorunde onbellege alir.
 * Her plan icin degil, rota basina bir kez cagrilir (OSRM demo sunucusu yogun kullanima uygun degildir).
 */
object RouteRepository {
    private const val USER_AGENT = "EVRota/0.2 (hobi projesi; github.com/feritstar/evSarjRota)"
    private const val OSRM = "https://router.project-osrm.org/route/v1/driving/"
    private const val ELEVATION = "https://api.open-meteo.com/v1/elevation?"

    class Loaded(val route: Route, val avgSpeedKmh: Double, val fetchedAt: Long, val elevationNote: String?)

    private fun osrmFile(ctx: Context) = File(ctx.filesDir, "route_${AppData.route.id}_osrm.json")
    private fun elevFile(ctx: Context) = File(ctx.filesDir, "route_${AppData.route.id}_elev.json")

    /** Onbellekte rota varsa yukler; yoksa null. */
    fun loadCached(ctx: Context): Loaded? {
        val of = osrmFile(ctx)
        if (!of.exists()) return null
        return try {
            val ef = elevFile(ctx)
            build(of.readText(), if (ef.exists()) ef.readText() else null, of.lastModified())
        } catch (e: Exception) {
            null
        }
    }

    /** Agdan indirir, onbellege yazar. Hata durumunda istisna firlatir. */
    fun fetch(ctx: Context): Loaded {
        val base = AppData.route
        val coords = RouteBuilder.osrmCoordinates(RouteBuilder.waypointsOf(base))
        val osrmJson = httpGet("$OSRM$coords?overview=full&geometries=geojson&steps=false")
        val osrm = RouteBuilder.parseOsrm(osrmJson) // gecersizse burada durur, onbellege yazilmaz
        var elevJson: String? = null
        try {
            val samples = RouteBuilder.samplePoints(osrm, RouteBuilder.ELEVATION_SAMPLES)
            elevJson = httpGet(ELEVATION + RouteBuilder.openMeteoQuery(samples))
            RouteBuilder.parseOpenMeteoElevation(elevJson)
        } catch (e: Exception) {
            elevJson = null
        }
        osrmFile(ctx).writeText(osrmJson)
        if (elevJson != null) elevFile(ctx).writeText(elevJson) else elevFile(ctx).delete()
        return build(osrmJson, elevJson, System.currentTimeMillis())
    }

    private fun build(osrmJson: String, elevJson: String?, time: Long): Loaded {
        val base = AppData.route
        val osrm = RouteBuilder.parseOsrm(osrmJson)
        val n = RouteBuilder.ELEVATION_SAMPLES
        var note: String? = null
        val elev: DoubleArray = if (elevJson != null) {
            RouteBuilder.parseOpenMeteoElevation(elevJson)
        } else {
            // Rakim servisi yoksa gomulu rotanin (tahmini) rakimlarini kullan
            note = "Rakım servisine ulaşılamadı; tahmini rakım kullanıldı."
            RouteBuilder.samplePoints(osrm, n).map { p ->
                base.elevAt(base.project(p[0], p[1]).km)
            }.toDoubleArray()
        }
        val route = RouteBuilder.build(
            base.id + "-osrm", base.name, base.start().name, base.end().name, osrm, elev
        )
        return Loaded(route, osrm.avgSpeedKmh(), time, note)
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", USER_AGENT)
        c.setRequestProperty("Accept", "application/json")
        try {
            val code = c.responseCode
            if (code != 200) throw IllegalStateException("HTTP $code: $url")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
