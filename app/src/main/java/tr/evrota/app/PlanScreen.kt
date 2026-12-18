package tr.evrota.app

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import tr.evrota.engine.EnergyModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = state.vehicle
    var seasonDialog by remember { mutableStateOf(false) }
    var destSuggest by remember { mutableStateOf<tr.evrota.engine.DestinationCheck.Suggestion?>(null) }
    // Serbest surus: rota hazirlanir, izin alinir, yolculuk modu durak planlamadan baslar
    val freeStart = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) { res ->
        val loc = res[android.Manifest.permission.ACCESS_FINE_LOCATION] == true || res[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (loc) {
            Journey.startFree(context, state)
            state.screen = Screen.FREE
        } else state.planError = L("Serbest sürüş için konum izni gerekli: tahmini şarj ve istasyon uyarıları konuma göre hesaplanır.")
    }

    fun startPlan() {
        scope.launch {
            runPlan(state, context)
            if (state.freeMode && state.planError == null && state.result != null) {
                state.screen = Screen.PLAN
                freeStart.launch(tripPermissions())
            }
        }
    }

    destSuggest?.let { s -> DestSuggestDialog(state, s) { destSuggest = null; startPlan() } }

    // Alcak yatay ekran (telefon yatay): iki sutun; solda nereden-nereye, sagda ayarlar ve planla dugmesi
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val wideLand = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && cfg.screenHeightDp < 500
    val leftPart: @Composable () -> Unit = {
            ModeSwitch(state)
            // 0.61: bu girdilerle yapilmis plan duruyorsa (baska sayfaya gidip donunce) ona tek dokunusla don
            val last = state.result
            if (last != null && !state.freeMode) Row(
                Modifier.fillMaxWidth().clip(rc(14)).background(Tone.okBg).clickable { state.resultTab = 0; state.screen = Screen.RESULT }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Ico(R.drawable.ic_route, size = 20.dp, tint = Tone.success)
                Column(Modifier.weight(1f)) {
                    Text(L("Planın hazır"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(if (last.feasible) L("{0} durak · {1}", last.stops.size, dur(last.totalMin)) else L("Plan çıkmadı · ayrıntıyı gör"),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(L("Göster →"), style = MaterialTheme.typography.labelLarge, color = Tone.success, fontWeight = FontWeight.Bold)
            }
            TripCard(state)

    }
    val rightPart: @Composable () -> Unit = {
            // Arac, kalkis, ucretli yol, mevsim, guvenlik: tek dokunusluk cipler
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoChip(R.drawable.ic_electric_car, L("{0} {1} kWh", v.model, kwh(state.vehicle.usableKwh)),
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { state.screen = Screen.PROFILE }
                InfoChip(R.drawable.ic_clock, state.departureMs?.let { shortDate(it) } ?: L("Şimdi"),
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { pickDeparture(context, state) }
                InfoChip(R.drawable.ic_toll, if (state.avoidTolls) L("Yalnız ücretsiz yollar") else L("Ücretli yollar dahil"),
                    if (state.avoidTolls) Tone.okBg else MaterialTheme.colorScheme.surfaceContainer,
                    if (state.avoidTolls) Tone.success else MaterialTheme.colorScheme.onSurface) {
                    state.avoidTolls = !state.avoidTolls
                    state.result = null
                    state.candidates?.let { c -> applyRoute(state, c.preferred(state.avoidTolls).first(), state.routeSource, state.routeKey ?: "") }
                }
                InfoChip(R.drawable.ic_thermo, "${state.season.label} · ${temp(state.season.defaultTempC)}",
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { seasonDialog = true }
                if (!state.freeMode) InfoChip(
                    when (state.planPriority) { 0 -> R.drawable.ic_bolt_round; 2 -> R.drawable.ic_toll; else -> R.drawable.ic_tune },
                    when (state.planPriority) { 0 -> L("Öncelik: en hızlı"); 2 -> L("Öncelik: en ucuz"); else -> L("Öncelik: dengeli") },
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface
                ) { state.planPriority = (state.planPriority + 1) % 3; state.result = null }
                InfoChip(R.drawable.ic_shield, when (state.currentPreset()) { 0 -> L("Hazır ayar: Güvenli"); 1 -> L("Hazır ayar: Dengeli"); 2 -> L("Hazır ayar: Hızlı"); else -> L("Hazır ayar: Özel") },
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { state.screen = Screen.SETTINGS }
            }

            // Yola cikis sarji: batarya gorseli + o sarjla yaklasik otoyol menzili
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ico(R.drawable.ic_battery_charging, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                        Text(L("  Yola çıkış şarjı"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        val pv = state.planVehicle
                        val wh = EnergyModel.whPerKm(pv, state.season.defaultTempC, state.climate(), 110.0, 95.0)
                        if (wh > 0) Text(String.format(TR, L("≈ %.0f km"), pv.usableKwh * state.startSoc / 100 * 1000 / wh),
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BatteryGauge(state.startSoc.toDouble(), onChange = { state.startSoc = it }, range = 20f..100f)
                    // 0.63: Android Auto'dan pil okunuyorsa kaynak gosterilir (elle degistirilebilir)
                    if (CarData.socFresh()) Text(L("Araçtan alındı · {0}", pct(CarData.socPct)) +
                        (CarData.rangeKm.takeIf { !it.isNaN() }?.let { String.format(TR, L(" · araç menzili %.0f km"), it) } ?: ""),
                        style = MaterialTheme.typography.labelMedium, color = Tone.success)
                }
            }
            state.routeMessage?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (!state.freeMode) ChargeRuleNote(state)
    }
    val bottomBar: @Composable () -> Unit = {
        // Sabit alt cubuk: hata + planla
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.planError?.let { Text(it, color = Tone.danger, style = MaterialTheme.typography.bodyMedium) }
                GradientButton(L("Rotayı planla"), {
                    // Varis noktasinda hizli sarj azsa once sor (hedef basina bir kez)
                    val sug = state.destinationSuggestion()
                    if (sug != null) destSuggest = sug else startPlan()
                },
                    Modifier.fillMaxWidth(), icon = R.drawable.ic_route, enabled = !state.busy) {
                    if (state.busy) Row(verticalAlignment = Alignment.CenterVertically) {
                        BoltLoader(22.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(state.busyText, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else Row(verticalAlignment = Alignment.CenterVertically) {
                        Ico(R.drawable.ic_route, tint = Brand.onBrand, size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(if (state.freeMode) L("Serbest yola çık") else L("Rotayı planla"), color = Brand.onBrand,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
    if (wideLand) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) { leftPart() }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) { rightPart() }
            bottomBar()
        }
    } else Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            leftPart()
            rightPart()
        }
        bottomBar()
    }

    if (seasonDialog) AlertDialog(
        onDismissRequest = { seasonDialog = false },
        confirmButton = { TextButton(onClick = { seasonDialog = false }) { Text(L("Tamam")) } },
        title = { Text(L("Mevsim")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("Kalkış tarihine göre otomatik: {0}. Hava tahmini varsa o kullanılır.", state.autoSeason.label), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EnergyModel.Season.values().forEach { se ->
                        FilterChip(selected = state.season == se, onClick = { state.season = se; state.result = null }, label = { Text(se.label) })
                    }
                }
                Text(String.format(TR, L("%s ile tahmini tüketim: %.0f Wh/km"), temp(state.season.defaultTempC),
                    EnergyModel.whPerKm(v, state.season.defaultTempC, state.climate(), 110.0, 95.0)), style = MaterialTheme.typography.labelMedium)
            }
        }
    )
}

private fun shortDate(ms: Long): String = java.text.SimpleDateFormat("d MMM HH:mm", TR).format(java.util.Date(ms))

/** Tarih, ardindan saat secimi (Android'in kendi diyaloglari). */
private fun pickDeparture(context: android.content.Context, state: AppState) {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = state.departureMs ?: System.currentTimeMillis() }
    android.app.DatePickerDialog(context, { _, y, m, d ->
        android.app.TimePickerDialog(context, { _, h, min ->
            val c = java.util.Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(java.util.Calendar.MILLISECOND, 0) }
            state.departureMs = c.timeInMillis
            state.season = state.autoSeason
            state.result = null
        }, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE), true).show()
    }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).apply {
        datePicker.minDate = System.currentTimeMillis() - 60_000
        setButton(android.content.DialogInterface.BUTTON_NEUTRAL, L("Şimdi")) { _, _ ->
            state.departureMs = null
            state.season = state.autoSeason
            state.result = null
        }
    }.show()
}


/** Planli / Serbest secimi. */
@Composable
private fun ModeSwitch(state: AppState) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(false to L("Planlı"), true to L("Serbest")).forEach { (free, label) ->
            val sel = state.freeMode == free
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50))
                    .background(if (sel) Brand.gradient else androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Transparent))
                    .clickable { state.freeMode = free },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Ico(if (free) R.drawable.ic_alt_route else R.drawable.ic_route, size = 18.dp,
                        tint = if (sel) Brand.onBrand else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("  ${label}", color = if (sel) Brand.onBrand else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
    if (state.freeMode) Text(
        L("Durak planlanmaz. Yolda önündeki istasyonları görürsün; şarj azalınca ve menzildeki son istasyona yaklaşınca sesli uyarı alırsın."),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}


/** Plan oncesi bilgi: hangi sarj kuraliyla planlanacagi (varsayilan: %25 ile gir, %80 ile cik). */
@Composable
private fun ChargeRuleNote(state: AppState) {
    val r = num(state.reserve.toDouble()); val m = num(state.maxCharge.toDouble()); val d = num(state.effectiveReserveDest().toDouble())
    val head = if (state.currentPreset() == 1) L("Varsayılan şarj kuralı") else L("Şarj kuralın")
    val body = if (state.chargeToMax)
        L("İstasyona en az %{0} şarjla girilir, {1} kadar şarj edilip çıkılır. Son durakta yalnızca varışa (en az %{2}) yetecek kadar şarj edilir.", r, pctTo(state.maxCharge.toDouble()), d)
    else L("En az durakla planlanır. İstasyona en az %{0} şarjla girilir; her durakta bir sonraki durağa yetecek kadar (en çok %{1}) şarj edilir. Varışta en az %{2}.", r, m, d)
    val destNote = if (state.effectiveReserveDest() > state.reserveDest)
        L(" Varış çevresinde hızlı şarj az: bu yolculukta varış en az %{0}.", d) else ""
    val extra = destNote + L(" Klima/ısıtma ayarın tüketime eklenir") + (if (state.busyAware) L("; bayram/tatil yoğunluğu hesaba katılır.") else ".")
    Row(
        Modifier.fillMaxWidth().clip(rc(14)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable { state.screen = Screen.SETTINGS }.padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Ico(R.drawable.ic_battery_charging, size = 18.dp, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(head, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text(body + extra, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(L("Değiştirmek için dokun → Ayarlar"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
