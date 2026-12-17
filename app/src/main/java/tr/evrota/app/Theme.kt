package tr.evrota.app

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/** Koyu tema etkin mi. Harita ve durum kartlari bunu okur (Gece ve Otoyol koyu, Yol Defteri acik). */
val LocalDark = staticCompositionLocalOf { false }

/**
 * Uc gorunum (0.51):
 *  GECE   koyu grafit, camgobegi vurgu, Space Grotesk + Inter
 *  DEFTER acik kagit, koyu yesil vurgu, IBM Plex Sans + Plex Mono (sayilar)
 *  OTOYOL koyu otoyol yesili, sari ana eylem, Barlow Condensed + Barlow
 * 0.52: eski Sistem/Acik/Koyu temalari (Volt paleti, sistem yazi tipi) geri geldi, uc yeni gorunum yanlarinda.
 * themeMode: 0 Sistem (Acik/Koyu), 1 Acik, 2 Koyu, 3 Otoyol, 4 Gece Surusu, 5 Yol Defteri.
 */
enum class Look(val dark: Boolean, val corner: Float) {
    ACIK(false, 1f), KOYU(true, 1f), GECE(true, 1.2f), DEFTER(false, 0.4f), OTOYOL(true, 0.55f)
}

/** Etkin gorunum. Snapshot durumu: composable olmayan yardimcilar (rc) da okuyabilsin, okuyanlar yeniden cizilsin. */
object LookState { var look by mutableStateOf(Look.KOYU) }

fun lookFor(mode: Int, systemDark: Boolean): Look = when (mode) {
    1 -> Look.ACIK; 2 -> Look.KOYU; 3 -> Look.OTOYOL; 4 -> Look.GECE; 5 -> Look.DEFTER
    else -> if (systemDark) Look.KOYU else Look.ACIK
}

/** Temaya gore kose yaricapi: Gece yuvarlak, Defter keskin, Otoyol tabela gibi az yuvarlak. */
fun rc(base: Int): RoundedCornerShape = RoundedCornerShape(cornerDp(base))
fun cornerDp(base: Int): Dp = (base * LookState.look.corner).coerceAtLeast(2f).dp

private val KoyuColors = darkColorScheme(
    primary = Color(0xFF3BE8C8), onPrimary = Color(0xFF00201B),
    primaryContainer = Color(0xFF0F3F3B), onPrimaryContainer = Color(0xFFA6F7E6),
    secondary = Color(0xFF7CE6A6), onSecondary = Color(0xFF00210F),
    secondaryContainer = Color(0xFF16403A), onSecondaryContainer = Color(0xFFA6F7E6),
    tertiary = Color(0xFF7CC8FF), onTertiary = Color(0xFF001E30),
    tertiaryContainer = Color(0xFF10344C), onTertiaryContainer = Color(0xFFCBE6FF),
    background = Color(0xFF0A1219), onBackground = Color(0xFFE4ECF1),
    surface = Color(0xFF0A1219), onSurface = Color(0xFFE4ECF1),
    surfaceVariant = Color(0xFF1C2A35), onSurfaceVariant = Color(0xFF9DB0BD),
    surfaceTint = Color(0xFF3BE8C8),
    surfaceDim = Color(0xFF0A1219), surfaceBright = Color(0xFF26353F),
    surfaceContainerLowest = Color(0xFF070D12), surfaceContainerLow = Color(0xFF0F1922),
    surfaceContainer = Color(0xFF13202A), surfaceContainerHigh = Color(0xFF192833),
    surfaceContainerHighest = Color(0xFF20303C),
    outline = Color(0xFF465A68), outlineVariant = Color(0xFF263744),
    inverseSurface = Color(0xFFE4ECF1), inverseOnSurface = Color(0xFF13202A), inversePrimary = Color(0xFF00796B),
    error = Color(0xFFFF8A80), onError = Color(0xFF3B0A0A),
    errorContainer = Color(0xFF3F1D22), onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)
