package tr.evrota.app

import org.json.JSONArray
import org.json.JSONObject

/** Ana sayfadaki gecmis yolculuk kaydi. Plan saklanmaz; dokununca guncel veriyle yeniden planlanir. */
data class TripRecord(
    val key: String,
    val gpsStart: Boolean,
    val points: List<Place>,
    val vehicleId: String,
    val vehicleName: String,
    val departureMs: Long?,
    val plannedAt: Long,
    val feasible: Boolean,
    val stops: Int,
    val totalMin: Double,
    val km: Double,
    val pinned: Boolean,
) {
    val title: String get() = (if (gpsStart) L("Konumum") else points.first().name) + " → " + points.last().name
    val viaText: String? get() = points.subList(1, points.size - 1).takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name }

    fun toJson(): JSONObject = JSONObject()
        .put("k", key).put("g", gpsStart).put("p", JSONArray(Place.listToJson(points)))
        .put("v", vehicleId).put("vn", vehicleName).put("d", departureMs ?: 0L).put("t", plannedAt)
        .put("f", feasible).put("s", stops).put("m", totalMin).put("km", km).put("pin", pinned)

    companion object {
        const val MAX = 20

        fun fromJson(o: JSONObject) = TripRecord(
            o.getString("k"), o.optBoolean("g"), Place.listFromJson(o.getJSONArray("p").toString()),
            o.optString("v"), o.optString("vn"), o.optLong("d").takeIf { it > 0 }, o.optLong("t"),
            o.optBoolean("f", true), o.optInt("s"), o.optDouble("m", 0.0), o.optDouble("km", 0.0), o.optBoolean("pin"),
        )

        fun listFromJson(s: String): List<TripRecord> = try {
            val a = JSONArray(s)
            (0 until a.length()).mapNotNull { i -> try { fromJson(a.getJSONObject(i)) } catch (e: Exception) { null } }
        } catch (e: Exception) {
            emptyList()
        }

        fun listToJson(l: List<TripRecord>): String = JSONArray().apply { l.forEach { put(it.toJson()) } }.toString()

        /** Sabitlenenler ustte, sonra en yeni plan. Ayni yolculuk (anahtar + GPS) tek kayit. */
        fun sorted(l: List<TripRecord>) = l.sortedWith(compareByDescending<TripRecord> { it.pinned }.thenByDescending { it.plannedAt })
    }
}
