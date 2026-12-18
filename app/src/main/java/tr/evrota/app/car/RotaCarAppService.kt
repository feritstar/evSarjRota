package tr.evrota.app.car

import tr.evrota.app.AppState
import tr.evrota.app.opName
import tr.evrota.app.CorridorCache
import tr.evrota.app.corridorPinsFrom
import tr.evrota.app.corridorPins
import tr.evrota.app.keepOnMap
import tr.evrota.app.aheadColor
import tr.evrota.app.MapPin
import tr.evrota.app.PIN_OFF
import tr.evrota.app.PIN_OPPOSITE
import tr.evrota.app.PIN_SHORT
import tr.evrota.app.PIN_SAFE
import tr.evrota.app.PIN_SAME
import tr.evrota.app.L
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.navigation.model.PlaceListNavigationTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import tr.evrota.app.AppData
import tr.evrota.app.Journey
import tr.evrota.app.Nav
import tr.evrota.app.StationRepository
import tr.evrota.app.TR
import tr.evrota.app.prettyName
import tr.evrota.engine.FreeDrive
import tr.evrota.engine.Geo
import tr.evrota.engine.Station

/**
 * Android Auto (navigasyon kategorisi): haritayi kendimiz cizeriz (CarMapRenderer), yaninda yakin sarj istasyonlari listesi.
 * Telefonda adim adim yol tarifi aciksa navigasyon ekrani (NavScreen) acilir: manevra karti, kalan yol/sure.
 * Kaynak: serbest surus acikken telefondaki canli liste; planli yolculukta kalan duraklar;
 * yolculuk yoksa aracin konumuna en yakin DC istasyonlar. Arac ilerledikce liste ve mesafeler yenilenir.
 * Yol tarifi icin secilen istasyon aracin varsayilan navigasyonuna (Google Haritalar) gonderilir.
 */
class RotaCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        // Test (debug) surumu: tum Android Auto surumlerine izin. Play'e cikarken izinli host listesine gecilecek.
        HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            val renderer = CarMapRenderer(carContext)
            try { carContext.getCarService(AppManager::class.java).setSurfaceCallback(renderer) } catch (e: Exception) { }
            val root = StationsScreen(carContext, renderer)
            // 0.63: arac verisi (izin verilmisse hemen; eksik izin varsa bir kez sorulur)
            val hw = CarHardware(carContext)
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) { hw.stop() }
            })
            hw.start()
            val missing = if (carContext.carAppApiLevel >= 3) tr.evrota.app.CarData.missing(carContext, AppState.get(carContext)) else emptyList()
            if (missing.isNotEmpty() && !CarHardware.declinedThisSession) {
                carContext.getCarService(androidx.car.app.ScreenManager::class.java).push(root)
                return CarPermissionScreen(carContext, missing) { hw.start() }
            }
            return root
        }
    }
}

/** Arac ekranindaki bir satir. */
private data class CarItem(
    val name: String, val lat: Double, val lon: Double, val distKm: Double, val approx: Boolean,
    val kw: Double, val sockets: Int, val extra: String?, val color: CarColor, val count: Int = 1,
    /** Haritadaki isaret rengi (telefonla ayni anlam) ve istasyon noktasi */
    val pinColor: Int = PIN_SAME, val site: tr.evrota.engine.Site? = null
)

