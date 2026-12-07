package tr.evrota.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.evrota.engine.EnergyModel
import tr.evrota.engine.PlanParams
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Planner
import tr.evrota.engine.Site

val TR: Locale = Locale.forLanguageTag("tr")

private fun pct(x: Double) = String.format(TR, "%%%.0f", x)
private fun num(x: Double) = String.format(TR, "%.0f", x)

@Composable
fun PlannerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vehicles = remember { AppData.vehicles }
    val route = remember { AppData.route }
    val autoSeason = remember { EnergyModel.Season.now() }

    var vehicleIdx by rememberSaveable { mutableIntStateOf(0) }
    var startSoc by rememberSaveable { mutableFloatStateOf(90f) }
    var selSeason by rememberSaveable { mutableStateOf(autoSeason) }
    var reserve by rememberSaveable { mutableFloatStateOf(12f) }
    var maxCharge by rememberSaveable { mutableFloatStateOf(80f) }
    var breaksOn by rememberSaveable { mutableStateOf(true) }
    var breakMin by rememberSaveable { mutableFloatStateOf(120f) }
    var requireBackup by rememberSaveable { mutableStateOf(true) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }

    var result by remember { mutableStateOf<PlanResult?>(null) }
    var busy by remember { mutableStateOf(false) }

    val runPlan: () -> Unit = {
        busy = true
        val vehicle = vehicles[vehicleIdx]
        val params = PlanParams()
        params.startSocPct = startSoc.toDouble()
        params.season = selSeason
        params.reserveAtStationPct = reserve.toDouble()
        params.reserveAtDestinationPct = maxOf(reserve.toDouble(), 15.0)
        params.maxChargePct = maxCharge.toDouble()
        params.maxDriveMin = if (breaksOn) breakMin.toDouble() else 0.0
        params.requireBackup = requireBackup
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                val sites = Site.build(route, AppData.stations, Site.Filter())
                Planner(route, sites, vehicle).planWithFallback(params)
            }
            result = r
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)
    ) {
        item { Column {
            Text("EV Rota", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(route.name, style = MaterialTheme.typography.bodySmall)
            Text("Toplam yaklaşık ${num(route.totalKm())} km", style = MaterialTheme.typography.bodySmall)
        } }

        // Arac secimi
        item { Column {
            Text("Araç", style = MaterialTheme.typography.titleSmall)
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(vehicles[vehicleIdx].name)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    vehicles.forEachIndexed { i, v ->
                        DropdownMenuItem(
                            text = { Text(v.name) },
                            onClick = { vehicleIdx = i; open = false; result = null }
                        )
                    }
                }
            }
            val v = vehicles[vehicleIdx]
            Text(
                String.format(TR, "%.0f kWh kullanılabilir · otoyol %.0f–%.0f Wh/km · DC ort. %.0f kW",
                    v.usableKwh, v.whKmMild, v.whKmCold, v.dcAvgKw10to80),
                style = MaterialTheme.typography.bodySmall
            )
        } }

        // Baslangic sarji
        item { Column {
            Text("Yola çıkış şarjı: ${pct(startSoc.toDouble())}", style = MaterialTheme.typography.titleSmall)
            Slider(value = startSoc, onValueChange = { startSoc = Math.round(it).toFloat() }, valueRange = 20f..100f)
        } }

        // Mevsim
        item { Column {
            Text("Mevsim (otomatik: ${autoSeason.label})", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                EnergyModel.Season.values().forEach { s ->
                    FilterChip(selected = selSeason == s, onClick = { selSeason = s }, label = { Text(s.label) })
                }
            }
            val v = vehicles[vehicleIdx]
            Text(
                String.format(TR, "Hesapta %.0f °C, %.0f Wh/km kullanılır.",
                    selSeason.defaultTempC, EnergyModel.whPerKm(v, selSeason.defaultTempC, 0.08)),
                style = MaterialTheme.typography.bodySmall
            )
        } }

        // Mola kurali + gelismis
        item { Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mola aralığı sınırı", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Switch(checked = breaksOn, onCheckedChange = { breaksOn = it })
            }
            if (breaksOn) {
                Text("En fazla ${num(breakMin.toDouble())} dk kesintisiz sürüş", style = MaterialTheme.typography.bodySmall)
                Slider(value = breakMin, onValueChange = { breakMin = (Math.round(it / 15f) * 15).toFloat() }, valueRange = 90f..240f)
            }
            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(if (showAdvanced) "Gelişmiş ayarları gizle" else "Gelişmiş ayarlar")
            }
            if (showAdvanced) {
                Text("İstasyona varışta en az: ${pct(reserve.toDouble())}", style = MaterialTheme.typography.bodySmall)
                Slider(value = reserve, onValueChange = { reserve = Math.round(it).toFloat() }, valueRange = 5f..25f)
                Text("Yolda şarj üst sınırı: ${pct(maxCharge.toDouble())}", style = MaterialTheme.typography.bodySmall)
                Slider(value = maxCharge, onValueChange = { maxCharge = (Math.round(it / 5f) * 5).toFloat() }, valueRange = 70f..100f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Yedek istasyon şartı (durak çalışmazsa sonrakine yetsin)",
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall
                    )
                    Switch(checked = requireBackup, onCheckedChange = { requireBackup = it })
                }
            }
        } }

        item {
            Button(onClick = runPlan, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Rotayı planla")
            }
        }

        val r = result
        if (r != null) {
            item { SummaryCard(r) }
            item {
                RouteMap(route, r, modifier = Modifier.fillMaxWidth().height(300.dp))
            }
            if (r.feasible) {
                item {
                    Button(onClick = { openGoogleMaps(context, r) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Google Maps'te navigasyonu başlat")
                    }
                }
                itemsIndexed(r.stops) { i, s -> StopCard(i + 1, s, context) }
                item {
                    Text(
                        String.format(TR, "Son bacak: %.0f km, ~%s → %s, varışta %s",
                            r.lastLegKm, PlanResult.hm(r.lastLegDriveMin), route.end().name, pct(r.arriveDestSocPct)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (r.warnings.isNotEmpty()) item { WarningsCard(r.warnings) }
        }

        item { Column {
            HorizontalDivider()
            Text(
                "Veri: istasyonlar araclo.com (OpenChargeMap/OpenStreetMap, ODbL), Ekim–Aralık 2026 kayıtları; " +
                    "araç verisi EV Database. Anlık doluluk/arıza bilgisi YOK. Yola çıkmadan ve her durakta " +
                    "operatör uygulamasından istasyonun çalıştığını doğrula. Bu plan tahmindir.",
                style = MaterialTheme.typography.bodySmall
            )
        } }
    }
}

@Composable
private fun SummaryCard(r: PlanResult) {
    val ok = r.feasible
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if (ok) Color(0xFFE8F5E9) else Color(0xFFFFEBEE))
    ) {
        Column(Modifier.padding(12.dp)) {
            if (!ok) {
                Text("Güvenli plan bulunamadı", fontWeight = FontWeight.Bold)
                Text("Aşağıdaki uyarılara bak.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "${r.stops.size} şarj durağı · toplam ${PlanResult.hm(r.totalMin)}",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    String.format(TR, "%.0f km · sürüş %s · şarj+mola %s · %.0f Wh/km (güven payı dahil değil)",
                        r.totalKm, PlanResult.hm(r.driveMin), PlanResult.hm(r.chargeMin), r.whPerKmUsed),
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Varışta tahmini şarj: ${pct(r.arriveDestSocPct)}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun StopCard(no: Int, s: PlanResult.Stop, context: Context) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$no. ${s.site.name}", fontWeight = FontWeight.Bold)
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
            if (s.site.isRestArea()) tags.add("dinlenme tesisi")
            if (s.site.lateralKm > 0) tags.add(String.format(TR, "rotadan %.1f km", s.site.lateralKm))
            Text(tags.joinToString(" · "), style = MaterialTheme.typography.bodySmall)

            Text("Bu noktadaki istasyonlar:", style = MaterialTheme.typography.labelMedium)
            s.site.stations.forEach { st ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "• ${st.operator} — ${num(st.kw)} kW, ${st.sockets} soket" +
                            (if (st.kwEstimated) " (kW tahmini)" else "") +
                            (if (st.hotel) " (otel)" else ""),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { openPoint(context, st.lat, st.lon, st.name) }) { Text("Git") }
                }
                if (st.note != null) Text("   ${st.note}", style = MaterialTheme.typography.bodySmall)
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

/** Google Maps yol tarifi: baslangic, duraklar (ara nokta) ve varis. */
private fun openGoogleMaps(context: Context, r: PlanResult) {
    val route = AppData.route
    val waypoints = r.stops.joinToString("|") { "${it.site.lat},${it.site.lon}" }
    val uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("origin", "${route.start().lat},${route.start().lon}")
        .appendQueryParameter("destination", "${route.end().lat},${route.end().lon}")
        .appendQueryParameter("waypoints", waypoints)
        .appendQueryParameter("travelmode", "driving")
        .build()
    launch(context, Intent(Intent.ACTION_VIEW, uri))
}

private fun openPoint(context: Context, lat: Double, lon: Double, label: String) {
    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(" + Uri.encode(label) + ")")
    launch(context, Intent(Intent.ACTION_VIEW, uri))
}

private fun launch(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        android.widget.Toast.makeText(context, "Bu bağlantıyı açacak uygulama bulunamadı.", android.widget.Toast.LENGTH_LONG).show()
    }
}
