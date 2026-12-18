@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tr.evrota.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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

    @Synchronized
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

/*
 * Isaret renkleri (0.58): gidis yonune gore belirgin ayrim.
 *  yesil: gittigin yonde (ya da planin duragi), mor: karsi yakada, mavi: yoldan uzak / taraf belirsiz,
 *  turuncu: son guvenli istasyon (serbest), gri: sarj yetmez (serbest).
 * Planli rotada duraklar dolu daire, digerleri ayni renklerde bos (halka) daire.
 */
const val PIN_SAME = 0xFF2E9E6A.toInt()
const val PIN_OPPOSITE = 0xFFB25BD9.toInt()
const val PIN_OFF = 0xFF4F86C6.toInt()
const val PIN_SAFE = 0xFFE08A00.toInt()
const val PIN_SHORT = 0xFF9E9E9E.toInt()

fun sideColor(s: Site): Int = when (s.side()) {
    Site.Side.SAME -> PIN_SAME
    Site.Side.OPPOSITE -> PIN_OPPOSITE
    // Yolun tam ustundeki (20 m icinde) istasyon iki yonden de ulasilir: yesil
    else -> if (s.sideSign == 0 && s.lateralKm <= Site.SIDE_KM) PIN_SAME else PIN_OFF
}

/** Sade harita: yalniz yesiller (gittigin yonde / duraklar) ve son guvenli istasyon; showAll ile hepsi. */
fun keepOnMap(p: MapPin, showAll: Boolean): Boolean = showAll || p.color == PIN_SAME || p.color == PIN_SAFE

/** Serbest surus isareti rengi (telefon ve arac ayni kurali kullanir). */
fun aheadColor(a: FreeDrive.Ahead, safeIds: Set<String>): Int = when {
    !a.reachable -> PIN_SHORT
    a.site.stations.any { it.id in safeIds } -> PIN_SAFE
    else -> sideColor(a.site)
}

/** Serbest surus: koridordaki istasyonlar, varisa gore renkli (yesil ulasilir, gri yetmez, turuncu son guvenli). */
fun corridorPins(along: List<FreeDrive.Ahead>, lastSafe: Site?): List<MapPin> {
    val safeIds = lastSafe?.stations?.map { it.id }?.toSet() ?: emptySet()
    return along.map { a ->
        val s = a.site
        val color = aheadColor(a, safeIds)
        MapPin(s.lat, s.lon, s.stations.size, color, prettyName(s.name), a.distKm, s.maxKw(), siteDetailHtml(s), site = s)
    }
}

/** Planli surus/plan haritasi: duraklar disindaki koridor istasyonlari (yon rengiyle bos daire; duraklar dolu yesil). */
fun corridorPinsFrom(sites: List<Site>, fromKm: Double, skip: Set<String>): List<MapPin> =
    sites.filter { it.routeKm >= fromKm - 0.3 && it.stations.none { st -> st.id in skip } }.map { s ->
        MapPin(s.lat, s.lon, s.stations.size, sideColor(s), prettyName(s.name), maxOf(0.0, s.routeKm - fromKm), s.maxKw(), siteDetailHtml(s), hollow = true, site = s)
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
            SideTag(s)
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

/** Gidis yonu etiketi: yolun bizim tarafindaki (sag) ya da karsi tarafindaki (sol) istasyon. Uzaktakilerde yok. */
fun sideText(s: Site): String? = when (s.side()) {
    Site.Side.SAME -> L("Gittiğin yönde")
    Site.Side.OPPOSITE -> L("Karşı yönde · otoyolda geçilemeyebilir")
    else -> null
}

@Composable
fun SideTag(s: Site) {
    val t = sideText(s) ?: return
    val same = s.side() == Site.Side.SAME
    Text(t, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
        color = if (same) Tone.success else Tone.warn,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (same) Tone.okBg else Tone.warnBg)
            .padding(horizontal = 8.dp, vertical = 2.dp))
}

/**
 * Haritada dokunulan nokta(lar)in karti: tek noktada ayrinti (yon, konum turu, isletmeci ve soketler) ve "Git",
 * birden fazla noktada liste (dokununca o nokta secilir). osmdroid balonunun yerini alir.
 */
