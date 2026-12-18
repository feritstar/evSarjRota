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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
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
        SectionTitle(L("Görünüm"))
        LookPicker(state)
        CarIconPicker(state)
        SwitchSetting(L("Navigasyonda harita gidiş yönüne döner"), state.mapHeadingUp, { state.mapHeadingUp = it },
            help = L("Açık: gidiş yönü hep yukarıda, araç ekranın alt kısmında. Kapalı: kuzey yukarıda."))
        LanguagePicker()
        CarDataSettings(state)
        CrashSettings()
        SectionTitle(L("Sesli uyarılar"))
        SwitchSetting(L("Sesli yol tarifi komutları"), state.voiceGuidance, { state.voiceGuidance = it; Nav.setVoice(it) },
            help = L("Yol tarifi her yolculukta uygulamanın içinde: ekranın üstünde manevra şeridi, harita ve araç ekranında navigasyon. Bu ayar yalnızca \"300 metre sonra sağa dönün\" gibi sesli komutları açıp kapatır. Yolculuk sırasında GPS saniyede bir okunur (pil)."))
        VoiceTest()
        SwitchSetting(L("Yolda daha iyi istasyon önerisi"), state.offerAlerts, { state.offerAlerts = it; Journey.offersOn = it },
            help = L("Planlı yolculukta, planda olmayan bir istasyon kalan yolu en az 10 dk kısaltıyor ya da en az 150 TL ucuzlatıyorsa 5 km kala sesli öneri. Durak başına en fazla bir öneri; güvenlik kuralları değişmez."))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(L("Serbest sürüşte düzenli anons"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            InfoButton(L("Düzenli anons"), L("Seçilen aralıkla en yakın ulaşılabilir istasyonu söyler. Kapalıyken yine de şarj ~%50'ye inince, hızlı istasyonlara yaklaşınca ve menzildeki son istasyondan önce uyarı verilir."))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to L("Kapalı"), 15 to L("15 km"), 30 to L("30 km")).forEach { (km, label) ->
                FilterChip(selected = state.announceKm == km, onClick = { state.announceKm = km; Journey.announceKm = km.toDouble() }, label = { Text(label) })
            }
        }

        // Yol tarifi kaydi: yanlis yonlendirmeyi incelemek icin son yolculugun kaydini paylas
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(L("Yol tarifi kaydı"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            InfoButton(L("Yol tarifi kaydı"), L("Her yolculukta konumlar, alınan tarif, rotadan çıkma anları ve anonslar telefona kaydedilir (son 5 yolculuk). Yalnızca telefonda kalır. Yanlış yönlendirme olursa son kaydı paylaş: aynı sürüş bilgisayarda yeniden oynatılıp neden bulunur. Kayıtta konumların olduğunu unutma."))
        }
        val traceCtx = androidx.compose.ui.platform.LocalContext.current
        val traceCount = remember { NavTrace.files().size }
        OutlinedButton(enabled = traceCount > 0, onClick = { NavTrace.share(traceCtx) }) {
            Text(if (traceCount > 0) L("Son yolculuğun kaydını paylaş ({0} kayıt var)", traceCount) else L("Henüz kayıt yok"))
        }
        SectionTitle(L("Hazır ayar"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val cur = state.currentPreset()
            listOf(L("Güvenli"), L("Dengeli"), L("Hızlı")).forEachIndexed { i, label ->
                FilterChip(selected = cur == i, onClick = { state.applyPreset(i); state.result = null }, label = { Text(label) })
            }
            if (cur < 0) Text(L("özel"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            InfoButton(L("Hazır ayar"), L("Dengeli (varsayılan): istasyona en az %10 ile girilir, her durakta %80'e kadar şarj edilir; varışta en az %15, güven payı %7, yedek istasyon şartı.\n") +
                L("Güvenli: istasyona en az %20, her durakta %80'e kadar, varışta %20, güven payı %10, durak en az 15 dk.\nHızlı: %10 / %10, gerektiği kadar şarj, güven payı %5, yedek şartı yok.\n") +
                L("Hiçbiri mola zorunluluğu koymaz; molanı istediğin zaman verebilirsin."))
        }

        SectionTitle(L("Sürüş profili"))
        SliderSetting(
            L("Tüketim düzeltmesi: {0}{1}%", if (state.consumptionAdjust > 0) "+" else "", num(state.consumptionAdjust.toDouble())),
            state.consumptionAdjust, -20f..30f, 1f, { state.consumptionAdjust = it; state.result = null },
            L("Aracın katalogdakinden fazla harcıyorsa artı, az harcıyorsa eksi. Örnek: araç ekranı otoyolda 200 Wh/km, ") +
                L("katalog 180 diyorsa +11%.")
        )
        state.suggestedAdjust()?.let { s ->
            if (kotlin.math.abs(s - state.consumptionAdjust) >= 2) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(String.format(TR, L("Ölçümlerine göre öneri: %+.0f%%"), s), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { state.consumptionAdjust = s.toFloat(); state.result = null }) { Text(L("Uygula")) }
            }
        }
        SliderSetting(
            L("Göreli hız: %{0}", num(state.relSpeed.toDouble())),
            state.relSpeed, 70f..120f, 5f, { state.relSpeed = it; state.result = null },
            L("100 = yolun olağan hızı. 90 = daha sakin sürüş: daha uzun süre, daha az tüketim.")
        )
        SliderSetting(
            L("En yüksek hız: {0} km/h", num(state.maxSpeed.toDouble())),
            state.maxSpeed, 90f..140f, 10f, { state.maxSpeed = it; state.result = null }
        )

        SectionTitle(L("Duraklar"))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(L("En az durak"), L("Dengeli"), L("En kısa süre")).forEachIndexed { i, label ->
                FilterChip(selected = state.stopPref == i, onClick = { state.stopPref = i; state.result = null }, label = { Text(label) })
            }
            InfoButton(L("Durak sayısı"), L("En az durak (varsayılan): önce durak sayısını en aza indirir, eşitse en kısa süreyi seçer. Dengeli: her durağı 15 dk sayar. En kısa süre: toplam süreye bakar; kısa ve sık duraklar çıkabilir. Güvenlik payları değişmez."))
        }
        SliderSetting(
            L("Bir durağın en kısa süresi: {0} dk", num(state.minStopMin.toDouble())),
            state.minStopMin, 0f..60f, 5f, { state.minStopMin = it; state.result = null },
            L("Mola zaten bu kadar sürecekse bu süre şarjla doldurulur. 0 = yalnızca gereken şarj.")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("En az soket"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            listOf(1, 2, 4).forEach { n ->
                FilterChip(selected = state.minSockets == n, onClick = { state.minSockets = n; state.result = null }, label = { Text(if (n == 1) L("Hepsi") else "${n}+") })
            }
            InfoButton(L("En az soket"), L("Tek soketli istasyonlar doluysa beklersin; 2+ seçersen planda yalnızca birden fazla soketli yerler kullanılır."))
        }
        SwitchSetting(
            L("Mola aralığı sınırı"), state.breaksOn, { state.breaksOn = it; state.result = null },
            L("Kapalı önerilir: molanı kendin verirsin. Açıkken iki durak arasında en fazla aşağıdaki süre kadar sürülür.")
        )
        if (state.breaksOn) {
            SliderSetting(
                L("En uzun kesintisiz sürüş: {0} dk", num(state.breakMin.toDouble())),
                state.breakMin, 90f..240f, 15f, { state.breakMin = it; state.result = null }
            )
        }
        OperatorPrefs(state)

        SectionTitle(L("Rota"))
        SwitchSetting(
            L("Ücretli yolları kullanma"), state.avoidTolls, {
                state.avoidTolls = it; state.result = null
                state.candidates?.let { c -> applyRoute(state, c.preferred(it).first(), state.routeSource, state.routeKey ?: "") }
            },
            L("Açıkken otoyol ve köprü ücreti olmayan rota kullanılır (rota ücretli kesim içeriyorsa).")
        )
        SwitchSetting(L("Otoyollardan kaçın"), state.avoidHighways, { state.avoidHighways = it; state.result = null },
            L("Rota yeniden alınır. Süre uzar; şarj istasyonları çoğunlukla otoyol tesislerinde olduğu için seçenek azalabilir."))
        SwitchSetting(L("Feribotlardan kaçın"), state.avoidFerries, { state.avoidFerries = it; state.result = null })
        SwitchSetting(L("Yetmiyorsa yavaşla"), state.allowSlow, { state.allowSlow = it; state.result = null },
            L("Normal hızla plan çıkmazsa 100, 90 ya da 80 km/h ile dener ve bunu açıkça söyler."))

        SectionTitle(L("Konfor: klima ve ısıtma"))
        Text(L("Klima ve ısıtma zamana bağlı harcar; yavaş giderken km başına etkisi artar. Yola çıkışta ilk 30 dk klima/kalorifer, ilk 40 dk koltuk ve direksiyon yüksek kademede sayılır; sonra oda sıcaklığı ve orta kademe (koltuk kısık, direksiyon çoğunlukla kapalı). Plan bu ayarlarla hesaplanır."),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Klima/kalorifer"))
            listOf(L("Kapalı"), L("Eko"), L("Normal")).forEachIndexed { i, label ->
                FilterChip(selected = state.climateCabin == i, onClick = { state.climateCabin = i; state.result = null }, label = { Text(label) })
            }
            InfoButton(L("Klima/kalorifer"), L("Eko: kışın 19,5 °C, yazın 25 °C. Normal: kışın 21 °C, yazın 22 °C. Kapalı: yalnızca koltuk/direksiyon ısıtma sayılır."))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Isıtmalı koltuk"))
            listOf(L("Yok"), L("Sürücü"), L("İki koltuk")).forEachIndexed { i, label ->
                FilterChip(selected = state.seatHeaters == i, onClick = { state.seatHeaters = i; state.result = null }, label = { Text(label) })
            }
        }
        SwitchSetting(L("Direksiyon ısıtma"), state.steeringHeater, { state.steeringHeater = it; state.result = null })
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(L("Isı pompası"))
            listOf(L("Bilmiyorum"), L("Var"), L("Yok")).forEachIndexed { i, label ->
                FilterChip(selected = state.heatPump == i, onClick = { state.heatPump = i; state.result = null }, label = { Text(label) })
            }
            InfoButton(L("Isı pompası"), L("Isı pompası kışın kaloriferin harcadığını yaklaşık yarıya indirir. Aracının donanım listesinde yazar; bilmiyorsan ikisinin ortalaması kullanılır."))
        }
        run {
            val c = state.climate()
            val w = tr.evrota.engine.EnergyModel.hvacWhPerKm(c, 0.0, 90.0)
            val sm = tr.evrota.engine.EnergyModel.hvacWhPerKm(c, 32.0, 90.0)
            val pv = state.planVehicle
            val base = tr.evrota.engine.EnergyModel.baseWhPerKm(pv, 0.0)
            Text(String.format(TR, L("Bu ayarla 90 km/h ortalamada, oda sıcaklığı/orta kademede: 0 °C'de +%.0f Wh/km (menzilin ~%%%.0f'i), 32 °C'de +%.0f Wh/km. ") +
                L("Yola çıkışta ilk 30-40 dk yüksek kademe: 0 °C'de +%.1f kWh, 32 °C'de +%.1f kWh; şarj molasından sonra kısa yeniden ısınma."),
                w, 100 * w / (base + w), sm, c.warmupExtraKwh(0.0), c.warmupExtraKwh(32.0)),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }

        SectionTitle(L("Yoğunluk"))
        SwitchSetting(L("Bayram ve tatil yoğunluğunu hesaba kat"), state.busyAware, { state.busyAware = it; state.result = null },
            L("Bayram/arife, resmî tatil, yaz hafta sonları ve saate göre olası soket beklemesini tahmin eder; çok soketli istasyonları tercih eder ve beklemeyi süreye ekler. Kendi soket bildirimlerin de hesaba katılır."))

        SectionTitle(L("Hava"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(L("Tahmin"), L("Mevsimsel"), L("Elle")).forEachIndexed { i, label ->
                FilterChip(selected = state.weatherMode == i, onClick = { state.weatherMode = i; state.result = null }, label = { Text(label) })
            }
            InfoButton(L("Hava"), L("Tahmin: yolculuk saatlerindeki hava tahmini (15 güne kadar). Mevsimsel: mevsim ortalaması. Elle: sıcaklığı sen belirlersin."))
        }
        if (state.weatherMode == 2) SliderSetting(
            L("Sıcaklık: {0}", temp(state.manualTemp.toDouble())),
            state.manualTemp, -15f..40f, 1f, { state.manualTemp = it; state.result = null }
        )

        SectionTitle(L("Şarj ve güvenlik"))
        SliderSetting(
            L("İstasyona varışta en az: {0}", pct(state.reserve.toDouble())),
            state.reserve, 5f..40f, 1f, { state.reserve = it; state.result = null },
            L("Varsayılan %10. Klima ve ısıtma tüketime ayrıca eklendiği için bu pay yalnızca beklenmeyen durumlar içindir.")
        )
        SwitchSetting(
            L("Her durakta {0} kadar şarj et", pctTo(state.maxCharge.toDouble())), state.chargeToMax, { state.chargeToMax = it; state.result = null },
            L("Açık (varsayılan): ara duraklarda üst sınıra kadar doldurulur; istasyonlara yüksek şarjla varılır, durakta bekleme biraz uzar. ") +
                L("Kapalı: her durakta bir sonraki durağa yetecek kadar şarj edilir; istasyona %10 civarında varılır, yol kısalır.")
        )
        SliderSetting(
            L("Varış noktasında en az: {0}", pct(state.reserveDest.toDouble())),
            state.reserveDest, 5f..40f, 1f, { state.reserveDest = it; state.result = null }
        )
        SliderSetting(
            L("Yolda şarj üst sınırı: {0}", pct(state.maxCharge.toDouble())),
            state.maxCharge, 70f..100f, 5f, { state.maxCharge = it; state.result = null },
            L("%80 üstünde DC şarj belirgin yavaşlar. Küçük bataryalı araçlarda uzun boşluklar için %90 gerekebilir.")
        )
        SliderSetting(
            L("Tüketim güven payı: {0}", pct(state.bufferPct.toDouble())),
            state.bufferPct, 0f..30f, 1f, { state.bufferPct = it; state.result = null },
            L("Rüzgâr, yük gibi hesaba girmeyen etkiler için tüketime eklenir.")
        )
        SliderSetting(
            L("Batarya sağlığı: {0}", pct(state.batteryHealth.toDouble())),
            state.batteryHealth, 70f..100f, 1f, { state.batteryHealth = it; state.result = null },
            L("Aracın gösterdiği batarya sağlığı (SoH). Kullanılabilir kapasite bu oranda azaltılır. Bilmiyorsan: ") +
                L("3 yaşına kadar %100, 3-6 yaş için %93-95 makul bir tahmindir.")
        )
        SwitchSetting(
            L("Yedek istasyon şartı"), state.requireBackup, { state.requireBackup = it; state.result = null },
            L("Açıkken seçilen durak çalışmazsa bir sonraki istasyona yetecek şarj bulunur.")
        )

        HorizontalDivider()
        OutlinedButton(
            onClick = {
                state.applyPreset(1); state.breaksOn = false; state.breakMin = 120f; state.maxCharge = 80f; state.chargeToMax = true
                state.climateCabin = 2; state.seatHeaters = 1; state.steeringHeater = false; state.heatPump = 0; state.busyAware = true
                state.batteryHealth = 100f; state.consumptionAdjust = 0f; state.relSpeed = 100f; state.maxSpeed = 130f
                state.stopPref = 0; state.minSockets = 1; state.allowSlow = true; state.weatherMode = 0
                state.avoidHighways = false; state.avoidFerries = false; state.result = null
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(L("Varsayılanlara dön")) }
    }
    // Sabit alt cubuk: plan ekranina gecis
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        GradientButton(L("Rota planla"), { state.screen = Screen.PLAN },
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
            Text(L("İşletmeciler"), style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(
                    if (pref.isNotEmpty()) L("Tercih: {0}", pref.size) else null,
                    if (ex.isNotEmpty()) L("Hariç: {0}", ex.size) else null
                ).ifEmpty { listOf(L("Hepsi eşit")) }.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        OutlinedButton(onClick = { open = true }) { Text(L("Seç")) }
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
            title = { Text(L("İşletmeciler")) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    item {
                        Text(L("Dokun: tercih (★) → hariç (✕) → nötr"), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(names.size) { i ->
                        val n = names[i]
                        val stateMark = when { n in p -> L("★ tercih"); n in e -> L("✕ hariç"); else -> "" }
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
            confirmButton = { TextButton(onClick = { state.preferredOps = p; state.excludedOps = e; state.result = null; open = false }) { Text(L("Kaydet")) } },
            dismissButton = { TextButton(onClick = { p = emptySet(); e = emptySet() }) { Text(L("Temizle")) } }
        )
    }
}


/** Haritada arac simgesi: ok (mavi / sari), yaris arabasi, otomobil (renk secilir). Onizleme gidis yonune egik. */
@Composable
private fun CarIconPicker(state: AppState) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Text(L("Haritada araç simgesi"), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CAR_ICON_NAMES.forEachIndexed { i, name ->
            val color = CAR_COLORS[state.carIconColor.coerceIn(0, CAR_COLORS.size - 1)].first
            val bmp = remember(i, color) { carIcon(ctx, i, color, 30.0, 40).asImageBitmap() }
            Column(
                Modifier.weight(1f).clip(rc(12))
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


/** Dil: Sistem / Türkçe / English. Degisince uygulama yeniden baslar (yolculuk surerken degistirilemez). */
@Composable
private fun LanguagePicker() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cur = remember { RotaApp.languagePref(ctx) }
    var pending by remember { mutableStateOf<String?>(null) }
    Text(L("Dil / Language"), style = MaterialTheme.typography.titleSmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("system" to L("Telefonun dili"), "tr" to "Türkçe", "en" to "English").forEach { (k, label) ->
            FilterChip(selected = cur == k, onClick = { if (k != cur) pending = k }, label = { Text(label) })
        }
    }
    pending?.let { k ->
        val busy = Journey.active
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(L("Dil değişikliği")) },
            text = { Text(if (busy) L("Yolculuk sürerken dil değiştirilemez. Yolculuğu bitirince tekrar dene.")
                          else L("Uygulama yeni dille yeniden başlatılacak.")) },
            confirmButton = {
                if (!busy) TextButton(onClick = {
                    ctx.getSharedPreferences("evrota", android.content.Context.MODE_PRIVATE).edit().putString("lang", k).commit()
                    val i = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
                    i?.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    ctx.startActivity(i)
                    Runtime.getRuntime().exit(0)
                }) { Text(L("Yeniden başlat")) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(L("Vazgeç")) } }
        )
    }
}


/** Sesli komut denemesi: yolculuktaki ayarlarla ornek bir cumle okur; ses motoru, dil paketi ve medya sesini kontrol eder. */
@androidx.compose.runtime.Composable
private fun VoiceTest() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st0 = AppState.get(ctx)
    var result by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val holder = androidx.compose.runtime.remember { arrayOfNulls<android.speech.tts.TextToSpeech>(1) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { holder[0]?.shutdown() } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = {
            val am = ctx.getSystemService(android.media.AudioManager::class.java)
            val vol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
            holder[0]?.shutdown()
            result = L("Deneniyor…")
            var t: android.speech.tts.TextToSpeech? = null
            t = android.speech.tts.TextToSpeech(ctx, android.speech.tts.TextToSpeech.OnInitListener init@{ st ->
                val tt = t ?: return@init
                if (st != android.speech.tts.TextToSpeech.SUCCESS) { result = L("Ses motoru başlatılamadı. Telefon Ayarları → Erişilebilirlik → Metin okuma (TTS) çıkışı: Google Konuşma Hizmetleri’ni seç.")
                    st0.ttsDismissed = false; st0.ttsProblem = TtsCheck.Problem(null, true); return@init }
                val r = tt.setLanguage(tr.evrota.engine.I18n.locale())
                if (r == android.speech.tts.TextToSpeech.LANG_MISSING_DATA || r == android.speech.tts.TextToSpeech.LANG_NOT_SUPPORTED) {
                    result = L("Ses motorunda bu dilin ses paketi yok ({0}). Telefon Ayarları → Metin okuma çıkışı → dil paketini indir.", tt.defaultEngine ?: "?")
                    st0.ttsDismissed = false; st0.ttsProblem = TtsCheck.Problem(tt.defaultEngine, false)
                    return@init
                }
                tt.setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build())
                tt.speak(L("300 metre sonra sağa dönün."), android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "r2g-test")
                result = if (vol == 0) L("Ses motoru hazır ama medya sesi kapalı: ses tuşuyla medya sesini aç.")
                    else L("Okundu. Duymadıysan medya sesini artır; Bluetooth/araç bağlıysa ses oradan çıkar.")
            })
            holder[0] = t
        }) { Text(L("Sesli komutu dene")) }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

/**
 * Gorunum secici. Ustte Sistem ve Acik, altta uc gorunum kucuk onizlemeyle.
 * themeMode: 0 Sistem, 1 Acik, 4 Gece Surusu (eski 2 de), 5 Yol Defteri, 3 Otoyol.
 */
@Composable
private fun LookPicker(state: AppState) {
    class Opt(val mode: Int, val name: String, val bg: Color, val card: Color, val acc: Color, val text: Color)
    val opts = listOf(
        Opt(4, L("Gece Sürüşü"), Color(0xFF030405), Color(0xFF181D21), Color(0xFF2FD8F0), Color(0xFFEEF3F5)),
        Opt(5, L("Yol Defteri"), Color(0xFFF3EFE6), Color(0xFFFFFDF8), Color(0xFF0F5C4A), Color(0xFF1C1F1D)),
        Opt(3, L("Otoyol"), Color(0xFF0B2E22), Color(0xFF17563F), Color(0xFFFFD23F), Color(0xFFFFFFFF)),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(L("Sistem"), L("Açık")).forEachIndexed { i, label ->
                FilterChip(selected = state.themeMode == i, onClick = { state.themeMode = i }, label = { Text(label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            opts.forEach { o ->
                val sel = state.themeMode == o.mode || (o.mode == 4 && state.themeMode == 2)
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(rc(14))
                        .border(if (sel) 3.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, rc(14))
                        .clickable { state.themeMode = o.mode }
                        .background(o.bg).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(o.card))
                    Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(RoundedCornerShape(50)).background(o.card))
                    Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(50)).background(o.acc))
                    Text(o.name, color = o.text, style = MaterialTheme.typography.labelLarge, maxLines = 2)
                }
            }
        }
    }
}