class StationsScreen(carContext: CarContext, private val renderer: CarMapRenderer) : Screen(carContext), DefaultLifecycleObserver {
    /** Kullanici navigasyon ekranindan listeye donduyse bir sure otomatik acma. */
    private var navDismissedMs = 0L
    private val main = Handler(Looper.getMainLooper())
    private val lm = carContext.getSystemService(LocationManager::class.java)
    @Volatile private var stations: List<Station> = emptyList()
    private var loc: Location? = null
    private var bearing = Double.NaN
    private var lastSig = ""
    private var title = L("Yakın şarj istasyonları")
    private var items: List<CarItem> = emptyList()
    private var started = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            if (l.provider == LocationManager.NETWORK_PROVIDER && loc?.provider == LocationManager.GPS_PROVIDER &&
                l.time - (loc?.time ?: 0) < 15_000) return
            loc = l
            if (l.hasBearing() && l.hasSpeed() && l.speed > 2) bearing = l.bearing.toDouble()
            if (!Journey.active || Journey.carLat == null) renderer.car = doubleArrayOf(l.latitude, l.longitude, bearing)
        }
        @Deprecated("Deprecated in Java") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    private val tick = object : Runnable {
        override fun run() {
            refresh()
            if (started) main.postDelayed(this, 3_000)
        }
    }

    init {
        lifecycle.addObserver(this)
        Thread {
            stations = (try { StationRepository.loadCached(carContext)?.stations } catch (e: Exception) { null } ?: AppData.stations)
                .filter { it.kw >= 50 }
            main.post { refresh() }
        }.start()
    }

    private fun hasLocation() = ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    override fun onStart(owner: LifecycleOwner) {
        started = true
        if (hasLocation()) try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 3_000L, 0f, listener, Looper.getMainLooper())
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10_000L, 0f, listener, Looper.getMainLooper())
            loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        } catch (e: Exception) { }
        main.post(tick)
    }

    override fun onStop(owner: LifecycleOwner) {
        started = false
        main.removeCallbacks(tick)
        try { lm.removeUpdates(listener) } catch (e: Exception) { }
    }

    private fun limit(): Int = try {
        carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST)
    } catch (e: Exception) { 6 }.coerceIn(1, 6)

    /** Verileri toplar; liste ya da mesafeler (0,1 km) degistiyse ekrani yeniler. */
    private fun refresh() {
        // Telefonda yol tarifi calisiyorsa navigasyon ekranina gec
        if (Nav.enabled && (Nav.banner != null || Nav.status != null) && screenManager.top === this &&
            System.currentTimeMillis() - navDismissedMs > 60_000) {
            screenManager.push(NavScreen(carContext, renderer) { navDismissedMs = System.currentTimeMillis() })
            return
        }
        val cl = Journey.carLat; val co = Journey.carLon
        if (Journey.active && cl != null && co != null) renderer.car = doubleArrayOf(cl, co, Journey.carBearing)
        val n = limit()
        val showAll = AppState.get(carContext).mapShowAll
        val safeIds = Journey.freeLastSafe?.stations?.map { it.id }?.toSet() ?: emptySet()
        val (t, list) = when {
            Journey.freeActive -> {
                val soc = Journey.freeSoc
                // Sade gorunumde liste de yalniz yesiller ve son guvenli (haritayla ayni)
                (L("Serbest sürüş") + (soc?.let { String.format(TR, L(" · tahmini %%%.0f"), it) } ?: "")) to
                    Journey.freeAhead.map { a -> fromAhead(a, safeIds) }.filter { showAll || it.pinColor == PIN_SAME || it.pinColor == PIN_SAFE }.take(n)
            }
            Journey.active && Journey.planResult != null -> {
                val r = Journey.planResult!!
                val now = Journey.currentKm
                val rest = r.stops.filter { now == null || Journey.planOffsetKm + it.routeKm > now - 0.3 }
                L("Planlı duraklar") to rest.take(n).map { s ->
                    val d = if (now != null) Journey.planOffsetKm + s.routeKm - now else s.routeKm
                    CarItem(prettyName(s.site.name), s.site.lat, s.site.lon, maxOf(0.0, d), false, s.site.maxKw(), s.site.dcSockets(),
                        String.format(TR, L("varış %%%.0f → %%%.0f"), s.arriveSocPct, s.departSocPct) + opsSide(s.site), CarColor.GREEN,
                        s.site.stations.size, PIN_SAME, s.site)
                }
            }
            else -> {
                val l = loc
                L("Yakın şarj istasyonları") to if (l == null) emptyList() else nearby(l.latitude, l.longitude, n)
            }
        }
        val sig = t + "|" + list.joinToString(";") { it.name + String.format(TR, "%.1f", it.distKm) }
        if (sig != lastSig) {
            lastSig = sig; title = t; items = list
            invalidate()
        }
        // Harita isaretleri telefondakiyle ayni (yolculukta koridor, yon renkleri, sade/tam); her yenilemede
        renderer.pins = carPins(list, showAll)
        renderer.requestRender()
    }

    private fun fromAhead(a: FreeDrive.Ahead, safeIds: Set<String>): CarItem {
        val s = a.site
        val pc = aheadColor(a, safeIds)
        val color = when (pc) {
            PIN_SHORT -> CarColor.DEFAULT
            PIN_SAFE -> CarColor.YELLOW
            PIN_OPPOSITE -> CarColor.createCustom(PIN_OPPOSITE, PIN_OPPOSITE)
            PIN_OFF -> CarColor.BLUE
            else -> CarColor.GREEN
        }
        val extra = (if (a.reachable) String.format(TR, L("varış %%%.0f"), a.arriveSocPct) else L("şarj yetmez")) +
            (if (pc == PIN_SAFE) L(" · menzildeki son istasyon") else "") + opsSide(s)
        return CarItem(prettyName(s.name), s.lat, s.lon, a.distKm, a.approx, s.maxKw(), s.dcSockets(), extra, color, s.stations.size, pc, s)
    }

    /** " · yönünde · ZES, Trugo": gidis yonu ve isletmeciler (satirin ikinci yazisi). */
    private fun opsSide(s: tr.evrota.engine.Site): String {
        val side = when (s.side()) { tr.evrota.engine.Site.Side.SAME -> L("yönünde"); tr.evrota.engine.Site.Side.OPPOSITE -> L("karşı yön"); else -> null }
        val ops = s.stations.map { opName(it.operator) }.distinct().take(2).joinToString(", ")
        return listOfNotNull(side, ops.ifBlank { null }).joinToString(" · ", prefix = " · ")
    }

    /** Arac haritasi: yolculukta telefondaki isaretler; yolculuk yokken listedeki yakin istasyonlar. */
    private fun carPins(list: List<CarItem>, showAll: Boolean): List<MapPin> =
        if (Journey.active) journeyPins(carContext, showAll)
        else list.map { MapPin(it.lat, it.lon, it.count, PIN_SAME, it.name, it.distKm, it.kw, null) }

    /** Aracin konumuna en yakin DC istasyonlar; ayni noktadaki kayitlar birlestirilir. */
    private fun nearby(lat: Double, lon: Double, n: Int): List<CarItem> {
        val groups = LinkedHashMap<String, MutableList<Station>>()
        for (s in stations) {
            val d = Geo.distKm(lat, lon, s.lat, s.lon)
            if (d > 80) continue
            groups.getOrPut(String.format(java.util.Locale.ROOT, "%.3f,%.3f", s.lat, s.lon)) { mutableListOf() } += s
        }
        return groups.values.map { g ->
            val best = g.maxByOrNull { it.kw }!!
            val price = g.map { it.priceTlKwh }.filter { !it.isNaN() }.minOrNull()
            CarItem(prettyName(best.name), best.lat, best.lon, Geo.distKm(lat, lon, best.lat, best.lon) * FreeDrive.ROAD_FACTOR, true,
                best.kw, g.sumOf { it.sockets }, price?.let { String.format(TR, L("%.2f TL/kWh"), it) }, CarColor.GREEN, g.size)
        }.sortedBy { it.distKm }.take(n)
    }

    private fun navigate(it: CarItem) {
        // Yolculuk surerken: yol tarifi o istasyona; yolculuk yoksa sarj sorulup o istasyona serbest surus baslar
        if (Journey.active) Nav.detourTo(it.lat, it.lon)
        else screenManager.push(SocScreen(carContext, CarStarter.Goal.Station(it.lat, it.lon, it.name)))
    }

    private fun argb(c: CarColor): Int = when (c) {
        CarColor.YELLOW -> 0xFFE08A00.toInt()
        CarColor.DEFAULT -> 0xFF9E9E9E.toInt()
        else -> 0xFF2E9E6A.toInt()
    }

    override fun onGetTemplate(): Template {
        val list = ItemList.Builder()
        list.setNoItemsMessage(when {
            !hasLocation() -> L("Telefonda Rota2Go'yu açıp konum iznini ver.")
            loc == null && !Journey.active -> L("Konum bekleniyor…")
            else -> L("Yakında hızlı şarj istasyonu görünmüyor.")
        })
        items.forEach { it ->
            val dist = (if (it.approx) "≈" else "") + (if (it.distKm < 10) String.format(TR, L("%.1f km"), it.distKm) else String.format(TR, L("%.0f km"), it.distKm))
            val row = Row.Builder()
                .setTitle(it.name)
                .addText(String.format(TR, L("%s · %.0f kW · %d soket"), dist, it.kw, it.sockets) + if (it.count > 1) L(" · {0} istasyon", it.count) else "")
                .setOnClickListener { navigate(it) }
            it.extra?.let { e -> row.addText(e) }
            list.addItem(row.build())
        }
        // Android Auto kurali: sablon basina yalnizca BIR yazili dugme; digerleri yalnizca simge
        val strip = ActionStrip.Builder()
        var actions = 0
        var titled = false
        fun add(title: String, icon: String, onClick: () -> Unit) {
            val b = Action.Builder().setOnClickListener { onClick() }
            if (!titled) { b.setTitle(title); titled = true } else b.setIcon(CarMapRenderer.textIcon(carContext, icon))
            strip.addAction(b.build()); actions++
        }
        if (!Journey.active) add(L("Başlat"), "▶") { screenManager.push(StartScreen(carContext)) }
        // Listeyi gizle: yalnizca harita; yol tarifi varsa navigasyon gorunumu
        if (Nav.enabled) add(L("Yol tarifi »"), "»") {
            navDismissedMs = 0; screenManager.push(NavScreen(carContext, renderer) { navDismissedMs = System.currentTimeMillis() })
        } else add(L("Listeyi gizle »"), "»") { screenManager.push(MapOnlyScreen(carContext, renderer)) }
        if (Journey.freeActive) add(L("Durum"), "i") { Journey.say(carContext, Journey.freeStatus()) }
        // Sade / tam harita (telefondaki "Diğer istasyonları göster" ile ayni ayar)
        if (Journey.active) add(if (AppState.get(carContext).mapShowAll) L("Yalnız yeşiller") else L("Tüm istasyonlar"), "◐") {
            val st = AppState.get(carContext); st.mapShowAll = !st.mapShowAll; lastSig = ""; refresh(); invalidate()
        }
        val loading = items.isEmpty() && stations.isEmpty()
        val api = carContext.carAppApiLevel
        if (api >= 7) {
            val lt = ListTemplate.Builder().setTitle(title).setHeaderAction(Action.APP_ICON)
            if (loading) lt.setLoading(true) else lt.setSingleList(list.build())
            val b = MapWithContentTemplate.Builder().setContentTemplate(lt.build())
                .setMapController(MapController.Builder().setMapActionStrip(mapStrip(carContext, renderer)).build())
            if (actions > 0) b.setActionStrip(strip.build())
            return b.build()
        }
        val b = PlaceListNavigationTemplate.Builder().setTitle(title).setHeaderAction(Action.APP_ICON)
        if (actions > 0) b.setActionStrip(strip.build())
        if (api >= 4) b.setMapActionStrip(mapStrip(carContext, renderer))
        return if (loading) b.setLoading(true).build() else b.setItemList(list.build()).build()
    }
}

