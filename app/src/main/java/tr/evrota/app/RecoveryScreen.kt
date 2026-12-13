package tr.evrota.app

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.evrota.engine.Recovery
import tr.evrota.engine.Site

/**
 * Durak kacirildi: mevcut konum ve onaylanan sarjla secenekler.
 * Sira: geri donus (yakinsa) / ileride sarj → yavaslama → acil → hicbiri.
 */
@Composable
fun RecoveryScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val m = Journey.missed
    val hereKm = Journey.currentKm ?: m?.atKm ?: state.onroadKm
    val expected = m?.expectedSoc ?: hereKm?.let { Journey.expectedAt(it) }
    var soc by remember(m) { mutableFloatStateOf((expected ?: 30.0).toFloat().coerceIn(3f, 100f)) }
    var usedSoc by remember(m) { mutableStateOf<Float?>(null) }
    var options by remember(m) { mutableStateOf<List<Recovery.Option>?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun compute() {
        val km = hereKm ?: return
        busy = true
        val s = soc
        scope.launch {
            val params = state.params().also { it.warmupAtStart = false }
            val list = withContext(Dispatchers.Default) {
                Recovery.options(state.route, state.stations, state.excludedIds.toSet(), state.planVehicle, params,
                    km, s.toDouble(), state.siteFilter(), m?.fullKm ?: Double.NaN, m?.lateralKm ?: 0.0)
            }
            // Geri donus 10 km'den kisaysa en ustte: genelde en guvenli ve en hizli cozum
            options = list.sortedBy { o ->
                when (o.kind) {
                    Recovery.Kind.GO_BACK -> if (o.backKm <= 10) 0 else 2
                    Recovery.Kind.AHEAD -> 1
                    Recovery.Kind.SLOW_DOWN -> 3
                    Recovery.Kind.EMERGENCY -> 4
                    else -> 5
                }
            }
            usedSoc = s
            busy = false
        }
    }
    LaunchedEffect(m, hereKm != null) { if (options == null) compute() }

    fun apply(o: Recovery.Option) {
        val rp = o.replan ?: return
        state.result = rp.result
        state.planRoute = rp.route
        state.planOffsetKm = rp.fromKm
        state.resultRouteSource = state.routeSource
        state.resultTab = 0
        if (Journey.active) Journey.configure(state)
        if (o.cruiseKmh < 110) Journey.say(context, L("Hızını saatte {0} kilometreye düşür. Klima ve ısıtmayı kıs.", num(o.cruiseKmh)))
        state.screen = Screen.DRIVE
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Baslik
        Surface(shape = RoundedCornerShape(18.dp), color = Tone.dangerBg, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Ico(R.drawable.ic_report, tint = Tone.danger, size = 34.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(if (m != null) L("Durağı geçtin") else L("Şarj seçenekleri"), style = MaterialTheme.typography.titleLarge,
                        color = Tone.danger, fontWeight = FontWeight.Bold)
                    m?.let { Text(it.name, style = MaterialTheme.typography.bodyLarge) }
                    if (m != null && hereKm != null) Text(String.format(TR, L("%.0f km geride kaldı"), maxOf(0.0, hereKm - m.fullKm)),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (hereKm == null) {
            Text(L("Konumun bilinmiyor. ‘Yolda güncelle’ ekranından konumunu belirle."), color = Tone.danger)
            OutlinedButton(onClick = { state.screen = Screen.ONROAD }) { Text(L("Yolda güncelle")) }
            return@Column
        }

        // Sarj onayi
        SoftCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L("Araç ekranındaki şarj"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    expected?.let { Text(L("tahmin {0}", pct(it)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                BatteryGauge(soc.toDouble())
                EnergySlider(soc, { soc = Math.round(it).toFloat() }, 3f..100f)
                if (usedSoc != null && usedSoc != soc && !busy)
                    GradientButton(L("Bu şarjla yeniden hesapla"), { compute() }, Modifier.fillMaxWidth(), height = 46.dp)
            }
        }

        if (busy || options == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(L("  Seçenekler hesaplanıyor…"))
            }
        } else options!!.forEach { o -> OptionCard(o, m, hereKm, { apply(o) }) {
            // Geri donus: alarmi sustur, kacan duragi yeniden izle, navigasyonu ac
            // Kacan durak yeniden izlenir; yol tarifi hedef listesinden ona doner
            m?.let { Journey.rearm(it.index) }
            state.screen = if (Journey.freeActive) Screen.FREE else Screen.DRIVE
        } }

        TextButton(onClick = { Journey.missed = null; state.screen = if (Journey.freeActive) Screen.FREE else Screen.RESULT }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(L("Uyarıyı kapat"))
        }
    }
}

@Composable
private fun OptionCard(o: Recovery.Option, m: Journey.Missed?, hereKm: Double, onApply: () -> Unit, onGoBack: () -> Unit) {
    val context = LocalContext.current
    val first = o.firstStop()
    val stopLine = first?.let {
        String.format(TR, L("%s · %.0f km ileride · varışta %s"), prettyName(it.site.name), it.routeKm, pct(it.arriveSocPct))
    }
    when (o.kind) {
        Recovery.Kind.AHEAD -> Option(R.drawable.ic_ev_station, Tone.success, Tone.okBg, L("İleride şarj et"),
            listOfNotNull(stopLine, L("Hız ve rezerv kuralların korunuyor.")), L("Bu planı kullan"), onApply)
        Recovery.Kind.GO_BACK -> Option(R.drawable.ic_alt_route, Brand.cyan, Tone.infoBg, L("Kaçan durağa geri dön"),
            listOf(
                String.format(TR, L("≈ %.0f km · varışta ~%s · +%s"), o.backKm, pct(o.arriveSocPct), dur(o.extraMin)),
                L("İlk kavşaktan dön. Tesise karşı yönden giriş olmayabilir; olmazsa tekrar dönmen gerekir.")
            ), L("Geri dönüş yolunu aç"), onGoBack)
        Recovery.Kind.SLOW_DOWN -> Option(R.drawable.ic_tune, Tone.warn, Tone.warnBg, L("Hızını {0} km/h'e düşür", num(o.cruiseKmh)),
            listOfNotNull(stopLine, L("Yavaş sürüş tüketimi azaltır; klima ve ısıtmayı kısmak da yardımcı olur.")), L("Yavaş planı kullan"), onApply)
        Recovery.Kind.EMERGENCY -> Option(R.drawable.ic_report, Tone.danger, Tone.dangerBg, L("Acil: {0} km/h, düşük rezerv", num(o.cruiseKmh)),
            listOfNotNull(stopLine, L("Varışta güven payı çok az ve yedek istasyon yok. Sağ şeritte sabit hız; klima ve ısıtma kapalı.")),
            L("Acil planı kullan"), onApply)
        Recovery.Kind.NONE -> Option(R.drawable.ic_report, Tone.danger, Tone.dangerBg, L("Menzil içinde istasyon yok"),
            listOf(
                L("Hızını 80 km/h'e düşür ve ilk dinlenme tesisinde ya da akaryakıt istasyonunda güvenli şekilde dur."),
                L("Kasko / yol yardım hattını ara. Tehlikedeysen 112.")
            ), L("Yakındaki şarj istasyonlarını ara")) {
            launchIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(L("şarj istasyonu")))))
        }
    }
    if (o.kind == Recovery.Kind.NONE) TextButton(onClick = {
        launchIntent(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))
    }) { Text(L("112'yi ara"), color = Tone.danger) }
}

