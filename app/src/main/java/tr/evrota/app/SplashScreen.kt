package tr.evrota.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Acilis (yukleniyor) ekrani: zemin, tema penceresiyle ayni renk; gecis kesintisiz gorunur. */
@Composable
fun SplashScreen() {
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B2533)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(R.drawable.rota2go_logo),
            contentDescription = L("Rota2Go"),
            modifier = Modifier.size(168.dp)
        )
        Spacer(Modifier.height(24.dp))
        Text(L("Rota2Go"), color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
        Text(
            L("Mola ver, şarj et, yola devam"),
            color = Color(0xFF7FE3C9),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(36.dp))
        CircularProgressIndicator(color = Color(0xFF53D6C6), modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(12.dp))
        Text(L("İstasyonlar ve rota yükleniyor…"), color = Color(0xFFB8CCD6), style = MaterialTheme.typography.bodySmall)
    }
}
