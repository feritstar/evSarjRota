package tr.evrota.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import tr.evrota.engine.DestinationCheck

/** Varis noktasinda hizli sarj azsa, plan oncesi: "varis sarjini %X'e cikaralim mi?" */
@Composable
fun DestSuggestDialog(state: AppState, s: DestinationCheck.Suggestion, onDone: () -> Unit) {
    val pctText = pct(s.pct)
    val why = buildString {
        val f = s.nearestFast
        if (f == null) append(L("Varış noktası çevresinde 50 kW ve üstü hızlı şarj istasyonu bulunamadı."))
        else if (s.capped) append(L("Varış noktasına en yakın hızlı istasyon çok uzakta: yaklaşık {0} km ({1}).", num(s.fastRoadKm), L("{0} kW", num(f.kw))))
        else append(L("Varış noktasına en yakın hızlı istasyon yaklaşık {0} km uzakta: {1} ({2}).", num(s.fastRoadKm), f.name, L("{0} kW", num(f.kw))))
        s.backupFast?.let { b ->
            append(L(" Yedek istasyon şartı açık: o çalışmazsa sonraki hızlı istasyon yaklaşık {0} km ({1}).", num(s.backupRoadKm), L("{0} kW", num(b.kw))))
        }
        if (s.slowNearby > 0) append(L(" Yakındaki {0} istasyon düşük güçlü (en çok {1}).", s.slowNearby, L("{0} kW", num(s.slowMaxKw))))
    }
    val body = why + "\n\n" + (if (s.capped)
        L("Varışta en az {0} şarjla kalmanı öneririz. Daha yükseği son durakta %80 üstü yavaş şarj demek.", pctText)
    else L("Varıştan sonra oraya güvenle gidebilmen için varış şarjını {0} yapalım mı? (Şu an: {1}, yalnızca bu yolculuk için değişir.)",
        pctText, pct(state.reserveDest.toDouble()))) +
        L("\n\nEvde ya da konaklamada AC şarj imkânın varsa gerek yok: veride yalnızca DC istasyonlar var.")
    AlertDialog(
        onDismissRequest = { },
        title = { Text(L("Varış noktasında hızlı şarj az")) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text(body, style = MaterialTheme.typography.bodyMedium) } },
        confirmButton = { Button(onClick = { state.answerDestinationSuggestion(true, s.pct); onDone() }) { Text(L("Uygula ({0})", pctText)) } },
        dismissButton = { TextButton(onClick = { state.answerDestinationSuggestion(false, s.pct); onDone() }) { Text(L("Böyle kalsın")) } }
    )
}
