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
    val current = state.vehicle
    val years = remember { (2017..java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)).toList().reversed() }
    var year by remember {
        mutableStateOf(state.vehicleYear.takeIf { it > 0 && current.soldIn(it) } ?: (current.yearTo.takeIf { it > 0 } ?: years.first()))
    }
    var brand by remember { mutableStateOf(current.brand) }
    var model by remember { mutableStateOf(current.model) }
    val inYear = all.filter { it.soldIn(year) }
    val brands = inYear.map { it.brand }.distinct().sortedWith(collator)
    val models = inYear.filter { it.brand == brand }.map { it.model }.distinct().sortedWith(collator)
    val variants = inYear.filter { it.brand == brand && it.model == model }
        .sortedWith(compareBy({ it.grossKwh }, { it.variant }))

    fun pick(id: String) { state.vehicleId = id; state.vehicleYear = year; state.result = null }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (onboarding) {
            Text("Rota2Go'ya hoş geldin", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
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

        Picker("1. Model yılı", year.toString(), years.map { it.toString() }) { y ->
            year = y.toInt()
            val list = all.filter { it.soldIn(year) }
            if (list.none { it.brand == brand }) brand = list.map { it.brand }.distinct().sortedWith(collator).first()
            val ms = list.filter { it.brand == brand }.map { it.model }.distinct().sortedWith(collator)
            if (model !in ms) model = ms.first()
            list.firstOrNull { it.id == state.vehicleId && it.brand == brand && it.model == model }?.let { pick(it.id) }
                ?: pick(list.filter { it.brand == brand && it.model == model }.minBy { it.grossKwh }.id)
        }
        Picker("2. Marka", brand, brands) { b ->
            brand = b
            model = inYear.filter { it.brand == b }.map { it.model }.distinct().sortedWith(collator).first()
            pick(inYear.filter { it.brand == b && it.model == model }.minBy { it.grossKwh }.id)
        }
        Picker("3. Model", model, models) { m ->
            model = m
            pick(inYear.filter { it.brand == brand && it.model == m }.minBy { it.grossKwh }.id)
        }
        val sel = variants.firstOrNull { it.id == state.vehicleId }
        Picker("4. Batarya", sel?.variant ?: "Seç", variants.map { it.variant }) { label ->
            variants.firstOrNull { it.variant == label }?.let { pick(it.id) }
        }
        Text(
            "${variants.size} batarya versiyonu. Yıllar Türkiye satış dönemine göre yaklaşıktır; " +
                "aracının ruhsatındaki model yılını seç.",
            style = MaterialTheme.typography.bodySmall
        )

        val v = state.vehicle
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(v.name, fontWeight = FontWeight.Bold)
                Text(
                    if (v.grossKwh > 0) String.format(TR, "Batarya: %.1f kWh toplam, %.1f kWh kullanılabilir", v.grossKwh, v.usableKwh)
                    else String.format(TR, "Kullanılabilir batarya: %.1f kWh", v.usableKwh),
                    style = MaterialTheme.typography.bodySmall
                )
                if (v.yearFrom > 0) Text("Satış dönemi: ${v.yearFrom}–${if (v.yearTo >= java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) "bugün" else v.yearTo}",
                    style = MaterialTheme.typography.bodySmall)
                if (v.wltpKm > 0) Text(String.format(TR, "Resmi WLTP menzil: %.0f km (karşılaştırma içindir; planlar otoyol tüketimiyle yapılır)", v.wltpKm),
                    style = MaterialTheme.typography.bodySmall)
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
                if (v.source.startsWith("http")) TextButton(onClick = { openUrl(context, v.source) }) { Text(if ("ev-database" in v.source) "Kaynak: EV Database" else "Kaynak: üretici") }
                else Text("Kaynak: " + v.source, style = MaterialTheme.typography.bodySmall)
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
    "whKmMild" -> "ılık hava otoyol tüketimi"
    "whKmCold" -> "soğuk hava otoyol tüketimi"
    "wltpKm" -> "WLTP menzil"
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
