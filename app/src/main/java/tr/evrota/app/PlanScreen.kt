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

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TripCard(state)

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

        // Kalkis zamani
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Kalkış", style = MaterialTheme.typography.labelMedium)
                    Text(state.departureMs?.let { dateText(it) } ?: "Şimdi", fontWeight = FontWeight.Bold)
                    Text(
                        "Hava tahmini ve karanlıkta dağ yolu kontrolü bu saate göre yapılır.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { pickDeparture(context, state) }) { Text("Değiştir") }
                    if (state.departureMs != null) TextButton(onClick = { state.departureMs = null; state.season = state.autoSeason; state.result = null }) { Text("Şimdi") }
                }
            }
        }

        // Ucretli yollar
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Ücretli yolları kullanma", style = MaterialTheme.typography.titleSmall)
                Text("Otoyol ve köprü ücreti ödemeyen rota; genellikle daha uzun sürer.", style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.material3.Switch(checked = state.avoidTolls, onCheckedChange = {
                state.avoidTolls = it
                state.result = null
                state.candidates?.let { c -> applyRoute(state, c.preferred(it).first(), state.routeSource, state.routeKey ?: "") }
            })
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
            Text("Mevsim (otomatik: ${state.autoSeason.label}; hava tahmini varsa o kullanılır)", style = MaterialTheme.typography.titleSmall)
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

        state.planError?.let {
            Text(it, color = Tone.danger, fontWeight = FontWeight.Bold)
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
    }.show()
}
