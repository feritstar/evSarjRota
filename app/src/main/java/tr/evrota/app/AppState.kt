package tr.evrota.app

import androidx.compose.material.icons.filled.LocationOn
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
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
    /** Secim listesi: yalnizca Turkiye'de resmi satilan versiyonlar. */
    val catalog: List<Vehicle> by lazy { vehicles.filter { it.soldTr } }
    val stations: List<Station> by lazy { DataLoader.defaultStations() }
    val route: Route by lazy { DataLoader.defaultRoute() }

    /** Kullanicinin kendi girdigi arac (katalogda yoksa). */
    @Volatile var custom: Vehicle? = null
    const val CUSTOM_ID = "custom"

    fun vehicle(id: String): Vehicle =
        if (id == CUSTOM_ID) custom ?: vehicles.first() else vehicles.firstOrNull { it.id == id } ?: catalog.first()

    fun customFromJson(json: String?): Vehicle? = try {
        if (json.isNullOrBlank()) null else {
            val o = org.json.JSONObject(json)
            val kwh = o.getDouble("kwh"); val wh = o.getDouble("wh"); val dc = o.getDouble("dc")
            Vehicle(CUSTOM_ID, L("Kendi aracım"), o.optString("name", "Aracım"), L("{0} kWh net", kwh.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }),
                kwh, wh, wh * 1.29, dc, dc * 0.65, o.optDouble("mass", 2000.0),
                listOf("whKmCold", "dcAvgKw10to80", "massKg"), "kullanici").also { v -> v.grossKwh = kwh }
        }
    } catch (e: Exception) { null }
}

enum class Screen(val title: String, val icon: ImageVector) {
    HOME(L("Yolculuklarım"), Icons.Filled.Home),
    PLAN(L("Rota planla"), Icons.Filled.Place),
    RESULT(L("Son plan"), Icons.Filled.List),
    ONROAD(L("Yolda güncelle"), Icons.Filled.Refresh),
    PROFILE(L("Profil ve araç"), Icons.Filled.Person),
    SETTINGS(L("Planlama ayarları"), Icons.Filled.Settings),
    DATA(L("Veri güncelleme"), Icons.Filled.Refresh),
    ABOUT(L("Hakkında"), Icons.Filled.Info),
    FREE(L("Serbest sürüş"), Icons.Filled.LocationOn),
    FREE_SOC(L("Şarj durumu"), Icons.Filled.Info),
    DRIVE(L("Yolculuk haritası"), Icons.Filled.LocationOn),
    RECOVERY(L("Durak kaçtı"), Icons.Filled.Warning),
    FINDER(L("İstasyon bul"), Icons.Filled.Search),
    CAMPAIGNS(L("Şarj kampanyaları"), Icons.Filled.Star),
    LOG(L("Sürüş geçmişi"), Icons.Filled.DateRange)
}

/** Istasyon verisinin nereden geldigi. */
enum class StationSource(val label: String) {
    EMBEDDED(L("Gömülü koridor verisi (OpenChargeMap/OSM, Ankara–Avsallar)")),
    EPDK(L("EPDK Serbest Erişim Platformu (Türkiye geneli)"))
}

/** Rota geometrisinin nereden geldigi. */
enum class RouteSource(val label: String) {
    EMBEDDED(L("Yaklaşık örnek rota (gömülü, rota motoru yok)")),
    NETWORK(L("Gerçek yol (OSRM) + rakım (Open-Meteo)")),
    CACHE(L("Gerçek yol (önbellekten)"))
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
    companion object {
        @Volatile private var inst: AppState? = null
        /** Tek ortak durum: telefon ekrani ve Android Auto ayni planlari, rotalari ve ayarlari gorur. */
        fun get(context: Context): AppState = inst ?: synchronized(this) { inst ?: AppState(context.applicationContext).also { inst = it } }
    }

    private val prefs: SharedPreferences = context.getSharedPreferences("evrota", Context.MODE_PRIVATE)

