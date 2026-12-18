package tr.evrota.app

import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.animateFloat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Slider
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.sp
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
fun InfoChip(@DrawableRes res: Int, text: String, bg: Color, fg: Color, maxLines: Int = 1, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.clip(rc(10)).background(bg)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Ico(res, tint = fg, size = 16.dp)
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Batarya cubugu: varis -> ayrilis yuzdesi (sarjla eklenen kisim yesil). */
@Composable
fun SocBar(from: Double, to: Double, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val base = MaterialTheme.colorScheme.outline
    val add = Brand.gradient
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pct(from), style = MaterialTheme.typography.labelLarge, color = energyColor(from))
        Box(Modifier.weight(1f).height(10.dp).clip(rc(5)).background(track)) {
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
        Ico(R.drawable.ic_info, size = 18.dp, desc = L("Açıklama"))
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { open = false }) { Text(L("Tamam")) } },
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
        modifier = modifier.fillMaxWidth().let { if (onClick != null) it.clip(rc(16)).clickable(onClick = onClick) else it },
        shape = rc(16),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) { Box(Modifier.padding(14.dp)) { content() } }
}

/** Yer turu simgesi. */
@DrawableRes
fun placeIcon(kind: String): Int = when {
    // Tur metni motorda secili dile cevrilir; karsilastirma da ayni ceviriyle
    kind == L("dinlenme tesisi") -> R.drawable.ic_rest
    kind == L("akaryakıt istasyonu") -> R.drawable.ic_fuel
    kind.startsWith(L("şehir merkezi")) -> R.drawable.ic_city
    kind == L("otel") -> R.drawable.ic_hotel
    else -> R.drawable.ic_ev_station
}

/** "27 dk" / "1 sa 05 dk" — eksi sifir ve "0 sa" yazmaz. */
fun dur(min: Double): String {
    val m = Math.round(kotlin.math.abs(min)).toInt()
    return if (m < 60) L("{0} dk", m) else L("{0} sa {1} dk", m / 60, "%02d".format(m % 60))
}

/** "0 °C" — eksi sifir yazmaz. */
fun temp(c: Double): String = "${Math.round(c).toInt().let { if (it == 0) 0 else it }} °C"


/** Ana eylem dugmesi: enerji gradyani, hap bicimi. */
@Composable
fun GradientButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null, enabled: Boolean = true, height: Dp = 54.dp,
    content: (@Composable () -> Unit)? = null
) {
    val bg: Brush = if (enabled) Brand.gradient else SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest)
    Box(
        modifier.height(height).clip(RoundedCornerShape(50)).background(bg).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (content != null) content() else Row(verticalAlignment = Alignment.CenterVertically) {
            val fg = if (enabled) Brand.onBrand else MaterialTheme.colorScheme.onSurfaceVariant
            icon?.let { Ico(it, tint = fg, size = 20.dp); Spacer(Modifier.width(8.dp)) }
            Text(text, color = fg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Duz, gradyanli kaydirici: Material 1.3'un bosluklu/noktali gorunumu yerine. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EnergySlider(value: Float, onValueChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val trackBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val brush = Brand.gradient
    val ring = Brand.green
    Slider(
        value = value, onValueChange = onValueChange, valueRange = range, modifier = modifier,
        interactionSource = interaction,
        thumb = {
            Box(Modifier.size(26.dp).shadow(3.dp, CircleShape).clip(CircleShape).background(Color.White).border(4.dp, ring, CircleShape))
        },
        track = { st ->
            val span = st.valueRange.endInclusive - st.valueRange.start
            val f = if (span <= 0f) 0f else ((st.value - st.valueRange.start) / span).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(8.dp).clip(rc(4)).background(trackBg)) {
                if (f > 0f) Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(rc(4)).background(brush))
            }
        }
    )
}

/**
 * Batarya gorseli: doluluk enerji rengiyle, yuzde ortada.
 * 0.60: onChange verilirse pilin kendisi ayardir: parmakla saga sola surukleyince ya da dokununca yuzde degisir
 * (ayri kaydirma cubugu yok). Doluluk ucundaki ince tutamak surukleme ipucudur; TalkBack ile de ayarlanabilir.
 */
