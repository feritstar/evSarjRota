package tr.evrota.app

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Station

@Composable
fun ResultScreen(state: AppState) {
    val r = state.result
    if (r == null) {
        Text("Henüz plan yok.", modifier = Modifier.padding(16.dp))
        return
    }
    val context = LocalContext.current
    val tab = state.resultTab

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SummaryCard(state, r)
            if (r.feasible) {
                Button(onClick = { openGoogleMaps(context, state) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Google Maps'te navigasyonu başlat")
                }
            }
            OutlinedButton(onClick = { state.screen = Screen.ONROAD }, modifier = Modifier.fillMaxWidth()) {
                Text("Yoldayım: şarjımı gir, kalan yolu güncelle")
            }
        }
        TabRow(selectedTabIndex = tab, modifier = Modifier.zIndex(1f)) {
            Tab(selected = tab == 0, onClick = { state.resultTab = 0 }, text = { Text("Duraklar") })
            Tab(selected = tab == 1, onClick = { state.resultTab = 1 }, text = { Text("Harita") })
        }
        if (tab == 1) {
            Box(Modifier.fillMaxSize()) {
                RouteMap(state.planRoute, r, modifier = Modifier.fillMaxSize())
                // Sekme cubugu gorunmese bile listeye donus yolu
                ExtendedFloatingActionButton(
                    onClick = { state.resultTab = 0 },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                ) { Text("Duraklar") }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.planOffsetKm == 0.0) state.tripInfo?.let { info -> item { TripInfoCard(state, info) } }
                if (r.feasible) {
                    itemsIndexed(r.stops) { i, s -> StopCard(i + 1, s, context, state) }
                    item {
                        Text(
                            String.format(TR, "Son bacak: %.0f km, ~%s → %s, varışta %s",
                                r.lastLegKm, PlanResult.hm(r.lastLegDriveMin), state.planRoute.end().name,
                                pct(r.arriveDestSocPct)),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                if (r.warnings.isNotEmpty()) item { WarningsCard(r.warnings) }
            }
        }
    }
}

@Composable
private fun SummaryCard(state: AppState, r: PlanResult) {
    val ok = r.feasible
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (ok) Color(0xFFE8F5E9) else Color(0xFFFFEBEE))
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(state.planRoute.name, style = MaterialTheme.typography.labelMedium)
            Text(state.vehicle.name, style = MaterialTheme.typography.labelMedium)
            if (!ok) {
                Text("Güvenli plan bulunamadı", fontWeight = FontWeight.Bold)
                Text("Nedeni 'Duraklar' sekmesindeki uyarılarda.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text("${r.stops.size} durak · toplam ${PlanResult.hm(r.totalMin)}", fontWeight = FontWeight.Bold)
                Text(
                    String.format(TR, "%.0f km · sürüş %s · şarj+mola %s · varışta %s",
                        r.totalKm, PlanResult.hm(r.driveMin), PlanResult.hm(r.chargeMin), pct(r.arriveDestSocPct)),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (state.planOffsetKm > 0) {
                Text(
                    String.format(TR, "Kalan yol planı: rota km %.0f'den itibaren, %s şarjla", state.planOffsetKm, pct(r.paramsUsed.startSocPct)),
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold
                )
            }
            Text(
                String.format(TR, "%s · %.0f Wh/km · güven payı %s · rota: %s",
                    r.paramsUsed.tempOverrideC?.let { String.format(TR, "%.0f °C (tahmin)", it) } ?: r.paramsUsed.season.label, r.whPerKmUsed, pct(r.paramsUsed.consumptionBufferPct), state.resultRouteSource.label),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun StopCard(no: Int, s: PlanResult.Stop, context: Context, state: AppState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$no. ${s.site.name}", fontWeight = FontWeight.Bold)
            val info = state.tripInfo
            if (info != null && state.planOffsetKm == 0.0 && state.result != null) {
                val tl = tr.evrota.engine.NightRisk.timeline(state.planRoute, state.result, state.result!!.paramsUsed.avgSpeedKmh)
                val at = info.departureMs + (tl.minutesAt(s.routeKm) * 60000).toLong()
                val dark = tr.evrota.engine.Sun.isDark(s.site.lat, s.site.lon, at)
                Text(
                    "Tahmini varış " + clock(at) + (if (dark) " · karanlık" else " · gündüz") +
                        (s.site.placeKind().takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (dark && !s.site.isBusyPlace() && s.site.poiChecked()) Color(0xFFC62828) else Color.Unspecified
                )
            }
            Text(
                String.format(TR, "km %.0f · önceki noktadan %.0f km, ~%s sürüş",
                    s.routeKm, s.legKm, PlanResult.hm(s.driveMinFromPrev)),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                String.format(TR, "Varış %s → ayrılış %s · ~%.0f dk şarj (%.0f kW'a kadar)",
                    pct(s.arriveSocPct), pct(s.departSocPct), s.chargeMin, s.site.maxKw()),
                style = MaterialTheme.typography.bodyMedium
            )
            val tags = mutableListOf<String>()
            tags.add("${s.site.dcSockets()} DC soket")
            tags.add("${s.site.operators().size} operatör")
            if (s.site.lateralKm > 0) tags.add(String.format(TR, "rotadan %.1f km", s.site.lateralKm))
            Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall)

            Text("Bu noktadaki istasyonlar:", style = MaterialTheme.typography.labelMedium)
            s.site.stations.forEach { st ->
                StationRow(st, context) {
                    // Istasyon calismiyor: dislanir, konum bu durak olarak ayarlanir, yolda guncelleme ekranina gecilir
                    if (!state.excludedIds.contains(st.id)) state.excludedIds.add(st.id)
                    val fullKm = state.planOffsetKm + s.routeKm
                    state.onroadKm = fullKm
                    state.onroadText = "Durak: ${s.site.name} (rota km ${num(fullKm)})"
                    state.screen = Screen.ONROAD
                }
            }

            val b = s.backup
            val backupText = if (b == null) "Yedek: doğrudan varış noktası" else "Yedek: ${b.name} (km ${num(b.routeKm)})"
            val critical = s.backupArriveSocPct < 0
            Text(
                "$backupText — bu durak çalışmazsa oraya ${pct(s.backupArriveSocPct)} ile varılır" +
                    if (critical) " · KRİTİK" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (critical) Color(0xFFC62828) else Color.Unspecified
            )
        }
    }
}

@Composable
private fun StationRow(st: Station, context: Context, onBroken: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "• ${st.operator} — " +
                    (if (st.kwEstimated) "kW bilinmiyor (${num(st.kw)} kW varsayıldı)" else "${num(st.kw)} kW") +
                    ", ${st.sockets} soket" + (if (st.hotel) " (otel)" else ""),
                style = MaterialTheme.typography.bodySmall
            )
            if (st.note != null) Text("   ${st.note}", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = { openPoint(context, st.lat, st.lon, st.name) }) { Text("Git") }
        TextButton(onClick = onBroken) { Text("Çalışmıyor") }
    }
}

@Composable
private fun WarningsCard(warnings: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Uyarılar", fontWeight = FontWeight.Bold)
            warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun clock(ms: Long): String = java.text.SimpleDateFormat("HH:mm", TR).format(java.util.Date(ms))
private fun dayClock(ms: Long): String = java.text.SimpleDateFormat("d MMM HH:mm", TR).format(java.util.Date(ms))

/** Yolculuk ozeti: ucretli yol, karanlikta daglik kesim, hava tahmini, batarya sagligi. */
@Composable
private fun TripInfoCard(state: AppState, info: TripInfo) {
    val night = info.night
    val danger = night != null && night.hasDark()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (danger) Color(0xFFFFEBEE) else Color(0xFFE3F2FD))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Yolculuk bilgisi · kalkış ${dayClock(info.departureMs)}", fontWeight = FontWeight.Bold)
            info.alternativeText?.let { Text("Ücretli yol: $it", style = MaterialTheme.typography.bodySmall) }
            info.choiceNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold) }
            if (info.mountains.isEmpty()) {
                Text("Dağlık kesim: rakım verisinde belirgin dağ geçidi görünmüyor.", style = MaterialTheme.typography.bodySmall)
            } else if (night != null) {
                Text(
                    if (danger) String.format(TR, "Karanlıkta dağ yolu: %.0f km. Bu rotadaki her alternatif dağdan geçiyorsa uygulama en az karanlık olanı seçer.", night.darkKm)
                    else "Dağlık kesimlerin tamamı gündüz geçiliyor.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (danger) FontWeight.Bold else FontWeight.Normal,
                    color = if (danger) Color(0xFFC62828) else Color.Unspecified
                )
                night.segments.forEach { g ->
                    Text(
                        String.format(TR, "• km %.0f–%.0f, en yüksek %.0f m: %s–%s %s",
                            g.terrain.startKm, g.terrain.endKm, g.terrain.maxElevM, clock(g.etaStartMs), clock(g.etaEndMs),
                            if (g.dark) "(karanlık)" else "(gündüz)"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                info.suggestedDepartureMs?.let {
                    Text(
                        "Dağlık kesimleri gündüz geçmek için en yakın kalkış: ${dayClock(it)}. Kalkışı değiştirip yeniden planlayabilirsin.",
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold
                    )
                }
                if (danger && info.suggestedDepartureMs == null)
                    Text("Bu yolculuk tek günde tamamen gündüz bitmiyor; geceyi bir şehirde geçirmeyi düşün.", style = MaterialTheme.typography.bodySmall)
            }
            Text("Duraklar dinlenme tesisi, akaryakıt istasyonu ve şehir merkezlerine öncelik verir; karanlıkta bu öncelik güçlenir.",
                style = MaterialTheme.typography.bodySmall)
            state.weatherText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (state.batteryHealth < 100f)
                Text("Batarya sağlığı ${pct(state.batteryHealth.toDouble())} hesaba katıldı.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
