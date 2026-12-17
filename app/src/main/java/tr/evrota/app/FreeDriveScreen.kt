package tr.evrota.app

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.evrota.engine.FreeDrive

/** Serbest surus panosu: tahmini sarj ve menzil, onundeki istasyonlar, son guvenli istasyon. */
/** Serbest surus sarj karti: tahmini sarj, menzil, "Sarji gir" ve "Soyle". */
@Composable
fun FreeSocCard(compact: Boolean, onEnter: () -> Unit) {
    val context = LocalContext.current
    val soc = Journey.freeSoc ?: 0.0
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L("Tahmini şarj"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(if (Journey.freeDestOk) L("Varışa yetiyor") else Journey.freeRangeKm?.let { String.format(TR, L("≈ %.0f km menzil"), it) } ?: "",
                    style = MaterialTheme.typography.labelLarge, color = if (Journey.freeDestOk) Tone.success else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            BatteryGauge(soc)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(L("Şarjı gir"), onEnter, Modifier.weight(1f), icon = R.drawable.ic_battery_charging, height = 46.dp)
                OutlinedButton(onClick = { Journey.say(context, Journey.freeStatus()) }, modifier = Modifier.weight(1f)) {
                    Ico(R.drawable.ic_info, tint = MaterialTheme.colorScheme.primary); Text(L("  Söyle"))
                }
            }
            if (!compact) Text(L("Telefon aracın gerçek şarjını bilmez; şarj ettikten sonra ya da araç ekranı farklı gösterdiğinde gir."),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Ust cubuktan sarj penceresi istegi. */
object FreeUi {
    var socRequest by mutableStateOf(false)
    /** Listede: false = onerilen (tercihlere uyan) istasyonlar, true = rota boyunca hepsi (5 km koridor). */
    var listAll by mutableStateOf(false)
}

/** Sarj girme penceresi; istasyonda durunca (askSoc) kendiliginden acilir. */
@Composable
fun FreeSocDialog(open: Boolean, onClose: () -> Unit) {
    if (!open && Journey.askSoc == null) return
    var v by remember { mutableFloatStateOf((Journey.freeSoc ?: 50.0).toFloat().coerceIn(3f, 100f)) }
    AlertDialog(
        onDismissRequest = { onClose(); Journey.askSoc = null },
        title = { Text(Journey.askSoc?.let { L("{0}: şarjın şimdi kaç?", it) } ?: L("Şarjın şimdi kaç?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BatteryGauge(v.toDouble())
                EnergySlider(v, { v = Math.round(it).toFloat() }, 3f..100f)
            }
        },
        confirmButton = { TextButton(onClick = { Journey.confirmSoc(v.toDouble()); onClose() }) { Text(L("Kaydet")) } },
        dismissButton = { TextButton(onClick = { onClose(); Journey.askSoc = null }) { Text(L("Vazgeç")) } }
    )
}

/** Menudeki "Sarj durumu" sekmesi (yatay ekranda listeye yer acmak icin karttan ayrildi). */
@Composable
fun FreeSocScreen(state: AppState) {
    var dialog by remember { mutableStateOf(false) }
    if (!Journey.freeActive) { FreeDriveScreen(state); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FreeSocCard(compact = false) { dialog = true }
        OutlinedButton(onClick = { state.screen = Screen.FREE }, modifier = Modifier.fillMaxWidth()) { Text(L("Haritaya dön")) }
    }
    FreeSocDialog(dialog) { dialog = false }
}

@Composable
fun FreeDriveScreen(state: AppState) {
    val context = LocalContext.current
    var socDialog by remember { mutableStateOf(false) }
    if (!Journey.freeActive) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(L("Serbest sürüş kapalı"), style = MaterialTheme.typography.titleLarge)
            Text(L("Plan ekranında ‘Serbest’i seçip yola çıkabilirsin."))
            OutlinedButton(onClick = { state.freeMode = true; state.screen = Screen.PLAN }) { Text(L("Plan ekranına git")) }
        }
        return
    }
    val ahead = Journey.freeAhead
    state.priceVersion // fiyat duzeltmesinde yeniden ciz
    val landscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE

    // "x sn once" icin saniyede bir tazele
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); now = System.currentTimeMillis() } }

    val header: @Composable () -> Unit = {
        // Dar panel icin alt alta: baslik, konum yasi, rota disi uyarisi (sagda gizle dugmesine yer)
        Column(Modifier.padding(end = 30.dp)) {
            Text(if (Journey.offRoute) L("Yakındaki istasyonlar") else L("Önündeki istasyonlar"),
                style = MaterialTheme.typography.titleSmall, color = Tone.success, fontWeight = FontWeight.SemiBold, maxLines = 1)
            val age = if (Journey.lastFixMs > 0) (now - Journey.lastFixMs) / 1000 else -1
            Text(
                when {
                    age < 0 -> L("GPS bekleniyor")
                    age > 60 -> L("konum {0} dk önce", age / 60)
                    else -> L("konum {0} sn önce", age)
                } + (Journey.currentKm?.takeIf { !Journey.offRoute }?.let { String.format(TR, L(" · km %.0f"), it) } ?: ""),
                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (age > 60) Tone.warn else MaterialTheme.colorScheme.onSurfaceVariant
            )
            PinLegend(Modifier.padding(top = 2.dp), free = true)
            if (Journey.offRoute) Text(L("Rotanın dışındasın · mesafeler yaklaşık"),
                style = MaterialTheme.typography.labelSmall, color = Tone.warn, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val rows: LazyListScope.() -> Unit = {
        item {
            // Onerilen (planlama tercihleri) ya da rota boyunca tumu (5 km koridor, haritadakilerle ayni)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = !FreeUi.listAll, onClick = { FreeUi.listAll = false }, label = { Text(L("Önerilen"), maxLines = 1) })
                FilterChip(selected = FreeUi.listAll, onClick = { FreeUi.listAll = true },
                    label = { Text(L("Tümü ({0})", Journey.freeAlong.size), maxLines = 1) })
            }
        }
        val list = if (FreeUi.listAll) Journey.freeAlong else ahead
        if (list.isEmpty()) item { Text(L("Önünde istasyon görünmüyor."), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { (if (FreeUi.listAll) "a-" else "o-") + it.site.id }) { a -> AheadRow(a) {
            Nav.detourTo(a.site.lat, a.site.lon)
        } }
    }

    // Sarj karti menude ("Sarj durumu") ve ust cubukta; burada yalniz harita + sabit, canli liste.
    val panel: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Spacer(Modifier.size(6.dp))
            header()
            Spacer(Modifier.size(6.dp))
            // Dikeyde liste icerigi kadar yer kaplar (en fazla ekranin %45i), kalan alan haritanin
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                rows()
                item { Spacer(Modifier.size(8.dp)) }
            }
        }
    }
    // Varis saati ve varista tahmini sarj (serbest surus: durak planlanmaz, yalniz surus suresi)
    @Composable
    fun androidx.compose.foundation.layout.BoxScope.freeHud() {
        Journey.freeSoc // tazeleme
        val f = Journey.free
        val total = state.route.totalKm()
        val done = f?.km()?.takeIf { !it.isNaN() }
        val navMin = Nav.banner?.remainingMin?.takeIf { !it.isNaN() }
        val eta = navMin ?: done?.let { (total - it).coerceAtLeast(0.0) / (state.routeAvgSpeedKmh ?: 85.0) * 60 }
        MapHud(Modifier.align(Alignment.BottomStart), eta, f?.socAt(total))
    }
    val freeMap: @Composable (Modifier) -> Unit = { mod ->
        // Tarif seridi haritanin ustune biner (harita kuculmez)
        Box(mod) {
            LiveDriveMap(state.route, Journey.carLat, Journey.carLon, corridorPins(Journey.freeAlong, Journey.freeLastSafe), Modifier.fillMaxSize(),
                Journey.carBearing, state.carIconStyle, CAR_COLORS[state.carIconColor.coerceIn(0, CAR_COLORS.size - 1)].first,
                if (Nav.enabled) Nav.polyline() else null, Nav.enabled, state.mapHeadingUp, Journey.carSpeedKmh,
                onGo = { p -> goToStation(context, state, p) })
            NavBanner(overlay = true)
            freeHud()
        }
    }
    if (landscape) {
        // Arac ekrani duzeni: harita %70, sagda liste %30 (gizlenebilir)
        MapWithSidePanel(state, freeMap, panel)
    } else {
        // Dikey: ustte harita, altta sabit liste
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LiveDriveMap(state.route, Journey.carLat, Journey.carLon, corridorPins(Journey.freeAlong, Journey.freeLastSafe), Modifier.fillMaxSize(),
                    Journey.carBearing, state.carIconStyle, CAR_COLORS[state.carIconColor.coerceIn(0, CAR_COLORS.size - 1)].first,
                    if (Nav.enabled) Nav.polyline() else null, Nav.enabled, state.mapHeadingUp, Journey.carSpeedKmh,
                onGo = { p -> goToStation(context, state, p) })
                NavBanner(overlay = true)
                freeHud()
            }
            panel(Modifier.fillMaxWidth().heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp).padding(horizontal = 12.dp))
        }
    }
    FreeSocDialog(socDialog || FreeUi.socRequest) { socDialog = false; FreeUi.socRequest = false }
}

