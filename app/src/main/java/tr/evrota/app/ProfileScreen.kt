package tr.evrota.app

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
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
            "Ruhsattaki model yılını seç; yıllar Türkiye satış dönemine göre yaklaşıktır.",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        VehicleCard(state, context)

        GradientButton(if (onboarding) "Kaydet ve rota belirle" else "Bu araçla planla", onDone, Modifier.fillMaxWidth())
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
    Box {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable { open = true }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(label.substringAfter(". "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(selected, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Ico(R.drawable.ic_expand, size = 22.dp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onPick(o) })
            }
        }
    }
}

/** Secili arac: kutucuklar ve mevsime gore otoyol menzil cubuklari (yazi yigini yerine). */
@Composable
private fun VehicleCard(state: AppState, context: android.content.Context) {
    val v = state.vehicle
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Brand.gradient), contentAlignment = Alignment.Center) {
                    Ico(R.drawable.ic_electric_car, tint = Brand.onBrand, size = 26.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text("${v.brand} ${v.model}".trim(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(v.variant, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(R.drawable.ic_battery, "${kwh(v.usableKwh)} kWh", "kullanılabilir", Modifier.weight(1f))
                StatTile(R.drawable.ic_road, if (v.wltpKm > 0) "${num(v.wltpKm)} km" else "—", "WLTP", Modifier.weight(1f))
                StatTile(R.drawable.ic_bolt, "${num(v.dcMaxKw)} kW", "en hızlı DC", Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Otoyolda menzil", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                InfoButton("Otoyolda menzil",
                    "110 km/h sabit hızda, %100'den %0'a, güven payı hariç. Planlar bu tüketimle yapılır; WLTP yalnızca karşılaştırma içindir." +
                        (if (v.estimatedFields.isNotEmpty()) "\n\nTahmini değerler: " + v.estimatedFields.joinToString(", ") { fieldTr(it) } else ""))
            }
            val ranges = EnergyModel.Season.values().map { s -> s to v.usableKwh * 1000 / EnergyModel.whPerKm(v, s.defaultTempC, 0.08) }
            val maxR = maxOf(ranges.maxOf { it.second }, v.wltpKm)
            ranges.forEach { (s, km) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ico(if (s.name == "SUMMER") R.drawable.ic_sun else R.drawable.ic_thermo, size = 16.dp)
                    Text(s.label.substringBefore("/") + " " + temp(s.defaultTempC), style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.width(104.dp), maxLines = 1)
                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((km / maxR).toFloat().coerceIn(0.05f, 1f)).clip(RoundedCornerShape(5.dp)).background(Brand.gradient))
                    }
                    Text("${num(km)} km", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
            if (v.source.startsWith("http")) TextButton(onClick = { openUrl(context, v.source) }) {
                Ico(R.drawable.ic_open, size = 16.dp, tint = MaterialTheme.colorScheme.primary)
                Text("  " + if ("ev-database" in v.source) "Kaynak: EV Database" else "Kaynak: üretici")
            }
        }
    }
}
