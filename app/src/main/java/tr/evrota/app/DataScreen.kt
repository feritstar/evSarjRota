package tr.evrota.app

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tr.evrota.engine.Site

@Composable
fun DataScreen(state: AppState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stations = state.stations
    val sites = remember(state.route, stations) { Site.build(state.route, stations, state.siteFilter()) }
    val dates = stations.map { it.retrieved }.filter { it.isNotBlank() }.sorted()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        InfoCard(L("Rota")) {
            Text(state.route.name, style = MaterialTheme.typography.bodyMedium)
            Text(state.routeSource.label, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconText(R.drawable.ic_road, L("{0} km", num(state.route.totalKm())))
                state.routeFetchedAt?.let { IconText(R.drawable.ic_clock, dateText(it)) }
            }
            state.routeMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(
                onClick = { scope.launch { state.busy = true; refreshRoute(state, context); state.busy = false; state.result = null } },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state.busy) L("Alınıyor…") else L("Gerçek yolu yeniden al")) }
        }

        InfoCard(L("Şarj istasyonları")) {
            Text(state.stationSource.label, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconText(R.drawable.ic_ev_station, L("{0} DC istasyon", stations.size))
                IconText(R.drawable.ic_route, L("rotada {0}", sites.size))
            }
            state.stationGeneratedAt?.let { IconText(R.drawable.ic_clock, L("Güncel: ") + isoLocal(it)) }
            if (state.stationSource == StationSource.EMBEDDED && dates.isNotEmpty())
                Text(L("Kayıt tarihleri: {0} – {1}", dates.first(), dates.last()), style = MaterialTheme.typography.bodySmall)
            state.stationMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(L("Anlık doluluk, arıza ve fiyat bilgisi yok."),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(
                onClick = { scope.launch { state.busy = true; refreshStations(state, context, force = true); state.busy = false; state.result = null } },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state.busy) L("Alınıyor…") else L("İstasyon verisini güncelle")) }
        }

        InfoCard(L("Şarj fiyatları")) {
            state.priceVersion
            val pr = state.prices
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconText(R.drawable.ic_toll, L("{0} işletmeci", pr?.entries?.size ?: 0))
                IconText(R.drawable.ic_clock, L("Liste: {0}", state.pricesUpdated ?: L("yüklenmedi")))
            }
            Text(L("Elle derlenen DC liste fiyatları (sarjfiyat.com.tr, evrouteai.com). İstasyonda indirim ya da zam olabilir."),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val ov = state.priceOverrides
            if (ov.isNotEmpty()) {
                Text(L("Senin düzeltmelerin"), style = MaterialTheme.typography.titleSmall)
                ov.forEach { (name, v) ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(String.format(TR, L("%s: %.2f TL/kWh"), prettyName(name), v), modifier = Modifier.weight(1f))
                        androidx.compose.material3.TextButton(onClick = { state.setPriceOverride(name, null) }) { Text(L("Sil")) }
                    }
                }
            }
            var showAll by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            androidx.compose.material3.TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) L("Listeyi gizle") else L("Tüm fiyatları göster")) }
            if (showAll) pr?.entries?.sortedBy { it.dc }?.forEach { e ->
                Text(String.format(TR, "%s · %.2f", e.name, e.dc) +
                    (if (!e.dcHigh.isNaN()) String.format(TR, L(" (≥%.0f kW: %.2f)"), e.highKw, e.dcHigh) else "") +
                    (if (!e.dcOther.isNaN()) String.format(TR, L(" · başka kaynak %.2f"), e.dcOther) else ""),
                    style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { scope.launch { loadPrices(state, context, allowNetwork = true, force = true) } },
                modifier = Modifier.fillMaxWidth()
            ) { Text(L("Fiyat listesini güncelle")) }
        }

        InfoCard(L("Soket bildirimlerin")) {
            state.crowd.version
            val all = state.crowd.all()
            Text(L("{0} bildirim, {1} ölçülen bekleme. Bildirimlerin şimdilik yalnızca bu telefonda ", all.size, all.count { it.waitMin != null }) +
                L("saklanır ve senin planlarını etkiler (sıra: 3 saat, arıza: 24 saat). Diğer kullanıcılarla paylaşım için sunucu bağlantısı ") +
                L("sonraki sürümde."), style = MaterialTheme.typography.labelMedium)
        }

        InfoCard(L("Araç kataloğu")) {
            val brands = AppData.catalog.map { it.brand }.distinct().size
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconText(R.drawable.ic_electric_car, L("{0} versiyon", AppData.catalog.size))
                IconText(R.drawable.ic_dataset, L("{0} marka", brands))
            }
        }

        Text(L("Kaynaklar ve lisanslar: menü → Hakkında"), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}


/** "2026-12-09T12:48:19Z" → yerel "9 Ara 15:48". */
private fun isoLocal(iso: String): String = try {
    val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    java.text.SimpleDateFormat("d MMM HH:mm", TR).format(f.parse(iso)!!)
} catch (e: Exception) { iso }
