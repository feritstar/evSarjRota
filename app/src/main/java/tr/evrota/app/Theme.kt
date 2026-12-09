package tr.evrota.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Koyu tema etkin mi (sistem ya da kullanici secimi). Harita ve durum kartlari bunu okur. */
val LocalDark = staticCompositionLocalOf { false }

private val Light = lightColorScheme(
    primary = Color(0xFF0E6E78), onPrimary = Color.White,
    primaryContainer = Color(0xFFB9ECEB), onPrimaryContainer = Color(0xFF002022),
    secondary = Color(0xFF2E7D5B), tertiary = Color(0xFF3B5BA9),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF53D6C6), onPrimary = Color(0xFF003733),
    primaryContainer = Color(0xFF0E4F55), onPrimaryContainer = Color(0xFFB9ECEB),
    secondary = Color(0xFF7FE3C9), tertiary = Color(0xFFB0C6FF),
    background = Color(0xFF0B1A22), surface = Color(0xFF0B1A22),
    surfaceVariant = Color(0xFF1C2B33), surfaceContainer = Color(0xFF14232B),
)

@Composable
fun Rota2GoTheme(mode: Int, content: @Composable () -> Unit) {
    val dark = when (mode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}

/** Anlam tasiyan renkler: acik ve koyu temada okunabilir ciftler. */
object Tone {
    val danger: Color @Composable get() = if (LocalDark.current) Color(0xFFFF8A80) else Color(0xFFC62828)
    val success: Color @Composable get() = if (LocalDark.current) Color(0xFF6BD49A) else Color(0xFF2E7D32)
    val warn: Color @Composable get() = if (LocalDark.current) Color(0xFFFFC266) else Color(0xFFB26A00)
    val okBg: Color @Composable get() = if (LocalDark.current) Color(0xFF173A2A) else Color(0xFFE8F5E9)
    val dangerBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3F1D22) else Color(0xFFFFEBEE)
    val infoBg: Color @Composable get() = if (LocalDark.current) Color(0xFF13303E) else Color(0xFFE3F2FD)
    val warnBg: Color @Composable get() = if (LocalDark.current) Color(0xFF3A3117) else Color(0xFFFFF8E1)
}