private val AcikColors = lightColorScheme(
    primary = Color(0xFF00796B), onPrimary = Color.White,
    primaryContainer = Color(0xFFC4F2E8), onPrimaryContainer = Color(0xFF00201B),
    secondary = Color(0xFF1E7D4E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3F2E9), onSecondaryContainer = Color(0xFF00382F),
    tertiary = Color(0xFF1565A8), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD6E9FB), onTertiaryContainer = Color(0xFF00213A),
    background = Color(0xFFF4F8FA), onBackground = Color(0xFF0E1A22),
    surface = Color(0xFFF4F8FA), onSurface = Color(0xFF0E1A22),
    surfaceVariant = Color(0xFFE2EBEF), onSurfaceVariant = Color(0xFF4A5C67),
    surfaceTint = Color(0xFF00796B),
    surfaceDim = Color(0xFFDCE4E8), surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF9FCFD),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFEDF3F6),
    surfaceContainerHighest = Color(0xFFE5EDF1),
    outline = Color(0xFF8FA1AC), outlineVariant = Color(0xFFD3DEE4),
    inverseSurface = Color(0xFF1E2C35), inverseOnSurface = Color(0xFFEAF1F5), inversePrimary = Color(0xFF3BE8C8),
    error = Color(0xFFC62828), onError = Color.White,
    errorContainer = Color(0xFFFFEBEE), onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)

private val GeceColors = darkColorScheme(
    primary = Color(0xFF2FD8F0), onPrimary = Color(0xFF00201B),
    primaryContainer = Color(0xFF0E3A42), onPrimaryContainer = Color(0xFFB4F2FA),
    secondary = Color(0xFF4BEB8F), onSecondary = Color(0xFF00210F),
    secondaryContainer = Color(0xFF143A26), onSecondaryContainer = Color(0xFFB6F5CF),
    tertiary = Color(0xFF7DB3FF), onTertiary = Color(0xFF001E30),
    tertiaryContainer = Color(0xFF14263F), onTertiaryContainer = Color(0xFFCFE2FF),
    background = Color(0xFF0D1114), onBackground = Color(0xFFEEF3F5),
    surface = Color(0xFF0D1114), onSurface = Color(0xFFEEF3F5),
    surfaceVariant = Color(0xFF222B32), onSurfaceVariant = Color(0xFF9AAAB3),
    surfaceTint = Color(0xFF2FD8F0),
    surfaceDim = Color(0xFF0D1114), surfaceBright = Color(0xFF2A343B),
    surfaceContainerLowest = Color(0xFF080B0D), surfaceContainerLow = Color(0xFF11171B),
    surfaceContainer = Color(0xFF161C21), surfaceContainerHigh = Color(0xFF1C242A),
    surfaceContainerHighest = Color(0xFF222B32),
    outline = Color(0xFF4A5862), outlineVariant = Color(0xFF2C373F),
    inverseSurface = Color(0xFFEEF3F5), inverseOnSurface = Color(0xFF161C21), inversePrimary = Color(0xFF00788A),
    error = Color(0xFFFF8A80), onError = Color(0xFF3B0A0A),
    errorContainer = Color(0xFF3F1D22), onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)
private val DefterColors = lightColorScheme(
    primary = Color(0xFF0F5C4A), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE8DF), onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF1E7D4E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8EEDF), onSecondaryContainer = Color(0xFF00381F),
    tertiary = Color(0xFF1D57B0), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE1EAF8), onTertiaryContainer = Color(0xFF00214A),
    background = Color(0xFFF3EFE6), onBackground = Color(0xFF1C1F1D),
    surface = Color(0xFFF3EFE6), onSurface = Color(0xFF1C1F1D),
    surfaceVariant = Color(0xFFECE6D9), onSurfaceVariant = Color(0xFF5C584E),
    surfaceTint = Color(0xFF0F5C4A),
    surfaceDim = Color(0xFFE4DDCD), surfaceBright = Color(0xFFFFFDF8),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF8F5EE),
    surfaceContainer = Color(0xFFFFFDF8), surfaceContainerHigh = Color(0xFFECE6D9),
    surfaceContainerHighest = Color(0xFFE4DDCD),
    outline = Color(0xFF8C8574), outlineVariant = Color(0xFFD6CCB8),
    inverseSurface = Color(0xFF2A2D2B), inverseOnSurface = Color(0xFFF3EFE6), inversePrimary = Color(0xFF8FD6C0),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFFFEBEE), onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000),
)
private val OtoyolColors = darkColorScheme(
    primary = Color(0xFFFFD23F), onPrimary = Color(0xFF14110A),
    primaryContainer = Color(0xFF4A3D0A), onPrimaryContainer = Color(0xFFFFE9A3),
    secondary = Color(0xFF8FF0B8), onSecondary = Color(0xFF00210F),
    secondaryContainer = Color(0xFF1D5B44), onSecondaryContainer = Color(0xFFC9F7DD),
    tertiary = Color(0xFF8EC2FF), onTertiary = Color(0xFF0A1E33),
    tertiaryContainer = Color(0xFF123552), onTertiaryContainer = Color(0xFFD3E6FF),
    background = Color(0xFF0B2E22), onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF0B2E22), onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF17563F), onSurfaceVariant = Color(0xFFC3DACF),
    surfaceTint = Color(0xFFFFD23F),
    surfaceDim = Color(0xFF0B2E22), surfaceBright = Color(0xFF1D664B),
    surfaceContainerLowest = Color(0xFF072117), surfaceContainerLow = Color(0xFF0D3527),
    surfaceContainer = Color(0xFF0F3D2D), surfaceContainerHigh = Color(0xFF134733),
    surfaceContainerHighest = Color(0xFF17563F),
    outline = Color(0xFFA9C7BA), outlineVariant = Color(0xFF2E6A54),
    inverseSurface = Color(0xFFFFFFFF), inverseOnSurface = Color(0xFF0F3D2D), inversePrimary = Color(0xFF6B5500),
    error = Color(0xFFFF8A80), onError = Color(0xFF3B0A0A),
    errorContainer = Color(0xFF4A1E22), onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)

