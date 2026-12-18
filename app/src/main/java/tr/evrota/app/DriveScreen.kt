package tr.evrota.app

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.evrota.engine.PlanResult

/**
 * Planli yolculuk haritasi (Android Auto olmadan da): canli harita (rota, yol tarifi cizgisi, arac simgesi, kalan duraklar)
 * ve sabit kalan duraklar listesi. Yatayda harita %70 / liste %30, dikeyde harita ustte.
 */
@Composable
fun DriveScreen(state: AppState) {
    val context = LocalContext.current
    val r = Journey.planResult
    if (!Journey.active || Journey.freeActive || r == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(L("Planlı yolculuk yok"), style = MaterialTheme.typography.titleLarge)
            Text(L("Plan sonucunda ‘Yola çık’a dokununca bu ekranda harita ve kalan duraklar görünür."))
            OutlinedButton(onClick = { state.screen = Screen.HOME }) { Text(L("Ana sayfa")) }
        }
        return
    }
    val m = Journey.monitor
    val now = Journey.currentKm
    val first = m?.nextStop() ?: 0
    val rest: List<PlanResult.Stop> = if (first < 0) emptyList() else r.stops.drop(first)
    fun dist(s: PlanResult.Stop): Double = maxOf(0.0, Journey.planOffsetKm + s.routeKm - (now ?: Journey.planOffsetKm))
    val stopPins = rest.map { s ->
        MapPin(s.site.lat, s.site.lon, s.site.stations.size, 0xFF2E9E6A.toInt(), prettyName(s.site.name), dist(s), s.site.maxKw(),
            siteDetailHtml(s.site), site = s.site)
    }
    // 0.55: duraklarin yaninda rota koridorundaki diger istasyonlar (gri-mavi); duraklar kumede once gelir
    val driveRoute = Journey.ctxRoute ?: state.route
    val corridor = remember(driveRoute, state.stations) { CorridorCache.of(driveRoute, state.stations) }
    val stopIds = remember(r) { r.stops.flatMap { it.site.stations.map { st -> st.id } }.toSet() }
    // Sade harita: yalniz duraklar; "Diğer istasyonları göster" ile koridordaki digerleri de (yon renkleriyle halka)
    val pins = stopPins + if (state.mapShowAll) corridorPinsFrom(corridor, now ?: Journey.planOffsetKm, stopIds) else emptyList()
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val map: @Composable (Modifier) -> Unit = { mod ->
        // Tarif seridi haritanin ustune biner (harita kuculmez)
        Box(mod) {
            LiveDriveMap(Journey.ctxRoute ?: state.route, Journey.carLat, Journey.carLon, pins, Modifier.fillMaxSize(),
                Journey.carBearing, state.carIconStyle, CAR_COLORS[state.carIconColor.coerceIn(0, CAR_COLORS.size - 1)].first,
                if (Nav.enabled) Nav.polyline() else null, Nav.enabled, state.mapHeadingUp, Journey.carSpeedKmh,
                onGo = { p -> goToStation(context, state, p) })
            NavBanner(overlay = true)
            // Varis saati: yol tarifinin kalan suresi (yoksa plandaki surus orani) + kalan duraklarin sarj suresi
            val offset = Journey.planOffsetKm
            val doneKm = now?.let { (it - offset).coerceIn(0.0, r.totalKm) }
            val navMin = Nav.banner?.remainingMin?.takeIf { !it.isNaN() }
            val driveLeft = navMin ?: doneKm?.let { if (r.totalKm > 0) r.driveMin * (r.totalKm - it) / r.totalKm else null }
            val eta = driveLeft?.let { it + rest.sumOf { s -> s.chargeMin } }
            MapHud(Modifier.align(Alignment.BottomStart), eta, Journey.expectedAt(offset + r.totalKm) ?: r.arriveDestSocPct)
        }
    }
    val panel: @Composable (Modifier) -> Unit = { mod ->
        Column(mod) {
            Spacer(Modifier.size(6.dp))
            Text(L("Kalan şarj durakları"), style = MaterialTheme.typography.titleSmall, color = Tone.success, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 30.dp))
            Text(if (now == null) L("GPS bekleniyor") else String.format(TR, L("rota km %.0f · varışta %s"), now, pct(r.arriveDestSocPct)),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            ShowAllToggle(state)
            if (state.mapShowAll) PinLegend(Modifier.padding(bottom = 2.dp), free = false)
            Spacer(Modifier.size(6.dp))
            // Dikeyde liste icerigi kadar yer kaplar (en fazla ekranin %45i), kalan alan haritanin
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (rest.isEmpty()) item { Text(L("Durak kalmadı; varışa gidiliyor."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(rest, key = { it.site.id }) { s ->
                    StopRow(s, dist(s)) {
                        Nav.detourTo(s.site.lat, s.site.lon)
                    }
                }
                item { Spacer(Modifier.size(8.dp)) }
            }
        }
    }
    val movableMap = rememberMovableMap(map)
    if (landscape) MapWithSidePanel(state, movableMap, panel) else PortraitMapWithList(state, movableMap, panel)
}

@Composable
private fun StopRow(s: PlanResult.Stop, distKm: Double, onGo: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(rc(12)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onGo).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp)) {
            Text(if (distKm < 10) String.format(TR, "%.1f", distKm) else num(distKm), style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold, maxLines = 1)
            Text("km", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Column(Modifier.weight(1f)) {
            Text(prettyName(s.site.name), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(L("{0} kW", num(s.site.maxKw())), if (s.site.stations.size > 1) L("{0} ist.", s.site.stations.size) else null)
                .joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1)
            Text(L("varış {0} → {1}", pct(s.arriveSocPct), pct(s.departSocPct)), style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold, color = energyColor(s.arriveSocPct), maxLines = 1)
        }
        Box(Modifier.size(30.dp).clip(rc(10)).background(Tone.okBg), contentAlignment = Alignment.Center) {
            Ico(R.drawable.ic_navigate, size = 16.dp, tint = Tone.success)
        }
    }
}
