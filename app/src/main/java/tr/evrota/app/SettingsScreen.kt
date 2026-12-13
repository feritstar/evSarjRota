package tr.evrota.app

import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(state: AppState) {
    // Ayarlar degistikce aninda kaydedilir; sayfadan cikarken degisiklik varsa AppRoot bilgi seridi gosterir
    val entry = remember { state.settingsSignature() }
    DisposableEffect(Unit) {
        onDispose { if (state.settingsSignature() != entry) state.settingsDirty = true }
    }
    Column(Modifier.fillMaxSize()) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionTitle("Görünüm")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Sistem", "Açık", "Koyu").forEachIndexed { i, label ->
                FilterChip(selected = state.themeMode == i, onClick = { state.themeMode = i }, label = { Text(label) })
            }
        }
        CarIconPicker(state)
        SectionTitle("Sesli uyarılar")
        SwitchSetting("Adım adım sesli yol tarifi (deneme)", state.voiceGuidance, { state.voiceGuidance = it; Nav.setEnabled(it, state) },
            help = "Yolculukta ve serbest sürüşte \"300 metre sonra sağa dönün\" gibi Türkçe sesli tarif ve ekranın üstünde manevra şeridi. Rotadan çıkınca yeniden hesaplar; şarj durakları da hedefe eklenir. Açıkken GPS saniyede bir okunur (pil). Google Haritalar ile birlikte kullanırsan iki ses duyarsın.")
        SwitchSetting("Yolda daha iyi istasyon önerisi", state.offerAlerts, { state.offerAlerts = it; Journey.offersOn = it },
            help = "Planlı yolculukta, planda olmayan bir istasyon kalan yolu en az 10 dk kısaltıyor ya da en az 150 TL ucuzlatıyorsa 5 km kala sesli öneri. Durak başına en fazla bir öneri; güvenlik kuralları değişmez.")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Serbest sürüşte düzenli anons", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            InfoButton("Düzenli anons", "Seçilen aralıkla en yakın ulaşılabilir istasyonu söyler. Kapalıyken yine de şarj ~%50'ye inince, hızlı istasyonlara yaklaşınca ve menzildeki son istasyondan önce uyarı verilir.")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Kapalı", 15 to "15 km", 30 to "30 km").forEach { (km, label) ->
                FilterChip(selected = state.announceKm == km, onClick = { state.announceKm = km; Journey.announceKm = km.toDouble() }, label = { Text(label) })
            }
        }

        SectionTitle("Hazır ayar")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val cur = state.currentPreset()
            listOf("Güvenli", "Dengeli", "Hızlı").forEachIndexed { i, label ->
                FilterChip(selected = cur == i, onClick = { state.applyPreset(i); state.result = null }, label = { Text(label) })
            }
            if (cur < 0) Text("özel", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            InfoButton("Hazır ayar", "Dengeli (varsayılan): istasyona en az %10 ile girilir, her durakta bir sonrakine yetecek kadar (en çok %80) şarj edilir; varışta en az %15, güven payı %7, yedek istasyon şartı.\n" +
                "Güvenli: istasyona en az %20, her durakta %80'e kadar, varışta %20, güven payı %10, durak en az 15 dk.\nHızlı: %10 / %10, gerektiği kadar şarj, güven payı %5, yedek şartı yok.\n" +
                "Hiçbiri mola zorunluluğu koymaz; molanı istediğin zaman verebilirsin.")
        }

        SectionTitle("Sürüş profili")
        SliderSetting(
            "Tüketim düzeltmesi: ${if (state.consumptionAdjust > 0) "+" else ""}${num(state.consumptionAdjust.toDouble())}%",
            state.consumptionAdjust, -20f..30f, 1f, { state.consumptionAdjust = it; state.result = null },
            "Aracın katalogdakinden fazla harcıyorsa artı, az harcıyorsa eksi. Örnek: araç ekranı otoyolda 200 Wh/km, " +
                "katalog 180 diyorsa +11%."
        )
        state.suggestedAdjust()?.let { s ->
            if (kotlin.math.abs(s - state.consumptionAdjust) >= 2) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(String.format(TR, "Ölçümlerine göre öneri: %+.0f%%", s), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { state.consumptionAdjust = s.toFloat(); state.result = null }) { Text("Uygula") }
            }
        }
        SliderSetting(
            "Göreli hız: %${num(state.relSpeed.toDouble())}",
            state.relSpeed, 70f..120f, 5f, { state.relSpeed = it; state.result = null },
            "100 = yolun olağan hızı. 90 = daha sakin sürüş: daha uzun süre, daha az tüketim."
        )
        SliderSetting(
            "En yüksek hız: ${num(state.maxSpeed.toDouble())} km/h",
            state.maxSpeed, 90f..140f, 10f, { state.maxSpeed = it; state.result = null }
        )

        SectionTitle("Duraklar")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("En az durak", "Dengeli", "En kısa süre").forEachIndexed { i, label ->
                FilterChip(selected = state.stopPref == i, onClick = { state.stopPref = i; state.result = null }, label = { Text(label) })
            }
            InfoButton("Durak sayısı", "En az durak (varsayılan): önce durak sayısını en aza indirir, eşitse en kısa süreyi seçer. Dengeli: her durağı 15 dk sayar. En kısa süre: toplam süreye bakar; kısa ve sık duraklar çıkabilir. Güvenlik payları değişmez.")
        }
        SliderSetting(
            "Bir durağın en kısa süresi: ${num(state.minStopMin.toDouble())} dk",
            state.minStopMin, 0f..60f, 5f, { state.minStopMin = it; state.result = null },
            "Mola zaten bu kadar sürecekse bu süre şarjla doldurulur. 0 = yalnızca gereken şarj."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("En az soket", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            listOf(1, 2, 4).forEach { n ->
                FilterChip(selected = state.minSockets == n, onClick = { state.minSockets = n; state.result = null }, label = { Text(if (n == 1) "Hepsi" else "$n+") })
            }
            InfoButton("En az soket", "Tek soketli istasyonlar doluysa beklersin; 2+ seçersen planda yalnızca birden fazla soketli yerler kullanılır.")
        }
        SwitchSetting(
            "Mola aralığı sınırı", state.breaksOn, { state.breaksOn = it; state.result = null },
            "Kapalı önerilir: molanı kendin verirsin. Açıkken iki durak arasında en fazla aşağıdaki süre kadar sürülür."
        )
        if (state.breaksOn) {
            SliderSetting(
                "En uzun kesintisiz sürüş: ${num(state.breakMin.toDouble())} dk",
                state.breakMin, 90f..240f, 15f, { state.breakMin = it; state.result = null }
            )
        }
        OperatorPrefs(state)

        SectionTitle("Rota")
        SwitchSetting(
            "Ücretli yolları kullanma", state.avoidTolls, {
                state.avoidTolls = it; state.result = null
                state.candidates?.let { c -> applyRoute(state, c.preferred(it).first(), state.routeSource, state.routeKey ?: "") }
            },
            "Açıkken otoyol ve köprü ücreti olmayan rota kullanılır (rota ücretli kesim içeriyorsa)."
        )
        SwitchSetting("Otoyollardan kaçın", state.avoidHighways, { state.avoidHighways = it; state.result = null },
            "Rota yeniden alınır. Süre uzar; şarj istasyonları çoğunlukla otoyol tesislerinde olduğu için seçenek azalabilir.")
        SwitchSetting("Feribotlardan kaçın", state.avoidFerries, { state.avoidFerries = it; state.result = null })
        SwitchSetting("Yetmiyorsa yavaşla", state.allowSlow, { state.allowSlow = it; state.result = null },
            "Normal hızla plan çıkmazsa 100, 90 ya da 80 km/h ile dener ve bunu açıkça söyler.")

        SectionTitle("Konfor: klima ve ısıtma")
        Text("Klima ve ısıtma zamana bağlı harcar; yavaş giderken km başına etkisi artar. Yola çıkışta ilk 30 dk klima/kalorifer, ilk 40 dk koltuk ve direksiyon yüksek kademede sayılır; sonra oda sıcaklığı ve orta kademe (koltuk kısık, direksiyon çoğunlukla kapalı). Plan bu ayarlarla hesaplanır.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Klima/kalorifer")
            listOf("Kapalı", "Eko", "Normal").forEachIndexed { i, label ->
                FilterChip(selected = state.climateCabin == i, onClick = { state.climateCabin = i; state.result = null }, label = { Text(label) })
            }
            InfoButton("Klima/kalorifer", "Eko: kışın 19,5 °C, yazın 25 °C. Normal: kışın 21 °C, yazın 22 °C. Kapalı: yalnızca koltuk/direksiyon ısıtma sayılır.")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Isıtmalı koltuk")
            listOf("Yok", "Sürücü", "İki koltuk").forEachIndexed { i, label ->
                FilterChip(selected = state.seatHeaters == i, onClick = { state.seatHeaters = i; state.result = null }, label = { Text(label) })
            }
        }
        SwitchSetting("Direksiyon ısıtma", state.steeringHeater, { state.steeringHeater = it; state.result = null })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Isı pompası")
            listOf("Bilmiyorum", "Var", "Yok").forEachIndexed { i, label ->
                FilterChip(selected = state.heatPump == i, onClick = { state.heatPump = i; state.result = null }, label = { Text(label) })
            }
            InfoButton("Isı pompası", "Isı pompası kışın kaloriferin harcadığını yaklaşık yarıya indirir. Aracının donanım listesinde yazar; bilmiyorsan ikisinin ortalaması kullanılır.")
        }
        run {
            val c = state.climate()
            val w = tr.evrota.engine.EnergyModel.hvacWhPerKm(c, 0.0, 90.0)
            val sm = tr.evrota.engine.EnergyModel.hvacWhPerKm(c, 32.0, 90.0)
            val pv = state.planVehicle
            val base = tr.evrota.engine.EnergyModel.baseWhPerKm(pv, 0.0)
            Text(String.format(TR, "Bu ayarla 90 km/h ortalamada, oda sıcaklığı/orta kademede: 0 °C'de +%.0f Wh/km (menzilin ~%%%.0f'i), 32 °C'de +%.0f Wh/km. " +
                "Yola çıkışta ilk 30-40 dk yüksek kademe: 0 °C'de +%.1f kWh, 32 °C'de +%.1f kWh; şarj molasından sonra kısa yeniden ısınma.",
                w, 100 * w / (base + w), sm, c.warmupExtraKwh(0.0), c.warmupExtraKwh(32.0)),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }

        SectionTitle("Yoğunluk")
        SwitchSetting("Bayram ve tatil yoğunluğunu hesaba kat", state.busyAware, { state.busyAware = it; state.result = null },
            "Bayram/arife, resmî tatil, yaz hafta sonları ve saate göre olası soket beklemesini tahmin eder; çok soketli istasyonları tercih eder ve beklemeyi süreye ekler. Kendi soket bildirimlerin de hesaba katılır.")

        SectionTitle("Hava")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("Tahmin", "Mevsimsel", "Elle").forEachIndexed { i, label ->
                FilterChip(selected = state.weatherMode == i, onClick = { state.weatherMode = i; state.result = null }, label = { Text(label) })
            }
            InfoButton("Hava", "Tahmin: yolculuk saatlerindeki hava tahmini (15 güne kadar). Mevsimsel: mevsim ortalaması. Elle: sıcaklığı sen belirlersin.")
        }
        if (state.weatherMode == 2) SliderSetting(
            "Sıcaklık: ${temp(state.manualTemp.toDouble())}",
            state.manualTemp, -15f..40f, 1f, { state.manualTemp = it; state.result = null }
        )

        SectionTitle("Şarj ve güvenlik")
        SliderSetting(
            "İstasyona varışta en az: ${pct(state.reserve.toDouble())}",
            state.reserve, 5f..40f, 1f, { state.reserve = it; state.result = null },
            "Varsayılan %10. Klima ve ısıtma tüketime ayrıca eklendiği için bu pay yalnızca beklenmeyen durumlar içindir."
        )
        SwitchSetting(
            "Her durakta ${pctTo(state.maxCharge.toDouble())} kadar şarj et", state.chargeToMax, { state.chargeToMax = it; state.result = null },
            "Kapalı (varsayılan): her durakta bir sonraki durağa yetecek kadar şarj edilir (en çok üst sınır); istasyona %10 civarında varılır, durak sayısı değişmez, yol kısalır. " +
                "Açık: ara duraklarda üst sınıra kadar doldurulur; varışlar yüksek kalır, bekleme uzar."
        )
        SliderSetting(
            "Varış noktasında en az: ${pct(state.reserveDest.toDouble())}",
            state.reserveDest, 5f..40f, 1f, { state.reserveDest = it; state.result = null }
        )
        SliderSetting(
            "Yolda şarj üst sınırı: ${pct(state.maxCharge.toDouble())}",
            state.maxCharge, 70f..100f, 5f, { state.maxCharge = it; state.result = null },
            "%80 üstünde DC şarj belirgin yavaşlar. Küçük bataryalı araçlarda uzun boşluklar için %90 gerekebilir."
        )
        SliderSetting(
            "Tüketim güven payı: ${pct(state.bufferPct.toDouble())}",
            state.bufferPct, 0f..30f, 1f, { state.bufferPct = it; state.result = null },
            "Rüzgâr, yük gibi hesaba girmeyen etkiler için tüketime eklenir."
        )
        SliderSetting(
            "Batarya sağlığı: ${pct(state.batteryHealth.toDouble())}",
            state.batteryHealth, 70f..100f, 1f, { state.batteryHealth = it; state.result = null },
            "Aracın gösterdiği batarya sağlığı (SoH). Kullanılabilir kapasite bu oranda azaltılır. Bilmiyorsan: " +
                "3 yaşına kadar %100, 3-6 yaş için %93-95 makul bir tahmindir."
        )
        SwitchSetting(
            "Yedek istasyon şartı", state.requireBackup, { state.requireBackup = it; state.result = null },
            "Açıkken seçilen durak çalışmazsa bir sonraki istasyona yetecek şarj bulunur."
        )

        HorizontalDivider()
        OutlinedButton(
            onClick = {
                state.applyPreset(1); state.breaksOn = false; state.breakMin = 120f; state.maxCharge = 80f; state.chargeToMax = false
                state.climateCabin = 2; state.seatHeaters = 1; state.steeringHeater = false; state.heatPump = 0; state.busyAware = true
                state.batteryHealth = 100f; state.consumptionAdjust = 0f; state.relSpeed = 100f; state.maxSpeed = 130f
                state.stopPref = 0; state.minSockets = 1; state.allowSlow = true; state.weatherMode = 0
                state.avoidHighways = false; state.avoidFerries = false; state.result = null
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Varsayılanlara dön") }
    }
    // Sabit alt cubuk: plan ekranina gecis
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        GradientButton("Rota planla", { state.screen = Screen.PLAN },
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), icon = R.drawable.ic_route)
    }
    }
}


