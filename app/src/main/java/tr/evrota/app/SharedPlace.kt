package tr.evrota.app

import android.content.Context
import android.content.Intent
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import tr.evrota.engine.SharedLink

/**
 * Baska uygulamadan (Google Haritalar "Paylas", geo: baglantisi) gelen konum: varis noktasi yapilir,
 * kalkis "Konumum" olur ve plan ekrani acilir. Arama (OSM) firmayi bulamadiginda pratik yol.
 */
object SharedPlace {
    /** Paylasim metninden yer; agda (kisa baglanti, adres) calisir. Bulunamazsa null. */
    fun resolve(text: String): Place? {
        var s = SharedLink.parse(text) ?: return null
        var name = s.name
        // Kisa baglanti: yonlendirmeleri tek tek izle, her adimda koordinat ara
        var url = s.shortUrl
        var hops = 0
        while (!s.hasCoords() && url != null && hops < 6) {
            val next = redirect(url) ?: break
            hops++
            val n = SharedLink.parse(next) ?: break
            if (name == null) name = n.name
            s = n
            url = if (n.hasCoords()) null else next
        }
        if (s.hasCoords()) return Place(name ?: L("Paylaşılan konum"), coordText(s.lat, s.lon), s.lat, s.lon)
        val q = s.query ?: name ?: return null
        val r = try { Geocoder.searchAddress(q).firstOrNull() } catch (e: Exception) { null } ?: return null
        return Place(name ?: r.name, r.detail, r.lat, r.lon)
    }

    fun coordText(lat: Double, lon: Double) = String.format(java.util.Locale.ROOT, "%.5f, %.5f", lat, lon)

    private fun redirect(u: String): String? {
        val c = URL(u).openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 6000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Rota2Go")
        return try {
            val code = c.responseCode
            if (code in 300..399) c.getHeaderField("Location")?.let { if (it.startsWith("/")) URL(URL(u), it).toString() else it }
            else null
        } catch (e: Exception) { null } finally { c.disconnect() }
    }

    /** Etkinlige gelen paylasim/geo niyeti; ele alindiysa true. */
    fun handle(ctx: Context, state: AppState, i: Intent?): Boolean {
        if (i == null) return false
        val text = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getStringExtra(Intent.EXTRA_TEXT))
                .distinct().joinToString("\n").ifBlank { null }
            Intent.ACTION_VIEW -> i.data?.toString()?.takeIf { it.startsWith("geo:") }
            else -> null
        } ?: return false
        if (Journey.active) {
            Toast.makeText(ctx, L("Yolculuk sürerken yeni hedef ayarlanamaz; önce yolculuğu bitir."), Toast.LENGTH_LONG).show()
            return true
        }
        Toast.makeText(ctx, L("Paylaşılan konum alınıyor…"), Toast.LENGTH_SHORT).show()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            val p = try { resolve(text) } catch (e: Exception) { null }
            main.post {
                if (p == null) {
                    Toast.makeText(ctx, L("Paylaşılan bağlantıda konum bulunamadı."), Toast.LENGTH_LONG).show()
                } else {
                    state.rememberPlace(p)
                    state.destination = p
                    if (state.origin == null || state.originGps || hasLocationPermission(ctx)) state.originGps = true
                    state.result = null
                    state.screen = Screen.PLAN
                    state.routeMessage = L("Varış: {0} (paylaşılan konum)", p.name)
                }
            }
        }.start()
        return true
    }
}
