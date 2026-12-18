package tr.evrota.app

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import tr.evrota.engine.NightRisk
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Station
import tr.evrota.engine.Sun

private enum class Sheet { TOLL, NIGHT, WEATHER, COST }

@Composable
fun ResultScreen(state: AppState) {
    val r = state.result
    if (r == null) {
        Text(L("Henüz plan yok."), modifier = Modifier.padding(16.dp))
        return
    }
    val context = LocalContext.current
    val tab = state.resultTab
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    // Yola cik: konum izni varsa yolculuk modu (sesli durak uyarilari, kacirma alarmi) + Google Maps
    val startTrip = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val loc = res[android.Manifest.permission.ACCESS_FINE_LOCATION] == true || res[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (loc) {
            Journey.start(context, state)
            // Uygulama ici harita her zaman acilir; kendi yol tarifi kapaliysa yol tarifi Google Haritalar'da
            state.screen = Screen.DRIVE
        }
        else state.planError = L("Yolculuk modu için konum izni gerekli.")
    }

    // Durak saatleri: tam yolculuk planinda kalkis saatinden hesaplanir
    val info = state.tripInfo?.takeIf { state.planOffsetKm == 0.0 }
    val tl = remember(r) { NightRisk.timeline(state.planRoute, r, r.paramsUsed.avgSpeedKmh) }
    val clockAt: (Double) -> Long? = { km -> info?.let { it.departureMs + (tl.minutesAt(km) * 60000).toLong() } }

    // Alcak yatay ekran (telefon yatay): solda ozet ve dugmeler, sagda duraklar/harita; ikisi de gorunur
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val wideLand = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && cfg.screenHeightDp < 500
    val header: @Composable () -> Unit = {
            Summary(state, r)
            Chips(state, r, info) { sheet = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.feasible) {
                    GradientButton(if (Journey.active) L("Navigasyon") else L("Yola çık"), {
                        if (Journey.active) { Journey.configure(state); state.screen = Screen.DRIVE } else startTrip.launch(tripPermissions())
                    }, Modifier.weight(1f), icon = R.drawable.ic_navigate, height = 48.dp)
                }
                OutlinedButton(onClick = { state.screen = Screen.ONROAD }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Ico(R.drawable.ic_my_location, tint = MaterialTheme.colorScheme.primary)
                    Text(L("  Yoldayım"))
                }
            }
    }
    val body: @Composable () -> Unit = {
        TabRow(selectedTabIndex = tab, modifier = Modifier.zIndex(1f)) {
            Tab(selected = tab == 0, onClick = { state.resultTab = 0 }, text = { Text(L("Duraklar"), maxLines = 1) })
            Tab(selected = tab == 1, onClick = { state.resultTab = 1 }, text = { Text(L("Harita"), maxLines = 1) })
            Tab(selected = tab == 2, onClick = { state.resultTab = 2 }, text = { Text(L("İstasyonlar"), maxLines = 1) })
        }
        // 0.55: rotaya 5 km'den yakin tum istasyonlar (haritada ve "Istasyonlar" sekmesinde)
        val corridor = remember(state.planRoute, state.stations) { CorridorCache.of(state.planRoute, state.stations) }
        val stopIds = remember(r) { r.stops.flatMap { it.site.stations.map { st -> st.id } }.toSet() }
        if (tab == 2) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { CorridorHeader(corridor.size, corridor.sumOf { it.stations.size }) }
                items(corridor, key = { it.id }) { site ->
                    CorridorRow(site, site.routeKm, site.stations.any { it.id in stopIds }) {
                        state.mapFocus = doubleArrayOf(site.lat, site.lon)
                        state.resultTab = 1
                    }
                }
            }
        } else if (tab == 1) {
            Box(Modifier.fillMaxSize()) {
                RouteMap(state.planRoute, r, modifier = Modifier.fillMaxSize(),
                    pins = remember(corridor, stopIds, state.mapShowAll) { if (state.mapShowAll) corridorPinsFrom(corridor, 0.0, stopIds) else emptyList() },
                    focus = state.mapFocus, onFocused = { state.mapFocus = null },
                    onGo = { p -> goToStation(context, state, p) }, showAllState = state)
                ExtendedFloatingActionButton(
                    onClick = { state.resultTab = 0 },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                ) { Text(L("Duraklar")) }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (r.feasible) {
                    // Yatay telefonda duraklar once (grafik ekrani kaplamasin), grafik sonda
                    if (!wideLand) item { EnergyCard(state, r) }
                    item { Timeline(state, r, clockAt) }
                    itemsIndexed(r.stops) { i, s -> StopCard(i + 1, s, context, state, clockAt(s.routeKm), i == r.stops.size - 1, r.paramsUsed.maxChargePct) }
                    item { Arrival(state, r, clockAt(state.planRoute.totalKm())) }
                    if (wideLand) item { EnergyCard(state, r) }
                }
                if (r.warnings.isNotEmpty()) item { WarningsCard(r.warnings) }
            }
        }
    }
    if (wideLand) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) { header() }
        Column(Modifier.weight(0.58f).fillMaxHeight()) { body() }
    } else Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { header() }
        body()
    }
    when (sheet) {
        Sheet.TOLL -> DetailSheet(L("Ücretli yol"), R.drawable.ic_toll, { sheet = null }) {
            Text(state.tripInfo?.alternativeText ?: L("Ücretli yol bilgisi yok."), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { sheet = null; state.screen = Screen.PLAN }) { Text(L("Ücretli yol tercihini değiştir")) }
        }
        Sheet.NIGHT -> DetailSheet(L("Dağ yolu ve karanlık"), R.drawable.ic_mountain, { sheet = null }) { NightDetails(state) { sheet = null } }
        Sheet.WEATHER -> DetailSheet(L("Hava ve tüketim"), R.drawable.ic_thermo, { sheet = null }) {
            state.weatherText?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            KeyValue(L("Hesaplanan tüketim"), String.format(TR, L("%.0f Wh/km"), r.whPerKmUsed))
            val hv = r.paramsUsed.hvacWhPerKm()
            val wu = r.paramsUsed.warmupExtraKwh()
            val rs = r.paramsUsed.restartExtraKwh() * r.stops.size
            KeyValue(L("Bunun klima/ısıtma payı"), String.format(TR, L("%.0f Wh/km · yol boyu ≈ %.1f kWh"), hv, hv * r.totalKm / 1000 + wu + rs))
            if (wu + rs >= 0.05) KeyValue(L("İlk 30-40 dk yüksek kademe + mola sonrası"), String.format(TR, L("+%.1f kWh (dahil)"), wu + rs))
            Text(climateSummary(r.paramsUsed.climate), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            KeyValue(L("Güven payı"), pct(r.paramsUsed.consumptionBufferPct))
            KeyValue(L("Batarya sağlığı"), pct(state.batteryHealth.toDouble()))
            KeyValue(L("Rota verisi"), state.resultRouteSource.label)
        }
        Sheet.COST -> DetailSheet(L("Şarj ücreti"), R.drawable.ic_toll, { sheet = null }) {
            val v = state.planVehicle
            r.stops.forEachIndexed { i, st ->
                val pr = st.priceTlKwh()
                KeyValue("${i + 1}. ${prettyName(st.site.name)}",
                    String.format(TR, L("%.0f kWh × %s ≈ %,.0f TL"), st.energyKwh(v),
                        if (pr.isNaN()) "~" + String.format(TR, "%.2f", r.paramsUsed.defaultPriceTlKwh) else String.format(TR, "%.2f", pr),
                        st.costTl(v, r.paramsUsed.defaultPriceTlKwh)))
            }
            KeyValue(L("Toplam"), String.format(TR, L("≈ %,.0f TL"), r.totalCostTl(v)))
            Text(
                L("Liste fiyatları {0} tarihli; sarjfiyat.com.tr ve evrouteai.com'dan derlendi. ", state.pricesUpdated ?: "?") +
                    L("İstasyonda kampanya, konum/saat indirimi ya da zam olabilir. Şarj kaybı (~%8) dahil. ") +
                    (if (r.anyUnknownPrice()) L("Fiyatı bilinmeyen durakta ortalama fiyat kullanıldı. ") else "") +
                    L("Durak kartında işletmeci fiyatına dokunarak düzeltebilirsin."),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            KeyValue(L("Öncelik"), when (r.paramsUsed.costWeightMinPerTl) { 0.0 -> L("En hızlı"); 0.25 -> L("En ucuz"); else -> L("Dengeli") })
        }
        null -> {}
    }
}

/** Ust ozet: rota, buyuk toplam sure, km / durak / varis yuzdesi. */
@Composable
private fun Summary(state: AppState, r: PlanResult) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Ico(R.drawable.ic_route, size = 16.dp)
            Text(state.planRoute.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!r.feasible) {
            Text(L("Güvenli plan bulunamadı"), style = MaterialTheme.typography.headlineSmall, color = Tone.danger, fontWeight = FontWeight.SemiBold)
            Text(L("Nedeni aşağıda."), style = MaterialTheme.typography.bodyMedium)
            return
        }
        Text(dur(r.totalMin), fontSize = 34.sp, fontWeight = FontWeight.SemiBold, fontFamily = NumFont)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconText(R.drawable.ic_road, String.format(TR, L("%.0f km"), r.totalKm))
            IconText(R.drawable.ic_bolt, L("{0} durak", r.stops.size))
            IconText(R.drawable.ic_flag, L("varış {0}", pct(r.arriveDestSocPct)), color = socColor(r.arriveDestSocPct))
        }
        if (r.feasible) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val pv = state.planVehicle
            IconText(R.drawable.ic_car, L("sürüş {0}", dur(r.driveMin)), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (r.stops.isNotEmpty()) {
                IconText(R.drawable.ic_timer, L("şarj {0}", dur(r.totalMin - r.driveMin - r.waitMin)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconText(R.drawable.ic_battery_charging, String.format(TR, L("%.0f kWh"), r.stops.sumOf { it.energyKwh(pv) }),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (r.feasible && r.waitMin >= 1) Text(
            L("Olası soket bekleme ~{0} dk dahil (yoğunluk tahmini)", num(r.waitMin)),
            style = MaterialTheme.typography.labelLarge, color = Tone.warn
        )
        if (state.planOffsetKm > 0) Text(
            String.format(TR, L("Kalan yol: km %.0f'den, %s ile"), state.planOffsetKm, pct(r.paramsUsed.startSocPct)),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
        )
    }
}

/** Ucretli yol, karanlikta dag yolu ve hava icin tek satirlik cipler. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(state: AppState, r: PlanResult, info: TripInfo?, open: (Sheet) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val chosen = info?.chosen
        if (chosen != null && chosen.tollKm >= 0) {
            if (chosen.tollKm > 0.5) InfoChip(R.drawable.ic_toll, String.format(TR, L("%.0f km ücretli"), chosen.tollKm), Tone.warnBg, Tone.warn) { open(Sheet.TOLL) }
            else InfoChip(R.drawable.ic_toll, if (chosen.tollFree) L("Ücretsiz rota") else L("Ücretli yol yok"), Tone.okBg, Tone.success) { open(Sheet.TOLL) }
        }
        val night = info?.night
        if (info != null && info.mountains.isNotEmpty() && night != null) {
            if (night.hasDark()) InfoChip(R.drawable.ic_night, String.format(TR, L("%.0f km karanlık dağ"), night.darkKm), Tone.dangerBg, Tone.danger) { open(Sheet.NIGHT) }
            else InfoChip(R.drawable.ic_mountain, L("Dağlar gündüz"), Tone.okBg, Tone.success) { open(Sheet.NIGHT) }
        }
        val t = r.paramsUsed.tempOverrideC
        if (r.feasible && r.stops.isNotEmpty()) {
            state.priceVersion
            InfoChip(R.drawable.ic_toll, String.format(TR, L("≈ %,.0f TL şarj"), r.totalCostTl(state.planVehicle)),
                Tone.infoBg, MaterialTheme.colorScheme.onSurface) { open(Sheet.COST) }
        }
        InfoChip(R.drawable.ic_thermo, if (t != null) temp(t) else r.paramsUsed.season.label, Tone.infoBg, MaterialTheme.colorScheme.onSurface) { open(Sheet.WEATHER) }
        if (state.batteryHealth < 100f) InfoChip(R.drawable.ic_health, L("Sağlık {0}", pct(state.batteryHealth.toDouble())), Tone.infoBg, MaterialTheme.colorScheme.onSurface) { open(Sheet.WEATHER) }
    }
}

/** Karanlik/dag ayrintisi: kesimler, oneri ve tek dokunusla yeniden planlama. */
@Composable
private fun NightDetails(state: AppState, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val info = state.tripInfo ?: return
    val night = info.night ?: return
    Text(
        if (night.hasDark()) String.format(TR, L("Karanlıkta %.0f km dağ yolu var."), night.darkKm) else L("Dağlık kesimlerin tamamı gündüz geçiliyor."),
        style = MaterialTheme.typography.bodyLarge, color = if (night.hasDark()) Tone.danger else Tone.success
    )
    if (info.candidateCount > 1) Text(
        L("{0} alternatif rota karşılaştırıldı", info.candidateCount) +
            (if (info.darkCandidateCount == info.candidateCount && night.hasDark()) L("; hepsi karanlıkta dağdan geçiyor.") else "."),
        style = MaterialTheme.typography.bodyMedium
    )
    info.choiceNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    night.segments.forEach { g ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Ico(if (g.dark) R.drawable.ic_night else R.drawable.ic_sun, tint = if (g.dark) Tone.danger else Tone.warn)
            Text(
                String.format(TR, L("km %.0f–%.0f · %.0f m · %s"), g.terrain.startKm, g.terrain.endKm, g.terrain.maxElevM, clock(g.etaStartMs)),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    info.suggestedDepartureMs?.let { s ->
        HorizontalDivider()
        Text(L("Dağları gündüz geçmek için en yakın kalkış: {0}", dayClock(s)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Button(onClick = {
            state.departureMs = s
            state.season = state.autoSeason
            close()
            scope.launch { runPlan(state, context) }
        }) { Text(L("Kalkışı {0} yap ve yeniden planla", clock(s))) }
    }
    if (night.hasDark() && info.suggestedDepartureMs == null)
        Text(L("06:00–17:00 arasındaki hiçbir kalkışla dağlar gündüze denk gelmiyor. Yolculuğu bir şehirde konaklayarak ikiye bölmeyi düşün."),
            style = MaterialTheme.typography.bodyMedium)
}

/** Batarya yolculugu grafigi: yuzde km'ye gore, sarjda sicrar; kesikli cizgi istasyon rezervi. */
@Composable
private fun EnergyCard(state: AppState, r: PlanResult) {
    val total = state.planRoute.totalKm()
    val pts = buildList {
        add(0.0 to r.paramsUsed.startSocPct)
        r.stops.forEach { add(it.routeKm to it.arriveSocPct); add(it.routeKm to it.departSocPct) }
        add(total to r.arriveDestSocPct)
    }
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico(R.drawable.ic_battery_charging, tint = MaterialTheme.colorScheme.primary, size = 20.dp)
                Text(L("  Yol boyunca batarya"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(L("en düşük {0}", pct(pts.minOf { it.second })), style = MaterialTheme.typography.labelLarge,
                    color = energyColor(pts.minOf { it.second }))
            }
            EnergyChart(pts, r.stops.map { it.routeKm }, r.paramsUsed.reserveAtStationPct, total)
            Row(Modifier.fillMaxWidth()) {
                Text(L("0 km"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(L("- - rezerv {0}", pct(r.paramsUsed.reserveAtStationPct)), style = MaterialTheme.typography.labelSmall, color = Tone.danger,
                    modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(L("{0} km", num(total)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Yatay durak seridi: baslangic, sarj duraklari, varis ve saatleri. */
@Composable
private fun Timeline(state: AppState, r: PlanResult, clockAt: (Double) -> Long?) {
    val nodes = buildList {
        add(Triple(R.drawable.ic_trip_origin, clockAt(0.0)?.let { clock(it) } ?: L("Başlangıç"), false))
        r.stops.forEach { add(Triple(R.drawable.ic_bolt, clockAt(it.routeKm)?.let { t -> clock(t) } ?: L("km {0}", num(it.routeKm)), true)) }
        add(Triple(R.drawable.ic_flag, clockAt(state.planRoute.totalKm())?.let { clock(it) } ?: L("Varış"), false))
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            nodes.forEachIndexed { i, n ->
                if (i > 0) Box(Modifier.weight(1f).padding(horizontal = 2.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(Brand.gradient))
                Ico(n.first, size = if (n.third) 22.dp else 18.dp, tint = if (n.third) Brand.green else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            nodes.forEach { Text(it.second, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun StopCard(no: Int, s: PlanResult.Stop, context: Context, state: AppState, at: Long?, last: Boolean = false, maxC: Double = 80.0) {
    var open by remember { mutableStateOf(false) }
    val kind = s.site.placeKind()
    val dark = at != null && Sun.isDark(s.site.lat, s.site.lon, at)
    val lonely = dark && !s.site.isBusyPlace() && s.site.poiChecked()
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(40.dp).clip(rc(12)).background(Tone.okBg), contentAlignment = Alignment.Center) {
                    Ico(placeIcon(kind), tint = Tone.success, size = 22.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text("${no}. ${prettyName(s.site.name)}", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        at?.let { IconText(if (dark) R.drawable.ic_night else R.drawable.ic_clock, clock(it), color = if (lonely) Tone.danger else Color.Unspecified,
                            tint = if (lonely) Tone.danger else MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconText(R.drawable.ic_timer, L("{0} dk", num(s.chargeMin)))
                        IconText(R.drawable.ic_bolt, L("{0} kW", num(s.site.maxKw())))
                    }
                }
            }
            SocBar(s.arriveSocPct, s.departSocPct)
            state.priceVersion
            val pr = s.priceTlKwh()
            IconText(R.drawable.ic_toll,
                if (pr.isNaN()) String.format(TR, L("Fiyat bilinmiyor · ~%,.0f TL"), s.costTl(state.planVehicle, state.params().defaultPriceTlKwh))
                else String.format(TR, L("%.2f TL/kWh · ≈ %,.0f TL"), pr, s.costTl(state.planVehicle, pr)),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.departSocPct > 80.5) {
                val extra = tr.evrota.engine.EnergyModel.ChargeCurve(state.planVehicle).minutes(maxOf(80.0, s.arriveSocPct), s.departSocPct, s.site.maxKw())
                Text(L("%80 üstü yavaş dolar: bu kısım ~{0} dk", num(extra)), style = MaterialTheme.typography.labelMedium, color = Tone.warn)
            }
            if (lonely) Text(L("Karanlıkta tenha konum"), style = MaterialTheme.typography.labelMedium, color = Tone.danger)
            if (s.departSocPct < maxC - 1) Text(
                if (last) L("Varışa yetecek kadar (güven payı dahil).")
                else L("Bir sonraki durağa yetecek kadar (güven payı dahil). İstersen %{0}'e kadar doldurabilirsin.", num(maxC)),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.waitMin >= 3) Text(
                L("Yoğunluk: {0} · ~{1} dk bekleme olabilir", s.busyLevel.label, num(s.waitMin)) + (s.busyPeriod?.let { " (${it})" } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                color = if (s.waitMin >= 10) Tone.warn else MaterialTheme.colorScheme.onSurfaceVariant
            )
            CrowdHint(state, s.site)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clip(rc(8)).clickable { open = !open }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(L("{0} operatör · {1} soket", s.site.operators().size, s.site.dcSockets()), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Ico(R.drawable.ic_expand, modifier = Modifier.padding(start = 2.dp))
                }
                IconButton(onClick = { GoTo.request(state, s.site.lat, s.site.lon, prettyName(s.site.name)) }) { Ico(R.drawable.ic_navigate, size = 22.dp, desc = L("Git"), tint = MaterialTheme.colorScheme.primary) }
                IconButton(onClick = { shareStop(context, s) }) { Ico(R.drawable.ic_share, size = 22.dp, desc = L("Paylaş"), tint = MaterialTheme.colorScheme.primary) }
            }
            if (open) {
                s.site.stations.forEach { st ->
                    StationRow(st, context, state) {
                        if (!state.excludedIds.contains(st.id)) state.excludedIds.add(st.id)
                        val fullKm = state.planOffsetKm + s.routeKm
                        state.onroadKm = fullKm
                        state.onroadText = L("Durak: {0} (rota km {1})", prettyName(s.site.name), num(fullKm))
                        state.screen = Screen.ONROAD
                    }
                }
                val b = s.backup
                val critical = s.backupArriveSocPct < 0
                IconText(
                    R.drawable.ic_backup,
                    (if (b == null) L("Yedek: varış noktası") else L("Yedek: {0}", prettyName(b.name))) + " · ${pct(s.backupArriveSocPct)}",
                    color = if (critical) Tone.danger else Color.Unspecified
                )
                if (s.site.lateralKm > 0.3) IconText(R.drawable.ic_place, String.format(TR, L("Rotadan %.1f km sapma"), s.site.lateralKm))
                TextButton(onClick = { Journey.askSocket = Journey.AskSocket(s.site, 0L, s.chargeMin) }) { Text(L("Soket durumunu bildir")) }
            }
        }
    }
}

@Composable
private fun StationRow(st: Station, context: Context, state: AppState, onBroken: () -> Unit) {
    var edit by remember { mutableStateOf(false) }
    state.priceVersion
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(opName(st.operator) + (if (st.hotel) L(" (otel)") else ""), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                socketSummary(st),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                if (st.priceTlKwh.isNaN()) L("Fiyat yok · ekle") else String.format(TR, L("%.2f TL/kWh"), st.priceTlKwh) +
                    (if (!st.priceOther.isNaN()) String.format(TR, L(" (başka kaynak %.2f)"), st.priceOther) else "") + L(" · düzelt"),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(rc(6)).clickable { edit = true }.padding(vertical = 2.dp)
            )
        }
        IconButton(onClick = { GoTo.request(state, st.lat, st.lon, st.name) }) { Ico(R.drawable.ic_navigate, desc = L("Git")) }
        IconButton(onClick = onBroken) { Ico(R.drawable.ic_report, desc = L("Çalışmıyor"), tint = Tone.danger) }
    }
    if (edit) PriceDialog(state, st.priceName ?: st.operator, st.priceTlKwh) { edit = false }
}

/** Isletmeci DC fiyatini duzelt (yalnizca bu telefonda). */
@Composable
fun PriceDialog(state: AppState, name: String, current: Double, onDone: () -> Unit) {
    var text by remember { mutableStateOf(if (current.isNaN()) "" else String.format(TR, "%.2f", current)) }
    val value = text.replace(',', '.').toDoubleOrNull()?.takeIf { it in 1.0..50.0 }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDone,
        title = { Text(L("{0} DC fiyatı", prettyName(name))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(L("TL/kWh")) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                Text(L("Yalnızca bu telefonda kullanılır; yeni planlarda geçerli olur."), style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(enabled = value != null, onClick = { state.setPriceOverride(name, value); onDone() }) { Text(L("Kaydet")) } },
        dismissButton = {
            Row {
                if (state.priceOverrides.containsKey(name)) TextButton(onClick = { state.setPriceOverride(name, null); onDone() }) { Text(L("Listeye dön")) }
                TextButton(onClick = onDone) { Text(L("Vazgeç")) }
            }
        }
    )
}

/** Son bacak ve varis. */
@Composable
private fun Arrival(state: AppState, r: PlanResult, at: Long?) {
    SoftCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).clip(rc(10)).background(Tone.infoBg), contentAlignment = Alignment.Center) {
                Ico(R.drawable.ic_flag, size = 20.dp)
            }
            Column(Modifier.weight(1f)) {
                Text(state.planRoute.end().name, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    at?.let { IconText(R.drawable.ic_clock, clock(it)) }
                    IconText(R.drawable.ic_road, L("{0} km", num(r.lastLegKm)))
                    IconText(R.drawable.ic_battery, pct(r.arriveDestSocPct), color = socColor(r.arriveDestSocPct))
                }
            }
        }
    }
}

@Composable
private fun WarningsCard(warnings: List<String>) {
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            IconText(R.drawable.ic_report, L("Dikkat"), bold = true, tint = Tone.warn)
            warnings.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** Duragi paylas: arac uygulamasina (Bluelink, Kia Connect vb.) ya da mesajla gondermek icin. */
private fun shareStop(context: Context, s: PlanResult.Stop) {
    val url = String.format(java.util.Locale.US, "https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", s.site.lat, s.site.lon)
    val i = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        val name = prettyName(s.site.name)
        putExtra(Intent.EXTRA_SUBJECT, name)
        putExtra(Intent.EXTRA_TEXT, "${name}\n${url}")
    }
    context.startActivity(Intent.createChooser(i, L("Durağı gönder")))
}

private fun clock(ms: Long): String = java.text.SimpleDateFormat("HH:mm", TR).format(java.util.Date(ms))
private fun dayClock(ms: Long): String = java.text.SimpleDateFormat("d MMM HH:mm", TR).format(java.util.Date(ms))


fun tripPermissions(): Array<String> = buildList {
    add(android.Manifest.permission.ACCESS_FINE_LOCATION)
    add(android.Manifest.permission.ACCESS_COARSE_LOCATION)
    if (android.os.Build.VERSION.SDK_INT >= 33) add(android.Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()
