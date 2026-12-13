package tr.evrota.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tr.evrota.engine.Planner
import tr.evrota.engine.Site

/**
 * Ana ekranlarin farkli ekran boyutlarinda goruntusu (build/outputs/roborazzi). Karsilastirma yok: yalnizca kayit,
 * CI'da artefakt olarak yuklenir; dar telefon / tablet duzeni bunlarla kontrol edilir.
 * Harita karolari agdan geldigi icin bos ya da yarim gorunebilir.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ScreenShots {
    private val sizes = linkedMapOf(
        "telefon-dar-360" to "w360dp-h780dp-port-xxhdpi",
        "telefon-412" to "w412dp-h915dp-port-420dpi",
        "telefon-yatay" to "w800dp-h360dp-land-xxhdpi",
        "tablet-dikey" to "w800dp-h1280dp-port-xhdpi",
        "tablet-yatay" to "w1280dp-h800dp-land-xhdpi",
    )

    private fun prepare(): AppState {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val state = AppState.get(ctx)
        state.onboarded = true
        state.disclaimerSeen = true
        state.origin = DefaultTrip.origin
        state.vias = emptyList()
        state.destination = DefaultTrip.destination
        state.route = AppData.route
        state.lastTripPoints = listOf(DefaultTrip.origin, DefaultTrip.destination)
        state.result = Planner(state.route, Site.build(state.route, state.stations, state.siteFilter()), state.planVehicle)
            .planWithFallback(state.params())
        return state
    }

    private fun shoot(name: String, state: AppState, setup: () -> Unit = {}) {
        for ((size, q) in sizes) {
            RuntimeEnvironment.setQualifiers(q)
            setup()
            captureRoboImage("build/outputs/roborazzi/${name}_$size.png") {
                Rota2GoTheme(state.themeMode) { Surface(Modifier.fillMaxSize()) { AppRoot(state, skipSplash = true) } }
            }
        }
    }

    @Test fun plan() { val s = prepare(); shoot("1-plan", s) { s.screen = Screen.PLAN } }

    @Test fun result() { val s = prepare(); shoot("2-sonuc", s) { s.screen = Screen.RESULT } }

    @Test fun drive() {
        val s = prepare()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Journey.start(ctx, s)
        Journey.carLat = 39.80; Journey.carLon = 32.80; Journey.currentKm = 15.0; Journey.carSpeedKmh = 95.0
        try { shoot("3-yolculuk", s) { s.screen = Screen.DRIVE } } finally { Journey.end(ctx, s) }
    }

    @Test fun free() {
        val s = prepare()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        Journey.startFree(ctx, s)
        Journey.carLat = 39.80; Journey.carLon = 32.80
        try { shoot("4-serbest", s) { s.screen = Screen.FREE } } finally { Journey.end(ctx, s) }
    }

    @Test fun settings() { val s = prepare(); shoot("5-ayarlar", s) { s.screen = Screen.SETTINGS } }
}
