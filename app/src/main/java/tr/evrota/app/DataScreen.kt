package tr.evrota.app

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
    val sites = remember(state.route, stations) { Site.build(state.route, stations, Site.Filter()) }
    val dates = stations.map { it.retrieved }.filter { it.isNotBlank() }.sorted()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        InfoCard("Rota") {
            Text(state.route.name, style = MaterialTheme.typography.bodyMedium)
            Text(state.routeSource.label, style = MaterialTheme.typography.bodySmall)
            Text("${num(state.route.totalKm())} km · ${state.route.vertices.size} nokta", style = MaterialTheme.typography.bodySmall)
            state.routeAvgSpeedKmh?.let {
                Text("Rota motorunun ortalama hızı: ${num(it)} km/h (süre hesabında kullanılır)", style = MaterialTheme.typography.bodySmall)
            }
            state.routeFetchedAt?.let { Text("Alındı: ${dateText(it)}", style = MaterialTheme.typography.bodySmall) }
            state.routeMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            OutlinedButton(
                onClick = { scope.launch { state.busy = true; refreshRoute(state, context); state.busy = false; state.result = null } },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state.busy) "Alınıyor…" else "Gerçek yolu yeniden al") }
        }

        InfoCard("Şarj istasyonları") {
            Text(state.stationSource.label, style = MaterialTheme.typography.bodyMedium)
            Text("${stations.size} DC istasyon · bu rotada ${sites.size} şarj noktası (aynı yerdekiler birleştirildi, yoğun bölgeler seyreltildi)",
                style = MaterialTheme.typography.bodySmall)
            state.stationGeneratedAt?.let { Text("Veri tarihi (UTC): $it", style = MaterialTheme.typography.bodySmall) }
            if (state.stationSource == StationSource.EMBEDDED && dates.isNotEmpty())
                Text("Kayıt tarihleri: ${dates.first()} – ${dates.last()}", style = MaterialTheme.typography.bodySmall)
            state.stationMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text("Anlık doluluk, arıza ve fiyat bilgisi yok. kW bilgisi olmayan istasyonlarda 50 kW varsayılır.",
                style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = { scope.launch { state.busy = true; refreshStations(state, context); state.busy = false; state.result = null } },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (state.busy) "Alınıyor…" else "İstasyon verisini güncelle") }
        }

        InfoCard("Araç kataloğu") {
            val brands = AppData.vehicles.map { it.brand }.distinct().size
            Text("${AppData.vehicles.size} versiyon, $brands marka. Değerler EV Database'in otoyol (110 km/h) tahminleri.",
                style = MaterialTheme.typography.bodySmall)
        }

        InfoCard("Veri kaynakları ve lisanslar") {
            listOf(
                "Harita: © OpenStreetMap katkıcıları (ODbL)" to "https://www.openstreetmap.org/copyright",
                "Türkiye geneli istasyonlar: EPDK Serbest Erişim Platformu (Şarj@TR)" to "https://www.epdk.gov.tr/Detay/Icerik/1-3428/enerji-donusumuserbest-erisimplatformu--sarj@tr",
                "Gömülü koridor verisi: © OpenChargeMap / OpenStreetMap (ODbL), araclo.com üzerinden" to "https://openchargemap.org",
                "Yol, ücretli kesimler, ücretsiz rota: Valhalla (FOSSGIS sunucusu, OpenStreetMap verisi); yedek: OSRM" to "https://valhalla1.openstreetmap.de",
                "Rakım: Open-Meteo Elevation API, Copernicus DEM" to "https://open-meteo.com/en/docs/elevation-api",
                "Yer arama: Photon (komoot), OpenStreetMap verisi" to "https://photon.komoot.io",
                "Hava tahmini: Open-Meteo Forecast API (CC BY 4.0)" to "https://open-meteo.com/en/docs",
                "Dinlenme tesisi, akaryakıt istasyonu, il/ilçe merkezleri: © OpenStreetMap katkıcıları (ODbL), Overpass API ile haftalık" to "https://www.openstreetmap.org/copyright",
                "Araç değerleri: EV Database ölçümleri ve üretici teknik verileri; ölçüm olmayan versiyonlarda otoyol tüketimi WLTP'den tahmin" to "https://ev-database.org",
                "Araç verileri: EV Database" to "https://ev-database.org"
            ).forEach { (text, url) ->
                Text("• $text", style = MaterialTheme.typography.bodySmall)
                androidx.compose.material3.TextButton(onClick = { openUrl(context, url) }) { Text("Aç") }
            }
        }
        Text("Rota2Go 0.10 · hobi projesi · github.com/feritstar/evSarjRota", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InfoCard(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
