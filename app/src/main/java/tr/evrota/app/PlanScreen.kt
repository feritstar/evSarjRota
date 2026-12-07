package tr.evrota.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tr.evrota.engine.EnergyModel

@Composable
fun PlanScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = state.vehicle
    val route = AppData.route

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Rota
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Rota", style = MaterialTheme.typography.labelMedium)
                Text("${route.start().name} → ${route.end().name}", fontWeight = FontWeight.Bold)
                Text(route.name, style = MaterialTheme.typography.bodySmall)
                Text(
                    "Kaynak: ${state.routeSource.label} · ${num(state.route.totalKm())} km",
                    style = MaterialTheme.typography.bodySmall
                )
                state.routeMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

        // Arac
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Araç", style = MaterialTheme.typography.labelMedium)
                    Text(v.name, fontWeight = FontWeight.Bold)
                    Text(
                        String.format(TR, "%.0f kWh kullanılabilir · DC ort. %.0f kW", v.usableKwh, v.dcAvgKw10to80),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                TextButton(onClick = { state.screen = Screen.PROFILE }) { Text("Değiştir") }
            }
        }

        // Baslangic sarji
        Column {
            Text("Yola çıkış şarjı: ${pct(state.startSoc.toDouble())}", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = state.startSoc,
                onValueChange = { state.startSoc = Math.round(it).toFloat() },
                valueRange = 20f..100f
            )
        }

        // Mevsim
        Column {
            Text("Mevsim (otomatik: ${state.autoSeason.label})", style = MaterialTheme.typography.titleSmall)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                EnergyModel.Season.values().forEach { s ->
                    FilterChip(selected = state.season == s, onClick = { state.season = s }, label = { Text(s.label) })
                }
            }
            Text(
                String.format(TR, "Hesapta %.0f °C ve %.0f Wh/km kullanılır (güven payı hariç).",
                    state.season.defaultTempC, EnergyModel.whPerKm(v, state.season.defaultTempC, 0.08)),
                style = MaterialTheme.typography.bodySmall
            )
        }

        // Ayar ozeti
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Güvenlik ayarları", style = MaterialTheme.typography.labelMedium)
                    val parts = mutableListOf<String>()
                    parts.add(if (state.breaksOn) "en fazla ${num(state.breakMin.toDouble())} dk sürüş" else "mola sınırı kapalı")
                    parts.add("istasyonda en az ${pct(state.reserve.toDouble())}")
                    parts.add("şarj üst sınırı ${pct(state.maxCharge.toDouble())}")
                    parts.add(if (state.requireBackup) "yedek istasyon şartı açık" else "yedek şartı KAPALI")
                    Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { state.screen = Screen.SETTINGS }) { Text("Değiştir") }
            }
        }

        Button(
            onClick = { scope.launch { runPlan(state, context) } },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (state.busy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(state.busyText)
            } else {
                Text("Rotayı planla")
            }
        }

        Text(
            "Anlık istasyon doluluk/arıza bilgisi yoktur. Yola çıkmadan ve her durakta operatör uygulamasından " +
                "istasyonun çalıştığını doğrula. Plan bir tahmindir.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}
