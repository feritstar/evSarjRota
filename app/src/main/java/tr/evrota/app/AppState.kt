package tr.evrota.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import tr.evrota.engine.DataLoader
import tr.evrota.engine.EnergyModel
import tr.evrota.engine.PlanParams
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Route
import tr.evrota.engine.Station
import tr.evrota.engine.Vehicle

/** Uygulamaya gomulu veri: arac katalogu, koridor istasyonlari, sabit rota. */
object AppData {
    val vehicles: List<Vehicle> by lazy { DataLoader.defaultVehicles() }
    val stations: List<Station> by lazy { DataLoader.defaultStations() }
    val route: Route by lazy { DataLoader.defaultRoute() }

    fun vehicle(id: String): Vehicle = vehicles.firstOrNull { it.id == id } ?: vehicles.first()
}

enum class Screen(val title: String, val icon: ImageVector) {
    HOME("Yolculuklarım", Icons.Filled.Home),
    PLAN("Rota planla", Icons.Filled.Place),
    RESULT("Son plan", Icons.Filled.List),
    ONROAD("Yolda güncelle", Icons.Filled.Refresh),
    PROFILE("Profil ve araç", Icons.Filled.Person),
    SETTINGS("Planlama ayarları", Icons.Filled.Settings),
    DATA("Veri güncelleme", Icons.Filled.Refresh),
    ABOUT("Hakkında", Icons.Filled.Info),
    FREE("Serbest sürüş", Icons.Filled.Info),
    RECOVERY("Durak kaçtı", Icons.Filled.Warning)
}

/** Istasyon verisinin nereden geldigi. */
enum class StationSource(val label: String) {
    EMBEDDED("Gömülü koridor verisi (OpenChargeMap/OSM, Ankara–Avsallar)"),
    EPDK("EPDK Serbest Erişim Platformu (Türkiye geneli)")
}

/** Rota geometrisinin nereden geldigi. */
enum class RouteSource(val label: String) {
    EMBEDDED("Yaklaşık örnek rota (gömülü, rota motoru yok)"),
    NETWORK("Gerçek yol (OSRM) + rakım (Open-Meteo)"),
    CACHE("Gerçek yol (önbellekten)")
}

/** Yolda yapilan bir guncelleme kaydi. */
class CheckIn(
    val fullKm: Double,
    val predictedSoc: Double?,
    val actualSoc: Double,
    val ratio: Double?,
    val time: Long,
    val note: String?
)

/**
 * Uygulama durumu. Profil ve ayarlar SharedPreferences'ta kalici tutulur; plan sonucu oturumluktur.
 */
const val MAX_VIAS = 3