    init {
        // 0.15: zorunlu mola kalkti (surucu molasini kendisi verir); eski kurulumlarda bir kez kapatilir
        if (!prefs.getBoolean("mig015", false)) prefs.edit().putBoolean("breaksOn", false).putBoolean("mig015", true).apply()
        // 0.18: yeni varsayilan "istasyona en az %25 ile gir, %80 ile cik". Ayarina dokunmamis (eski Dengeli/Guvenli)
        // kullanicilar yeni hazir ayara gecer; ozel ayarli kullanicinin degerleri korunur, eski davranis (gerektigi kadar sarj) surer.
        if (!prefs.getBoolean("mig018", false)) {
            val e = prefs.edit()
            if (prefs.contains("reserve")) {
                val r = prefs.getFloat("reserve", 12f); val d = prefs.getFloat("reserveDest", 12f); val b = prefs.getFloat("bufferPct", 7f)
                val bk = prefs.getBoolean("requireBackup", true); val ms = prefs.getFloat("minStopMin", 0f)
                when {
                    r == 12f && d == 12f && b == 7f && bk && ms == 0f -> e.putFloat("reserve", 25f).putFloat("reserveDest", 15f)
                    r == 20f && d == 15f && b == 10f && bk && ms == 15f -> e.putFloat("reserve", 30f).putFloat("reserveDest", 20f)
                    r == 10f && d == 10f && b == 5f && !bk && ms == 0f -> e.putBoolean("chargeToMax", false)
                    else -> e.putBoolean("chargeToMax", false)
                }
            }
            // Durak tercihi yeniden siralandi: 0 = en az durak (yeni varsayilan), 1 = dengeli, 2 = en kisa sure.
            // Eski 0 (varsayilan) ve 2 ("en az") -> 0; eski 1 ("daha az", 15 dk) -> 1 (ayni ceza).
            if (prefs.getInt("stopPref", 0) == 2) e.putInt("stopPref", 0)
            e.putBoolean("mig018", true).apply()
        }
        // 0.19: istasyona varis alt siniri %25 -> %10 (iklimlendirme artik tuketime ayrica ekleniyor).
        // Dengeli/Guvenli hazir ayarindaki kullanicilar yeni degere gecer; ozel ayar korunur.
        if (!prefs.getBoolean("mig019", false)) {
            val e = prefs.edit()
            val r = prefs.getFloat("reserve", 10f); val d = prefs.getFloat("reserveDest", 15f); val b = prefs.getFloat("bufferPct", 7f)
            val ms = prefs.getFloat("minStopMin", 0f)
            if (r == 25f && d == 15f && b == 7f && ms == 0f) e.putFloat("reserve", 10f)
            if (r == 30f && d == 20f && b == 10f && ms == 15f) e.putFloat("reserve", 20f)
            e.putBoolean("mig019", true).apply()
        }
        // 0.21: varsayilan "gerektigi kadar sarj" (en cok %80). Dengeli hazir ayarindakiler gecer; ozel ayar korunur.
        if (!prefs.getBoolean("mig021", false)) {
            val e = prefs.edit()
            val r = prefs.getFloat("reserve", 10f); val d = prefs.getFloat("reserveDest", 15f); val b = prefs.getFloat("bufferPct", 7f)
            val ms = prefs.getFloat("minStopMin", 0f); val bk = prefs.getBoolean("requireBackup", true)
            if (r == 10f && d == 15f && b == 7f && ms == 0f && bk) e.putBoolean("chargeToMax", false)
            e.putBoolean("mig021", true).apply()
        }
        // 0.31: yol tarifi artik hep uygulama icinde; ayar yalniz sesli komutlar ve varsayilani acik
        // 0.34: ornek rota (Ankara → Avsallar) hic degistirilmemisse temizlenir; ekranda "Nereden? / Nereye?" gorunur
        if (!prefs.getBoolean("mig034", false)) {
            val e = prefs.edit().putBoolean("mig034", true)
            val d = Place.fromJsonOrNull(prefs.getString("destination", null) ?: DefaultTrip.destination.toJson().toString())
            // Ilk kurulumda (hedef hic yazilmamis) bir sey yazilmaz: "origin" anahtari profil kurulumu algisini bozuyordu
            if (prefs.contains("destination") && (d != null && Math.abs(d.lat - DefaultTrip.destination.lat) < 1e-4 && Math.abs(d.lon - DefaultTrip.destination.lon) < 1e-4)) {
                e.putString("origin", "").putString("destination", "").putString("vias", "[]")
            }
            e.apply()
        }
        // 0.37: varsayilan yeniden "her durakta %80'e kadar sarj". Dengeli hazir ayarindakiler gecer; ozel ayar korunur.
        if (!prefs.getBoolean("mig037", false)) {
            val e = prefs.edit().putBoolean("mig037", true)
            val r = prefs.getFloat("reserve", 10f); val d = prefs.getFloat("reserveDest", 15f); val b = prefs.getFloat("bufferPct", 7f)
            val ms = prefs.getFloat("minStopMin", 0f); val bk = prefs.getBoolean("requireBackup", true)
            if (r == 10f && d == 15f && b == 7f && ms == 0f && bk) e.putBoolean("chargeToMax", true)
            e.apply()
        }
        if (!prefs.getBoolean("mig031", false)) prefs.edit().putBoolean("voiceGuidance", true).putBoolean("mig031", true).apply()
        AppData.custom = AppData.customFromJson(prefs.getString("customVehicle", ""))
    }

