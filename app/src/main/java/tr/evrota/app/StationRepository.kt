package tr.evrota.app

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import tr.evrota.engine.DataLoader
import tr.evrota.engine.MiniJson
import tr.evrota.engine.Station

/**
 * Turkiye geneli DC istasyon verisi. Kaynak EPDK; repodaki gece gorevi tarafindan uretilen dosya indirilir
 * (telefon EPDK'ya dogrudan baglanmaz). Indirilemezse onbellek, o da yoksa uygulamaya gomulu koridor verisi kullanilir.
 */
object StationRepository {
    private const val BASE = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/epdk/"
    private const val USER_AGENT = "EVRota/0.5 (hobi projesi; github.com/feritstar/evSarjRota)"
    /** Onbellek bundan eskiyse yenilemeyi dene (ms). */
    const val REFRESH_AFTER_MS = 20L * 60 * 60 * 1000

    class Loaded(val stations: List<Station>, val generatedAt: String?, val fetchedAt: Long, val count: Int)

    private fun file(ctx: Context) = File(ctx.filesDir, "epdk_stations_dc.json")

    fun loadCached(ctx: Context): Loaded? {
        val f = file(ctx)
        if (!f.exists()) return null
        return try { parse(f.readText(), f.lastModified()) } catch (e: Exception) { null }
    }

    fun cacheAgeMs(ctx: Context): Long? = file(ctx).takeIf { it.exists() }?.let { System.currentTimeMillis() - it.lastModified() }

    /** Indirir, dogrular, onbellege yazar. Hata durumunda istisna firlatir (onbellek bozulmaz). */
    fun fetch(ctx: Context): Loaded {
        val text = httpGet(BASE + "stations_dc.json")
        val loaded = parse(text, System.currentTimeMillis())
        if (loaded.count < 1000) throw IllegalStateException("Şüpheli veri: yalnızca ${loaded.count} istasyon")
        val tmp = File(ctx.filesDir, "epdk_stations_dc.tmp")
        tmp.writeText(text)
        tmp.renameTo(file(ctx))
        return loaded
    }

    private fun parse(text: String, time: Long): Loaded {
        val stations = DataLoader.stations(text)
        val root = MiniJson.obj(MiniJson.parse(text))
        return Loaded(stations, MiniJson.str(root, "generatedAt", null), time, stations.size)
    }

    private fun httpGet(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.setRequestProperty("User-Agent", USER_AGENT)
        try {
            val code = c.responseCode
            if (code == 404) throw IllegalStateException("EPDK verisi henüz yayınlanmamış (404)")
            if (code != 200) throw IllegalStateException("HTTP $code")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
