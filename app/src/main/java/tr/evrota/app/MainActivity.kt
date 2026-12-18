package tr.evrota.app

import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.filled.Edit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.systemBarsPadding
import kotlinx.coroutines.delay
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    private var appState: AppState? = null

    /** Bildirimden "durak kacti" ile acildiysa kurtarma ekrani. */
    private fun handleIntent(i: android.content.Intent?) {
        if (i?.getBooleanExtra(TripService.EXTRA_OPEN_RECOVERY, false) == true && Journey.missed != null)
            appState?.screen = Screen.RECOVERY
        // Android Auto baglanti uyarisindan: Ayarlar › Arac verisi
        else if (i?.getBooleanExtra(CarData.EXTRA_OPEN_SETTINGS, false) == true) appState?.screen = Screen.SETTINGS
        // Google Haritalar vb. "Paylas" ya da geo: baglantisi -> varis noktasi
        else appState?.let { if (SharedPlace.handle(this, it, i)) i?.action = null }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // osmdroid: OSM karo sunucusu kullanici ajani ister; onbellek uygulama klasorunde (izin gerekmez).
        initOsmdroid(this)

        val state = AppState.get(applicationContext)
        appState = state
        handleIntent(intent)
        setContent {
            Rota2GoTheme(state.themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot(state)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(state: AppState, skipSplash: Boolean = false) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // skipSplash: ekran goruntusu testleri (acilis yuklemesi atlanir)
    var loading by remember { mutableStateOf(!skipSplash) }
    // Gezinme gecmisi (geri tusu icin) ve geri ile yapilan gecisi isaretleyen bayrak
    val history = remember { ArrayDeque<Screen>() }
    var backNav by remember { mutableStateOf(false) }

    // Acilista onbellekteki istasyonlari ve son yolculugun gercek yol rotasini yukle
    if (loading) LaunchedEffect(Unit) {
        val started = System.currentTimeMillis()
        loadPoi(state, context, allowNetwork = false)
        val st = withContext(Dispatchers.IO) { StationRepository.loadCached(context) }
        if (st != null) applyStations(state, st)
        // Son yolculuk sabit noktalardan olusuyorsa onun onbellekteki rotasini yukle
        val o = state.origin
        val d = state.destination
        if (!state.originGps && o != null && d != null) {
            val pts = listOf(o) + state.vias + listOf(d)
            RouteRepository.avoidHighways = state.avoidHighways
            RouteRepository.avoidFerries = state.avoidFerries
            val cached = withContext(Dispatchers.IO) { RouteRepository.loadCached(context, pts) }
            if (cached != null) {
                applyCandidates(state, cached, RouteSource.CACHE, RouteRepository.cacheKey(pts))
                state.lastTripPoints = pts
            }
        }
        // 0.62: Android sureci kapattiysa son 12 saatteki plan sessizce yeniden kurulur (Planin hazir seridi geri gelir)
        val planAt = state.planAt.toLongOrNull() ?: 0L
        if (state.result == null && !state.originGps && o != null && d != null && st != null && state.candidates != null
            && System.currentTimeMillis() - planAt in 0..12 * 3_600_000L) {
            runCatching { runPlan(state, context, quiet = true) }
        }
        // Acilis ekrani bir an gorunup kaybolmasin (0.61: 1,2 sn → 0,6 sn; yukleme uzunsa zaten bekler)
        val left = 600 - (System.currentTimeMillis() - started)
        if (left > 0) delay(left)
        loading = false
    }

    if (loading) {
        SplashScreen()
        return
    }
    if (!state.onboarded && !state.introSeen) {
        Box(Modifier.fillMaxSize().systemBarsPadding()) { IntroScreen(state) { state.introSeen = true } }
        return
    }
    if (!state.onboarded) {
        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            ProfileScreen(state, onboarding = true) {
                state.onboarded = true
                state.screen = Screen.PLAN
            }
        }
        return
    }

    BackHandler(enabled = drawerState.isOpen || state.screen != Screen.HOME || history.isNotEmpty()) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            state.screen == Screen.RESULT && state.resultTab == 1 -> state.resultTab = 0
            state.screen == Screen.ONROAD -> state.screen = Screen.RESULT
            state.screen == Screen.RECOVERY -> state.screen = if (Journey.freeActive) Screen.FREE else Screen.RESULT
            state.screen == Screen.FREE_SOC -> state.screen = Screen.FREE
            state.screen == Screen.DRIVE -> state.screen = Screen.HOME
            state.screen == Screen.FREE -> state.screen = Screen.HOME
            else -> {
                // Gecmisten gecerli son sayfa (kapanmis yolculuk ya da silinmis plan atlanir); yoksa ana sayfa
                var target: Screen? = null
                while (history.isNotEmpty() && target == null) {
                    val s = history.removeLast()
                    val ok = s != state.screen && when (s) {
                        Screen.RESULT, Screen.ONROAD -> state.result != null
                        Screen.FREE, Screen.FREE_SOC -> Journey.freeActive
                        Screen.DRIVE -> Journey.active && !Journey.freeActive
                        Screen.RECOVERY -> false
                        else -> true
                    }
                    if (ok) target = s
                }
                val t = target ?: if (state.screen == Screen.RESULT) Screen.PLAN else Screen.HOME
                if (t != state.screen) { backNav = true; state.screen = t }
            }
        }
    }

    // Ilk kullanimda bir kez: plan bir tahmindir
    if (!state.disclaimerSeen && state.onboarded) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            confirmButton = { androidx.compose.material3.TextButton(onClick = { state.disclaimerSeen = true }) { Text(L("Anladım")) } },
            icon = { Ico(R.drawable.ic_report, size = 28.dp) },
            title = { Text(L("Planlar tahmindir")) },
            text = { Text(L("İstasyonların çalışıp çalışmadığı bilinmez. Yola çıkmadan ve her durakta istasyonu operatör uygulamasından kontrol et.")) }
        )
    }

    // Yolculuk modunda durak kacirilirsa kurtarma ekranina gec
    LaunchedEffect(Journey.missed) { if (Journey.missed != null) state.screen = Screen.RECOVERY }
    // Fiyat listesi: acilista onbellek/gomulu tablo (ag yok); plan sirasinda guncellenir
    val ctxForPrices = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { if (state.prices == null) loadPrices(state, ctxForPrices, allowNetwork = false) }
    // 0.61: istasyon verisi eskiyse (20 saat) acilistan sonra arka planda yenilenir; plan beklemez, ikinci kez indirilmez
    LaunchedEffect(Unit) { if (!skipSplash && stationsStale(ctxForPrices)) runCatching { refreshStations(state, ctxForPrices) } }
    // Serbest surus: istasyonda durunca sarj sorusu panoda acilir
    ChargeDialog(state)
    if (!skipSplash) CrashPrompt()
    GoToHost(state)
    SocketReportDialog(state)
    TtsProblemHost(state)

    // Ayarlar sayfasindan cikarken, degisiklik olduysa tek seferlik bilgi seridi
    val snackbar = remember { SnackbarHostState() }
    var prevScreen by remember { mutableStateOf(state.screen) }
    LaunchedEffect(state.screen) {
        val left = prevScreen
        prevScreen = state.screen
        // 0.61: geri tusu geldigin sayfaya doner (ornek: Son plan → Ayarlar → geri = Son plan)
        if (backNav) backNav = false
        else if (left != state.screen) { history.addLast(left); while (history.size > 20) history.removeFirst() }
        if (left == Screen.SETTINGS && state.screen != Screen.SETTINGS && state.settingsDirty) {
            state.settingsDirty = false
            snackbar.showSnackbar(
                if (state.screen == Screen.PLAN) L("Plan ayarları güncellendi. Yeni ayarlarla planlamak için ‘Rotayı planla’ya bas.")
                else L("Plan ayarları güncellendi. Yeni ayarlar bir sonraki planda kullanılacak."),
                duration = SnackbarDuration.Short
            )
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        // Harita kaydirma ile cakismamasi icin menu yalnizca butonla acilir
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet {
              // Yatay ekranda menu sigmaz: kaydirilabilir
              Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(20.dp)) {
                    Text(L("Rota2Go"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        if (state.userName.isBlank()) L("Profil adı girilmedi") else state.userName,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(vehicleShort(state.vehicle), style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Screen.values().forEach { s ->
                    if (s == Screen.ABOUT) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    if ((s == Screen.RESULT || s == Screen.ONROAD) && state.result == null) return@forEach
                    if (s == Screen.RECOVERY) return@forEach
                    if ((s == Screen.FREE || s == Screen.FREE_SOC) && !Journey.freeActive) return@forEach
                    if (s == Screen.DRIVE && !(Journey.active && !Journey.freeActive)) return@forEach
                    NavigationDrawerItem(
                        label = { Text(s.title) },
                        icon = { Icon(s.icon, contentDescription = null) },
                        selected = state.screen == s,
                        onClick = {
                            state.screen = s
                            scope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
                Spacer(Modifier.height(12.dp))
              }
            }
        }
    ) {
        // Sistem yazi boyutu cok buyukse duzen bozulmasin: surus ekranlarinda en cok 1,15, digerlerinde 1,3 kat
        val driving = state.screen == Screen.DRIVE || state.screen == Screen.FREE || state.screen == Screen.FREE_SOC
        CapFontScale(if (driving) 1.15f else 1.3f) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                val freeTop = state.screen == Screen.FREE && Journey.freeActive
                // Planli yolculuk haritasi: siradaki durak bilgisi ust cubukta (ayri serit yok, harita kuculmez)
                val driveTop = state.screen == Screen.DRIVE && Journey.active && !Journey.freeActive && Journey.missed == null
                val topCtx = LocalContext.current
                // Yatayda (arac duzeni) ust cubuk ve yazilari kucuk: haritaya yer kalsin
                // Alcak yatay ekranda (telefon yatay) tum ekranlarda ince cubuk: icerige yer kalsin
                val cfg = androidx.compose.ui.platform.LocalConfiguration.current
                val landscape = cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                val compactTop = landscape && ((freeTop || driveTop) || cfg.screenHeightDp < 480)
                val topTitle = if (compactTop) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium
                val topSub = if (compactTop) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
                TopAppBar(
                    expandedHeight = if (compactTop) 48.dp else androidx.compose.material3.TopAppBarDefaults.TopAppBarExpandedHeight,
                    title = {
                        if (freeTop) Column {
                            // Serbest surus: durum satiri ust cubukta (ayri serit yok, ekranda yer acilir)
                            // Yuzdeye dokununca sarj girme penceresi acilir
                            Row(verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { FreeUi.socRequest = true }) {
                                Text(L("Serbest sürüş · tahmini {0}", pct(Journey.freeSoc ?: 0.0)), style = topTitle,
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false))
                                Icon(Icons.Filled.Edit, contentDescription = L("Şarjı düzelt"),
                                    modifier = Modifier.padding(start = 6.dp).size(18.dp))
                            }
                            Text(listOfNotNull(
                                if (Journey.freeDestOk) L("varışa yetiyor") else Journey.freeRangeKm?.let { String.format(TR, L("≈ %.0f km menzil"), it) },
                                Journey.message ?: if (Journey.currentKm == null && Journey.carLat == null) L("GPS bekleniyor") else null
                            ).joinToString(" · "), style = topSub, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        } else if (driveTop) Column {
                            Text(Journey.nextName?.let { L("Sıradaki: {0}", it) } ?: L("Varışa gidiliyor"), style = topTitle,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(listOfNotNull(
                                Journey.nextDistKm?.let { String.format(TR, L("%.0f km"), maxOf(it, 0.0)) },
                                Journey.nextExpectedSoc?.let { L("tahmini {0}", pct(it)) },
                                Journey.message ?: if (Journey.currentKm == null) L("GPS bekleniyor") else null
                            ).joinToString(" · "), style = topSub, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        } else Text(state.screen.title)
                    },
                    actions = {
                        if (freeTop || driveTop) androidx.compose.material3.TextButton(onClick = { Journey.end(topCtx, state); state.screen = Screen.HOME }) { Text(L("Bitir")) }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = L("Menü"))
                        }
                    }
                )
            }
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                JourneyBar(state)
                QueueBar(state)
                // Harita ekranlarinda (FREE, DRIVE) tarif seridi haritanin ustune biner; digerlerinde satir olarak
                if (state.screen == Screen.FREE_SOC || state.screen == Screen.ONROAD) NavBanner()
                // Genis ekran (tablet, yatay): harita disindaki ekranlar ortada en cok 720 dp; satirlar ekran boyu uzamaz
                val cfgW = androidx.compose.ui.platform.LocalConfiguration.current
                val lowLand = cfgW.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && cfgW.screenHeightDp < 500
                // Telefon yatayda iki sutunlu ekranlar (plan, sonuc) tum genisligi kullanir
                val fullWidth = state.screen == Screen.FREE || state.screen == Screen.DRIVE || state.screen == Screen.FINDER ||
                    (lowLand && (state.screen == Screen.RESULT || state.screen == Screen.PLAN))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Box(if (fullWidth) Modifier.fillMaxSize() else Modifier.fillMaxHeight().widthIn(max = 720.dp).fillMaxWidth()) {
                when (state.screen) {
                    Screen.HOME -> HomeScreen(state)
                    Screen.PLAN -> PlanScreen(state)
                    Screen.RESULT -> ResultScreen(state)
                    Screen.ONROAD -> OnRoadScreen(state)
                    Screen.PROFILE -> ProfileScreen(state)
                    Screen.SETTINGS -> SettingsScreen(state)
                    Screen.DATA -> DataScreen(state)
                    Screen.ABOUT -> AboutScreen(state)
                    Screen.RECOVERY -> RecoveryScreen(state)
                    Screen.FREE -> FreeDriveScreen(state)
                    Screen.FREE_SOC -> FreeSocScreen(state)
                    Screen.DRIVE -> DriveScreen(state)
                    Screen.FINDER -> FinderScreen(state)
                    Screen.LOG -> DriveLogScreen(state)
                    Screen.CAMPAIGNS -> CampaignsScreen(state)
                }
                }
                }
            }
        }
        }
    }
}
