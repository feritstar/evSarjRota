package tr.evrota.app

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Ana sayfa: yeni rota ve gecmis yolculuklar. Kayda dokununca guncel veriyle yeniden planlanir. */
@Composable
fun HomeScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val trips = state.history

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                if (state.userName.isBlank()) "Nereye gidiyoruz?" else "Merhaba ${state.userName}, nereye gidiyoruz?",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold
            )
            Text(state.vehicle.name, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(10.dp))
            Button(onClick = { state.screen = Screen.PLAN }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("  Yeni rota planla", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(14.dp))
            Text("Geçmiş yolculuklar", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (trips.isNotEmpty()) Text(
                "Dokun: güncel istasyon verisiyle yeniden planla · Uzun bas: sabitle · Sola kaydır: sil",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (trips.isEmpty()) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 48.dp).alpha(0.45f), contentAlignment = Alignment.Center) {
                    Text(
                        "Henüz planlanmış rota yok.\nİlk rotanı planladığında burada listelenecek.",
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
        items(trips, key = { it.key + it.gpsStart }) { t ->
            key(t.key, t.gpsStart) {
                TripRow(state, t,
                    onOpen = {
                        state.loadTrip(t)
                        state.screen = Screen.PLAN
                        scope.launch {
                            runPlan(state, context)
                            // Ag yoksa eski ozet bilgi olarak gosterilir (plan olarak kullanilmaz: istasyon durumu degisir)
                            state.planError?.let { err ->
                                state.planError = err + "\n\nEski plan (" + dateText(t.plannedAt) + ", güncel değil): " +
                                    if (t.feasible) String.format(TR, "%d durak, toplam %s.", t.stops, tr.evrota.engine.PlanResult.hm(t.totalMin))
                                    else "plan çıkmamıştı."
                            }
                        }
                    })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun TripRow(state: AppState, t: TripRecord, onOpen: () -> Unit) {
    val dismiss = rememberSwipeToDismissBoxState(confirmValueChange = {
        if (it == SwipeToDismissBoxValue.EndToStart) { state.deleteTrip(t); true } else false
    })
    SwipeToDismissBox(
        state = dismiss,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().background(Tone.dangerBg).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Sil  ", color = Tone.danger)
                Icon(Icons.Filled.Delete, contentDescription = "Sil", tint = Tone.danger)
            }
        }
    ) {
        Card(Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { state.togglePin(t) })) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.pinned) Icon(Icons.Filled.Star, contentDescription = "Sabitlendi", tint = MaterialTheme.colorScheme.primary)
                    Text((if (t.pinned) " " else "") + t.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                t.viaText?.let { Text("$it üzerinden", style = MaterialTheme.typography.bodySmall) }
                Text(
                    if (t.feasible) String.format(TR, "%.0f km · %d durak · toplam %s", t.km, t.stops, tr.evrota.engine.PlanResult.hm(t.totalMin))
                    else String.format(TR, "%.0f km · plan çıkmamıştı", t.km),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    t.vehicleName + (t.departureMs?.let { " · kalkış " + dateText(it) } ?: ""),
                    style = MaterialTheme.typography.bodySmall
                )
                Text("Plan tarihi: " + dateText(t.plannedAt), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.alpha(0.7f))
            }
        }
    }
}
