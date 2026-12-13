package tr.evrota.app

import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import tr.evrota.engine.MiniJson
import tr.evrota.engine.Route

/**
 * Yolculuk gunu hava tahmini (Open-Meteo, anahtarsiz, CC BY 4.0). Rota boyunca 5 noktada, aracin o noktadan
 * gececegi saatteki sicaklik alinir; ortalamasi tuketim modelinde mevsim varsayilani yerine kullanilir.
 */
object Weather {
    private const val URL_BASE = "https://api.open-meteo.com/v1/forecast?"
    private const val MAX_DAYS_AHEAD = 15
    private const val SAMPLES = 5

    class Forecast(val meanC: Double, val minC: Double, val maxC: Double)

    /** Tahmin ufku disinda ya da hata durumunda null. */
    fun forRoute(route: Route, departMs: Long, avgSpeedKmh: Double): Forecast? {
        val now = System.currentTimeMillis()
        if (departMs > now + MAX_DAYS_AHEAD * 86_400_000L || departMs < now - 3 * 3_600_000L) return null
        val total = route.totalKm()
        val pts = (0 until SAMPLES).map { i -> total * i / (SAMPLES - 1) }
        val lat = pts.map { route.latLonAt(it)[0] }
        val lon = pts.map { route.latLonAt(it)[1] }
        val eta = pts.map { departMs + (it / avgSpeedKmh * 3_600_000).toLong() }
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val start = day.format(Date(eta.first()))
        val end = day.format(Date(eta.last()))
        val url = URL_BASE + L("latitude=") + lat.joinToString(",") { String.format(Locale.US, "%.3f", it) } +
            "&longitude=" + lon.joinToString(",") { String.format(Locale.US, "%.3f", it) } +
            "&hourly=temperature_2m&timezone=GMT&start_date=${start}&end_date=${end}"
        return try {
            val root = MiniJson.parse(httpGet(url))
            val locs: List<Any?> = if (root is List<*>) root else listOf(root)
            val hourFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            val temps = locs.mapIndexedNotNull { i, o ->
                val hourly = MiniJson.obj(o)["hourly"] ?: return@mapIndexedNotNull null
                val h = MiniJson.obj(hourly)
                val times = MiniJson.arr(h["time"]).map { hourFmt.parse(it as String)!!.time }
                val vals = MiniJson.arr(h["temperature_2m"])
                val target = eta[minOf(i, eta.size - 1)]
                val idx = times.indices.minByOrNull { kotlin.math.abs(times[it] - target) } ?: return@mapIndexedNotNull null
                (vals[idx] as? Number)?.toDouble()
            }
            if (temps.isEmpty()) null else Forecast(temps.average(), temps.min(), temps.max())
        } catch (e: Exception) {
            null
        }
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "Rota2Go/0.9 (github.com/feritstar/evSarjRota)")
        try {
            if (c.responseCode != 200) throw IllegalStateException("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
