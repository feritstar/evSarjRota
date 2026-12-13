package tr.evrota.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Uygulama ici "Git": her yerdeki git dugmesi buraya gelir, Google Haritalar acilmaz.
 * Yolculuk surerken yol tarifi o noktaya cevrilir; yolculuk yoksa sarj sorulur ve o noktaya serbest surus baslar.
 */
object GoTo {
    var target by mutableStateOf<Place?>(null)
        internal set

    fun request(state: AppState, lat: Double, lon: Double, name: String) {
        if (Journey.active) {
            Nav.detourTo(lat, lon)
            state.screen = if (Journey.freeActive) Screen.FREE else Screen.DRIVE
        } else target = Place(name, "", lat, lon)
    }
}

/** Ana ekranda bir kez cizilir: sarj sorusu, konum izni, rota hazirlama. */
@Composable
fun GoToHost(state: AppState) {
    val t = GoTo.target ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var soc by remember(t) { mutableFloatStateOf(state.startSoc) }
    var error by remember(t) { mutableStateOf<String?>(null) }
    var working by remember(t) { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.none { it }) { error = L("Yol tarifi için konum izni gerekli."); return@rememberLauncherForActivityResult }
        working = true
        scope.launch {
            state.startSoc = soc
            state.originGps = true
            state.vias = emptyList()
            state.destination = t
            state.freeMode = true
            runPlan(state, context)
            working = false
            val err = state.planError ?: if (state.result == null) L("Rota hazırlanamadı.") else null
            if (err != null) error = err
            else {
                Journey.startFree(context, state)
                state.screen = Screen.FREE
                GoTo.target = null
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!working) GoTo.target = null },
        title = { Text(L("{0} için yol tarifi", t.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (working) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("  " + state.busyText.ifBlank { L("Rota hazırlanıyor…") })
                } else {
                    Text(L("Şu anki şarj (araç ekranındaki değer); serbest sürüş bu noktaya başlar."),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(L("Şarj"), modifier = Modifier.weight(1f))
                        ValuePill(pct(soc.toDouble()))
                    }
                    EnergySlider(soc, { soc = Math.round(it).toFloat() }, 5f..100f)
                }
                error?.let { Text(it, color = Tone.danger, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(enabled = !working, onClick = { error = null; perm.launch(tripPermissions()) }) { Text(L("Başlat")) } },
        dismissButton = { TextButton(enabled = !working, onClick = { GoTo.target = null }) { Text(L("Vazgeç")) } }
    )
}
