package tr.evrota.app

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Yatay ekranda harita + sagda liste. Liste varsayilan sabit; kucuk "»" ile saga gizlenir, haritanin
 * sag kenarindaki kucuk "«" ile gecici olarak (haritanin ustunde) acilir, raptiye simgesiyle yeniden sabitlenir.
 */
@Composable
fun MapWithSidePanel(state: AppState, map: @Composable (Modifier) -> Unit, panel: @Composable (Modifier) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val pinned = state.sidePanelPinned
    val accent = Brand.cyan
    val muted = accent
    @Composable
    fun tiny(text: String?, desc: String, onClick: () -> Unit) {
        Box(Modifier.size(28.dp).clip(rc(8))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f))
            .border(1.dp, accent.copy(alpha = 0.7f), rc(8)).clickable(onClick = onClick),
            contentAlignment = Alignment.Center) {
            if (text != null) Text(text, fontSize = 17.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = muted)
            else Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_pin), contentDescription = desc, tint = muted, modifier = Modifier.size(15.dp))
        }
    }
    if (pinned) {
        Row(Modifier.fillMaxSize()) {
            map(Modifier.weight(0.7f).fillMaxHeight())
            Box(Modifier.weight(0.3f).fillMaxHeight()) {
                panel(Modifier.fillMaxSize().padding(horizontal = 8.dp))
                Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 4.dp)) {
                    tiny("»", L("Listeyi gizle")) { state.sidePanelPinned = false; open = false }
                }
            }
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            map(Modifier.fillMaxSize())
            if (open) {
                Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.32f)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))) {
                    panel(Modifier.fillMaxSize().padding(horizontal = 8.dp))
                    Row(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 4.dp)) {
                        tiny(null, L("Listeyi sabitle")) { state.sidePanelPinned = true; open = false }
                        Box(Modifier.size(4.dp))
                        tiny("»", L("Listeyi gizle")) { open = false }
                    }
                }
            } else {
                Box(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp)) {
                    tiny("«", L("Listeyi aç")) { open = true }
                }
            }
        }
    }
}

/**
 * 0.68: harita bir kez yaratilir ve duzenler arasinda tasinir (dikey/yatay, liste sabitle/gizle).
 * Boylece ekran donunce harita yeniden yuklenmez; yakinlastirma, yon ve karolar korunur.
 */
@Composable
fun rememberMovableMap(map: @Composable (Modifier) -> Unit): @Composable (Modifier) -> Unit {
    val current = androidx.compose.runtime.rememberUpdatedState(map)
    return androidx.compose.runtime.remember { androidx.compose.runtime.movableContentOf { m: Modifier -> current.value(m) } }
}

/**
 * Dikey ekran: ustte harita, altta liste. 0.59: liste "Listeyi gizle" ile kapanir, harita tum ekrani alir;
 * altta ince bir serit kalir ("Listeyi göster"). Secim kalicidir.
 */
@Composable
fun PortraitMapWithList(state: AppState, map: @Composable (Modifier) -> Unit, panel: @Composable (Modifier) -> Unit) {
    val hidden = state.portraitListHidden
    Column(Modifier.fillMaxSize()) {
        map(Modifier.weight(1f).fillMaxWidth())
        Row(Modifier.fillMaxWidth().clickable { state.portraitListHidden = !hidden }
            .background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.outline))
            Text("  " + if (hidden) L("Listeyi göster ▴") else L("Listeyi gizle ▾"), style = MaterialTheme.typography.labelMedium,
                color = Brand.cyan, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        }
        if (!hidden) panel(Modifier.fillMaxWidth()
            .heightIn(max = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.45f).dp).padding(horizontal = 12.dp))
    }
}
