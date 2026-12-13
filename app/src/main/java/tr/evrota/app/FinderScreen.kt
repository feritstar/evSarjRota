package tr.evrota.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.evrota.engine.Geo
import tr.evrota.engine.Site

/** Liste satiri: rota boyunca site ya da yakindaki istasyon kumesi. */
private class FinderItem(
    val name: String, val ops: List<String>, val kw: Double, val sockets: Int, val price: Double,
    val lat: Double, val lon: Double, val dist: Double, val stationIds: List<String>, val kind: String, val onRoute: Boolean
)

/**
 * Istasyon bul: rota boyunca ya da yakinimda; hiz, soket, isletmeci filtreleri; siralama.
 * "Durak yap" secilen istasyonu planda zorunlu sarj duragi yapar.
 */
@Composable
fun FinderScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) }       // 0 rota boyunca, 1 yakinimda
    var minKw by remember { mutableStateOf(50) }
    var minSock by remember { mutableStateOf(1) }
    var ops by remember { mutableStateOf(state.finderOps) }
    var sort by remember { mutableStateOf(0) }       // 0 mesafe, 1 hiz, 2 fiyat
    var here by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var locMsg by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<FinderItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    state.priceVersion

    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) scope.launch {
            locMsg = L("Konum alınıyor…")
            val l = currentLocation(context)
            here = l?.let { it.latitude to it.longitude }
            locMsg = if (l == null) L("Konum alınamadı. GPS açık mı?") else null
        } else locMsg = L("Konum izni verilmedi.")
    }

    LaunchedEffect(mode, minKw, minSock, ops, sort, here, state.route, state.stations, state.priceVersion) {
        busy = true
        val route = state.route
        val stations = state.stations
        val forcedOk = mode == 0
        items = withContext(Dispatchers.Default) {
            val base: List<FinderItem> = if (mode == 0) {
                val f = Site.Filter().also { it.minKw = minKw.toDouble(); it.thinWindowKm = 0.0; it.minSockets = minSock }
                Site.build(route, stations, f).map { s ->
                    FinderItem(prettyName(s.name), s.stations.map { prettyName(it.priceName ?: it.operator) }.distinct(), s.maxKw(), s.dcSockets(),
                        s.priceTlKwh(), s.lat, s.lon, s.routeKm, s.stations.map { it.id }, s.placeKind(), forcedOk)
                }
            } else {
                val h = here ?: return@withContext emptyList()
                // Yakindaki istasyonlar: 60 km icinde, ayni yerdekiler (350 m) birlestirilir
                val near = stations.filter { it.isCcs() && it.kw >= minKw }.map { it to Geo.distKm(h.first, h.second, it.lat, it.lon) }
                    .filter { it.second <= 60 }.sortedBy { it.second }
                val groups = mutableListOf<MutableList<Pair<tr.evrota.engine.Station, Double>>>()
                for (p in near) {
                    val g = groups.firstOrNull { gg -> Geo.distKm(gg[0].first.lat, gg[0].first.lon, p.first.lat, p.first.lon) < 0.35 }
                    if (g != null) g += p else groups += mutableListOf(p)
                }
                groups.map { g ->
                    val st = g.map { it.first }
                    val pr = st.mapNotNull { it.priceTlKwh.takeIf { v -> !v.isNaN() } }.minOrNull() ?: Double.NaN
                    FinderItem(prettyName(st.maxBy { it.kw }.name), st.map { prettyName(it.priceName ?: it.operator) }.distinct(),
                        st.maxOf { it.kw }, st.sumOf { it.sockets }, pr, st[0].lat, st[0].lon, g.minOf { it.second },
                        st.map { it.id }, if (st.any { it.nearServices }) "services" else if (st.any { it.nearFuel }) "fuel" else "", false)
                }.filter { it.sockets >= minSock }
            }
            val filtered = if (ops.isEmpty()) base else base.filter { f -> f.ops.any { it in ops } }
            when (sort) {
                1 -> filtered.sortedByDescending { it.kw }
                2 -> filtered.sortedBy { if (it.price.isNaN()) 99.0 else it.price }
                else -> filtered.sortedBy { it.dist }
            }.take(150)
        }
        busy = false
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Spacer(Modifier.size(4.dp)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text(L("Rota boyunca")) })
                FilterChip(selected = mode == 1, onClick = {
                    mode = 1
                    if (here == null) locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }, label = { Text(L("Yakınımda")) })
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(50, 100, 150, 250).forEach { k ->
                    FilterChip(selected = minKw == k, onClick = { minKw = k }, label = { Text(if (k == 50) L("Tüm DC") else L("{0}+ kW", k)) })
                }
                listOf(1, 2, 4).forEach { n ->
                    FilterChip(selected = minSock == n, onClick = { minSock = n }, label = { Text(if (n == 1) L("Her soket") else L("{0}+ soket", n)) })
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OperatorMenu(state, ops, Modifier.fillMaxWidth()) { ops = it; state.finderOps = it }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L("Sırala"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(L("Mesafe"), L("Hız"), L("Fiyat")).forEachIndexed { i, l ->
                        FilterChip(selected = sort == i, onClick = { sort = i }, label = { Text(l, maxLines = 1, softWrap = false) })
                    }
                }
            }
        }
        locMsg?.let { m -> item { Text(m, color = Tone.warn, style = MaterialTheme.typography.labelMedium) } }
        if (mode == 0) item {
            Text((state.lastTripPoints?.let { RouteRepository.tripName(it) + " · " } ?: "") + L("{0} istasyon", items.size),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!busy && items.isEmpty()) item {
            Text(if (mode == 1 && here == null) L("Konum bekleniyor.") else L("Bu filtrelerle istasyon yok."), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(items, key = { it.stationIds.first() }) { it2 -> FinderRow(state, it2) }
        if (state.forcedStations.isNotEmpty()) item {
            GradientButton(L("Seçtiğim duraklarla planla"), { state.screen = Screen.PLAN }, Modifier.fillMaxWidth().padding(vertical = 8.dp), icon = R.drawable.ic_route)
        }
        item { Spacer(Modifier.size(12.dp)) }
    }
}

/** Coklu isletmeci secimi: isaretlenenlerden herhangi birine ait istasyonlar listelenir. */
@Composable
private fun OperatorMenu(state: AppState, selected: Set<String>, modifier: Modifier = Modifier, onPick: (Set<String>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val names = remember(state.stations) {
        state.stations.groupingBy { prettyName(it.priceName ?: it.operator) }.eachCount().entries.sortedByDescending { it.value }.take(40).map { it.key }
    }
    val label = when (selected.size) {
        0 -> L("Tüm işletmeciler")
        1, 2 -> selected.joinToString(", ")
        else -> L("{0} işletmeci", selected.size)
    }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Text("${label}  ▾", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
    if (open) {
        var sel by remember { mutableStateOf(selected) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(L("İşletmeciler")) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item {
                        Text(L("Birden fazla seçebilirsin; hiçbiri seçili değilse hepsi gösterilir."), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(names.size) { i ->
                        val n = names[i]
                        Row(Modifier.fillMaxWidth().clickable { sel = if (n in sel) sel - n else sel + n }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(checked = n in sel, onCheckedChange = { c -> sel = if (c) sel + n else sel - n })
                            Text(n, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { onPick(sel); open = false }) { Text(L("Uygula")) } },
            dismissButton = { TextButton(onClick = { sel = emptySet() }) { Text(L("Temizle")) } }
        )
    }
}

@Composable
private fun FinderRow(state: AppState, it: FinderItem) {
    val context = LocalContext.current
    val forced = state.forcedStations.any { f -> f.first in it.stationIds }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (forced) Tone.okBg else MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(58.dp)) {
                Text(num(it.dist), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(if (it.onRoute) L("rota km") else "km", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (it.kind.isNotEmpty()) Ico(placeIcon(it.kind), size = 16.dp, tint = Tone.success)
                    Text(" " + it.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(it.ops.joinToString(", "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconText(R.drawable.ic_bolt, L("{0} kW", num(it.kw)))
                    IconText(R.drawable.ic_ev_station, L("{0} soket", it.sockets))
                    if (!it.price.isNaN()) IconText(R.drawable.ic_toll, String.format(TR, L("%.2f TL"), it.price))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { GoTo.request(state, it.lat, it.lon, it.name) }) { Text(L("Git")) }
            if (it.onRoute) TextButton(onClick = {
                state.forcedStations = if (forced) state.forcedStations.filterNot { f -> f.first in it.stationIds }
                    else state.forcedStations + (it.stationIds.first() to it.name)
                state.result = null
            }) { Text(if (forced) L("Durağı kaldır") else L("Şarj durağı yap"), fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** Surus gecmisi: olculen tuketim ve tuketim duzeltmesi onerisi. */
@Composable
fun DriveLogScreen(state: AppState) {
    val logs = state.driveLogs
    val sug = state.suggestedAdjust()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Spacer(Modifier.size(4.dp)) }
        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L("Ölçülen tüketim"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (sug == null) Text(
                        L("Yolculuk modunda duraklarda ve varışta şarjı girdikçe gerçek tüketimin ölçülür. ") +
                            L("Bu araçla en az 100 km ölçüm olunca öneri burada çıkar."),
                        style = MaterialTheme.typography.bodyMedium
                    ) else {
                        Text(String.format(TR, L("Son ölçümlere göre önerilen tüketim düzeltmesi: %+.0f%% (şu an %+.0f%%)."),
                            sug, state.consumptionAdjust.toDouble()), style = MaterialTheme.typography.bodyMedium)
                        if (kotlin.math.abs(sug - state.consumptionAdjust) >= 2)
                            GradientButton(L("Öneriyi uygula"), { state.consumptionAdjust = sug.toFloat(); state.result = null },
                                Modifier.fillMaxWidth(), height = 46.dp)
                        else Text(L("Ayarın ölçümle uyumlu."), color = Tone.success, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        if (logs.isEmpty()) item { Text(L("Henüz ölçüm yok."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(logs, key = { it.time }) { l ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(l.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(String.format(TR, L("%s · %.0f km ölçüldü · %s"), dateText(l.time), l.km, AppData.vehicle(l.vehicleId).let { vehicleShort(it) }),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val pctDiff = (l.ratio - 1) * 100
                Text(String.format(TR, "%+.0f%%", pctDiff), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    color = if (kotlin.math.abs(pctDiff) < 5) Tone.success else Tone.warn)
            }
        }
        if (logs.isNotEmpty()) item {
            TextButton(onClick = { state.clearDriveLogs() }, modifier = Modifier.fillMaxWidth()) { Text(L("Geçmişi sil"), color = Tone.danger) }
        }
        item {
            Text(L("Yüzde: ölçülen tüketimin o anki plan tahminine göre farkı. Artı = araç plandan fazla harcadı."),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
