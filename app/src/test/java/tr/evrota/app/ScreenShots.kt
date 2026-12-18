package tr.evrota.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tr.evrota.engine.I18n
import tr.evrota.engine.Planner
import tr.evrota.engine.Site

/**
 * Ana ekranlarin farkli ekran boyutlarinda goruntusu (build/outputs/roborazzi, CI'da "screens" dalina yazilir).
 * Karsilastirma yok, yalnizca kayit. Harita karolari yuklenmez (gri izgara).
 * Her boyut ayri sinif: qualifiers etkinlik acilmadan once uygulanmali.
 */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ScreenShotsBase(private val size: String) {
    @get:Rule val rule = createComposeRule()

    private fun prepare(mode: Int = 4): AppState {
        I18n.setLang("tr")
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val state = AppState.get(ctx)
        state.onboarded = true
        state.disclaimerSeen = true
        state.themeMode = mode
        state.origin = DefaultTrip.origin
        state.vias = emptyList()
        state.destination = DefaultTrip.destination
        state.route = AppData.route
        state.lastTripPoints = listOf(DefaultTrip.origin, DefaultTrip.destination)
        state.result = Planner(state.route, Site.build(state.route, state.stations, state.siteFilter()), state.planVehicle)
            .planWithFallback(state.params())
        return state
    }

    private fun shoot(name: String, state: AppState) {
        rule.mainClock.autoAdvance = false
        rule.setContent { Rota2GoTheme(state.themeMode) { Surface(Modifier.fillMaxSize()) { AppRoot(state, skipSplash = true) } } }
        rule.mainClock.advanceTimeBy(1500)
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/${name}_$size.png")
    }

    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun plan() { val s = prepare(); s.screen = Screen.PLAN; shoot("1-plan", s) }
    @Test fun result() { val s = prepare(); s.screen = Screen.RESULT; s.resultTab = 0; shoot("2-sonuc", s) }
    @Test fun drive() {
        val s = prepare(); Journey.start(ctx, s)
        Journey.carLat = 39.80; Journey.carLon = 32.80; Journey.currentKm = 15.0; Journey.carSpeedKmh = 95.0
        s.screen = Screen.DRIVE
        try { shoot("3-yolculuk", s) } finally { Journey.end(ctx, s) }
    }
    @Test fun free() {
        val s = prepare(); Journey.startFree(ctx, s); Journey.carLat = 39.80; Journey.carLon = 32.80
        s.screen = Screen.FREE
        try { shoot("4-serbest", s) } finally { Journey.end(ctx, s) }
    }
    @Test fun settings() { val s = prepare(); s.screen = Screen.SETTINGS; shoot("5-ayarlar", s) }
    // 0.51: uc gorunum. Gece yukaridaki tum ekranlarda; Yol Defteri ve Otoyol plan, sonuc ve ayarlarda.
    @Test fun planDefter() { val s = prepare(5); s.screen = Screen.PLAN; shoot("1-plan-defter", s) }
    @Test fun resultDefter() { val s = prepare(5); s.screen = Screen.RESULT; shoot("2-sonuc-defter", s) }
    @Test fun settingsDefter() { val s = prepare(5); s.screen = Screen.SETTINGS; shoot("5-ayarlar-defter", s) }
    // 0.55: rota koridorundaki tum istasyonlar
    @Test fun resultStations() { val s = prepare(); s.screen = Screen.RESULT; s.resultTab = 2; shoot("2c-istasyonlar", s) }
    // 0.61: sarj kampanyalari (gomulu veri)
    @Test fun campaigns() { val s = prepare(); s.campaigns = tr.evrota.engine.Campaigns.embedded(); s.screen = Screen.CAMPAIGNS; shoot("7-kampanyalar", s) }
    @Test fun intro() { val s = prepare(); s.onboarded = false; s.introSeen = false; shoot("0-tanitim", s) }
    @Test fun introDefter() { val s = prepare(5); s.onboarded = false; s.introSeen = false; shoot("0-tanitim-defter", s) }
    @Test fun planAcik() { val s = prepare(1); s.screen = Screen.PLAN; shoot("1-plan-acik", s) }
    @Test fun resultAcik() { val s = prepare(1); s.screen = Screen.RESULT; shoot("2-sonuc-acik", s) }
    @Test fun planOtoyol() { val s = prepare(3); s.screen = Screen.PLAN; shoot("1-plan-otoyol", s) }
    @Test fun resultOtoyol() { val s = prepare(3); s.screen = Screen.RESULT; shoot("2-sonuc-otoyol", s) }
    @Test fun settingsOtoyol() { val s = prepare(3); s.screen = Screen.SETTINGS; shoot("5-ayarlar-otoyol", s) }
    @Test fun home() { val s = prepare(); s.screen = Screen.HOME; shoot("0-ana", s) }
}

@RunWith(AndroidJUnit4::class) @Config(sdk = [34], qualifiers = "tr-rTR-w360dp-h780dp-port-xxhdpi")
class ShotsNarrow : ScreenShotsBase("telefon-dar-360")

@RunWith(AndroidJUnit4::class) @Config(sdk = [34], qualifiers = "tr-rTR-w412dp-h915dp-port-420dpi")
class ShotsPhone : ScreenShotsBase("telefon-412")

@RunWith(AndroidJUnit4::class) @Config(sdk = [34], qualifiers = "tr-rTR-w800dp-h360dp-land-xxhdpi")
class ShotsPhoneLand : ScreenShotsBase("telefon-yatay")

@RunWith(AndroidJUnit4::class) @Config(sdk = [34], qualifiers = "tr-rTR-w800dp-h1280dp-port-xhdpi")
class ShotsTablet : ScreenShotsBase("tablet-dikey")

@RunWith(AndroidJUnit4::class) @Config(sdk = [34], qualifiers = "tr-rTR-w1280dp-h800dp-land-xhdpi")
class ShotsTabletLand : ScreenShotsBase("tablet-yatay")
