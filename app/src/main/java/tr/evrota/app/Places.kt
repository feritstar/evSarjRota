package tr.evrota.app

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import tr.evrota.engine.Route

/** Kullanicinin sectigi bir yer. */
data class Place(val name: String, val detail: String, val lat: Double, val lon: Double) {
    fun label(): String = if (detail.isBlank()) name else "${name}, ${detail}"
    fun toPoint(): Route.Point = Route.Point(name, lat, lon, 0.0)

    fun toJson(): JSONObject = JSONObject().put("n", name).put("d", detail).put("la", lat).put("lo", lon)

    companion object {
        fun fromJson(o: JSONObject) = Place(o.optString("n"), o.optString("d"), o.getDouble("la"), o.getDouble("lo"))
        fun listToJson(l: List<Place>): String = JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()
        fun listFromJson(s: String?): List<Place> = try {
            val a = JSONArray(s ?: "[]")
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        } catch (e: Exception) { emptyList() }
        fun fromJsonOrNull(s: String?): Place? = try { if (s.isNullOrBlank()) null else fromJson(JSONObject(s)) } catch (e: Exception) { null }
    }
}

/** Ornek yolculuk: Ankara → (Sivrihisar, Afyon, Burdur) → Avsallar. */
object DefaultTrip {
    val origin = Place(L("Ankara"), L("Kızılay"), 39.9208, 32.8541)
    val vias = listOf(
        Place(L("Sivrihisar"), L("Eskişehir"), 39.4449, 31.5686),
        Place(L("Afyonkarahisar"), L("Merkez"), 38.7600, 30.5400),
        Place(L("Burdur"), L("Merkez"), 37.7200, 30.2900)
    )
    val destination = Place(L("Avsallar"), L("Alanya, Antalya"), 36.6200, 31.7650)
    val points: List<Place> get() = listOf(origin) + vias + listOf(destination)
}

/**
 * Yer arama: Photon (komoot, OpenStreetMap verisi). Yazarken arama icin tasarlanmis; adil kullanim icin
 * arama yalnizca kullanici yazmayi biraktiginda ve en az 3 harfle yapilir. Sonuclar Turkiye ile sinirlanir.
 */
object Geocoder {
    private const val URL_BASE = "https://photon.komoot.io/api/"
    private const val USER_AGENT = "EVRota/0.5 (hobi projesi; github.com/feritstar/evSarjRota)"

    /** Photon (yazarken kullanilabilir). Kisa zaman asimi: servis yanit vermezse hizla yedege gecilir. */
    fun search(query: String, biasLat: Double? = null, biasLon: Double? = null): List<Place> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        var url = "${URL_BASE}?q=${q}&limit=8&bbox=25.5,35.5,45.0,42.5"
        if (biasLat != null && biasLon != null) url += String.format(Locale.US, "&lat=%.4f&lon=%.4f", biasLat, biasLon)
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 6000
        c.setRequestProperty("User-Agent", USER_AGENT)
        try {
            if (c.responseCode != 200) throw IllegalStateException(L("Arama servisi HTTP {0}", c.responseCode))
            val text = c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parse(text)
        } finally {
            c.disconnect()
        }
    }

    @Volatile private var lastNominatimMs = 0L

    /**
     * Nominatim (OSM) adres aramasi. Kullanim kurali geregi yazarken degil, yalnizca kullanici "Ara" deyince
     * ve saniyede en fazla bir istek.
     */
    fun searchAddress(query: String): List<Place> {
        val wait = 1100 - (System.currentTimeMillis() - lastNominatimMs)
        if (wait > 0) Thread.sleep(wait)
        lastNominatimMs = System.currentTimeMillis()
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?q=${q}&format=jsonv2&countrycodes=tr&limit=8&accept-language=tr&addressdetails=1"
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 12000
        c.setRequestProperty("User-Agent", "Rota2Go/0.14 (hobi projesi; github.com/feritstar/evSarjRota)")
        try {
            if (c.responseCode != 200) throw IllegalStateException(L("Adres servisi HTTP {0}", c.responseCode))
            val arr = org.json.JSONArray(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val out = mutableListOf<Place>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val a = o.optJSONObject("address")
                val name = o.optString("name").ifBlank { o.optString("display_name").substringBefore(",") }
                val detail = listOf("suburb", "town", "county", "city", "province", "state")
                    .mapNotNull { a?.optString(it)?.takeIf { v -> v.isNotBlank() && v != name } }.distinct().take(3).joinToString(", ")
                val lat = o.optString("lat").toDoubleOrNull() ?: continue
                val lon = o.optString("lon").toDoubleOrNull() ?: continue
                val p = Place(name, detail, lat, lon)
                if (out.none { it.label() == p.label() }) out += p
            }
            return out
        } finally {
            c.disconnect()
        }
    }

    /** Nominatim ters arama: haritadan secilen noktaya ad (yoksa null). Saniyede en fazla bir istek. */
    fun reverse(lat: Double, lon: Double): Place? {
        val wait = 1100 - (System.currentTimeMillis() - lastNominatimMs)
        if (wait > 0) Thread.sleep(wait)
        lastNominatimMs = System.currentTimeMillis()
        val url = String.format(Locale.US, "https://nominatim.openstreetmap.org/reverse?lat=%.6f&lon=%.6f&format=jsonv2&zoom=18&accept-language=tr&addressdetails=1", lat, lon)
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Rota2Go/0.47 (hobi projesi; github.com/feritstar/evSarjRota)")
        return try {
            if (c.responseCode != 200) return null
            val o = JSONObject(c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val a = o.optJSONObject("address")
            val road = listOf(a?.optString("road").orEmpty(), a?.optString("house_number").orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
            val name = o.optString("name").ifBlank { road }.ifBlank { o.optString("display_name").substringBefore(",") }
            if (name.isBlank()) return null
            val detail = listOf("suburb", "town", "county", "city", "province")
                .mapNotNull { a?.optString(it)?.takeIf { v -> v.isNotBlank() && v != name } }.distinct().take(2).joinToString(", ")
            Place(name, detail, lat, lon)
        } catch (e: Exception) { null } finally { c.disconnect() }
    }

    fun parse(text: String): List<Place> {
        val feats = JSONObject(text).optJSONArray("features") ?: return emptyList()
        val out = mutableListOf<Place>()
        for (i in 0 until feats.length()) {
            val f = feats.getJSONObject(i)
            val p = f.optJSONObject("properties") ?: continue
            val cc = p.optString("countrycode")
            if (cc.isNotEmpty() && !cc.equals("TR", ignoreCase = true)) continue
            val coords = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
            val lon = coords.optDouble(0, Double.NaN)
            val lat = coords.optDouble(1, Double.NaN)
            if (lat.isNaN() || lon.isNaN()) continue
            val street = listOf(p.optString("street"), p.optString("housenumber")).filter { it.isNotBlank() }.joinToString(" ")
            val name = p.optString("name").ifBlank { street }.ifBlank { p.optString("city") }
            if (name.isBlank()) continue
            val detail = listOf(
                if (p.optString("name").isNotBlank()) street else "",
                p.optString("district"), p.optString("city"), p.optString("county"), p.optString("state")
            ).filter { it.isNotBlank() && it != name }.distinct().take(3).joinToString(", ")
            val place = Place(name, detail, lat, lon)
            if (out.none { it.label() == place.label() }) out.add(place)
        }
        return out
    }
}
