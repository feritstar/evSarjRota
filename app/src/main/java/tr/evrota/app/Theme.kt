package tr.evrota.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Koyu tema etkin mi (sistem ya da kullanici secimi). Harita ve durum kartlari bunu okur. */
val LocalDark = staticCompositionLocalOf { false }

/*
 * "Volt" paleti: gece mavisi zemin, elektrik turkuazi vurgu, sarj yesili.
 * Tum yuzey rolleri tanimli; Material'in varsayilan mor-gri tonlari hicbir yere dusmez.
 */
private val Dark = darkColorScheme(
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
private val Light = lightColorScheme(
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

@Composable
fun Rota2GoTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}

/** Marka: turkuazdan sarj yesiline "enerji" gecisi. Ana dugmeler ve vurgu cizgileri. */
object Brand {
    val cyan: Color @Composable get() = if (LocalDark.current) Color(0xFF2FD8F0) else Color(0xFF0891B2)
    val green: Color @Composable get() = if (LocalDark.current) Color(0xFF4BEB8F) else Color(0xFF059669)
    val onBrand: Color @Composable get() = if (LocalDark.current) Color(0xFF00201B) else Color.White
    val gradient: Brush @Composable get() = Brush.horizontalGradient(listOf(cyan, green))
}

/** Anlam tasiyan renkler: acik ve koyu temada okunabilir ciftler. */
object Tone {
    val danger: Color @Composable get() = if (LocalDark.current) Color(0xFFFF8A80) else Color(0xFFC62828)
    val success: Color @Composable get() = if (LocalDark.current) Color(0xFF5FE39A) else Color(0xFF1E7D4E)
    val warn: Color @Composable get() = if (LocalDark.current) Color(0xFFFFC266) else Color(0xFFB26A00)
    val okBg: Color @Composable get() = if (LocalDark.current) Color(0xFF123A2B) else Color(0xFFE3F6EC)
    val dangerBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3F1D22) else Color(0xFFFFEBEE)
    val infoBg: Color @Composable get() = if (LocalDark.current) Color(0xFF122F40) else Color(0xFFE3F0FB)
    val warnBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3A3117) else Color(0xFFFFF5DB)
}

/** Batarya rengi: dusukte kirmizi, ortada amber, yuksekte yesil (enerji gostergesi). */
@Composable
fun energyColor(p: Double): Color = when {
    p < 15 -> Tone.danger
    p < 30 -> Tone.warn
    else -> Tone.success
}