    // ---- kalici: profil ----
    var userName: String by stringPref("userName", "")
    var vehicleId: String by stringPref("vehicleId", "hyundai-ioniq5-84-rwd")
    var vehicleYear: Int by intPref("vehicleYear", 0)
    /** Ilk acilis profil kurulumu tamamlandi mi. Eski surumden gelen kullanicida profil/rota izi varsa tamam sayilir. */
    var onboarded: Boolean by boolPref(
        "onboarded",
        // Eski surumden gelen ve uygulamayi kullanmis kullanici: arac secilmis ya da ad/rota girilmis (bos degerler sayilmaz)
        prefs.contains("vehicleId") || !prefs.getString("userName", "").isNullOrBlank() ||
            !prefs.getString("origin", "").isNullOrBlank() || !prefs.getString("destination", "").isNullOrBlank()
    )

    // ---- kalici: yolculuk ----
    var originGps: Boolean by boolPref("originGps", false)
    // Yeni kurulumda bos: ekranda "Nereden? / Nereye?" yazar (ornek rota yok)
    private var originJson: String by stringPref("origin", "")
    private var destJson: String by stringPref("destination", "")
    private var viasJson: String by stringPref("vias", "[]")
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
    /** 0.63: ilk acilis tanitimi goruldu mu (yalniz profili olmayan yeni kullaniciya gosterilir). */
    var introSeen: Boolean by boolPref("introSeen", false)
    /** 0.63: Android Auto'dan arac verisi (kullanici izniyle). Pil/menzil varsayilan acik (izin yine sorulur), hiz/km kapali. */
    var carEnergy: Boolean by boolPref("carEnergy", true)
    var carSpeed: Boolean by boolPref("carSpeed", false)
    /** 0.62: son plan sonucunun zamani (ms). Android sureci kapatirsa acilista plan sessizce yeniden kurulur. */
    var planAt: String by stringPref("planAt", "")
    /** 0 = sistem, 1 = acik, 2 = koyu */
    var themeMode: Int by intPref("themeMode", 0)
    // ---- kalici: surus profili ve rota tercihleri (0.15) ----
    /** Tuketim duzeltmesi (%): arac katalogdakinden fazla/az harcıyorsa. */
    var consumptionAdjust: Float by floatPref("consumptionAdjust", 0f)
    /** Goreli hiz (%): 100 = yol hiz duzeyi; 90 = daha sakin surus. */
    var relSpeed: Float by floatPref("relSpeed", 100f)
    /** Azami seyir hizi (km/h). */
    var maxSpeed: Float by floatPref("maxSpeed", 130f)
    /** 0 = en az durak (varsayilan), 1 = dengeli, 2 = en kisa sure */
    var stopPref: Int by intPref("stopPref", 0)
    /** Bir sitede en az DC soket. */
    var minSockets: Int by intPref("minSockets", 1)
    var avoidHighways: Boolean by boolPref("avoidHighways", false)
    var avoidFerries: Boolean by boolPref("avoidFerries", false)
    /** Plan cikmazsa daha dusuk hizla yeniden dene. */
    var allowSlow: Boolean by boolPref("allowSlow", true)
    /** 0 = otomatik (tahmin), 1 = mevsimsel ortalama, 2 = elle */
    var weatherMode: Int by intPref("weatherMode", 0)
    var manualTemp: Float by floatPref("manualTemp", 10f)
    private var preferredOpsJson: String by stringPref("preferredOps", "[]")
    private var excludedOpsJson: String by stringPref("excludedOps", "[]")
    private fun readSet(j: String): Set<String> = try {
        val a = org.json.JSONArray(j); (0 until a.length()).map { a.getString(it) }.toSet()
    } catch (e: Exception) { emptySet() }
    var preferredOps: Set<String>
        get() = readSet(preferredOpsJson)
        set(v) { preferredOpsJson = org.json.JSONArray(v.toList()).toString() }
    var excludedOps: Set<String>
        get() = readSet(excludedOpsJson)
        set(v) { excludedOpsJson = org.json.JSONArray(v.toList()).toString() }
    /** Istasyon bul ekraninda secili isletmeciler (bos = hepsi); coklu secim, kalici. */
    private var finderOpsJson: String by stringPref("finderOps", "[]")
    var finderOps: Set<String>
        get() = readSet(finderOpsJson)
        set(v) { finderOpsJson = org.json.JSONArray(v.toList()).toString() }
    private var customVehicleJson: String by stringPref("customVehicle", "")
    fun setCustomVehicle(name: String, kwh: Double, wh: Double, dc: Double) {
        val o = org.json.JSONObject().put("name", name).put("kwh", kwh).put("wh", wh).put("dc", dc)
        customVehicleJson = o.toString()
        AppData.custom = AppData.customFromJson(customVehicleJson)
        vehicleId = AppData.CUSTOM_ID
    }
    fun customVehicleData(): org.json.JSONObject? = try { if (customVehicleJson.isBlank()) null else org.json.JSONObject(customVehicleJson) } catch (e: Exception) { null }