/** Isletmeci tercihleri: tercih edilen (planda one cikar) ve haric tutulan (planda kullanilmaz). */
@Composable
private fun OperatorPrefs(state: AppState) {
    var open by remember { mutableStateOf(false) }
    val pref = state.preferredOps
    val ex = state.excludedOps
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("İşletmeciler", style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(
                    if (pref.isNotEmpty()) "Tercih: ${pref.size}" else null,
                    if (ex.isNotEmpty()) "Hariç: ${ex.size}" else null
                ).ifEmpty { listOf("Hepsi eşit") }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(onClick = { open = true }) { Text("Seç") }
    }
    if (open) {
        // Liste: EPDK verisinde en cok DC istasyonu olan isletmeciler (fiyat tablosundaki adlariyla birlestirilmis)
        val names = remember(state.stations) {
            state.stations.groupingBy { it.priceName ?: prettyName(it.operator) }.eachCount()
                .entries.sortedByDescending { it.value }.take(40).map { it.key }
        }
        var p by remember { mutableStateOf(pref) }
        var e by remember { mutableStateOf(ex) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("İşletmeciler") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item {
                        Text("Dokun: tercih (★) → hariç (✕) → nötr", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(names.size) { i ->
                        val n = names[i]
                        val stateMark = when { n in p -> "★ tercih"; n in e -> "✕ hariç"; else -> "" }
                        Row(Modifier.fillMaxWidth().clickable {
                            when {
                                n in p -> { p = p - n; e = e + n }
                                n in e -> e = e - n
                                else -> p = p + n
                            }
                        }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(n, modifier = Modifier.weight(1f))
                            Text(stateMark, color = if (n in e) Tone.danger else Tone.success, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { state.preferredOps = p; state.excludedOps = e; state.result = null; open = false }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { p = emptySet(); e = emptySet() }) { Text("Temizle") } }
        )
    }
}


/** Haritada arac simgesi: ok (mavi / sari), yaris arabasi, otomobil (renk secilir). Onizleme gidis yonune egik. */
@Composable
private fun CarIconPicker(state: AppState) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Text("Haritada araç simgesi", style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CAR_ICON_NAMES.forEachIndexed { i, name ->
            val color = CAR_COLORS[state.carIconColor.coerceIn(0, CAR_COLORS.size - 1)].first
            val bmp = remember(i, color) { carIcon(ctx, i, color, 30.0, 40).asImageBitmap() }
            Column(
                Modifier.weight(1f).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .background(if (state.carIconStyle == i) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { state.carIconStyle = i }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                androidx.compose.foundation.Image(bmp, contentDescription = name, modifier = Modifier.size(40.dp))
                Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
    if (state.carIconStyle == 3) Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CAR_COLORS.forEachIndexed { i, (_, label) ->
            FilterChip(selected = state.carIconColor == i, onClick = { state.carIconColor = i }, label = { Text(label) })
        }
    }
}
