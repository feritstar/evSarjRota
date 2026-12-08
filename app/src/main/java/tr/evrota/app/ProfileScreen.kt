package tr.evrota.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.Collator
import tr.evrota.engine.EnergyModel

@Composable
fun ProfileScreen(state: AppState, onboarding: Boolean = false, onDone: () -> Unit = { state.screen = Screen.PLAN }) {
    val context = LocalContext.current
    val all = AppData.vehicles
    val collator = remember { Collator.getInstance(TR) }
    val brands = remember { all.map { it.brand }.distinct().sortedWith(collator) }
    val current = state.vehicle
    var brand by remember { mutableStateOf(current.brand) }
    var model by remember { mutableStateOf(current.model) }
    val models = all.filter { it.brand == brand }.map { it.model }.distinct().sortedWith(collator)
    val variants = all.filter { it.brand == brand && it.model == model }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (onboarding) {
            Text("Menzilo'ya hoş geldin", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Planlar aracının batarya ve tüketim değerleriyle hesaplanır. Önce aracını seç; sonra rotanı belirleyelim. " +
                    "Bu bilgileri istediğin zaman menüdeki Profil ve araç sayfasından değiştirebilirsin.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text("Profil", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = state.userName,
            onValueChange = { state.userName = it.take(40) },
            label = { Text("Adın (isteğe bağlı)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Profil yalnızca bu telefonda saklanır; hesap yok, konum geçmişi tutulmaz.",
            style = MaterialTheme.typography.bodySmall
        )

        HorizontalDivider()
        Text("Araç seçimi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        Picker("Marka", brand, brands) { b ->
            brand = b
            val firstModel = all.filter { it.brand == b }.map { it.model }.distinct().sortedWith(collator).first()
            model = firstModel
            state.vehicleId = all.first { it.brand == b && it.model == firstModel }.id
            state.result = null
        }
        Picker("Model", model, models) { m ->
            model = m
            state.vehicleId = all.first { it.brand == brand && it.model == m }.id
            state.result = null
        }

        Text("Versiyon", style = MaterialTheme.typography.titleSmall)
        variants.forEach { v ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { state.vehicleId = v.id; state.result = null }
            ) {
                RadioButton(selected = state.vehicleId == v.id, onClick = { state.vehicleId = v.id; state.result = null })
                Text(v.variant)
            }
        }

        val v = state.vehicle
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(v.name, fontWeight = FontWeight.Bold)
                Text(String.format(TR, "Kullanılabilir batarya: %.1f kWh", v.usableKwh), style = MaterialTheme.typography.bodySmall)
                Text(String.format(TR, "DC şarj: en fazla %.0f kW, %%10→80 ortalama %.0f kW", v.dcMaxKw, v.dcAvgKw10to80),
                    style = MaterialTheme.typography.bodySmall)
                Text("Otoyol tüketimi ve %100→%0 menzil (110 km/h, güven payı hariç):", style = MaterialTheme.typography.bodySmall)
                EnergyModel.Season.values().forEach { s ->
                    val wh = EnergyModel.whPerKm(v, s.defaultTempC, 0.08)
                    Text(
                        String.format(TR, "  %s (%.0f °C): %.0f Wh/km → ~%.0f km", s.label, s.defaultTempC, wh, v.usableKwh * 1000 / wh),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (v.estimatedFields.isNotEmpty()) {
                    Text("Tahmini alanlar: " + v.estimatedFields.joinToString(", ") { fieldTr(it) },
                        style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { openUrl(context, v.source) }) { Text("Kaynak: EV Database") }
            }
        }

        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text(if (onboarding) "Kaydet ve rota belirle" else "Bu araçla planla")
        }
        Text(
            "Aracın listede yoksa bildir; EV Database verisiyle eklenir.",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun fieldTr(f: String) = when (f) {
    "usableKwh" -> "kullanılabilir batarya"
    "dcMaxKw" -> "azami DC gücü"
    "dcAvgKw10to80" -> "ortalama DC gücü"
    "massKg" -> "kütle"
    else -> f
}

@Composable
private fun Picker(label: String, selected: String, options: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(selected) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { o ->
                    DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(o) })
                }
            }
        }
    }
}
