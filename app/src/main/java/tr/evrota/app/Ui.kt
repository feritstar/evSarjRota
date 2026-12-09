package tr.evrota.app

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Uygulama simgesi (res/drawable/ic_*.xml, Material Icons, Apache 2.0). */
@Composable
fun Ico(@DrawableRes res: Int, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
        size: Dp = 18.dp, desc: String? = null) {
    Icon(painterResource(res), contentDescription = desc, tint = tint, modifier = modifier.size(size))
}

/** Simge + kisa metin; isteğe bagli dokunma. */
@Composable
fun IconText(@DrawableRes res: Int, text: String, color: Color = Color.Unspecified, bold: Boolean = false,
             tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Ico(res, tint = tint, size = 16.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
    }
}

/** Renkli bilgi cipi: tek satir, dokununca ayrinti acilir. */
@Composable
fun InfoChip(@DrawableRes res: Int, text: String, bg: Color, fg: Color, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Ico(res, tint = fg, size = 16.dp)
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Batarya cubugu: varis -> ayrilis yuzdesi (sarjla eklenen kisim yesil). */
@Composable
fun SocBar(from: Double, to: Double, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val base = MaterialTheme.colorScheme.outline
    val add = Tone.success
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pct(from), style = MaterialTheme.typography.labelLarge, color = socColor(from))
        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(track)) {
            Row(Modifier.fillMaxHeight()) {
                val f = (from / 100).coerceIn(0.0, 1.0).toFloat()
                val t = ((to - from) / 100).coerceIn(0.0, 1.0).toFloat()
                if (f > 0) Box(Modifier.fillMaxHeight().weight(f).background(base))
                if (t > 0) Box(Modifier.fillMaxHeight().weight(t).background(add))
                val rest = (1f - f - t).coerceAtLeast(0f)
                if (rest > 0) Spacer(Modifier.weight(rest))
            }
        }
        Text(pct(to), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun socColor(p: Double): Color = when {
    p < 15 -> Tone.danger
    p < 25 -> Tone.warn
    else -> MaterialTheme.colorScheme.onSurface
}

/** (i) simgesi: kisa aciklamayi pencerede gosterir; ekranda uzun cumle birakmaz. */
@Composable
fun InfoButton(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(32.dp)) {
        Ico(R.drawable.ic_info, size = 18.dp, desc = "Açıklama")
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Tamam") } },
        title = { Text(title) },
        text = { Text(text) }
    )
}

/** Alttan acilan ayrinti paneli. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailSheet(title: String, @DrawableRes icon: Int, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Ico(icon, size = 24.dp, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            content()
        }
    }
}

/** Ayrinti panelinde etiket : deger satiri. */
@Composable
fun KeyValue(key: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth()) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

/** Bolum basligi (sade, kucuk). */
@Composable
fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp))
}

/** Yuvarlatilmis, kenarliksiz yuzey karti. */
@Composable
fun SoftCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().let { if (onClick != null) it.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick) else it },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) { Box(Modifier.padding(14.dp)) { content() } }
}

/** Yer turu simgesi. */
@DrawableRes
fun placeIcon(kind: String): Int = when {
    kind.startsWith("dinlenme") -> R.drawable.ic_rest
    kind.startsWith("akaryakıt") -> R.drawable.ic_fuel
    kind.startsWith("şehir") -> R.drawable.ic_city
    kind == "otel" -> R.drawable.ic_hotel
    else -> R.drawable.ic_ev_station
}

/** "27 dk" / "1 sa 05 dk" — eksi sifir ve "0 sa" yazmaz. */
fun dur(min: Double): String {
    val m = Math.round(kotlin.math.abs(min)).toInt()
    return if (m < 60) "$m dk" else "${m / 60} sa ${"%02d".format(m % 60)} dk"
}

/** "0 °C" — eksi sifir yazmaz. */
fun temp(c: Double): String = "${Math.round(c).toInt().let { if (it == 0) 0 else it }} °C"
