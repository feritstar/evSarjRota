package tr.evrota.app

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

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            TripCard(state)

            // Arac, kalkis, ucretli yol, mevsim, guvenlik: tek dokunusluk cipler
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoChip(R.drawable.ic_car, "${v.model} ${String.format(TR, "%.0f", v.grossKwh.takeIf { it > 0 } ?: v.usableKwh)} kWh",
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { state.screen = Screen.PROFILE }
                InfoChip(R.drawable.ic_clock, state.departureMs?.let { shortDate(it) } ?: "Şimdi",
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { pickDeparture(context, state) }
                InfoChip(R.drawable.ic_toll, if (state.avoidTolls) "Ücretsiz yol" else "Ücretli yol serbest",
                    if (state.avoidTolls) Tone.okBg else MaterialTheme.colorScheme.surfaceContainer,
                    if (state.avoidTolls) Tone.success else MaterialTheme.colorScheme.onSurface) {
                    state.avoidTolls = !state.avoidTolls
                    state.result = null
                    state.candidates?.let { c -> applyRoute(state, c.preferred(state.avoidTolls).first(), state.routeSource, state.routeKey ?: "") }
                }
                InfoChip(R.drawable.ic_thermo, "${state.season.label} · ${temp(state.season.defaultTempC)}",
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { seasonDialog = true }
                InfoChip(R.drawable.ic_backup, "Güvenlik ayarları",
                    MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface) { state.screen = Screen.SETTINGS }
            }

            // Yola cikis sarji
            SoftCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Ico(R.drawable.ic_battery, size = 22.dp, tint = MaterialTheme.colorScheme.primary)
                        Text("  Yola çıkış şarjı", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(pct(state.startSoc.toDouble()), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = socColor(state.startSoc.toDouble()))
                    }
                    Slider(value = state.startSoc, onValueChange = { state.startSoc = Math.round(it).toFloat() }, valueRange = 20f..100f)
                }
            }
            state.routeMessage?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        // Sabit alt cubuk: hata + planla
        Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.planError?.let { Text(it, color = Tone.danger, style = MaterialTheme.typography.bodyMedium) }
                Button(
                    onClick = { scope.launch { runPlan(state, context) } },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(state.busyText, maxLines = 1)
                    } else {
                        Ico(R.drawable.ic_route, tint = MaterialTheme.colorScheme.onPrimary)
                        Text("  Rotayı planla", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }

    if (seasonDialog) AlertDialog(
        onDismissRequest = { seasonDialog = false },
        confirmButton = { TextButton(onClick = { seasonDialog = false }) { Text("Tamam") } },
        title = { Text("Mevsim") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kalkış tarihine göre otomatik: ${state.autoSeason.label}. Hava tahmini varsa o kullanılır.", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EnergyModel.Season.values().forEach { se ->
                        FilterChip(selected = state.season == se, onClick = { state.season = se; state.result = null }, label = { Text(se.label) })
                    }
                }
                Text(String.format(TR, "%s ile tahmini tüketim: %.0f Wh/km", temp(state.season.defaultTempC),
                    EnergyModel.whPerKm(v, state.season.defaultTempC, 0.08)), style = MaterialTheme.typography.labelMedium)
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
        setButton(android.content.DialogInterface.BUTTON_NEUTRAL, "Şimdi") { _, _ ->
            state.departureMs = null
            state.season = state.autoSeason
            state.result = null
        }
    }.show()
}