@Composable
fun PinCard(pins: List<MapPin>, modifier: Modifier, onClose: () -> Unit, onPick: (MapPin) -> Unit, onGo: ((MapPin) -> Unit)?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.material3.Surface(
        modifier.widthIn(max = 480.dp).fillMaxWidth(), shape = rc(16), tonalElevation = 3.dp, shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val one = pins.singleOrNull()
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (one != null) {
                        Text(one.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(String.format(TR, L("%.0f km · en çok %.0f kW · %d istasyon"), one.distKm, one.kw, one.count),
                            style = MaterialTheme.typography.labelMedium, color = muted)
                    } else {
                        Text(L("{0} nokta · {1} istasyon", pins.size, pins.sumOf { it.count }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(L("Ayrıntı için birine dokun"), style = MaterialTheme.typography.labelMedium, color = muted)
                    }
                }
                // Yol tarifi simgesi: tek noktada o istasyona; kumede listeden secilir
                if (one != null && onGo != null) {
                    androidx.compose.material3.IconButton(onClick = { onGo(one) },
                        modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(Tone.okBg)) {
                        Ico(R.drawable.ic_navigate, size = 22.dp, desc = L("Yol tarifi al"), tint = Tone.success)
                    }
                }
                androidx.compose.material3.IconButton(onClick = onClose) {
                    Text("✕", style = MaterialTheme.typography.titleMedium, color = muted)
                }
            }
            if (one != null) {
                val s = one.site
                if (s != null) {
                    SideTag(s)
                    val where = listOfNotNull(placeLabel(s), if (s.lateralKm > 0.3) String.format(TR, L("rotadan %.1f km"), s.lateralKm) else null)
                    if (where.isNotEmpty()) Text(where.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted)
                    s.stations.forEach { st ->
                        Column {
                            Text(opName(st.operator) + (if (st.hotel) L(" (otel)") else ""), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(socketSummary(st), style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                }

            } else {
                pins.sortedBy { it.distKm }.forEach { p ->
                    Row(Modifier.fillMaxWidth().clip(rc(10)).clickable { onPick(p) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.foundation.layout.Box(Modifier.padding(start = 2.dp).size(12.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.ui.graphics.Color(p.color)))
                        Text(String.format(TR, L("%.0f km"), p.distKm), style = MaterialTheme.typography.labelLarge, fontFamily = NumFont,
                            modifier = Modifier.width(56.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(L("{0} kW", num(p.kw)), L("{0} ist.", p.count), p.site?.let { sideText(it) }).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (onGo != null) androidx.compose.material3.IconButton(onClick = { onGo(p) }) {
                            Ico(R.drawable.ic_navigate, size = 20.dp, desc = L("Yol tarifi al"), tint = Tone.success)
                        }
                    }
                }
            }
        }
    }
}

/** Renk gostergesi: haritadaki noktalarin anlami (serbest surus listesi ve plan haritasi). */
@Composable
fun PinLegend(modifier: Modifier = Modifier, free: Boolean) {
    val items = buildList {
        add(PIN_SAME to L("yönünde"))
        add(PIN_OPPOSITE to L("karşı yön"))
        add(PIN_OFF to L("yoldan uzak"))
        if (free) { add(PIN_SAFE to L("son güvenli")); add(PIN_SHORT to L("şarj yetmez")) }
    }
    androidx.compose.foundation.layout.FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEach { (c, t) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(c)))
                Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/**
 * Istasyona yol tarifi. Yolculukta uygulama ici tarif aciksa istasyona sapma; yolculukta tarif kapaliysa telefonun
 * harita uygulamasinda yol tarifi; yolculuk yoksa uygulamanin "buraya git" akisi (sarj sorusu, rota).
 */
fun goToStation(context: android.content.Context, state: AppState, p: MapPin) {
    when {
        Journey.active && Nav.enabled -> GoTo.request(state, p.lat, p.lon, p.title)
        Journey.active -> {
            val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=${p.lat},${p.lon}&mode=d"))
            if (!runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
                openPoint(context, p.lat, p.lon, p.title)
        }
        else -> GoTo.request(state, p.lat, p.lon, p.title)
    }
}

/** "Diğer istasyonları göster" kutusu (harita sade/tam). */
@Composable
fun ShowAllToggle(state: AppState, modifier: Modifier = Modifier) {
    Row(modifier.clip(rc(8)).clickable { state.mapShowAll = !state.mapShowAll }.padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = state.mapShowAll, onCheckedChange = { state.mapShowAll = it },
            modifier = Modifier.size(36.dp))
        Text(L("Diğer istasyonları göster"), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
