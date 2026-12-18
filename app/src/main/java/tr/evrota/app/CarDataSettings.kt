package tr.evrota.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Ayarlar › Arac verisi (0.63): Android Auto'dan pil/menzil, hiz ve kilometre; izin durumu ve son okunan degerler. */
@Composable
fun CarDataSettings(state: AppState) {
    val ctx = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    SectionTitle(L("Araç verisi (Android Auto)"))
    SwitchSetting(L("Pil yüzdesi ve kalan menzil"), state.carEnergy, { state.carEnergy = it },
        help = L("Android Auto bağlıyken aracın paylaştığı pil yüzdesi yola çıkış şarjına yazılır. Yolda tahminler buna göre düzelir; planlı yolculukta sıradaki durağa yetmeyecekse plan kendiliğinden yenilenir ve sesle söylenir. Duraktan çıkışta şarj sorulmaz. Her araç paylaşmaz. Veri telefonda kalır."))
    SwitchSetting(L("Hız ve kilometre sayacı"), state.carSpeed, { state.carSpeed = it },
        help = L("Tünelde GPS kesilince yol tarifindeki konum aracın hızıyla en fazla 3 km ilerletilir. Kilometre ve pil birlikte gelirse gerçek tüketim (kWh/100 km) ölçülür. Veri telefonda kalır."))
    @Suppress("UNUSED_EXPRESSION") refresh
    val missing = CarData.missing(ctx, state)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        val st = MaterialTheme.typography.bodyMedium
        when {
            !state.carEnergy && !state.carSpeed -> Text(L("Kapalı: araçtan veri okunmuyor."), style = st, color = muted)
            missing.isNotEmpty() -> Text(L("İzin verilmedi. Android Auto bağlanınca araç ekranında da sorulur."), style = st, color = Tone.warn)
            CarData.connected -> Text(L("Android Auto bağlı, veri okunuyor."), style = st, color = Tone.success)
            else -> Text(L("İzin var. Android Auto bağlanınca okunmaya başlar."), style = st, color = muted)
        }
        // 0.65: her veri icin gercek durum (gelmiyorsa nedeni)
        if (state.carEnergy) Text(L("Pil: {0}", CarData.statusText(if (missing.contains(CarData.PERM_FUEL)) CarData.NO_PERM else CarData.energyStatus, CarData.energyAtMs)), style = st,
            color = if (CarData.energyStatus == androidx.car.app.hardware.common.CarValue.STATUS_SUCCESS) Tone.success else muted)
        if (state.carSpeed) {
            Text(L("Hız: {0}", CarData.statusText(if (missing.contains(CarData.PERM_SPEED)) CarData.NO_PERM else CarData.speedStatus, CarData.speedAtMs)), style = st, color = muted)
            Text(L("Kilometre: {0}", CarData.statusText(if (missing.contains(CarData.PERM_MILEAGE)) CarData.NO_PERM else CarData.mileageStatus, CarData.mileageAtMs)), style = st, color = muted)
        }
        if (CarData.socFresh()) Text(L("Son okunan pil: {0}", pct(CarData.socPct)) +
            (CarData.rangeKm.takeIf { !it.isNaN() }?.let { String.format(TR, L(" · menzil %.0f km"), it) } ?: ""), style = st)
        CarData.speedKmh.takeIf { !it.isNaN() && CarData.connected }?.let { Text(String.format(TR, L("Araç hızı: %.0f km/h"), it), style = st) }
        CarData.odoKm.takeIf { !it.isNaN() }?.let { Text(String.format(TR, L("Kilometre sayacı: %.0f km"), it), style = st) }
        CarData.measuredKwh100.takeIf { !it.isNaN() }?.let {
            Text(String.format(TR, L("Bu yolculukta ölçülen tüketim: %.1f kWh/100 km"), it), style = st)
        }
    }
    if (missing.isNotEmpty()) OutlinedButton(onClick = { launcher.launch(missing.toTypedArray()) }) { Text(L("İzin ver")) }
}
