package tr.evrota.app

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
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
            // 0.61: karsilama; ad girilmediyse profile kisayol
            Text(
                if (state.userName.isBlank()) L("Hoş geldin") else L("Hoş geldin {0}", state.userName.trim()),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
            )
            Text(L("Nereye gidiyoruz?"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.userName.isBlank()) androidx.compose.material3.TextButton(onClick = { state.screen = Screen.PROFILE },
                contentPadding = PaddingValues(0.dp)) { Text(L("Adını ekle →")) }
            // Gecerli kampanya varsa kisayol (sayisi)
            LaunchedEffect(Unit) {
                if (state.campaigns == null) state.campaigns = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    StationRepository.campaigns(context, allowNetwork = true)
                }
            }
            val nCamp = state.campaigns?.active(tr.evrota.engine.Campaigns.today(java.util.Calendar.getInstance()))?.size ?: 0
            if (nCamp > 0) {
                Spacer(Modifier.height(8.dp))
                InfoChip(R.drawable.ic_bolt, L("{0} şarj kampanyası var →", nCamp), Tone.okBg, MaterialTheme.colorScheme.onSurface) {
                    state.screen = Screen.CAMPAIGNS
                }
            }
            Spacer(Modifier.height(12.dp))
            VehicleHero(state)
            Spacer(Modifier.height(12.dp))
            GradientButton(L("Yeni rota planla"), { state.screen = Screen.PLAN }, Modifier.fillMaxWidth(), icon = R.drawable.ic_route, height = 56.dp)
            Spacer(Modifier.height(14.dp))
            Text(L("Geçmiş yolculuklar"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (trips.isNotEmpty() && !state.homeHintSeen) {
                Spacer(Modifier.height(6.dp))
                InfoChip(R.drawable.ic_info, L("Dokun: yeniden planla · Basılı tut: sabitle · Sola kaydır: sil"),
                    Tone.infoBg, MaterialTheme.colorScheme.onSurface, maxLines = 2) { state.homeHintSeen = true }
            }
        }
        if (trips.isEmpty()) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 40.dp).alpha(0.5f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Ico(R.drawable.ic_alt_route, size = 56.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(L("Henüz planlanmış rota yok"), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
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
                                state.planError = err + L("\n\nEski plan (") + dateText(t.plannedAt) + L(", güncel değil): ") +
                                    if (t.feasible) String.format(TR, L("%d durak, toplam %s."), t.stops, tr.evrota.engine.PlanResult.hm(t.totalMin))
                                    else L("plan çıkmamıştı.")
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
        modifier = Modifier.clip(rc(16)),
        backgroundContent = {
            // Kirmizi zemin yalnizca kaydirirken gorunur (kartin kosesinden tasmaz)
            val swiping = dismiss.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Row(
                Modifier.fillMaxSize().background(if (swiping) Tone.dangerBg else androidx.compose.ui.graphics.Color.Transparent)
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
            ) {
                if (swiping) Icon(Icons.Filled.Delete, contentDescription = L("Sil"), tint = Tone.danger)
            }
        }
    ) {
        Surface(
            shape = rc(16),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = { state.togglePin(t) })
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(rc(14)).background(Tone.okBg), contentAlignment = Alignment.Center) {
                    Ico(if (t.pinned) R.drawable.ic_flag else R.drawable.ic_route, tint = Brand.green, size = 24.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (t.pinned) Icon(Icons.Filled.Star, contentDescription = L("Sabitlendi"), tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp).size(16.dp))
                    }
                    t.viaText?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconText(R.drawable.ic_road, String.format(TR, L("%.0f km"), t.km))
                        if (t.feasible) {
                            IconText(R.drawable.ic_bolt, "${t.stops}")
                            IconText(R.drawable.ic_clock, dur(t.totalMin))
                        } else IconText(R.drawable.ic_report, L("plan yok"), color = Tone.danger, tint = Tone.danger)
                    }
                    Text(t.vehicleName.substringBefore(" ·") + " · " + shortDay(t.departureMs ?: t.plannedAt),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

private fun shortDay(ms: Long): String = java.text.SimpleDateFormat("d MMM", TR).format(java.util.Date(ms))


/** Arac karti: secili arac, batarya ve mevsime gore yaklasik otoyol menzili. Dokununca profil. */
@Composable
private fun VehicleHero(state: AppState) {
    val v = state.planVehicle
    val wh = tr.evrota.engine.EnergyModel.whPerKm(v, state.autoSeason.defaultTempC, state.climate(), 110.0, 95.0)
    Surface(
        shape = rc(20),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clip(rc(20)).clickable { state.screen = Screen.PROFILE }
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(56.dp).clip(rc(16)).background(Brand.gradient), contentAlignment = Alignment.Center) {
                Ico(R.drawable.ic_electric_car, tint = Brand.onBrand, size = 32.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${state.vehicle.brand} ${state.vehicle.model}".trim().ifBlank { state.vehicle.name },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconText(R.drawable.ic_battery, L("{0} kWh", kwh(v.usableKwh)))
                    if (wh > 0) IconText(R.drawable.ic_road, String.format(TR, L("≈ %.0f km"), v.usableKwh * 1000 / wh))
                }
                Text(L("{0} koşulunda, otoyolda %100 → %0", state.autoSeason.label), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Ico(R.drawable.ic_expand, modifier = Modifier.rotate(-90f))
        }
    }
}
