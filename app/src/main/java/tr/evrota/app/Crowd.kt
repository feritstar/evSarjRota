package tr.evrota.app

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import tr.evrota.engine.EnergyModel
import tr.evrota.engine.Site

/**
 * Soket durumu bildirimleri (kullanicinin kendi gozlemleri): bos / sira var / arizali ve olculen bekleme.
 * Simdilik cihazda saklanir ve yalnizca bu kullanicinin planlarini etkiler. Diger kullanicilarla paylasim
 * icin sunucu gerekir; kayitlar "synced=false" ile tutulur, sunucu baglaninca gonderilebilir.
 */
class CrowdStore(private val prefs: SharedPreferences) {
    enum class Kind(val label: String) { FREE(L("Boş soket vardı")), QUEUE(L("Sıra vardı")), BROKEN(L("Arızalı / çalışmıyor")) }

    data class Report(
        val ts: Long, val siteName: String, val stationIds: List<String>, val lat: Double, val lon: Double,
        val kind: Kind, val queueCars: Int, val waitMin: Double?, val synced: Boolean = false
    )

    /** Compose yeniden cizimi icin surum sayaci. */
    var version by mutableIntStateOf(0)
        private set

    private fun load(): MutableList<Report> = try {
        val a = JSONArray(prefs.getString("crowdReports", "[]"))
        MutableList(a.length()) { i ->
            val o = a.getJSONObject(i)
            val ids = o.getJSONArray("ids")
            Report(o.getLong("ts"), o.getString("name"), List(ids.length()) { ids.getString(it) },
                o.optDouble("lat"), o.optDouble("lon"), Kind.valueOf(o.getString("kind")), o.optInt("cars", 0),
                if (o.has("wait")) o.getDouble("wait") else null, o.optBoolean("synced", false))
        }
    } catch (e: Exception) { mutableListOf() }

    private fun save(list: List<Report>) {
        val a = JSONArray()
        list.takeLast(300).forEach { r ->
            a.put(JSONObject().put("ts", r.ts).put("name", r.siteName).put("ids", JSONArray(r.stationIds))
                .put("lat", r.lat).put("lon", r.lon).put("kind", r.kind.name).put("cars", r.queueCars)
                .also { o -> r.waitMin?.let { o.put("wait", it) } }.put("synced", r.synced))
        }
        prefs.edit().putString("crowdReports", a.toString()).apply()
        version++
    }

    fun all(): List<Report> = load()

    fun add(r: Report) { val l = load(); l += r; save(l) }

    /** Olculen bekleme suresini kayda isle (ts ile bulunur). */
    fun setWait(ts: Long, waitMin: Double) {
        val l = load()
        val i = l.indexOfFirst { it.ts == ts }
        if (i >= 0) { l[i] = l[i].copy(waitMin = waitMin); save(l) }
    }

    fun pendingCount(): Int = load().count { !it.synced }

    /** Bu sitenin istasyonlari icin son 24 saatteki en yeni bildirim. */
    fun latestFor(site: Site, now: Long = System.currentTimeMillis()): Report? {
        val ids = site.stations.map { it.id }.toSet()
        return load().filter { now - it.ts < 24 * 3600_000L && it.stationIds.any { id -> id in ids } }.maxByOrNull { it.ts }
    }

    /**
     * Planlamaya eklenecek bekleme (Station.id -> dk). Sira bildirimi 3 saat icinde dogrusal azalir
     * (olculen bekleme ya da arac basina ~20 dk); arizali bildirimi 24 saat boyunca 120 dk (fiilen kacinilir).
     */
    fun waitByStation(now: Long): Map<String, Double> {
        val out = HashMap<String, Double>()
        for (r in load()) {
            val age = now - r.ts
            val w = when (r.kind) {
                Kind.QUEUE -> if (age < 3 * 3600_000L) minOf(60.0, r.waitMin ?: (r.queueCars.coerceAtLeast(1) * 20.0)) * (1 - age / (3 * 3600_000.0)) else 0.0
                Kind.BROKEN -> if (age < 24 * 3600_000L) 120.0 else 0.0
                Kind.FREE -> 0.0
            }
            if (w <= 0) continue
            r.stationIds.forEach { id -> out[id] = maxOf(out[id] ?: 0.0, w) }
        }
        return out
    }

    /** Bu sitede daha once olculen ortalama bekleme (dk) ve olcum sayisi. */
    fun measuredWait(site: Site): Pair<Double, Int>? {
        val ids = site.stations.map { it.id }.toSet()
        val w = load().filter { it.waitMin != null && it.stationIds.any { id -> id in ids } }.map { it.waitMin!! }
        return if (w.isEmpty()) null else w.average() to w.size
    }
}

