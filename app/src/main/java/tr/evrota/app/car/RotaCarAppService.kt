package tr.evrota.app.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarLocation
import androidx.car.app.model.ItemList
import androidx.car.app.model.Metadata
import androidx.car.app.model.Place
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.model.PlaceMarker
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import tr.evrota.app.AppData
import tr.evrota.app.Journey
import tr.evrota.app.StationRepository
import tr.evrota.app.TR
import tr.evrota.app.prettyName
import tr.evrota.engine.FreeDrive
import tr.evrota.engine.Geo
import tr.evrota.engine.Station

/**
 * Android Auto: arac ekraninda harita (host cizer) + yakin sarj istasyonlari listesi.
 * Kaynak: serbest surus acikken telefondaki canli liste; planli yolculukta kalan duraklar;
 * yolculuk yoksa aracin konumuna en yakin DC istasyonlar. Arac ilerledikce liste ve mesafeler yenilenir.
 * Yol tarifi icin secilen istasyon aracin varsayilan navigasyonuna (Google Haritalar) gonderilir.
 */
class RotaCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        // Test (debug) surumu: tum Android Auto surumlerine izin. Play'e cikarken izinli host listesine gecilecek.
        HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = StationsScreen(carContext)
    }
}

/** Arac ekranindaki bir satir. */
private data class CarItem(
    val name: String, val lat: Double, val lon: Double, val distKm: Double, val approx: Boolean,
    val kw: Double, val sockets: Int, val extra: String?, val color: CarColor, val count: Int = 1
)

class StationsScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {
    private val main = Handler(Looper.getMainLooper())
    private val lm = carContext.getSystemService(LocationManager::class.java)
    @Volatile private var stations: List<Station> = emptyList()
    private var loc: Location? = null
    private var lastSig = ""
    private var title = "Yakın şarj istasyonları"
    private var items: List<CarItem> = emptyList()
    private var started = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            if (l.provider == LocationManager.NETWORK_PROVIDER && loc?.provider == LocationManager.GPS_PROVIDER &&
                l.time - (loc?.time ?: 0) < 15_000) return
            loc = l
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
        val n = limit()
        val (t, list) = when {
            Journey.freeActive -> {
                val soc = Journey.freeSoc
                ("Serbest sürüş" + (soc?.let { String.format(TR, " · tahmini %%%.0f", it) } ?: "")) to
                    Journey.freeAhead.take(n).map { a -> fromAhead(a) }
            }
            Journey.active && Journey.planResult != null -> {
                val r = Journey.planResult!!
                val now = Journey.currentKm
                val rest = r.stops.filter { now == null || Journey.planOffsetKm + it.routeKm > now - 0.3 }
                "Planlı duraklar" to rest.take(n).map { s ->
                    val d = if (now != null) Journey.planOffsetKm + s.routeKm - now else s.routeKm
                    CarItem(prettyName(s.site.name), s.site.lat, s.site.lon, maxOf(0.0, d), false, s.site.maxKw(), s.site.dcSockets(),
                        String.format(TR, "varış %%%.0f → %%%.0f", s.arriveSocPct, s.departSocPct), CarColor.GREEN, s.site.stations.size)
                }
            }
            else -> {
                val l = loc
                "Yakın şarj istasyonları" to if (l == null) emptyList() else nearby(l.latitude, l.longitude, n)
            }
        }
        val sig = t + "|" + list.joinToString(";") { it.name + String.format(TR, "%.1f", it.distKm) }
        if (sig != lastSig) {
            lastSig = sig; title = t; items = list
            invalidate()
        }
    }

    private fun fromAhead(a: FreeDrive.Ahead): CarItem {
        val s = a.site
        val color = when { !a.reachable -> CarColor.DEFAULT; a.lastSafe -> CarColor.YELLOW; else -> CarColor.GREEN }
        val extra = (if (a.reachable) String.format(TR, "varış %%%.0f", a.arriveSocPct) else "şarj yetmez") +
            (if (a.lastSafe) " · menzildeki son istasyon" else "")
        return CarItem(prettyName(s.name), s.lat, s.lon, a.distKm, a.approx, s.maxKw(), s.dcSockets(), extra, color, s.stations.size)
    }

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
                best.kw, g.sumOf { it.sockets }, price?.let { String.format(TR, "%.2f TL/kWh", it) }, CarColor.GREEN, g.size)
        }.sortedBy { it.distKm }.take(n)
    }

    private fun navigate(it: CarItem) {
        try {
            carContext.startCarApp(Intent(CarContext.ACTION_NAVIGATE).setData(Uri.parse("geo:0,0?q=${it.lat},${it.lon}")))
        } catch (e: Exception) {
            CarToast.makeText(carContext, "Navigasyon açılamadı", CarToast.LENGTH_SHORT).show()
        }
    }

    override fun onGetTemplate(): Template {
        val b = PlaceListMapTemplate.Builder().setTitle(title).setHeaderAction(Action.APP_ICON)
        if (hasLocation()) b.setCurrentLocationEnabled(true)
        if (Journey.freeActive) b.setActionStrip(ActionStrip.Builder().addAction(
            Action.Builder().setTitle("Durum").setOnClickListener { Journey.say(carContext, Journey.freeStatus()) }.build()
        ).build())
        if (items.isEmpty() && stations.isEmpty()) return b.setLoading(true).build()
        val list = ItemList.Builder()
        list.setNoItemsMessage(when {
            !hasLocation() -> "Telefonda Rota2Go'yu açıp konum iznini ver."
            loc == null && !Journey.active -> "Konum bekleniyor…"
            else -> "Yakında hızlı şarj istasyonu görünmüyor."
        })
        items.forEach { it ->
            val dist = (if (it.approx) "≈" else "") + (if (it.distKm < 10) String.format(TR, "%.1f km", it.distKm) else String.format(TR, "%.0f km", it.distKm))
            val row = Row.Builder()
                .setTitle(it.name)
                .addText(String.format(TR, "%s · %.0f kW · %d soket", dist, it.kw, it.sockets) + if (it.count > 1) " · ${it.count} istasyon" else "")
                .setMetadata(Metadata.Builder().setPlace(
                    Place.Builder(CarLocation.create(it.lat, it.lon))
                        .setMarker(PlaceMarker.Builder().setColor(it.color).also { m -> if (it.count > 1) m.setLabel("${it.count}") }.build())
                        .build()
                ).build())
                .setOnClickListener { navigate(it) }
            it.extra?.let { e -> row.addText(e) }
            list.addItem(row.build())
        }
        return b.setItemList(list.build()).build()
    }
}