    /** Guvenlik hazir ayari: 0 guvenli, 1 dengeli, 2 hizli. Mola zorunlulugu acmaz. */
    fun applyPreset(i: Int) {
        when (i) {
            0 -> { reserve = 20f; reserveDest = 20f; bufferPct = 10f; requireBackup = true; minStopMin = 15f; chargeToMax = true }
            1 -> { reserve = 10f; reserveDest = 15f; bufferPct = 7f; requireBackup = true; minStopMin = 0f; chargeToMax = true }
            else -> { reserve = 10f; reserveDest = 10f; bufferPct = 5f; requireBackup = false; minStopMin = 0f; chargeToMax = false }
        }
    }
    /** Ayarlarin hangi hazir ayara uydugu; -1 = ozel. */
    fun currentPreset(): Int = when {
        reserve == 20f && reserveDest == 20f && bufferPct == 10f && requireBackup && minStopMin == 15f && chargeToMax -> 0
        reserve == 10f && reserveDest == 15f && bufferPct == 7f && requireBackup && minStopMin == 0f && chargeToMax -> 1
        reserve == 10f && reserveDest == 10f && bufferPct == 5f && !requireBackup && minStopMin == 0f && !chargeToMax -> 2
        else -> -1
    }

    // ---- varis noktasinda hizli sarj az: bu yolculuk icin varis sarji onerisi ----
    /** Hedef anahtari (koordinat); oneri yalnizca o hedef icin gecerli. */
    private fun destKey(): String? = destination?.let { String.format(java.util.Locale.ROOT, "%.4f,%.4f", it.lat, it.lon) }
    /** (hedef anahtari, uygulanan varis %) — oturumluk. */
    var destReserveOverride by mutableStateOf<Pair<String, Float>?>(null)
    /** Bu hedef icin oneri soruldu mu (Uygula ya da Boyle kalsin). */
    private var destAskedKey: String? = null
    fun effectiveReserveDest(): Float {
        val o = destReserveOverride
        return if (o != null && o.first == destKey()) maxOf(reserveDest, o.second) else reserveDest
    }
    /** Soru gerekiyorsa oneri; bu hedef icin zaten sorulduysa ya da gerek yoksa null. */
    fun destinationSuggestion(): tr.evrota.engine.DestinationCheck.Suggestion? {
        val d = destination ?: return null
        val key = destKey()
        if (key == destAskedKey) return null
        val temp = forecastTempC ?: season.defaultTempC
        val wh = tr.evrota.engine.EnergyModel.whPerKm(planVehicle, temp, climate(), 80.0, 55.0)
        return try {
            tr.evrota.engine.DestinationCheck.check(d.lat, d.lon, stations, wh, planVehicle.usableKwh, bufferPct.toDouble(),
                reserve.toDouble(), reserveDest.toDouble(), requireBackup)
        } catch (e: Exception) { null }
    }
    fun answerDestinationSuggestion(apply: Boolean, pct: Double) {
        val key = destKey() ?: return
        destAskedKey = key
        destReserveOverride = if (apply) key to pct.toFloat() else null
        result = null
    }