private fun ago(ts: Long): String {
    val m = (System.currentTimeMillis() - ts) / 60000
    return if (m < 60) L("{0} dk önce", m) else L("{0} sa önce", m / 60)
}

/** Durak kartinda: kullanicinin bu istasyon icin son bildirimi ve olculen beklemesi. */
@Composable
fun CrowdHint(state: AppState, site: Site) {
    state.crowd.version
    val r = state.crowd.latestFor(site)
    val m = state.crowd.measuredWait(site)
    if (r == null && m == null) return
    val parts = listOfNotNull(
        r?.let { L("Bildirimin ({0}): {1}", ago(it.ts), it.kind.label) + (if (it.kind == CrowdStore.Kind.QUEUE && it.queueCars > 0) L(", {0} araç", it.queueCars) else "") },
        m?.let { L("ölçülen bekleme ort. {0} dk ({1} kez)", num(it.first), it.second) }
    )
    Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelMedium,
        color = if (r?.kind == CrowdStore.Kind.BROKEN) Tone.danger else MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Soket durumu sorusu: duraga varinca (yolculuk modu) ya da elle. */
@Composable
fun SocketReportDialog(state: AppState) {
    val a = Journey.askSocket ?: return
    var cars by remember(a) { mutableIntStateOf(1) }
    var queue by remember(a) { mutableStateOf(false) }
    fun report(kind: CrowdStore.Kind, wait: Double?) {
        val ts = System.currentTimeMillis()
        state.crowd.add(CrowdStore.Report(ts, a.site.name, a.site.stations.map { it.id }, a.site.lat, a.site.lon,
            kind, if (kind == CrowdStore.Kind.QUEUE) cars else 0, wait))
        Journey.onSocketReport(state, a, kind, ts)
        Journey.askSocket = null
    }
    AlertDialog(
        onDismissRequest = { },
        title = { Text(L("{0}: soket durumu?", prettyName(a.site.name))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("Bildirimin bu istasyon için sonraki planlarında bekleme tahminini düzeltir."),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { report(CrowdStore.Kind.FREE, if (a.arrivedAt > 0) maxOf(0.0, (System.currentTimeMillis() - a.arrivedAt) / 60000.0) else 0.0) },
                    modifier = Modifier.fillMaxWidth()) { Text(L("Boş soket var, şarja başladım")) }
                OutlinedButton(onClick = { queue = !queue }, modifier = Modifier.fillMaxWidth()) { Text(L("Sıra var")) }
                if (queue) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L("Önümde"))
                    listOf(1, 2, 3).forEach { n ->
                        FilterChip(selected = cars == n, onClick = { cars = n }, label = { Text(if (n == 3) L("3+ araç") else L("{0} araç", n)) })
                    }
                }
                if (queue) TextButton(onClick = { report(CrowdStore.Kind.QUEUE, null) }) { Text(L("Sırayı bildir"), fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = { report(CrowdStore.Kind.BROKEN, null) }, modifier = Modifier.fillMaxWidth()) {
                    Text(L("Arızalı / çalışmıyor"), color = Tone.danger)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { Journey.askSocket = null }) { Text(L("Atla")) } }
    )
}

/** Sirada bekleyen kullanici icin: sarja baslayinca bekleme suresini kaydeder. */
@Composable
fun QueueBar(state: AppState) {
    val q = Journey.queue ?: return
    Row(
        Modifier.fillMaxWidth().background(Tone.warnBg).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(L("Sıradasın: {0}", prettyName(q.siteName)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(L("Şarja başlayınca dokun; bekleme süren ölçülür."), style = MaterialTheme.typography.labelSmall)
        }
        TextButton(onClick = { Journey.queueStarted(state) }) { Text(L("Şarja başladım"), fontWeight = FontWeight.Bold) }
    }
}

/** Ayarlar/sonuc ekrani icin konfor ozeti. */
fun climateSummary(c: EnergyModel.Climate): String {
    val cabin = when (c.cabin) { 0 -> L("klima/kalorifer kapalı"); 1 -> L("klima/kalorifer eko"); else -> L("klima/kalorifer normal") }
    val seats = when (c.seatHeaters) { 0 -> null; 1 -> L("sürücü koltuğu ısıtma"); else -> L("iki koltuk ısıtma") }
    val hp = when (c.heatPump) { 1 -> L("ısı pompası var"); 2 -> L("ısı pompası yok"); else -> L("ısı pompası bilinmiyor") }
    return listOfNotNull(cabin, seats, if (c.steeringHeater) L("direksiyon ısıtma") else null, hp).joinToString(", ") +
        L(". İlk 30-40 dk yüksek kademe, sonra oda sıcaklığı/orta kademe. Koltuk/direksiyon ısıtma yalnızca 15 °C altında sayılır.")
}