private val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal), Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold), Font(R.font.inter_700, FontWeight.Bold),
)
private val SpaceGrotesk = FontFamily(
    Font(R.font.space_grotesk_500, FontWeight.Normal), Font(R.font.space_grotesk_500, FontWeight.Medium),
    Font(R.font.space_grotesk_700, FontWeight.SemiBold), Font(R.font.space_grotesk_700, FontWeight.Bold),
)
private val PlexSans = FontFamily(
    Font(R.font.plex_sans_400, FontWeight.Normal), Font(R.font.plex_sans_500, FontWeight.Medium),
    Font(R.font.plex_sans_600, FontWeight.SemiBold), Font(R.font.plex_sans_700, FontWeight.Bold),
)
private val PlexMono = FontFamily(
    Font(R.font.plex_mono_500, FontWeight.Normal), Font(R.font.plex_mono_500, FontWeight.Medium),
    Font(R.font.plex_mono_600, FontWeight.SemiBold), Font(R.font.plex_mono_600, FontWeight.Bold),
)
private val Barlow = FontFamily(
    Font(R.font.barlow_400, FontWeight.Normal), Font(R.font.barlow_500, FontWeight.Medium),
    Font(R.font.barlow_600, FontWeight.SemiBold), Font(R.font.barlow_600, FontWeight.Bold),
)
private val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_600, FontWeight.Normal), Font(R.font.barlow_condensed_600, FontWeight.Medium),
    Font(R.font.barlow_condensed_600, FontWeight.SemiBold), Font(R.font.barlow_condensed_700, FontWeight.Bold),
)

/** Basliklar gorunumun "ses" fontuyla, govde metni okunur govde fontuyla. */
private fun typography(display: FontFamily, body: FontFamily, titleSpacing: Float = 0f): Typography {
    val b = Typography()
    fun TextStyle.d() = copy(fontFamily = display, letterSpacing = if (titleSpacing != 0f) titleSpacing.em else letterSpacing)
    fun TextStyle.t() = copy(fontFamily = body)
    return Typography(
        displayLarge = b.displayLarge.d(), displayMedium = b.displayMedium.d(), displaySmall = b.displaySmall.d(),
        headlineLarge = b.headlineLarge.d(), headlineMedium = b.headlineMedium.d(), headlineSmall = b.headlineSmall.d(),
        titleLarge = b.titleLarge.d(), titleMedium = b.titleMedium.t(), titleSmall = b.titleSmall.t(),
        bodyLarge = b.bodyLarge.t(), bodyMedium = b.bodyMedium.t(), bodySmall = b.bodySmall.t(),
        labelLarge = b.labelLarge.t(), labelMedium = b.labelMedium.t(), labelSmall = b.labelSmall.t(),
    )
}
private val SistemType = Typography()
private val GeceType = typography(SpaceGrotesk, Inter)
private val DefterType = typography(PlexSans, PlexSans)
private val OtoyolType = typography(BarlowCondensed, Barlow, titleSpacing = 0.02f)

