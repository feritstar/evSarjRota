package tr.evrota.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Harita sol alti: hiz siniri levhasi (yalniz biliniyorsa; asiliyorsa ici kirmizi) ve
 * "Varış 18:40 · %22" etiketi. Haritayi kaplamamak icin kucuk.
 */
@Composable
fun MapHud(modifier: Modifier, etaMin: Double?, destSoc: Double?) {
    Column(modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val lim = if (Nav.enabled) Nav.speedLimit else 0
        if (lim > 0) {
            val sp = Journey.carSpeedKmh
            val over = !sp.isNaN() && sp > lim + 5
            Box(Modifier.size(44.dp).shadow(3.dp, CircleShape)
                .background(if (over) Color(0xFFFFCDD2) else Color.White, CircleShape)
                .border(5.dp, Color(0xFFD32F2F), CircleShape), contentAlignment = Alignment.Center) {
                Text(lim.toString(), color = Color(0xFF111111), fontWeight = FontWeight.Bold,
                    fontSize = if (lim >= 100) 15.sp else 17.sp, maxLines = 1)
            }
        }
        val parts = ArrayList<String>()
        if (etaMin != null && !etaMin.isNaN() && etaMin >= 0) {
            val t = System.currentTimeMillis() + (etaMin * 60_000).toLong()
            parts += L("Varış {0}", java.text.SimpleDateFormat("HH:mm", TR).format(java.util.Date(t)))
        }
        // Serbest surus: sarj etmeden varilamiyorsa yuzde yerine "şarj gerekir"
        if (destSoc != null && !destSoc.isNaN()) parts += if (destSoc < 0) L("şarj gerekir") else pct(destSoc)
        if (parts.isNotEmpty()) {
            val low = destSoc != null && destSoc < 10
            val shape = RoundedCornerShape(10.dp)
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1,
                color = if (low) Tone.warn else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.shadow(2.dp, shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), shape)
                    .padding(horizontal = 10.dp, vertical = 4.dp))
        }
    }
}
