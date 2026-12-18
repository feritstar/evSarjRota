package tr.evrota.app

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tr.evrota.engine.I18n
import tr.evrota.engine.Planner
import tr.evrota.engine.Site

/** 0.69: ekran donusu (dikey ↔ yatay) serbest surus ve planli yolculukta cokmemeli; harita tasinir. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(AndroidJUnit4::class) @Config(sdk = [34], qualifiers = "tr-rTR-w412dp-h915dp-port-420dpi")
class ShotsRotation {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun prepare(): AppState {
        I18n.setLang("tr")
        val state = AppState.get(ctx)
        state.onboarded = true; state.disclaimerSeen = true; state.themeMode = 4
        state.origin = DefaultTrip.origin; state.vias = emptyList(); state.destination = DefaultTrip.destination
        state.route = AppData.route
        state.lastTripPoints = listOf(DefaultTrip.origin, DefaultTrip.destination)
        state.result = Planner(state.route, Site.build(state.route, state.stations, state.siteFilter()), state.planVehicle)
            .planWithFallback(state.params())
        return state
    }

    private fun rotate(state: AppState) {
        val land = mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val base = LocalConfiguration.current
            val cfg = Configuration(base).apply {
                if (land.value) { orientation = Configuration.ORIENTATION_LANDSCAPE; screenWidthDp = 915; screenHeightDp = 412 }
                else { orientation = Configuration.ORIENTATION_PORTRAIT; screenWidthDp = 412; screenHeightDp = 915 }
            }
            CompositionLocalProvider(LocalConfiguration provides cfg) {
                Rota2GoTheme(state.themeMode) { Surface(Modifier.fillMaxSize()) { AppRoot(state, skipSplash = true) } }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        for (pinned in listOf(false, true)) {
            state.sidePanelPinned = pinned
            land.value = true; rule.mainClock.advanceTimeBy(1000)
            land.value = false; rule.mainClock.advanceTimeBy(1000)
            land.value = true; rule.mainClock.advanceTimeBy(1000)
            land.value = false; rule.mainClock.advanceTimeBy(1000)
        }
        rule.waitForIdle()
    }

    @Test fun freeRotates() {
        val s = prepare(); Journey.startFree(ctx, s); Journey.carLat = 39.80; Journey.carLon = 32.80
        s.screen = Screen.FREE
        try { rotate(s) } finally { Journey.end(ctx, s) }
    }

    @Test fun driveRotates() {
        val s = prepare(); Journey.start(ctx, s)
        Journey.carLat = 39.80; Journey.carLon = 32.80; Journey.currentKm = 15.0
        s.screen = Screen.DRIVE
        try { rotate(s) } finally { Journey.end(ctx, s) }
    }
}