    /** Zorunlu sarj duraklari: (istasyon id, gorunen ad). */
    var forcedStations by mutableStateOf<List<Pair<String, String>>>(emptyList())

    // ---- surus gunlugu: olculen tuketim ----
    data class DriveLog(val time: Long, val name: String, val km: Double, val ratio: Double, val adjustAt: Double, val vehicleId: String)
    private var driveLogJson: String by stringPref("driveLog", "[]")
    val driveLogs: List<DriveLog>
        get() = try {
            val a = org.json.JSONArray(driveLogJson)
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                DriveLog(it.getLong("t"), it.optString("n"), it.getDouble("km"), it.getDouble("r"), it.optDouble("adj", 0.0), it.optString("v"))
            }
        } catch (e: Exception) { emptyList() }
    fun addDriveLog(l: DriveLog) {
        val list = (listOf(l) + driveLogs).take(30)
        driveLogJson = org.json.JSONArray(list.map {
            org.json.JSONObject().put("t", it.time).put("n", it.name).put("km", it.km).put("r", it.ratio).put("adj", it.adjustAt).put("v", it.vehicleId)
        }).toString()
    }
    fun clearDriveLogs() { driveLogJson = "[]" }
    /** Bu aracin son olcumlerinden onerilen tuketim duzeltmesi (en az 100 km olcum); yoksa null. */
    fun suggestedAdjust(): Double? {
        val l = driveLogs.filter { it.vehicleId == vehicleId }.take(5)
        val km = l.sumOf { it.km }
        if (km < 100) return null
        return Math.round(l.sumOf { tr.evrota.engine.Calibrator.suggestedAdjustPct(it.adjustAt, it.ratio) * it.km } / km).toDouble()
    }

    fun siteFilter(): tr.evrota.engine.Site.Filter = tr.evrota.engine.Site.Filter().also { f ->
        f.keepStationIds = forcedStations.map { it.first }.toMutableSet()
        f.minSockets = minSockets
        f.excludeOperators = excludedOps.map { tr.evrota.engine.Prices.norm(it) }.toMutableSet()
    }

    // ---- kalici: oncelik, serbest surus, anonslar ----
    /** 0 = en hizli, 1 = dengeli, 2 = en ucuz */
    var planPriority: Int by intPref("planPriority", 1)
    /** Serbest surus: durak planlanmaz, istasyonlar yolda secilir. */
    var freeMode: Boolean by boolPref("freeMode", false)
    /** Serbest surus duzenli anons araligi (km); 0 = kapali. */
    var announceKm: Int by intPref("announceKm", 0)
    /** Planli yolculukta "daha iyi istasyon" onerileri. */
    var offerAlerts: Boolean by boolPref("offerAlerts", true)
    /** Adim adim sesli yol tarifi (deneme). Kapaliyken yol tarifi icin Google Haritalar vb. kullanilir. */
    var voiceGuidance: Boolean by boolPref("voiceGuidance", true)
    /** Ses motoru sorunu (dil paketi yok / motor yok): acilir pencere. Oturumluk. */
    var ttsProblem by mutableStateOf<TtsCheck.Problem?>(null)
    /** Kullanici "Daha sonra" dedi: bu oturumda tekrar gosterilmez (one donuste sorun surerse de). */
    var ttsDismissed by mutableStateOf(false)
    /** Haritada arac simgesi: 0 mavi ok, 1 sari ok, 2 yaris arabasi, 3 otomobil (renk: carIconColor, CAR_COLORS sirasi). */
    var carIconStyle: Int by intPref("carIconStyle", 0)
    var carIconColor: Int by intPref("carIconColor", 0)
    /** Navigasyonda harita gidis yonu yukarida (false: kuzey yukarida). */
    var mapHeadingUp: Boolean by boolPref("mapHeadingUp", true)
    /** Yatay ekranda sagdaki liste sabit mi (false: gizli, "«" ile gecici acilir). */
    var sidePanelPinned: Boolean by boolPref("sidePanelPinned", true)
    /** 0.61: sarj kampanyalari (repodan; yoksa gomulu). */
    var campaigns by mutableStateOf<tr.evrota.engine.Campaigns?>(null)
    /** 0.59: haritada (telefon ve Android Auto) yesiller disindaki istasyonlar da gosterilsin mi. Varsayilan sade. */
    var mapShowAll: Boolean by boolPref("mapShowAll", false)
    /** 0.59: dikey ekranda haritanin altindaki liste gizli mi. */
    var portraitListHidden: Boolean by boolPref("portraitListHidden", false)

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
    fun settingsSignature(): String = listOf(breaksOn, breakMin, minStopMin, reserve, effectiveReserveDest(), maxCharge, chargeToMax, bufferPct,
        climateCabin, seatHeaters, steeringHeater, heatPump, busyAware,
        requireBackup, batteryHealth, avoidTolls, planPriority, consumptionAdjust, relSpeed, maxSpeed, stopPref, minSockets,
        avoidHighways, avoidFerries, allowSlow, weatherMode, manualTemp, preferredOpsJson, excludedOpsJson).joinToString("|")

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
    var reserve: Float by floatPref("reserve", 10f)
    var reserveDest: Float by floatPref("reserveDest", 15f)
    var maxCharge: Float by floatPref("maxCharge", 80f)
    /** Her durakta ust sinira (%80) kadar sarj; kapaliysa sure acisindan en iyi miktar. */
    var chargeToMax: Boolean by boolPref("chargeToMax", true)

    // ---- kalici: konfor (klima ve isitma) ----
    /** 0 kapali, 1 eko, 2 normal */
    var climateCabin: Int by intPref("climateCabin", 2)
    var seatHeaters: Int by intPref("seatHeaters", 1)
    var steeringHeater: Boolean by boolPref("steeringHeater", false)
    /** 0 bilinmiyor, 1 var, 2 yok */
    var heatPump: Int by intPref("heatPump", 0)
    /** Yogunluk tahmini (bayram/tatil/saat) planlamaya katilsin. */
    var busyAware: Boolean by boolPref("busyAware", true)

    fun climate(): tr.evrota.engine.EnergyModel.Climate = tr.evrota.engine.EnergyModel.Climate().also {
        it.cabin = climateCabin; it.seatHeaters = seatHeaters; it.steeringHeater = steeringHeater; it.heatPump = heatPump
    }

    // ---- kullanici bildirimleri (soket durumu) ----
    val crowd: CrowdStore by lazy { CrowdStore(prefs) }
    var breaksOn: Boolean by boolPref("breaksOn", false)
    var breakMin: Float by floatPref("breakMin", 120f)
    var minStopMin: Float by floatPref("minStopMin", 0f)
    var requireBackup: Boolean by boolPref("requireBackup", true)
    var bufferPct: Float by floatPref("bufferPct", 7f)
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
    /** Plan haritasinda odaklanilacak nokta (Istasyonlar listesinden secilen); kullanilinca null. */
    var mapFocus by mutableStateOf<DoubleArray?>(null)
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
        p.reserveAtDestinationPct = effectiveReserveDest().toDouble()
        p.maxChargePct = maxCharge.toDouble()
        p.chargeToMax = chargeToMax
        p.climate = climate()
        p.busyAware = busyAware
        p.reportWaitMin = crowd.waitByStation(System.currentTimeMillis()).toMutableMap()
        p.maxDriveMin = if (breaksOn) breakMin.toDouble() else 0.0
        p.minStopMin = minStopMin.toDouble()
        p.requireBackup = requireBackup
        p.consumptionBufferPct = maxOf(bufferPct.toDouble(), effectiveBufferPct ?: 0.0)
        routeAvgSpeedKmh?.let { p.avgSpeedKmh = it }
        // Surus profili: goreli hiz ortalama hizi ve otoyol seyrini olcekler; azami hiz sinirlar
        val rel = relSpeed / 100.0
        p.avgSpeedKmh = minOf(p.avgSpeedKmh * rel, maxSpeed * 0.85)
        p.cruiseKmh = minOf(110.0 * rel, maxSpeed.toDouble())
        p.consumptionAdjustPct = consumptionAdjust.toDouble()
        p.extraStopPenaltyMin = when (stopPref) { 1 -> 15.0; 2 -> 0.0; else -> 60.0 }
        p.preferredOperators = preferredOps.map { tr.evrota.engine.Prices.norm(it) }.toMutableSet()
        p.forcedStationIds = forcedStations.map { it.first }.toMutableSet()
        p.departureEpochMs = departureMs ?: System.currentTimeMillis()
        p.tempOverrideC = when (weatherMode) { 1 -> null; 2 -> manualTemp.toDouble(); else -> forecastTempC }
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