class AppState(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("evrota", Context.MODE_PRIVATE)

    // ---- kalici: profil ----
    var userName: String by stringPref("userName", "")
    var vehicleId: String by stringPref("vehicleId", "hyundai-ioniq5-84-rwd")
    var vehicleYear: Int by intPref("vehicleYear", 0)
    /** Ilk acilis profil kurulumu tamamlandi mi. Eski surumden gelen kullanicida profil/rota izi varsa tamam sayilir. */
    var onboarded: Boolean by boolPref(
        "onboarded",
        prefs.contains("vehicleId") || prefs.contains("userName") || prefs.contains("origin")
    )

    // ---- kalici: yolculuk ----
    var originGps: Boolean by boolPref("originGps", false)
    private var originJson: String by stringPref("origin", DefaultTrip.origin.toJson().toString())
    private var destJson: String by stringPref("destination", DefaultTrip.destination.toJson().toString())
    private var viasJson: String by stringPref("vias", Place.listToJson(DefaultTrip.vias))
    private var recentJson: String by stringPref("recentPlaces", "[]")

    var origin: Place?
        get() = Place.fromJsonOrNull(originJson)
        set(v) { originJson = v?.toJson()?.toString() ?: "" }
    var destination: Place?
        get() = Place.fromJsonOrNull(destJson)
        set(v) { destJson = v?.toJson()?.toString() ?: "" }
    var vias: List<Place>
        get() = Place.listFromJson(viasJson)
        set(v) { viasJson = Place.listToJson(v.take(MAX_VIAS)) }
    val recentPlaces: List<Place> get() = Place.listFromJson(recentJson)

    fun rememberPlace(place: Place) {
        val l = (listOf(place) + recentPlaces.filter { it.label() != place.label() }).take(8)
        recentJson = Place.listToJson(l)
    }

    // ---- kalici: gecmis yolculuklar ----
    private var historyJson: String by stringPref("tripHistory", "[]")
    val history: List<TripRecord> get() = TripRecord.sorted(TripRecord.listFromJson(historyJson))

    fun recordTrip(r: TripRecord) {
        val old = TripRecord.listFromJson(historyJson)
        val same = old.firstOrNull { it.key == r.key && it.gpsStart == r.gpsStart }
        val rec = r.copy(pinned = same?.pinned ?: false)
        val rest = old.filter { it !== same }
        // Sinir asilirsa sabitlenmemis en eski kayit dusulur
        var l = listOf(rec) + rest
        while (l.size > TripRecord.MAX) {
            val drop = l.filter { !it.pinned }.minByOrNull { it.plannedAt } ?: break
            l = l - drop
        }
        historyJson = TripRecord.listToJson(l)
    }

    fun deleteTrip(r: TripRecord) {
        historyJson = TripRecord.listToJson(TripRecord.listFromJson(historyJson).filterNot { it.key == r.key && it.gpsStart == r.gpsStart })
    }

    fun togglePin(r: TripRecord) {
        historyJson = TripRecord.listToJson(TripRecord.listFromJson(historyJson).map {
            if (it.key == r.key && it.gpsStart == r.gpsStart) it.copy(pinned = !it.pinned) else it
        })
    }

    /** Kaydi yolculuk alanlarina yukler. */
    fun loadTrip(r: TripRecord) {
        originGps = r.gpsStart
        if (!r.gpsStart) origin = r.points.first()
        vias = r.points.subList(1, r.points.size - 1)
        destination = r.points.last()
        if (AppData.vehicles.any { it.id == r.vehicleId }) vehicleId = r.vehicleId
        departureMs = r.departureMs?.takeIf { it > System.currentTimeMillis() }
        season = autoSeason
        result = null
    }

    // ---- kalici: gorunum ----
    /** Ana sayfa ipucu bir kez gosterilir (dokununca kapanir). */
    var homeHintSeen: Boolean by boolPref("homeHintSeen", false)
    /** Ilk acilista "plan bir tahmindir" bilgisi gosterildi mi. */
    var disclaimerSeen: Boolean by boolPref("disclaimerSeen", false)
    /** 0 = sistem, 1 = acik, 2 = koyu */
    var themeMode: Int by intPref("themeMode", 0)
    // ---- kalici: oncelik, serbest surus, anonslar ----
    /** 0 = en hizli, 1 = dengeli, 2 = en ucuz */
    var planPriority: Int by intPref("planPriority", 1)
    /** Serbest surus: durak planlanmaz, istasyonlar yolda secilir. */
    var freeMode: Boolean by boolPref("freeMode", false)
    /** Serbest surus duzenli anons araligi (km); 0 = kapali. */
    var announceKm: Int by intPref("announceKm", 0)
    /** Planli yolculukta "daha iyi istasyon" onerileri. */
    var offerAlerts: Boolean by boolPref("offerAlerts", true)

    // ---- fiyatlar ----
    var prices: tr.evrota.engine.Prices? = null
    var pricesUpdated by mutableStateOf<String?>(null)
    private var priceOverridesJson: String by stringPref("priceOverrides", "{}")
    /** Kullanici fiyat duzeltmeleri: tablo adi → TL/kWh. */
    val priceOverrides: Map<String, Double>
        get() = try {
            val o = org.json.JSONObject(priceOverridesJson)
            o.keys().asSequence().associateWith { o.getDouble(it) }
        } catch (e: Exception) { emptyMap() }

    fun setPriceOverride(name: String, value: Double?) {
        val o = try { org.json.JSONObject(priceOverridesJson) } catch (e: Exception) { org.json.JSONObject() }
        if (value == null) o.remove(name) else o.put(name, value)
        priceOverridesJson = o.toString()
        prices?.let { it.setOverrides(priceOverrides); it.annotate(stations) }
        priceVersion++
    }
    /** Fiyatlar degisince ekranlar yeniden cizilsin. */
    var priceVersion by mutableStateOf(0)

    /** Plan sonucunu etkileyen ayarlarin ozeti (gorunum haric). */
    fun settingsSignature(): String = listOf(breaksOn, breakMin, minStopMin, reserve, reserveDest, maxCharge, bufferPct,
        requireBackup, batteryHealth, avoidTolls, planPriority).joinToString("|")

    /** Ayarlar sayfasinda degisiklik yapildi; sayfadan cikarken bilgi seridi gosterilir. */
    var settingsDirty = false

    fun useDefaultTrip() {
        originGps = false
        origin = DefaultTrip.origin
        vias = DefaultTrip.vias
        destination = DefaultTrip.destination
        result = null
    }

    /** Son planda kullanilan nokta dizisi (GPS baslangici cozulmus) ve rota anahtari. */
    var lastTripPoints: List<Place>? by mutableStateOf(null)
    var routeKey: String? by mutableStateOf(null)
    var planError: String? by mutableStateOf(null)

    // ---- kalici: planlama ayarlari ----
    var reserve: Float by floatPref("reserve", 12f)
    var reserveDest: Float by floatPref("reserveDest", 15f)
    var maxCharge: Float by floatPref("maxCharge", 80f)
    var breaksOn: Boolean by boolPref("breaksOn", true)
    var breakMin: Float by floatPref("breakMin", 120f)
    var minStopMin: Float by floatPref("minStopMin", 15f)
    var requireBackup: Boolean by boolPref("requireBackup", true)
    var bufferPct: Float by floatPref("bufferPct", 10f)
    /** Ucretli otoyol/kopru kullanilmasin. */
    var avoidTolls: Boolean by boolPref("avoidTolls", false)
    /** Batarya sagligi (%): kullanilabilir kapasite bu oranda kuculur. */
    var batteryHealth: Float by floatPref("batteryHealth", 100f)

    // ---- oturum ----
    var screen by mutableStateOf(Screen.HOME)
    var startSoc by mutableFloatStateOf(90f)
    /** Kalkis tarihine gore mevsim (kalkis secilmediyse bugun). Hava tahmini yoksa bu kullanilir. */
    val autoSeason: EnergyModel.Season
        get() = departureMs?.let {
            EnergyModel.Season.ofMonth(java.util.Calendar.getInstance().apply { timeInMillis = it }.get(java.util.Calendar.MONTH) + 1)
        } ?: EnergyModel.Season.now()
    /** Kalkis zamani (epoch ms); null = simdi. */
    var departureMs: Long? by mutableStateOf(null)
    var season by mutableStateOf(autoSeason)

    /** Planlamada kullanilan istasyonlar: EPDK (Turkiye geneli) ya da gomulu koridor verisi. */
    var stations: List<Station> by mutableStateOf(AppData.stations)
    var stationSource by mutableStateOf(StationSource.EMBEDDED)
    var stationGeneratedAt: String? by mutableStateOf(null)
    var stationMessage: String? by mutableStateOf(null)
    var stationTried by mutableStateOf(false)

    var route: Route by mutableStateOf(AppData.route)
    var routeSource by mutableStateOf(RouteSource.EMBEDDED)
    var routeAvgSpeedKmh: Double? by mutableStateOf(null)
    var routeFetchedAt: Long? by mutableStateOf(null)
    var routeMessage: String? by mutableStateOf(null)
    var networkTried by mutableStateOf(false)

    var result: PlanResult? by mutableStateOf(null)
    /** Sonuc ekraninda acik sekme: 0 = Duraklar, 1 = Harita. */
    var resultTab by mutableStateOf(0)
    var resultRouteSource by mutableStateOf(RouteSource.EMBEDDED)
    /** Aktif planin rotasi (yolda guncellemede kalan yol) ve tam rotadaki baslangic km'si. */
    var planRoute: Route by mutableStateOf(AppData.route)
    var planOffsetKm by mutableStateOf(0.0)
    /** Calismadigi bildirilen istasyonlar (oturumluk). */
    val excludedIds = mutableStateListOf<String>()
    val checkIns = mutableStateListOf<CheckIn>()
    /** Kalibrasyonla artirilmis guven payi (oturumluk); null ise kullanici ayari. */
    var effectiveBufferPct: Double? by mutableStateOf(null)
    /** Yolda guncelleme icin secilen konum (tam rota km'si) ve aciklamasi. */
    var onroadKm: Double? by mutableStateOf(null)
    var onroadText: String? by mutableStateOf(null)

    var busy by mutableStateOf(false)
    var busyText by mutableStateOf("")

    /** OSM cevre dizini (dinlenme tesisi, akaryakit, sehir merkezi). */
    var poi: tr.evrota.engine.PoiIndex? = null
    /** Bu yolculugun aday rotalari (ucretli serbest / ucretsiz) ve secim ozeti. */
    var candidates: RouteRepository.Candidates? by mutableStateOf(null)
    var tripInfo: TripInfo? by mutableStateOf(null)
    /** Hava tahmininden yol boyu ortalama sicaklik (C); null = mevsim varsayilani. */
    var forecastTempC: Double? by mutableStateOf(null)
    var weatherText: String? by mutableStateOf(null)

    val vehicle: Vehicle get() = AppData.vehicle(vehicleId)
    /** Planlamada kullanilan arac: batarya sagligina gore kuculmus kapasite. */
    val planVehicle: Vehicle get() = vehicle.withHealth(batteryHealth.toDouble())

    fun params(): PlanParams {
        val p = PlanParams()
        p.startSocPct = startSoc.toDouble()
        p.season = season
        p.reserveAtStationPct = reserve.toDouble()
        p.reserveAtDestinationPct = reserveDest.toDouble()
        p.maxChargePct = maxCharge.toDouble()
        p.maxDriveMin = if (breaksOn) breakMin.toDouble() else 0.0
        p.minStopMin = minStopMin.toDouble()
        p.requireBackup = requireBackup
        p.consumptionBufferPct = maxOf(bufferPct.toDouble(), effectiveBufferPct ?: 0.0)
        routeAvgSpeedKmh?.let { p.avgSpeedKmh = it }
        p.departureEpochMs = departureMs ?: System.currentTimeMillis()
        p.tempOverrideC = forecastTempC
        p.costWeightMinPerTl = when (planPriority) { 0 -> 0.0; 2 -> 0.25; else -> 0.05 }
        prices?.let { p.defaultPriceTlKwh = it.defaultDc }
        return p
    }

    // ---- SharedPreferences destekli Compose durumu ----
    private fun floatPref(key: String, def: Float) = object : ReadWriteProperty<Any?, Float> {
        val st = mutableFloatStateOf(prefs.getFloat(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>): Float = st.floatValue
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Float) {
            st.floatValue = value
            prefs.edit().putFloat(key, value).apply()
        }
    }

    private fun intPref(key: String, def: Int) = object : ReadWriteProperty<Any?, Int> {
        val st = mutableStateOf(prefs.getInt(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>): Int = st.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Int) {
            st.value = value
            prefs.edit().putInt(key, value).apply()
        }
    }

    private fun boolPref(key: String, def: Boolean) = object : ReadWriteProperty<Any?, Boolean> {
        val st = mutableStateOf(prefs.getBoolean(key, def))
        override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = st.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            st.value = value
            prefs.edit().putBoolean(key, value).apply()
        }
    }

    private fun stringPref(key: String, def: String) = object : ReadWriteProperty<Any?, String> {
        val st = mutableStateOf(prefs.getString(key, def) ?: def)
        override fun getValue(thisRef: Any?, property: KProperty<*>): String = st.value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: String) {
            st.value = value
            prefs.edit().putString(key, value).apply()
        }
    }
}
