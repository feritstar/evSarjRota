package tr.evrota.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tr.evrota.engine.Campaigns

/**
 * Sarj kampanyalari (0.61): isletmecilerin indirimleri, son gunu yakin olan once. Veri repodaki
 * data/campaigns/campaigns.json dosyasindan gelir (uygulama guncellemesi gerekmez); suresi gecen gosterilmez.
 * Android Auto'da yok: arac ekraninda tanitim/kampanya icerigi gosterilmez (surus dikkati).
 */
@Composable
fun CampaignsScreen(state: AppState) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        state.campaigns = withContext(Dispatchers.IO) { StationRepository.campaigns(context, allowNetwork = true) }
    }
    val c = state.campaigns
    val cal = java.util.Calendar.getInstance()
    val today = Campaigns.today(cal)
    val dow = Campaigns.dow(cal)
    val dom = cal.get(java.util.Calendar.DAY_OF_MONTH)
    val lastDom = dom == cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    val list = c?.active(today).orEmpty()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text(L("Firmaların ve basının duyurularından derlenir. Şarjdan önce koşulları işletmecinin uygulamasından kontrol et."),
                style = MaterialTheme.typography.bodySmall, color = muted)
            c?.updated?.let { Text(L("Son güncelleme: {0}", prettyDate(it)), style = MaterialTheme.typography.labelSmall, color = muted) }
        }
        if (c == null) item { Text(L("Yükleniyor…"), color = muted) }
        else if (list.isEmpty()) item { Text(L("Şu an geçerli bir kampanya bilinmiyor."), color = muted) }
        items(list, key = { it.id }) { k ->
            val todayOk = k.usableToday(today, dow, dom, lastDom)
            SoftCard {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(opName(k.operator), style = MaterialTheme.typography.labelLarge, color = Brand.cyan,
                            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(when {
                            k.dayBound() && todayOk -> L("bugün geçerli")
                            k.monthday == -1 -> L("yalnız ayın son günü")
                            k.weekday == 2 -> L("yalnız salı günleri")
                            k.dayBound() -> L("bugün geçerli değil")
                            k.until == null -> L("süre belirtilmemiş")
                            else -> L("son gün {0}", prettyDate(k.until))
                        }, style = MaterialTheme.typography.labelMedium,
                            color = if (k.dayBound() && todayOk) Tone.success else if (k.dayBound()) muted else if (k.until != null) Tone.warn else muted)
                    }
                    Text(k.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (k.detail.isNotBlank()) Text(k.detail, style = MaterialTheme.typography.bodyMedium)
                    k.who?.let { Text(L("Kimler: {0}", it), style = MaterialTheme.typography.bodySmall, color = muted) }
                    if (k.url != null) TextButton(onClick = { openUrl(context, k.url) }, contentPadding = PaddingValues(0.dp)) {
                        Text(L("Kaynak: {0} →", k.source ?: k.url))
                    }
                }
            }
        }
    }
}

/** "2026-12-31" → "31 Ara 2026" */
private fun prettyDate(iso: String): String = try {
    val d = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).parse(iso)
    java.text.SimpleDateFormat("d MMM yyyy", TR).format(d!!)
} catch (e: Exception) { iso }
