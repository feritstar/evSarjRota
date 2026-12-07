package tr.evrota.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import org.osmdroid.config.Configuration
import java.io.File
import tr.evrota.engine.DataLoader
import tr.evrota.engine.Route
import tr.evrota.engine.Station
import tr.evrota.engine.Vehicle

/** Uygulamaya gomulu veri: arac katalogu, koridor istasyonlari, sabit rota. */
object AppData {
    val vehicles: List<Vehicle> by lazy { DataLoader.defaultVehicles() }
    val stations: List<Station> by lazy { DataLoader.defaultStations() }
    val route: Route by lazy { DataLoader.defaultRoute() }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // osmdroid: OSM karo sunucusu kullanici ajani ister; onbellek uygulama klasorunde tutulur (izin gerekmez).
        val cfg = Configuration.getInstance()
        cfg.load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        cfg.setUserAgentValue(packageName)
        cfg.setOsmdroidBasePath(File(cacheDir, "osmdroid"))
        cfg.setOsmdroidTileCache(File(cacheDir, "osmdroid/tiles"))

        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PlannerScreen()
                }
            }
        }
    }
}