/** Sayi fontu: saat, km, yuzde gibi degerler. Yol Defteri'nde esaralikli, digerlerinde baslik fontu. */
val NumFont: FontFamily get() = when (LookState.look) {
    Look.ACIK, Look.KOYU -> FontFamily.Default; Look.GECE -> SpaceGrotesk; Look.DEFTER -> PlexMono; Look.OTOYOL -> BarlowCondensed
}

private fun shapes(): Shapes = Shapes(
    extraSmall = rc(6), small = rc(10), medium = rc(14), large = rc(18), extraLarge = rc(26),
)

@Composable
fun Rota2GoTheme(mode: Int, content: @Composable () -> Unit) {
    val look = lookFor(mode, isSystemInDarkTheme())
    if (LookState.look != look) LookState.look = look
    val colors = when (look) { Look.ACIK -> AcikColors; Look.KOYU -> KoyuColors; Look.GECE -> GeceColors; Look.DEFTER -> DefterColors; Look.OTOYOL -> OtoyolColors }
    val type = when (look) { Look.ACIK, Look.KOYU -> SistemType; Look.GECE -> GeceType; Look.DEFTER -> DefterType; Look.OTOYOL -> OtoyolType }
    // Durum ve gezinme cubugu temayla ayni renkte; acik temada koyu simgeler.
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as? Activity)?.window ?: return@SideEffect
        w.statusBarColor = colors.surface.toArgb()
        w.navigationBarColor = colors.surface.toArgb()
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !look.dark
            isAppearanceLightNavigationBars = !look.dark
        }
    }
    CompositionLocalProvider(LocalDark provides look.dark) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = shapes(), content = content)
    }
}

/** Marka renkleri. Adlar tarihsel: "cyan" ana eylem rengi, "green" batarya/enerji rengi. */
object Brand {
    val cyan: Color get() = when (LookState.look) { Look.ACIK -> Color(0xFF0891B2); Look.KOYU, Look.GECE -> Color(0xFF2FD8F0); Look.DEFTER -> Color(0xFF0F5C4A); Look.OTOYOL -> Color(0xFFFFD23F) }
    val green: Color get() = when (LookState.look) { Look.ACIK -> Color(0xFF059669); Look.KOYU, Look.GECE -> Color(0xFF4BEB8F); Look.DEFTER -> Color(0xFF1E7D4E); Look.OTOYOL -> Color(0xFF8FF0B8) }
    val onBrand: Color get() = when (LookState.look) { Look.ACIK -> Color.White; Look.KOYU, Look.GECE -> Color(0xFF00201B); Look.DEFTER -> Color.White; Look.OTOYOL -> Color(0xFF14110A) }
    /** Acik, Koyu ve Gece'de turkuazdan yesile gecis; Defter ve Otoyol'da duz renk (tabela ve kagit dili gecis kaldirmaz). */
    val gradient: Brush get() = if (LookState.look != Look.DEFTER && LookState.look != Look.OTOYOL) Brush.horizontalGradient(listOf(cyan, green)) else Brush.horizontalGradient(listOf(cyan, cyan))
}

/** Anlam tasiyan renkler: acik ve koyu temada okunabilir ciftler. */
object Tone {
    val danger: Color @Composable get() = if (LocalDark.current) Color(0xFFFF8A80) else Color(0xFFB3261E)
    val success: Color @Composable get() = if (LocalDark.current) Color(0xFF5FE39A) else Color(0xFF1E7D4E)
    val warn: Color @Composable get() = if (LocalDark.current) Color(0xFFFFC266) else Color(0xFFA35F00)
    val okBg: Color @Composable get() = if (LocalDark.current) Color(0xFF123A2B) else Color(0xFFE3F2E6)
    val dangerBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3F1D22) else Color(0xFFFBE7E6)
    val infoBg: Color @Composable get() = if (LocalDark.current) Color(0xFF122F40) else Color(0xFFE1EAF8)
    val warnBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3A3117) else Color(0xFFFBEFD6)
}

/** Batarya rengi: dusukte kirmizi, ortada amber, yuksekte yesil (enerji gostergesi). */
@Composable
fun energyColor(p: Double): Color = when {
    p < 15 -> Tone.danger
    p < 30 -> Tone.warn
    else -> Tone.success
}
