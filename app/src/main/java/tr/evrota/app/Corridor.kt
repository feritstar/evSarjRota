package tr.evrota.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.evrota.engine.FreeDrive
import tr.evrota.engine.Route
import tr.evrota.engine.Site
import tr.evrota.engine.Station

/*
 * 0.55: rota koridoru. Rotaya 5 km'den yakin TUM DC istasyonlar haritada ve listede (planlamanin
 * guc esigi, isletmeci tercihi ve seyreltmesi uygulanmaz). Istasyon ayrintisi: isletmeci, DC soket
 * gucleri, ayni yerdeki AC soketleri, dinlenme tesisi / akaryakit bilgisi.
 */

/** Rota ve istasyon listesi degismedikce koridor bir kez hesaplanir. */
object CorridorCache {
    private var route: Route? = null
    private var stations: List<Station>? = null
    private var sites: List<Site> = emptyList()

    fun of(r: Route, st: List<Station>): List<Site> {
        if (r !== route || st !== stations) {
            sites = Site.corridor(r, st, Site.CORRIDOR_KM)
            route = r; stations = st
        }
        return sites
    }
}

/** "zes" → "ZES", "astor şarj" → "Astor şarj"; zaten duzgun adlar korunur. */
fun opName(s: String?): String {
    val t = s?.trim().orEmpty()
    if (t.isEmpty() || t == "?") return L("bilinmeyen işletmeci")
    if (t == t.lowercase(TR) && t.length <= 4) return t.uppercase(TR)
    if (t == t.lowercase(TR)) return t.replaceFirstChar { it.titlecase(TR) }
    return prettyName(t)
}

/** "2×180 + 1×60 kW": guclere gore gruplanmis DC soketler. */
fun dcMix(st: Station): String {
    val kws = st.dcKws
    if (kws == null || kws.isEmpty()) {
        val k = if (st.kwEstimated) L("~{0}", num(st.kw)) else num(st.kw)
        return L("{0}×{1} kW", st.sockets, k)
    }
    val groups = LinkedHashMap<Long, Int>()
    for (k in kws) groups[Math.round(k)] = (groups[Math.round(k)] ?: 0) + 1
    return groups.entries.joinToString(" + ") { "${it.value}×${it.key}" } + " kW"
}

/** "DC 2×180 + 1×60 kW · AC 2×22 kW" */
fun socketSummary(st: Station): String {
    val dc = (if (st.connectors.contains("CHAdeMO") && !st.isCcs()) "CHAdeMO " else "DC ") + dcMix(st)
    if (st.acSockets <= 0) return dc
    val ac = if (st.acKw.isNaN()) L("AC {0} soket", st.acSockets) else L("AC {0}×{1} kW", st.acSockets, num(st.acKw))
    return "$dc · $ac"
}

/** Konum turu (dinlenme tesisi, akaryakit...) bas harfi buyuk; bilinmiyorsa null. */
fun placeLabel(s: Site): String? = s.placeKind().takeIf { it.isNotBlank() }?.replaceFirstChar { it.titlecase(TR) }

/** Harita balonu icin istasyon ayrintisi (satirlar <br> ile). */
fun siteDetailHtml(s: Site): String {
    val lines = ArrayList<String>()
    placeLabel(s)?.let { lines.add(it) }
    if (s.lateralKm > 0.3) lines.add(String.format(TR, L("Rotadan %.1f km"), s.lateralKm))
    val shown = s.stations.take(6)
    for (st in shown) lines.add(opName(st.operator) + " · " + socketSummary(st))
    if (s.stations.size > shown.size) lines.add(L("+{0} istasyon daha", s.stations.size - shown.size))
    return lines.joinToString(L("<br>"))
}

private const val GREEN = 0xFF2E9E6A.toInt()
private const val GREY = 0xFF9E9E9E.toInt()
private const val ORANGE = 0xFFE08A00.toInt()
private const val SLATE = 0xFF5C7C8A.toInt()

/** Serbest surus: koridordaki istasyonlar, varisa gore renkli (yesil ulasilir, gri yetmez, turuncu son guvenli). */
fun corridorPins(along: List<FreeDrive.Ahead>, lastSafe: Site?): List<MapPin> {
    val safeIds = lastSafe?.stations?.map { it.id }?.toSet() ?: emptySet()
    return along.map { a ->
        val s = a.site
        val color = when {
            !a.reachable -> GREY
            s.stations.any { it.id in safeIds } -> ORANGE
            else -> GREEN
        }
        MapPin(s.lat, s.lon, s.stations.size, color, prettyName(s.name), a.distKm, s.maxKw(), siteDetailHtml(s))
    }
}

/** Planli surus/plan haritasi: duraklar disindaki koridor istasyonlari (bos daire: duraklarin dolu yesilinden ayrilsin). */
fun corridorPinsFrom(sites: List<Site>, fromKm: Double, skip: Set<String>): List<MapPin> =
    sites.filter { it.routeKm >= fromKm - 0.3 && it.stations.none { st -> st.id in skip } }.map { s ->
        MapPin(s.lat, s.lon, s.stations.size, SLATE, prettyName(s.name), maxOf(0.0, s.routeKm - fromKm), s.maxKw(), siteDetailHtml(s), hollow = true)
    }

/** Koridor listesindeki satir: rota km'si, ad, konum turu, isletmeci ve soket ayrintisi. */
@Composable
fun CorridorRow(s: Site, km: Double, isStop: Boolean, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(rc(12))
            .background(if (isStop) Tone.okBg else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(num(km), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, fontFamily = NumFont, maxLines = 1)
            Text("km", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(prettyName(s.name), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (isStop) Text(L("Durak"), style = MaterialTheme.typography.labelSmall, color = Tone.success, fontWeight = FontWeight.Bold)
            }
            val where = listOfNotNull(placeLabel(s), if (s.lateralKm > 0.3) String.format(TR, L("rotadan %.1f km"), s.lateralKm) else null)
            if (where.isNotEmpty()) Text(where.joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            s.stations.take(4).forEach { st ->
                Text(opName(st.operator) + " · " + socketSummary(st), style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (s.stations.size > 4) Text(L("+{0} istasyon daha", s.stations.size - 4), style = MaterialTheme.typography.labelSmall, color = muted)
        }
    }
}

/** Liste basligi: kac istasyon, hangi genislikte. */
@Composable
fun CorridorHeader(count: Int, stations: Int) {
    Text(
        L("Rotaya {0} km'den yakın {1} nokta · {2} istasyon", num(Site.CORRIDOR_KM), count, stations),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).padding(vertical = 2.dp)
    )
}