/** Harita dugmeleri: kaydirma, yakinlastir, uzaklastir, araca don. */
internal fun mapStrip(ctx: CarContext, r: CarMapRenderer): ActionStrip = ActionStrip.Builder()
    .addAction(Action.PAN)
    .addAction(Action.Builder().setIcon(CarMapRenderer.textIcon(ctx, "+")).setOnClickListener { r.zoomBy(1.0) }.build())
    .addAction(Action.Builder().setIcon(CarMapRenderer.textIcon(ctx, "−")).setOnClickListener { r.zoomBy(-1.0) }.build())
    .addAction(Action.Builder().setIcon(CarMapRenderer.textIcon(ctx, "◎")).setOnClickListener { r.recenter() }.build())
    .build()

/**
 * Yolculukta arac haritasinin isaretleri; telefondaki LiveDriveMap ile ayni kural (0.59): serbest surus koridor
 * istasyonlari yon renkleriyle, planli surus kalan duraklar (+ "tum istasyonlar" seciliyse koridor halkalari).
 * Istasyon listesi, navigasyon ve yalniz harita ekranlari ayni fonksiyonu kullanir.
 */
internal fun journeyPins(ctx: CarContext, showAll: Boolean = AppState.get(ctx).mapShowAll): List<MapPin> {
    if (Journey.freeActive) return (corridorPins(Journey.freeAlong, Journey.freeLastSafe) + tr.evrota.app.NavAlt.pins).filter { keepOnMap(it, showAll) }
    val r = Journey.planResult ?: return emptyList()
    val st = AppState.get(ctx)
    val now = Journey.currentKm
    val off = Journey.planOffsetKm
    val rest = r.stops.filter { now == null || off + it.routeKm > now - 0.3 }
    val stops = rest.map { s ->
        val d = if (now != null) off + s.routeKm - now else s.routeKm
        MapPin(s.site.lat, s.site.lon, s.site.stations.size, PIN_SAME, tr.evrota.app.prettyName(s.site.name), maxOf(0.0, d), s.site.maxKw(), null, site = s.site)
    }
    if (!showAll) return stops
    val stopIds = r.stops.flatMap { it.site.stations.map { x -> x.id } }.toSet()
    return stops + corridorPinsFrom(CorridorCache.of(Journey.ctxRoute ?: st.route, st.stations), now ?: off, stopIds)
}