@Composable
fun BatteryGauge(p: Double, modifier: Modifier = Modifier, onChange: ((Float) -> Unit)? = null,
                 range: ClosedFloatingPointRange<Float> = 0f..100f) {
    val frame = MaterialTheme.colorScheme.outline
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val change = androidx.compose.runtime.rememberUpdatedState(onChange)
    // 0.61: surukleme sirasinda doluluk parmagi kesintisiz izler (tam sayiya atlamaz); birakinca/dokununca yaylanarak oturur
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val target = ((p / 100).toFloat()).coerceIn(0f, 1f)
    val animFrac by androidx.compose.animation.core.animateFloatAsState(
        target, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 500f), label = "battery")
    val frac = dragFrac ?: animFrac
    val shown = if (dragFrac != null) (dragFrac!! * 100).toDouble() else p
    val c = energyColor(shown)
    var lastHaptic by remember { mutableStateOf(-1) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        var inner = Modifier.weight(1f).height(60.dp).clip(rc(16)).border(2.dp, frame, rc(16))
        if (onChange != null) {
            val lo = range.start / 100f; val hi = range.endInclusive / 100f
            fun fracAt(x: Float, w: Int, pad: Float) = ((x - pad) / (w - 2 * pad)).coerceIn(lo, hi)
            fun emit(f: Float) {
                val v = Math.round(f * 100f).toFloat().coerceIn(range.start, range.endInclusive)
                if (v.toInt() % 5 == 0 && v.toInt() != lastHaptic) {
                    lastHaptic = v.toInt()
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                }
                change.value?.invoke(v)
            }
            inner = inner
                .pointerInput(Unit) {
                    val pad = 5.dp.toPx()
                    detectTapGestures { o -> emit(fracAt(o.x, size.width, pad)) }
                }
                .pointerInput(Unit) {
                    val pad = 5.dp.toPx()
                    // Yatay surukleme: dikey kaydirma (sayfa) ile cakismaz; parmak esigi gecince baslar
                    detectHorizontalDragGestures(
                        onDragStart = { o -> dragFrac = fracAt(o.x, size.width, pad); emit(dragFrac!!) },
                        onDragEnd = { dragFrac = null },
                        onDragCancel = { dragFrac = null },
                    ) { ch, _ ->
                        ch.consume()
                        val f = fracAt(ch.position.x, size.width, pad)
                        dragFrac = f; emit(f)
                    }
                }
                .semantics {
                    contentDescription = L("Şarj yüzdesi, sağa sola sürükleyerek ayarla")
                    progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(p.toFloat(), range)
                    setProgress { v -> change.value?.invoke(Math.round(v).toFloat().coerceIn(range.start, range.endInclusive)); true }
                }
        }
        Box(inner.padding(5.dp)) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(frac.coerceIn(0.03f, 1f)).clip(rc(11))
                    .background(Brush.horizontalGradient(listOf(c.copy(alpha = 0.35f), c.copy(alpha = 0.85f))))
            ) {
                // Surukleme tutamagi: dolulugun ucunda ince dikey cizgi (surukleyince belirginlesir)
                if (onChange != null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)
                    .width(if (dragFrac != null) 6.dp else 4.dp).fillMaxHeight(if (dragFrac != null) 0.75f else 0.55f)
                    .clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.9f)))
            }
            Text(pct(Math.round(shown).toDouble()), modifier = Modifier.align(Alignment.Center), fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = NumFont,
                color = MaterialTheme.colorScheme.onSurface)
        }
        Box(Modifier.padding(start = 3.dp).width(6.dp).height(24.dp)
            .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)).background(frame))
    }
}

/**
 * Yolculuk boyunca batarya: km'ye gore yuzde, sarjda yukari sicrar.
 * Cizgi rengi batarya duzeyini izler (yesil → amber → kirmizi); kesikli cizgi rezerv.
 */
