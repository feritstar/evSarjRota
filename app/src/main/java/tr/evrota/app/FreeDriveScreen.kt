package tr.evrota.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tr.evrota.engine.FreeDrive

/** Serbest surus panosu: tahmini sarj ve menzil, onundeki istasyonlar, son guvenli istasyon. */
@Composable
fun FreeDriveScreen(state: AppState) {
    val context = LocalContext.current
    var socDialog by remember { mutableStateOf(false) }
    if (!Journey.freeActive) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Serbest sürüş kapalı", style = MaterialTheme.typography.titleLarge)
            Text("Plan ekranında ‘Serbest’i seçip yola çıkabilirsin.")
            OutlinedButton(onClick = { state.freeMode = true; state.screen = Screen.PLAN }) { Text("Plan ekranına git") }
        }
        return
    }
    val soc = Journey.freeSoc ?: state.startSoc.toDouble()
    val ahead = Journey.freeAhead
    state.priceVersion // fiyat duzeltmesinde yeniden ciz

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Spacer(Modifier.size(4.dp)) }
        item {
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Tahmini şarj", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(if (Journey.freeDestOk) "Varışa yetiyor" else Journey.freeRangeKm?.let { String.format(TR, "≈ %.0f km menzil", it) } ?: "",
                            style = MaterialTheme.typography.labelLarge, color = if (Journey.freeDestOk) Tone.success else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BatteryGauge(soc)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientButton("Şarjı gir", { socDialog = true }, Modifier.weight(1f), icon = R.drawable.ic_battery_charging, height = 46.dp)
                        OutlinedButton(onClick = { Journey.say(context, Journey.freeStatus()) }, modifier = Modifier.weight(1f).padding(top = 0.dp)) {
                            Ico(R.drawable.ic_info, tint = MaterialTheme.colorScheme.primary); Text("  Söyle")
                        }
                    }
                    Text("Telefon aracın gerçek şarjını bilmez; şarj ettikten sonra ya da araç ekranı farklı gösterdiğinde gir.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Önündeki istasyonlar")
                Spacer(Modifier.weight(1f))
                Journey.currentKm?.let { Text(String.format(TR, "rota km %.0f", it), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (ahead.isEmpty()) item { Text("Önünde istasyon görünmüyor.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(ahead, key = { it.site.id }) { a -> AheadRow(a) { openPoint(context, a.site.lat, a.site.lon, prettyName(a.site.name)) } }
        item {
            TextButton(onClick = { Journey.end(context, state); state.screen = Screen.HOME }, modifier = Modifier.fillMaxWidth()) {
                Text("Serbest sürüşü bitir", color = Tone.danger)
            }
        }
    }

    if (socDialog || Journey.askSoc != null) {
        var v by remember { mutableFloatStateOf(soc.toFloat().coerceIn(3f, 100f)) }
        AlertDialog(
            onDismissRequest = { socDialog = false; Journey.askSoc = null },
            title = { Text(Journey.askSoc?.let { "$it: şarjın şimdi kaç?" } ?: "Şarjın şimdi kaç?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BatteryGauge(v.toDouble())
                    EnergySlider(v, { v = Math.round(it).toFloat() }, 3f..100f)
                }
            },
            confirmButton = { TextButton(onClick = { Journey.confirmSoc(v.toDouble()); socDialog = false }) { Text("Kaydet") } },
            dismissButton = { TextButton(onClick = { socDialog = false; Journey.askSoc = null }) { Text("Vazgeç") } }
        )
    }
}

@Composable
private fun AheadRow(a: FreeDrive.Ahead, onGo: () -> Unit) {
    val s = a.site
    val price = s.priceTlKwh()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (a.lastSafe) Tone.warnBg else MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onGo).padding(12.dp).alpha(if (a.reachable) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(56.dp)) {
            Text(num(a.distKm), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("km", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico(placeIcon(s.placeKind()), size = 16.dp, tint = Tone.success)
                Text(" " + prettyName(s.name), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconText(R.drawable.ic_bolt, "${num(s.maxKw())} kW")
                if (!price.isNaN()) IconText(R.drawable.ic_toll, String.format(TR, "%.2f TL", price))
                IconText(R.drawable.ic_battery, if (a.reachable) "varış ${pct(a.arriveSocPct)}" else "yetmez",
                    color = if (a.reachable) energyColor(a.arriveSocPct) else Tone.danger)
            }
            if (a.lastSafe) Text("Menzilindeki son istasyon", style = MaterialTheme.typography.labelMedium, color = Tone.warn, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Tone.okBg), contentAlignment = Alignment.Center) {
            Ico(R.drawable.ic_navigate, size = 20.dp, tint = Tone.success)
        }
    }
}