@Composable
private fun Option(@DrawableRes icon: Int, fg: Color, bg: Color, title: String, lines: List<String>, action: String, onClick: () -> Unit) {
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                    Ico(icon, tint = fg, size = 22.dp)
                }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 12.dp))
            }
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(action) }
        }
    }
}

/** Yolculuk modu acikken ust serit: siradaki durak, mesafe, tahmini sarj; durak kactiysa kirmizi. */
@Composable
fun JourneyBar(state: AppState) {
    if (!Journey.active) return
    val context = LocalContext.current
    val m = Journey.missed
    val o = Journey.offer
    if (m == null && o != null) {
        // Daha iyi istasyon onerisi
        Row(
            Modifier.fillMaxWidth().background(Tone.okBg).padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Ico(R.drawable.ic_ev_station, tint = Tone.success, size = 20.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(L("Daha iyi istasyon: {0}", prettyName(o.site.name)), style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val gain = listOfNotNull(
                    o.savedMin.takeIf { it >= 1 }?.let { "−${dur(it)}" },
                    o.savedTl.takeIf { it >= 1 }?.let { String.format(TR, L("−%.0f TL"), it) },
                    Journey.currentKm?.let { String.format(TR, L("%.0f km sonra"), maxOf(0.0, o.siteKm - it)) }
                )
                Text(gain.joinToString(" · "), style = MaterialTheme.typography.labelSmall)
            }
            TextButton(onClick = { Journey.offer = null }) { Text(L("Hayır")) }
            TextButton(onClick = { Journey.acceptOffer(context, state) }) { Text(L("Gir"), fontWeight = FontWeight.Bold) }
        }
        return
    }
    if (m == null && Journey.freeActive) {
        if (state.screen == Screen.FREE) return
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { state.screen = Screen.FREE }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Ico(R.drawable.ic_alt_route, tint = Brand.green, size = 20.dp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(L("Serbest sürüş · tahmini {0}", pct(Journey.freeSoc ?: 0.0)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(listOfNotNull(
                    if (Journey.freeDestOk) L("varışa yetiyor") else Journey.freeRangeKm?.let { String.format(TR, L("≈ %.0f km menzil"), it) },
                    Journey.message ?: if (Journey.currentKm == null) L("GPS bekleniyor") else null
                ).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { Journey.end(context, state) }) { Text(L("Bitir")) }
        }
        return
    }
    // Yolculuk haritasinda bilgi ust cubukta; yalnizca kacan durak uyarisi serit olarak kalir
    if (m == null && state.screen == Screen.DRIVE) return
    val bg = if (m != null) Tone.dangerBg else MaterialTheme.colorScheme.surfaceContainerHigh
    Row(
        Modifier.fillMaxWidth().background(bg)
            .clickable { state.screen = if (m != null) Screen.RECOVERY else Screen.DRIVE }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Ico(if (m != null) R.drawable.ic_report else R.drawable.ic_bolt, tint = if (m != null) Tone.danger else Brand.green, size = 20.dp)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            if (m != null) {
                Text(L("Durak kaçtı: {0}", m.name), style = MaterialTheme.typography.labelLarge, color = Tone.danger, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(L("Seçenekler için dokun"), style = MaterialTheme.typography.labelSmall)
            } else {
                Text(Journey.nextName?.let { L("Sıradaki: {0}", it) } ?: L("Varışa gidiliyor"), style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                val parts = listOfNotNull(
                    Journey.nextDistKm?.let { String.format(TR, L("%.0f km"), maxOf(it, 0.0)) },
                    Journey.nextExpectedSoc?.let { L("tahmini {0}", pct(it)) },
                    Journey.message ?: if (Journey.currentKm == null) L("GPS bekleniyor") else null
                )
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
        TextButton(onClick = { Journey.end(context, state) }) { Text(L("Bitir")) }
    }
}


/** Durakta / varista sarj sorusu: gelis (ve cikis) yuzdesi. Tahminleri ve tuketim olcumunu duzeltir. */
@Composable
fun ChargeDialog(state: AppState) {
    val a = Journey.askCharge ?: return
    val onlyArrive = a.expDepart.isNaN()
    var arr by remember(a) { mutableFloatStateOf((if (a.expArrive.isNaN()) 30.0 else a.expArrive).toFloat().coerceIn(1f, 100f)) }
    var dep by remember(a) { mutableFloatStateOf((if (onlyArrive) 80.0 else a.expDepart).toFloat().coerceIn(1f, 100f)) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { },
        title = { Text(if (onlyArrive) L("Varışta şarj kaç?") else L("{0}: şarj", a.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (onlyArrive) L("Araç ekranındaki değeri gir; gerçek tüketimin ölçülür.") else L("Şarja başlarken ve bitirirken araç ekranındaki yüzde."),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (onlyArrive) L("Şimdi") else L("Geldiğimde"), modifier = Modifier.weight(1f))
                    ValuePill(pct(arr.toDouble()))
                }
                EnergySlider(arr, { arr = Math.round(it).toFloat() }, 1f..100f)
                if (!onlyArrive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Çıkarken"), modifier = Modifier.weight(1f))
                        ValuePill(pct(dep.toDouble()))
                    }
                    EnergySlider(dep, { dep = Math.round(it).toFloat() }, 1f..100f)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = onlyArrive || dep >= arr, onClick = {
                Journey.recordCharge(arr.toDouble(), if (onlyArrive) null else dep.toDouble())
                if (onlyArrive) Journey.finishLog(state)
            }) { Text(L("Kaydet")) }
        },
        dismissButton = { TextButton(onClick = { Journey.askCharge = null; if (onlyArrive) Journey.finishLog(state) }) { Text(L("Atla")) } }
    )
}
