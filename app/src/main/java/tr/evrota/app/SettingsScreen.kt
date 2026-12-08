package tr.evrota.app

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(state: AppState) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Bu ayarlar telefonda saklanır ve tüm planlarda kullanılır. Değerleri düşürmek planı kısaltır ama mahsur kalma riskini artırır.",
            style = MaterialTheme.typography.bodySmall
        )

        SwitchSetting(
            "Mola aralığı sınırı", state.breaksOn, { state.breaksOn = it; state.result = null },
            "Açıkken iki durak arasında en fazla aşağıdaki süre kadar sürülür."
        )
        if (state.breaksOn) {
            SliderSetting(
                "En uzun kesintisiz sürüş: ${num(state.breakMin.toDouble())} dk",
                state.breakMin, 90f..240f, 15f, { state.breakMin = it; state.result = null }
            )
        }
        SliderSetting(
            "Bir durağın en kısa süresi: ${num(state.minStopMin.toDouble())} dk",
            state.minStopMin, 0f..30f, 5f, { state.minStopMin = it; state.result = null },
            "Mola zaten bu kadar sürecekse bu süre şarjla doldurulur."
        )

        HorizontalDivider()
        SliderSetting(
            "İstasyona varışta en az: ${pct(state.reserve.toDouble())}",
            state.reserve, 5f..25f, 1f, { state.reserve = it; state.result = null }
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
            state.bufferPct, 0f..30f, 5f, { state.bufferPct = it; state.result = null },
            "Rüzgâr, yüksek hız, yük gibi hesaba girmeyen etkiler için tüketime eklenir."
        )
        SliderSetting(
            "Batarya sağlığı: ${pct(state.batteryHealth.toDouble())}",
            state.batteryHealth, 70f..100f, 1f, { state.batteryHealth = it; state.result = null },
            "Aracın gösterdiği batarya sağlığı (SoH). Kullanılabilir kapasite bu oranda azaltılır. Bilmiyorsan: " +
                "3 yaşına kadar %100, 3-6 yaş için %93-95 makul bir tahmindir."
        )
        SwitchSetting(
            "Ücretli yolları kullanma", state.avoidTolls, {
                state.avoidTolls = it; state.result = null
                state.candidates?.let { c -> applyRoute(state, c.preferred(it).first(), state.routeSource, state.routeKey ?: "") }
            },
            "Açıkken otoyol ve köprü ücreti olmayan rota kullanılır (rota ücretli kesim içeriyorsa)."
        )
        SwitchSetting(
            "Yedek istasyon şartı", state.requireBackup, { state.requireBackup = it; state.result = null },
            "Açıkken seçilen durak çalışmazsa bir sonraki istasyona yetecek şarj bulunur. Kapatmak önerilmez."
        )

        HorizontalDivider()
        OutlinedButton(
            onClick = {
                state.breaksOn = true; state.breakMin = 120f; state.minStopMin = 15f
                state.reserve = 12f; state.reserveDest = 15f; state.maxCharge = 80f
                state.bufferPct = 10f; state.requireBackup = true; state.batteryHealth = 100f; state.result = null
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Varsayılanlara dön") }
    }
}
