package tr.evrota.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tr.evrota.engine.Replanner

/** GPS konumu rotadan bu kadar uzaksa yeniden planlama yapilmaz (km). */
private const val MAX_OFF_ROUTE_KM = 15.0

@Composable
fun OnRoadScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = state.result
    var locating by remember { mutableStateOf(false) }
    var locError by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val k = Journey.currentKm
        if (Journey.active && k != null) {
            state.onroadKm = k
            state.onroadText = String.format(TR, L("Yolculuk modu: rota km %.0f"), k)
        }
    }

    fun locate() {
        locating = true
        locError = null
        scope.launch {
            val loc = currentLocation(context)
            locating = false
            if (loc == null) {
                locError = L("Konum alınamadı. Konum servisini aç ya da aşağıdan bulunduğun durağı seç.")
                return@launch
            }
            val pr = withContext(Dispatchers.Default) { state.route.project(loc.latitude, loc.longitude) }
            if (pr.lateralKm > MAX_OFF_ROUTE_KM) {
                locError = String.format(TR, L("Rotadan yaklaşık %.0f km uzaktasın. Bu sürüm yalnızca rota üzerindeyken yeniden planlar."), pr.lateralKm)
                return@launch
            }
            state.onroadKm = pr.km
            state.onroadText = String.format(TR, L("GPS: rota km %.0f (rotaya %.1f km, ±%.0f m doğruluk)"), pr.km, pr.lateralKm, loc.accuracy)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) locate() else locError = L("Konum izni verilmedi. Bulunduğun durağı listeden seçebilirsin.")
    }

    // Tahmin ve kalibrasyon onizlemesi
    val km = state.onroadKm
    val planKm = km?.let { it - state.planOffsetKm }
    val predicted = if (active != null && active.feasible && planKm != null && planKm >= 0 && planKm <= active.totalKm)
        Replanner.predictedSocAt(active, planKm) else null
    // 0.63: Android Auto'dan pil okunuyorsa tahmin yerine gercek deger
    var soc by remember(km) { mutableFloatStateOf((if (CarData.socFresh()) CarData.socPct else predicted)?.toFloat()?.coerceIn(5f, 100f) ?: 50f) }
    val cal = if (predicted != null && active != null && planKm != null)
        Replanner.calibrate(active, planKm, soc.toDouble(), state.bufferPct.toDouble()) else null

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            L("Yolda gerçek şarjını gir; uygulama kalan yolu buna göre yeniden planlar. Tüketim plandan yüksekse güven payını otomatik artırır."),
            style = MaterialTheme.typography.bodySmall
        )

        // 1) Konum
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L("1. Neredesin?"), fontWeight = FontWeight.Bold)
                Button(
                    onClick = {
                        val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                            .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
                        if (granted) locate() else permLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    },
                    enabled = !locating,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (locating) {
                        BoltLoader(20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(L("Konum alınıyor…"))
                    } else Text(L("GPS ile konumumu al"))
                }
                StopPicker(state)
                state.onroadText?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                locError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Tone.danger) }
            }
        }

        // 2) Sarj
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(L("2. Şu anki şarjın: {0}", pct(soc.toDouble())), fontWeight = FontWeight.Bold)
                BatteryGauge(soc.toDouble(), onChange = { soc = it }, range = 3f..100f)
                if (predicted != null) {
                    val diff = soc - predicted
                    Text(
                        String.format(TR, L("Plana göre burada ~%s olmalıydın (fark %+.0f puan)."), pct(predicted), diff),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (diff < -5) Tone.danger else Color.Unspecified
                    )
                }
                cal?.let { Text(it.message, style = MaterialTheme.typography.bodySmall) }
                if (km != null && predicted == null) {
                    Text(L("Bu nokta aktif planın dışında; karşılaştırma yapılmadan planlanacak."), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // 3) Calismayan istasyonlar
        if (state.excludedIds.isNotEmpty()) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Tone.warnBg)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(L("Kullanılmayacak istasyonlar"), fontWeight = FontWeight.Bold)
                    state.excludedIds.toList().forEach { id ->
                        val st = state.stations.firstOrNull { it.id == id } ?: AppData.stations.firstOrNull { it.id == id }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("• ${st?.name ?: id}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { state.excludedIds.remove(id) }) { Text(L("Geri al")) }
                        }
                    }
                }
            }
        }

        Button(
            onClick = { state.onroadKm?.let { k -> scope.launch { runReplan(state, k, soc.toDouble()) } } },
            enabled = !state.busy && km != null && km < state.route.totalKm() - 1,
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (state.busy) {
                BoltLoader(20.dp)
                Spacer(Modifier.width(8.dp))
                Text(state.busyText)
            } else Text(if (km == null) L("Önce konumunu belirle") else L("Kalan yolu planla"))
        }

        if (state.checkIns.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(L("Bu yolculuğun kayıtları"), fontWeight = FontWeight.Bold)
                    state.checkIns.forEach { c ->
                        val pred = c.predictedSoc?.let { L(" · plan {0}", pct(it)) } ?: ""
                        val ratio = c.ratio?.let { String.format(TR, L(" · tüketim ×%.2f"), it) } ?: ""
                        Text(L("{0} · km {1} · gerçek {2}{3}{4}", dateText(c.time), num(c.fullKm), pct(c.actualSoc), pred, ratio),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    state.effectiveBufferPct?.let {
                        Text(L("Şu an kullanılan güven payı: {0}", pct(maxOf(it, state.bufferPct.toDouble()))),
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** GPS yoksa: aktif plandaki bir duraga ya da baslangica gore konum secimi. */
@Composable
private fun StopPicker(state: AppState) {
    val r = state.result ?: return
    var open by remember { mutableStateOf(false) }
    val options = mutableListOf<Pair<String, Double>>()
    options.add((L("Planın başlangıç noktası") to state.planOffsetKm))
    r.stops.forEachIndexed { i, s -> options.add(L("{0}. durak: {1}", i + 1, s.site.name) to state.planOffsetKm + s.routeKm) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text(L("…ya da bulunduğun durağı seç")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (label, fullKm) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    state.onroadKm = fullKm
                    state.onroadText = L("{0} (rota km {1})", label, num(fullKm))
                })
            }
        }
    }
}
