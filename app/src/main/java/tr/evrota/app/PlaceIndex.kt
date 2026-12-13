package tr.evrota.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Yerel yer adi dizini (OSM: il, ilce, semt/mahalle, koy). Arama servisine ihtiyac duymadan, yazarken aninda sonuc verir.
 * Kaynak sirasi: haftalik indirilen dosya → uygulamaya gomulu kopya. ODbL, (c) OpenStreetMap katkicilari.
 */
object PlaceIndex {
    private const val URL_PLACES = "https://raw.githubusercontent.com/feritstar/evSarjRota/main/data/osm/places_tr.json"
    private const val REFRESH_MS = 7L * 24 * 60 * 60 * 1000

    private class Entry(val name: String, val key: String, val kind: Int, val lat: Double, val lon: Double, val il: String)

    @Volatile private var entries: List<Entry>? = null

    private val KIND_LABEL = arrayOf(L("İl merkezi"), L("İlçe"), L("Semt / mahalle"), L("Köy"))

    fun fold(s: String): String = s.lowercase(TR)
        .replace('ş', 's').replace('ı', 'i').replace('ç', 'c').replace('ğ', 'g').replace('ö', 'o').replace('ü', 'u')
        .replace('â', 'a').replace('î', 'i').replace('û', 'u')
        .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private fun parse(text: String): List<Entry> {
        val o = JSONObject(text)
        val ils = o.getJSONArray("il")
        val p = o.getJSONArray("p")
        val out = ArrayList<Entry>(p.length())
        for (i in 0 until p.length()) {
            val a = p.getJSONArray(i)
            val name = a.getString(0)
            out += Entry(name, fold(name), a.getInt(1), a.getDouble(2), a.getDouble(3), ils.optString(a.getInt(4), ""))
        }
        return out
    }

    /** Dizini yukler (gerekirse indirir). Hata olursa bos liste; arama ag servisine kalir. */
    fun ensure(ctx: Context) {
        if (entries != null) return
        val f = File(ctx.filesDir, "osm_places_tr.json")
        val fresh = f.exists() && System.currentTimeMillis() - f.lastModified() < REFRESH_MS
        if (!fresh) try {
            val c = URL(URL_PLACES).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "Rota2Go/0.14 (github.com/feritstar/evSarjRota)")
            try {
                if (c.responseCode == 200) {
                    val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val parsed = parse(text)
                    if (parsed.size > 1000) {
                        val tmp = File(ctx.filesDir, "osm_places_tr.tmp"); tmp.writeText(text); tmp.renameTo(f)
                        entries = parsed
                        return
                    }
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { /* onbellek / gomulu kopya */ }
        if (f.exists()) try { entries = parse(f.readText()); return } catch (e: Exception) {}
        try { entries = parse(ctx.assets.open("places_tr.json").bufferedReader(Charsets.UTF_8).use { it.readText() }) } catch (e: Exception) { entries = emptyList() }
    }

    fun ready(): Boolean = !entries.isNullOrEmpty()

    /** Ad ile arama: tam eslesme > baslangic > kelime baslangici; il merkezi ve ilceler once. */
    fun search(query: String, limit: Int = 8): List<Place> {
        val list = entries ?: return emptyList()
        val q = fold(query)
        if (q.length < 2) return emptyList()
        val scored = ArrayList<Pair<Int, Entry>>()
        for (e in list) {
            val score = when {
                e.key == q -> 0
                e.key.startsWith(q) -> 10
                e.key.contains(" ${q}") -> 20
                else -> continue
            } + e.kind * 3
            scored += score to e
        }
        return scored.sortedWith(compareBy({ it.first }, { it.second.name.length })).take(limit).map { (_, e) ->
            val detail = listOf(KIND_LABEL.getOrElse(e.kind) { "" }, e.il.takeIf { it.isNotBlank() && it != e.name }).filterNotNull().joinToString(" · ")
            Place(e.name, detail, e.lat, e.lon)
        }
    }
}
