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
    val all = AppData.catalog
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
            Text(L("Rota2Go'ya hoş geldin"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                L("Planlar aracının batarya ve tüketim değerleriyle hesaplanır. Önce aracını seç; sonra rotanı belirleyelim. ") +
                    L("Bu bilgileri istediğin zaman menüdeki Profil ve araç sayfasından değiştirebilirsin."),
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Text(L("Profil"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = state.userName,
            onValueChange = { state.userName = it.take(40) },
            label = { Text(L("Adın (isteğe bağlı)")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        HorizontalDivider()
        Text(L("Araç seçimi"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        var q by remember { mutableStateOf("") }
        OutlinedTextField(
            value = q, onValueChange = { q = it.take(30) }, singleLine = true,
            label = { Text(L("Araç ara (ör. elroq, ioniq 5, t10x)")) },
            leadingIcon = { Ico(R.drawable.ic_search) },
            modifier = Modifier.fillMaxWidth()
        )
        if (q.trim().length >= 2) {
            val f = PlaceIndex.fold(q)
            val hits = all.filter { PlaceIndex.fold("${it.brand} ${it.model} ${it.variant}").contains(f) }
                .sortedWith(compareBy({ it.brand }, { it.model }, { it.usableKwh })).take(12)
            if (hits.isEmpty()) Text(L("Bulunamadı. Aşağıdan kendi aracını girebilirsin."), style = MaterialTheme.typography.labelMedium)
            hits.forEach { v ->
                Row(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                        .background(if (v.id == state.vehicleId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .clickable {
                            year = if (v.soldIn(year)) year else (v.yearTo.takeIf { it > 0 } ?: years.first())
                            brand = v.brand; model = v.model; pick(v.id); q = ""
                        }.padding(12.dp)
                ) {
                    Column {
                        Text("${v.brand} ${v.model}", style = MaterialTheme.typography.titleSmall)
                        Text(variantLabel(v) + (if (v.yearFrom > 0) " · ${v.yearFrom}–${if (v.yearTo >= 2026 || v.yearTo <= 0) "" else v.yearTo}" else ""),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        Picker(L("1. Model yılı"), year.toString(), years.map { it.toString() }) { y ->
            year = y.toInt()
            val list = all.filter { it.soldIn(year) }
            if (list.none { it.brand == brand }) brand = list.map { it.brand }.distinct().sortedWith(collator).first()
            val ms = list.filter { it.brand == brand }.map { it.model }.distinct().sortedWith(collator)
            if (model !in ms) model = ms.first()
            list.firstOrNull { it.id == state.vehicleId && it.brand == brand && it.model == model }?.let { pick(it.id) }
                ?: pick(list.filter { it.brand == brand && it.model == model }.minBy { it.grossKwh }.id)
        }
        Picker(L("2. Marka"), brand, brands) { b ->
            brand = b
            model = inYear.filter { it.brand == b }.map { it.model }.distinct().sortedWith(collator).first()
            pick(inYear.filter { it.brand == b && it.model == model }.minBy { it.grossKwh }.id)
        }
        Picker(L("3. Model"), model, models) { m ->
            model = m
            pick(inYear.filter { it.brand == brand && it.model == m }.minBy { it.grossKwh }.id)
        }
        val sel = variants.firstOrNull { it.id == state.vehicleId }
        if (!current.soldTr && state.vehicleId != AppData.CUSTOM_ID) {
            Text(
                L("Kayıtlı aracın ({0}) Türkiye'de resmi satılmamış bir versiyon; listeden kaldırıldı. Lütfen aracını yeniden seç.", current.name),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error
            )
        }
        Picker(L("4. Batarya"), sel?.let { variantLabel(it) } ?: L("Seç"), variants.map { variantLabel(it) }) { label ->
            variants.firstOrNull { variantLabel(it) == label }?.let { pick(it.id) }
        }
        Text(
            L("Yalnızca Türkiye'de resmi satılan versiyonlar listelenir. Ruhsattaki model yılını seç; yıllar Türkiye satış dönemine göre yaklaşıktır."),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        VehicleCard(state, context)

        GradientButton(if (onboarding) L("Kaydet ve rota belirle") else L("Bu araçla planla"), onDone, Modifier.fillMaxWidth())
        CustomVehicleButton(state)
    }
}

private fun fieldTr(f: String) = when (f) {
    "usableKwh" -> L("kullanılabilir batarya")
    "dcMaxKw" -> L("azami DC gücü")
    "dcAvgKw10to80" -> L("ortalama DC gücü")
    "massKg" -> L("kütle")
    "whKmMild" -> L("ılık hava otoyol tüketimi")
    "whKmCold" -> L("soğuk hava otoyol tüketimi")
    "wltpKm" -> L("WLTP menzil")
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
                    Text(variantLabel(v), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(R.drawable.ic_battery, L("{0} kWh", kwh(v.usableKwh)), L("kullanılabilir"), Modifier.weight(1f))
                StatTile(R.drawable.ic_road, if (v.wltpKm > 0) L("{0} km", num(v.wltpKm)) else "—", "WLTP", Modifier.weight(1f))
                StatTile(R.drawable.ic_bolt, L("{0} kW", num(v.dcMaxKw)), L("en hızlı DC"), Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L("Otoyolda menzil"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                InfoButton(L("Otoyolda menzil"),
                    L("110 km/h sabit hızda, %100'den %0'a, güven payı hariç. Planlar bu tüketimle yapılır; WLTP yalnızca karşılaştırma içindir.") +
                        (if (v.estimatedFields.isNotEmpty()) L("\n\nTahmini değerler: ") + v.estimatedFields.joinToString(", ") { fieldTr(it) } else ""))
            }
            val ranges = EnergyModel.Season.values().map { s -> s to v.usableKwh * 1000 / EnergyModel.whPerKm(v, s.defaultTempC, state.climate(), 110.0, 95.0) }
            val maxR = maxOf(ranges.maxOf { it.second }, v.wltpKm)
            ranges.forEach { (s, km) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Ico(if (s.name == "SUMMER") R.drawable.ic_sun else R.drawable.ic_thermo, size = 16.dp)
                    Text(s.label.substringBefore("/") + " " + temp(s.defaultTempC), style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.width(104.dp), maxLines = 1)
                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth((km / maxR).toFloat().coerceIn(0.05f, 1f)).clip(RoundedCornerShape(5.dp)).background(Brand.gradient))
                    }
                    Text(L("{0} km", num(km)), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                }
            }
            if (v.source.startsWith("http")) TextButton(onClick = { openUrl(context, v.source) }) {
                Ico(R.drawable.ic_open, size = 16.dp, tint = MaterialTheme.colorScheme.primary)
                Text("  " + if ("ev-database" in v.source) L("Kaynak: EV Database") else L("Kaynak: üretici"))
            }
        }
    }
}


/** Katalogda olmayan arac: net batarya, otoyol tuketimi ve en yuksek DC gucu ile. */
@Composable
private fun CustomVehicleButton(state: AppState) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.material3.OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text(if (state.vehicleId == AppData.CUSTOM_ID) L("Kendi aracımı düzenle") else L("Aracım listede yok, kendim gireyim"))
    }
    if (!open) return
    val d = state.customVehicleData()
    var name by remember { mutableStateOf(d?.optString("name") ?: "") }
    var kwhT by remember { mutableStateOf(d?.optDouble("kwh")?.let { kwh(it) } ?: "") }
    var whT by remember { mutableStateOf(d?.optDouble("wh")?.let { num(it) } ?: "") }
    var dcT by remember { mutableStateOf(d?.optDouble("dc")?.let { num(it) } ?: "") }
    fun n(t: String) = t.replace(',', '.').toDoubleOrNull()
    val ok = name.isNotBlank() && (n(kwhT) ?: 0.0) in 10.0..200.0 && (n(whT) ?: 0.0) in 100.0..450.0 && (n(dcT) ?: 0.0) in 20.0..400.0
    val num = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(L("Kendi aracın")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(30) }, label = { Text(L("Ad (ör. Elroq 50)")) }, singleLine = true)
                OutlinedTextField(kwhT, { kwhT = it }, label = { Text(L("Net batarya (kWh)")) }, singleLine = true, keyboardOptions = num)
                OutlinedTextField(whT, { whT = it }, label = { Text(L("Otoyol tüketimi, ılık hava (Wh/km)")) }, singleLine = true, keyboardOptions = num)
                OutlinedTextField(dcT, { dcT = it }, label = { Text(L("En yüksek DC şarj (kW)")) }, singleLine = true, keyboardOptions = num)
                Text(L("Otoyol tüketimini bilmiyorsan: WLTP tüketiminin ~1,35 katı (ör. 15 kWh/100 km → ~200 Wh/km). Soğuk hava ve şarj eğrisi tahmin edilir."),
                    style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(enabled = ok, onClick = {
            state.setCustomVehicle(name.trim(), n(kwhT)!!, n(whT)!!, n(dcT)!!); state.result = null; open = false
        }) { Text(L("Kaydet ve seç")) } },
        dismissButton = { TextButton(onClick = { open = false }) { Text(L("Vazgeç")) } }
    )
}