@Composable
private fun AheadRow(a: FreeDrive.Ahead, onGo: () -> Unit) {
    // Dar panele sigsin diye sikistirilmis satir (yatay %30 ve dikey ayni boyut)
    val s = a.site
    val price = s.priceTlKwh()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(rc(12))
            .background(if (a.lastSafe) Tone.warnBg else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onGo).padding(horizontal = 8.dp, vertical = 6.dp).alpha(if (a.reachable) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(44.dp)) {
            Text((if (a.approx) "≈" else "") + (if (a.distKm < 10) String.format(TR, "%.1f", maxOf(0.0, a.distKm)) else num(a.distKm)),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text("km", style = MaterialTheme.typography.labelSmall, color = muted)
        }
        Column(Modifier.weight(1f)) {
            Text(prettyName(s.name), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(
                L("{0} kW", num(s.maxKw())),
                if (s.stations.size > 1) L("{0} ist.", s.stations.size) else null,
                when (s.side()) { tr.evrota.engine.Site.Side.SAME -> L("yönünde"); tr.evrota.engine.Site.Side.OPPOSITE -> L("karşı yön"); else -> null },
                placeLabel(s)
            ).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Isletmeciler ve soket ayrintisi (AC/DC)
            Text(s.stations.map { opName(it.operator) }.distinct().joinToString(", ") + " · " + socketSummary(s.stations[0]),
                style = MaterialTheme.typography.labelSmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Fiyat varis satirinda: dar panelde kesilmesin
            Row {
                Text(if (a.lastSafe) L("Son · varış {0}", pct(a.arriveSocPct)) else if (a.reachable) L("varış {0}", pct(a.arriveSocPct)) else L("şarj yetmez"),
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1,
                    color = when { !a.reachable -> Tone.danger; a.lastSafe -> Tone.warn; else -> energyColor(a.arriveSocPct) })
                if (!price.isNaN()) Text(String.format(TR, L(" · %.2f TL"), price), style = MaterialTheme.typography.labelSmall,
                    color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Box(Modifier.size(30.dp).clip(rc(10)).background(Tone.okBg), contentAlignment = Alignment.Center) {
            Ico(R.drawable.ic_navigate, size = 16.dp, tint = Tone.success)
        }
    }
}
