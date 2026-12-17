package tr.evrota.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

const val COPYRIGHT = "© 2026 ZeyLa. Tüm hakları saklıdır."

/** Hakkinda: surum, sorumluluk reddi, gizlilik, veri kaynaklari, acik kaynak bilesenler, telif. */
@Composable
fun AboutScreen(state: AppState) {
    val context = LocalContext.current
    val version = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName } catch (e: Exception) { "" }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.rota2go_logo), contentDescription = null, modifier = Modifier.size(96.dp))
        Text(L("Rota2Go"), fontSize = 28.sp, fontWeight = FontWeight.SemiBold, fontFamily = MaterialTheme.typography.titleLarge.fontFamily)
        Text(L("Sürüm {0}", version), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(L("Elektrikli araçla uzun yolda şarj durağı planlayıcısı. Mola ver, şarj et, yola devam."),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)

        Block(R.drawable.ic_report, L("Sorumluluk reddi"),
            L("Planlar tahmindir. Gerçek tüketim hız, rüzgâr, yük ve batarya durumuna göre değişir. İstasyonların çalışıp ") +
                L("çalışmadığı, doluluğu ve fiyatı bilinmez. Yola çıkmadan ve her durakta istasyonu operatör uygulamasından ") +
                L("kontrol et. Trafik kurallarına ve yol koşullarına uymak sürücünün sorumluluğundadır."))
        Block(R.drawable.ic_privacy, L("Gizlilik"),
            L("Hesap yok. Profil, araç, ayarlar ve geçmiş yolculuklar yalnızca bu telefonda saklanır. Rota hesabı için ") +
                L("başlangıç, ara ve varış noktaları yönlendirme, rakım ve hava servislerine gönderilir; konum geçmişi tutulmaz."))

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionTitle(L("Veri kaynakları"))
            listOf(
                L("İstasyonlar: EPDK Şarj@TR (günlük)") to "https://www.epdk.gov.tr/Detay/Icerik/1-3428/enerji-donusumuserbest-erisimplatformu--sarj@tr",
                L("Harita, tesisler, şehir merkezleri: © OpenStreetMap katkıcıları (ODbL)") to "https://www.openstreetmap.org/copyright",
                L("Yol ve ücretli kesimler: Valhalla (FOSSGIS); yedek OSRM") to "https://valhalla1.openstreetmap.de",
                L("Rakım: Open-Meteo, Copernicus DEM") to "https://open-meteo.com/en/docs/elevation-api",
                L("Hava tahmini: Open-Meteo (CC BY 4.0)") to "https://open-meteo.com",
                L("Yer arama: Photon (komoot)") to "https://photon.komoot.io",
                L("Araç değerleri: EV Database ve üretici verileri") to "https://ev-database.org",
                L("Gömülü koridor verisi: OpenChargeMap (ODbL)") to "https://openchargemap.org",
            ).forEach { (t, u) -> LinkRow(t) { openUrl(context, u) } }
        }

        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionTitle(L("Açık kaynak bileşenler"))
            listOf(
                L("Jetpack Compose, AndroidX · Apache 2.0") to "https://www.apache.org/licenses/LICENSE-2.0",
                L("Kotlin, kotlinx.coroutines · Apache 2.0") to "https://www.apache.org/licenses/LICENSE-2.0",
                L("osmdroid · Apache 2.0") to "https://github.com/osmdroid/osmdroid",
                L("Material Icons · Apache 2.0") to "https://github.com/google/material-design-icons",
            ).forEach { (t, u) -> LinkRow(t) { openUrl(context, u) } }
        }

        Text(COPYRIGHT, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Text(L("Rota2Go uygulaması, kodu ve tasarımı izinsiz kopyalanamaz, dağıtılamaz ve değiştirilemez. ") +
            L("Üçüncü taraf veriler kendi lisanslarına tabidir."),
            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Block(icon: Int, title: String, text: String) {
    SoftCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Ico(icon, size = 20.dp, tint = MaterialTheme.colorScheme.primary)
                Text("  ${title}", style = MaterialTheme.typography.titleSmall)
            }
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun LinkRow(text: String, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = onOpen) { Ico(R.drawable.ic_open, desc = L("Aç"), tint = MaterialTheme.colorScheme.primary) }
    }
}
