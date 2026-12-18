package tr.evrota.app

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import tr.evrota.engine.DataLoader
import tr.evrota.engine.MiniJson
import tr.evrota.engine.PoiIndex
import tr.evrota.engine.Station

/**
 * Turkiye geneli DC istasyon verisi. Kaynak EPDK; repodaki gece gorevi tarafindan uretilen dosya indirilir
 * (telefon EPDK'ya dogrudan baglanmaz). Indirilemezse onbellek, o da yoksa uygulamaya gomulu koridor verisi kullanilir.
 */
object StationRepository {
    private const val BASE = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/epdk/"
    private const val POI_URL = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/osm/poi_tr.json"
    private const val USER_AGENT = "Rota2Go/0.9 (hobi projesi; github.com/feritstar/evSarjRota)"
    /** OSM noktalari yavas degisir: haftalik yenileme yeter. */
    private const val POI_REFRESH_MS = 7L * 24 * 60 * 60 * 1000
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
        if (loaded.count < 1000) throw IllegalStateException(L("Şüpheli veri: yalnızca {0} istasyon", loaded.count))
        val tmp = File(ctx.filesDir, "epdk_stations_dc.tmp")
        tmp.writeText(text)
        tmp.renameTo(file(ctx))
        return loaded
    }

    private fun poiFile(ctx: Context) = File(ctx.filesDir, "osm_poi_tr.json")

    /** Dinlenme tesisi / akaryakit / sehir merkezi dizini. Gerekirse indirir; hic yoksa null. */
    fun poi(ctx: Context, allowNetwork: Boolean): PoiIndex? {
        val f = poiFile(ctx)
        val stale = !f.exists() || System.currentTimeMillis() - f.lastModified() > POI_REFRESH_MS
        if (allowNetwork && stale) {
            try {
                val text = httpGet(POI_URL)
                val idx = PoiIndex(text)
                if (idx.count > 1000) {
                    val tmp = File(ctx.filesDir, "osm_poi_tr.tmp")
                    tmp.writeText(text)
                    tmp.renameTo(f)
                    return idx
                }
            } catch (e: Exception) {
                // ag yok ya da dosya henuz yayinlanmadi: onbellekle devam
            }
        }
        return if (f.exists()) try { PoiIndex(f.readText()) } catch (e: Exception) { null } else null
    }

    private const val PRICES_URL = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/prices/operators.json"
    private const val PRICES_REFRESH_MS = 12L * 60 * 60 * 1000
    private fun pricesFile(ctx: Context) = File(ctx.filesDir, "prices_operators.json")

    /** Isletmeci fiyat tablosu: repodan (12 saatte bir), yoksa onbellek, o da yoksa uygulamaya gomulu tablo. */
    fun prices(ctx: Context, allowNetwork: Boolean, force: Boolean = false): tr.evrota.engine.Prices {
        val f = pricesFile(ctx)
        val stale = force || !f.exists() || System.currentTimeMillis() - f.lastModified() > PRICES_REFRESH_MS
        if (allowNetwork && stale) {
            try {
                val text = httpGet(PRICES_URL)
                val pr = tr.evrota.engine.Prices(text)
                if (pr.entries.size >= 10) {
                    val tmp = File(ctx.filesDir, "prices_operators.tmp")
                    tmp.writeText(text)
                    tmp.renameTo(f)
                    return pr
                }
            } catch (e: Exception) { /* onbellek / gomulu tabloyla devam */ }
        }
        if (f.exists()) try { return tr.evrota.engine.Prices(f.readText()) } catch (e: Exception) {}
        return tr.evrota.engine.Prices.embedded()
    }

    private const val CAMPAIGNS_URL = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/campaigns/campaigns.json"
    private const val CAMPAIGNS_REFRESH_MS = 6L * 60 * 60 * 1000
    private fun campaignsFile(ctx: Context) = File(ctx.filesDir, "campaigns.json")

    /** Sarj kampanyalari: repodan (6 saatte bir), yoksa onbellek, o da yoksa gomulu kopya. */
    fun campaigns(ctx: Context, allowNetwork: Boolean): tr.evrota.engine.Campaigns {
        val f = campaignsFile(ctx)
        val stale = !f.exists() || System.currentTimeMillis() - f.lastModified() > CAMPAIGNS_REFRESH_MS
        if (allowNetwork && stale) {
            try {
                val text = httpGet(CAMPAIGNS_URL)
                val c = tr.evrota.engine.Campaigns(text)
                if (c.updated != null) {
                    val tmp = File(ctx.filesDir, "campaigns.tmp")
                    tmp.writeText(text); tmp.renameTo(f)
                    return c
                }
            } catch (e: Exception) { /* onbellek / gomulu */ }
        }
        if (f.exists()) try { return tr.evrota.engine.Campaigns(f.readText()) } catch (e: Exception) {}
        return tr.evrota.engine.Campaigns.embedded()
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
            if (code == 404) throw IllegalStateException(L("EPDK verisi henüz yayınlanmamış (404)"))
            if (code != 200) throw IllegalStateException("HTTP ${code}")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