@Composable
fun EnergyChart(points: List<Pair<Double, Double>>, chargeKm: List<Double>, reservePct: Double, totalKm: Double, modifier: Modifier = Modifier) {
    val green = Tone.success
    val warn = Tone.warn
    val red = Tone.danger
    val grid = MaterialTheme.colorScheme.outlineVariant
    val dot = Brand.cyan
    Canvas(modifier.fillMaxWidth().height(130.dp)) {
        if (points.size < 2 || totalKm <= 0) return@Canvas
        val w = size.width
        val h = size.height
        fun x(km: Double) = (km / totalKm * w).toFloat().coerceIn(0f, w)
        fun y(p: Double) = (h - p / 100.0 * h).toFloat().coerceIn(0f, h)
        listOf(25.0, 50.0, 75.0).forEach { g -> drawLine(grid, Offset(0f, y(g)), Offset(w, y(g)), strokeWidth = 1f) }
        drawLine(red.copy(alpha = 0.7f), Offset(0f, y(reservePct)), Offset(w, y(reservePct)), strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        val line = Path().apply {
            moveTo(x(points[0].first), y(points[0].second))
            points.drop(1).forEach { lineTo(x(it.first), y(it.second)) }
        }
        val levels = Brush.verticalGradient(
            0f to green, 0.6f to green, 0.75f to warn, 0.9f to red, 1f to red, startY = 0f, endY = h
        )
        val fill = Path().apply {
            addPath(line)
            lineTo(x(points.last().first), h)
            lineTo(x(points[0].first), h)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(green.copy(alpha = 0.22f), green.copy(alpha = 0.02f)), startY = 0f, endY = h))
        drawPath(line, levels, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        chargeKm.forEach { km ->
            val top = points.filter { kotlin.math.abs(it.first - km) < 1e-6 }.maxOfOrNull { it.second } ?: return@forEach
            drawCircle(dot, radius = 9f, center = Offset(x(km), y(top)))
            drawCircle(Color.White, radius = 4f, center = Offset(x(km), y(top)))
        }
    }
}

/** Kucuk istatistik kutusu: simge, buyuk deger, etiket. */
@Composable
fun StatTile(@DrawableRes icon: Int, value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(rc(14)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Ico(icon, tint = MaterialTheme.colorScheme.primary, size = 20.dp)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Deger rozeti (ayarlarda secili deger). */
@Composable
fun ValuePill(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

/** "88,5" / "77" — gereksiz ",0" yazmaz. */
fun kwh(x: Double): String =
    if (kotlin.math.abs(x - Math.round(x)) < 0.05) Math.round(x).toString() else String.format(TR, "%.1f", x)

/** "ASTORŞARJ BAŞKENT MOLA PARK" → "Astorşarj Başkent Mola Park"; kisa kisaltmalar (ZES, AVM) korunur. */
fun prettyName(s: String): String {
    val letters = s.filter { it.isLetter() }
    if (letters.isEmpty() || letters.count { it.isUpperCase() } < letters.length * 0.8) return s
    return s.split(" ").joinToString(" ") { w ->
        val l = w.filter { it.isLetter() }
        if (l.length in 1..3) w else w.lowercase(TR).replaceFirstChar { it.titlecase(TR) }
    }
}


/** Batarya etiketi net kapasiteyle: "59 kWh net (63 brüt) · Standart menzil · Arkadan itiş". */
fun variantLabel(v: tr.evrota.engine.Vehicle): String {
    val rest = v.variant.replaceFirst(Regex("^[0-9]+([.,][0-9]+)? kWh( net)?"), "").trim().trimStart('·').trim()
    val head = if (v.grossKwh > v.usableKwh + 0.5) L("{0} kWh net ({1} brüt)", kwh(v.usableKwh), kwh(v.grossKwh)) else L("{0} kWh net", kwh(v.usableKwh))
    return if (rest.isBlank()) head else "${head} · ${rest}"
}

/** Kisa arac adi: "Skoda Elroq 59 kWh". */
fun vehicleShort(v: tr.evrota.engine.Vehicle): String = "${v.brand} ${v.model}".trim().ifBlank { v.name } + L(" {0} kWh", kwh(v.usableKwh))

/** Yukleniyor gostergesi: atan simsek (dalga dalga parlar, hafifce buyur, renk turkuazdan yesile gecer). */
@Composable
fun BoltLoader(size: Dp = 22.dp) {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "bolt")
    val phase by t.animateFloat(0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            androidx.compose.animation.core.RepeatMode.Reverse), label = "phase")
    val color = androidx.compose.ui.graphics.lerp(Brand.cyan, Brand.green, phase)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        // Arkada yumusak parilti halkasi
        Box(Modifier.size(size * (0.7f + 0.5f * phase))
            .background(color.copy(alpha = 0.25f * (1f - phase)), androidx.compose.foundation.shape.CircleShape))
        Icon(painterResource(R.drawable.ic_bolt), contentDescription = null, tint = color.copy(alpha = 0.55f + 0.45f * phase),
            modifier = Modifier.size(size * (0.85f + 0.15f * phase)))
    }
}


/** Sistem yazi olcegini ust sinirla sinirlar (erisilebilirlik ayari korunur, yalnizca asiri buyume kesilir). */
@Composable
fun CapFontScale(max: Float, content: @Composable () -> Unit) {
    val d = androidx.compose.ui.platform.LocalDensity.current
    if (d.fontScale <= max) content()
    else androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, max), content = content)
}
