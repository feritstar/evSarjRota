package tr.evrota.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import tr.evrota.engine.FreeDrive
import tr.evrota.engine.Opportunity
import tr.evrota.engine.PlanParams
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Route
import tr.evrota.engine.Site
import tr.evrota.engine.Station
import tr.evrota.engine.Vehicle
import tr.evrota.engine.Replanner
import tr.evrota.engine.TripMonitor
import java.util.Locale

/**
 * Yolculuk modu durumu (surec ici tekil). Servis GPS ile doldurur; ekranlar okur.
 * Telefon aracin gercek sarjini bilmez: "beklenen sarj" planin o km icin tahminidir.
 */
object Journey {
    var active by mutableStateOf(false)
    var currentKm by mutableStateOf<Double?>(null)
    var nextName by mutableStateOf<String?>(null)
    var nextDistKm by mutableStateOf<Double?>(null)
    var nextExpectedSoc by mutableStateOf<Double?>(null)
    var offRoute by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var missed by mutableStateOf<Missed?>(null)
    var cruiseKmh by mutableDoubleStateOf(110.0)

    data class Missed(val index: Int, val name: String, val fullKm: Double, val lat: Double, val lon: Double,
                      val lateralKm: Double, val atKm: Double, val expectedSoc: Double?)

    // ---- serbest surus ----
    internal var free: FreeDrive? = null
    var freeActive by mutableStateOf(false)
    var freeSoc by mutableStateOf<Double?>(null)
    var freeRangeKm by mutableStateOf<Double?>(null)
    var freeDestOk by mutableStateOf(false)
    var freeAhead by mutableStateOf<List<FreeDrive.Ahead>>(emptyList())
    /** 0.55: rota koridorundaki tum istasyonlar (gecilenler haric) ve haritadaki renk icin son guvenli istasyon. */
    var freeAlong by mutableStateOf<List<FreeDrive.Ahead>>(emptyList())
    var freeLastSafe by mutableStateOf<Site?>(null)
    internal var freeCorridor: List<Site> = emptyList()
    /** Aracin son konumu (serbest surus haritasi icin). */
    var carLat by mutableStateOf<Double?>(null)
    var carLon by mutableStateOf<Double?>(null)
    /** Gidis yonu (derece, kuzey 0); bilinmiyorsa NaN. Haritadaki arac simgesi bununla doner. */
    var carBearing by mutableStateOf(Double.NaN)
    /** GPS hizi (km/h; yoksa NaN): hiza gore yakinlastirma ve hiz siniri uyarisi. */
    var carSpeedKmh by mutableStateOf(Double.NaN)
    /** Son konum guncellemesi (epoch ms); ekranda "x sn once". */
    var lastFixMs by mutableStateOf(0L)
    /** Istasyonda durdu: yeni sarj sorulacak. */
    var askSoc by mutableStateOf<String?>(null)
    /** Serbest surus: duzenli anons araligi (km). */
    var announceKm = 0.0

    // ---- sarj sorusu ve tuketim olcumu ----
    /** Duraktan ayrilinca / varista sorulan sarj: ad, km, tahmini gelis ve cikis (cikis NaN = yalnizca varis). */
    data class AskCharge(val name: String, val km: Double, val expArrive: Double, val expDepart: Double)
    var askCharge by mutableStateOf<AskCharge?>(null)
    private var refKm: Double? = null
    private var refSoc: Double? = null
    private var startSocForRef = 0.0
    private val segments = mutableListOf<tr.evrota.engine.Calibrator.Segment>()
    private var tripName = ""

    internal fun startLog(name: String, soc: Double) {
        segments.clear(); refKm = null; refSoc = null; startSocForRef = soc; tripName = name
    }

    /** Ilk konumda referans: girilen yola cikis sarji bu km'de. */
    internal fun anchor(km: Double) { if (refKm == null && !km.isNaN()) { refKm = km; refSoc = startSocForRef } }

    private fun observe(km: Double, soc: Double) {
        val rk = refKm; val rs = refSoc
        val route = ctxRoute; val v = ctxVehicle; val p = ctxParams
        if (rk != null && rs != null && route != null && v != null && p != null)
            tr.evrota.engine.Calibrator.segment(route, v, p, rk, rs, km, soc)?.let { segments += it }
    }

    /** Durakta: gelis ve cikis sarji girildi. */
    fun recordCharge(arrive: Double, depart: Double?) {
        val a = askCharge ?: return
        observe(a.km, arrive)
        if (depart != null && !depart.isNaN()) {
            refKm = a.km; refSoc = depart
            free?.let { it.confirmSoc(depart); refreshFree(it) }
            if (free == null && !a.expDepart.isNaN() && depart < a.expDepart - 5)
                message = L("Plandan düşük şarjla çıktın: ‘Yoldayım’dan planı güncelle")
        } else { refKm = null; refSoc = null }
        askCharge = null
    }

    /** Yolculuk sonu: olcum varsa gunluk kaydi. */
    fun finishLog(state: AppState) {
        if (segments.isEmpty()) return
        val r = tr.evrota.engine.Calibrator.ratio(segments)
        if (r.isNaN()) return
        state.addDriveLog(AppState.DriveLog(System.currentTimeMillis(), tripName, segments.sumOf { it.km() }, r,
            ctxParams?.consumptionAdjustPct ?: 0.0, state.vehicleId))
        segments.clear()
    }

    /** Yolculugu bitir: olcumu kaydet, servisi durdur. */
    fun end(context: Context, state: AppState) { finishLog(state); stop(context) }

    // ---- planli yolculukta daha iyi istasyon ----
    var offer by mutableStateOf<Opportunity.Offer?>(null)
    var offersOn = true
    internal val evaluated = HashSet<String>()

    // Kurtarma / oneri hesaplari icin plan baglami
    internal var ctxRoute: Route? = null
    internal var ctxStations: List<Station> = emptyList()
    internal var ctxExcluded: Set<String> = emptySet()
    internal var ctxVehicle: Vehicle? = null
    internal var ctxParams: PlanParams? = null
    internal var ctxFilter: Site.Filter = Site.Filter()
    internal var allSites: List<Site>? = null
    internal var plannedIds: Set<String> = emptySet()
    internal var planResult: PlanResult? = null
    internal var planOffsetKm = 0.0

    // ---- soket durumu bildirimi ----
    data class AskSocket(val site: Site, val arrivedAt: Long, val plannedChargeMin: Double)
    var askSocket by mutableStateOf<AskSocket?>(null)
    /** Sirada bekleme: sarja baslayinca bekleme suresi olculur. */
    data class Queue(val siteName: String, val ts: Long, val arrivedAt: Long, val plannedChargeMin: Double)
    var queue by mutableStateOf<Queue?>(null)
    /** TripMonitor hedef sirasina gore siteler ve planli sarj sureleri. */
    internal var targetSites: List<Site> = emptyList()
    internal var targetChargeMin: List<Double> = emptyList()
    private var crowdRef: CrowdStore? = null

    fun onSocketReport(state: AppState, a: AskSocket, kind: CrowdStore.Kind, ts: Long) {
        when (kind) {
            CrowdStore.Kind.QUEUE -> queue = Queue(a.site.name, ts, a.arrivedAt, a.plannedChargeMin)
            CrowdStore.Kind.BROKEN -> {
                a.site.stations.forEach { if (!state.excludedIds.contains(it.id)) state.excludedIds.add(it.id) }
                val b = planResult?.stops?.firstOrNull { it.site.id == a.site.id }?.backup
                message = L("Arızalı bildirildi") + (b?.let { L(". Yedek: {0}", prettyName(it.name)) } ?: "") + L(". ‘Yoldayım’dan planı güncelle")
            }
            CrowdStore.Kind.FREE -> {}
        }
    }

    /** Sirada bekleyen sarja basladi: bekleme suresi kaydedilir. */
    fun queueStarted(state: AppState) {
        val q = queue ?: return
        val w = maxOf(0.0, (System.currentTimeMillis() - q.arrivedAt) / 60000.0)
        state.crowd.setWait(q.ts, w)
        message = L("Bekleme kaydedildi: {0} dk", num(w))
        queue = null
    }

    private fun captureContext(state: AppState) {
        crowdRef = state.crowd
        ctxRoute = state.route
        ctxStations = state.stations
        ctxExcluded = state.excludedIds.toSet()
        ctxVehicle = state.planVehicle
        ctxParams = state.params().also { it.warmupAtStart = false }
        ctxFilter = state.siteFilter()
        allSites = null
        announceKm = state.announceKm.toDouble()
        offersOn = state.offerAlerts
    }

    internal var monitor: TripMonitor? = null
    private var result: PlanResult? = null
    private var planOffset = 0.0
    internal var lateral = emptyList<Double>()

    /** Etkin plani izlemeye al (yeni planda ya da kurtarma planinda yeniden cagrilir). */
    fun configure(state: AppState) {
        val r = state.result ?: return
        captureContext(state)
        free = null; freeActive = false
        offer = null
        evaluated.clear()
        plannedIds = r.stops.map { it.site.id }.toSet()
        planResult = r
        planOffsetKm = state.planOffsetKm
        val targets = r.stops.map { TripMonitor.Target(prettyName(it.site.name), state.planOffsetKm + it.routeKm, it.site.lat, it.site.lon) }
        monitor = TripMonitor(state.route, targets)
        targetSites = r.stops.map { it.site }
        targetChargeMin = r.stops.map { it.chargeMin }
        result = r
        planOffset = state.planOffsetKm
        lateral = r.stops.map { it.site.lateralKm }
        cruiseKmh = r.paramsUsed.cruiseKmh
        missed = null
        offRoute = false
        nextName = targets.firstOrNull()?.name
        nextDistKm = null
        nextExpectedSoc = r.stops.firstOrNull()?.arriveSocPct
        liveShift = 0.0; liveObsKm = Double.NaN; arriveCarSoc = null
        message = if (cruiseKmh < 110) L("Önerilen azami hız: {0} km/h", num(cruiseKmh)) else null
    }

    fun start(context: Context, state: AppState) {
        configure(state)
        startLog(state.lastTripPoints?.let { RouteRepository.tripName(it) } ?: L("Yolculuk"),
            if (state.planOffsetKm > 0) state.result?.paramsUsed?.startSocPct ?: state.startSoc.toDouble() else state.startSoc.toDouble())
        Nav.start(state)
        ContextCompat.startForegroundService(context, Intent(context, TripService::class.java))
        active = true
    }

    /** Serbest surus: durak planlanmaz; sarj tahmini, son guvenli istasyon uyarilari. */
    fun startFree(context: Context, state: AppState) {
        captureContext(state)
        monitor = null; result = null; offer = null; missed = null; askSoc = null
        val p = ctxParams!!
        val sites = Site.build(state.route, state.stations, state.siteFilter())
        allSites = sites
        free = FreeDrive(state.route, sites, ctxVehicle!!, p, state.startSoc.toDouble())
        freeRoute = state.route
        NavAlt.reset()
        freeCorridor = CorridorCache.of(state.route, state.stations)
        freeAlong = free!!.along(freeCorridor)
        freeLastSafe = free!!.lastSafe()
        startLog(state.lastTripPoints?.let { RouteRepository.tripName(it) } ?: L("Serbest sürüş"), state.startSoc.toDouble())
        freeActive = true
        Nav.start(state)
        freeSoc = state.startSoc.toDouble()
        syncKm = Double.NaN
        freeAhead = free!!.ahead(12)
        freeDestOk = free!!.destinationReachable()
        freeRangeKm = free!!.rangeKm()
        nextName = null; nextDistKm = null; message = null
        ContextCompat.startForegroundService(context, Intent(context, TripService::class.java))
        active = true
    }

    /** Surucu gercek sarji girdi (serbest surus). */
    fun confirmSoc(soc: Double) {
        val f = free ?: return
        // Elle girilen sarj: onceki referanstan bu yana olcum, sonra yeni referans
        f.km().takeIf { !it.isNaN() }?.let { k -> observe(k, soc); refKm = k; refSoc = soc }
        f.confirmSoc(soc)
        askSoc = null
        refreshFree(f)
    }

    private var syncKm = Double.NaN

    /** Aractan okunan sarj (0.63): serbest surus tahmini sessizce duzeltilir; 10 km'de bir tuketim olcumune de girer. */
    fun syncSoc(soc: Double) {
        val f = free ?: return
        val k = f.km()
        if (!k.isNaN() && (syncKm.isNaN() || k - syncKm >= 10)) { observe(k, soc); refKm = k; refSoc = soc; syncKm = k }
        f.syncSoc(soc)
        refreshFree(f)
    }

    /** Son gercek GPS konumu (ms); tunelde arac hiziyla tahmin icin. */
    @Volatile var lastGpsFixMs = 0L

    internal fun refreshFree(f: FreeDrive) {
        freeSoc = f.socNow()
        freeRangeKm = f.rangeKm()
        freeDestOk = f.destinationReachable()
        freeAhead = f.ahead(12)
        freeAlong = f.along(freeCorridor)
        freeLastSafe = f.lastSafe()
        currentKm = f.km().takeIf { !it.isNaN() }
        offRoute = f.isOffRoute()
        if (!f.carLat().isNaN()) { carLat = f.carLat(); carLon = f.carLon(); lastFixMs = System.currentTimeMillis() }
        // 0.66: yol tarifi baska yoldan gidiyorsa o yolun istasyonlari; surucu o yola gectiyse serbest surus o yola tasinir
        freeRoute?.let { fr ->
            NavAlt.update(f, fr, ctxStations, freeCorridor)
            val alt = NavAlt.route
            val la = carLat; val lo = carLon
            if (alt != null && f.isOffRoute() && la != null && lo != null && alt.project(la, lo).lateralKm < 0.3) rebaseFree(f, alt)
        }
    }

    /** Serbest surusun rotasi (yeniden temellendirmede yol tarifinin yolu olur). */
    internal var freeRoute by mutableStateOf<Route?>(null)

    /**
     * Surucu yol tarifinin sectigi farkli yola girdi: sarj tahmini, istasyonlar ve uyarilar o yola tasinir.
     * Sarj korunur; tuketim olcumu bu noktadan yeniden baslar (eski rotanin km'si gecersiz).
     */
    private fun rebaseFree(old: FreeDrive, r: Route) {
        val v = ctxVehicle ?: return
        val p = ctxParams ?: return
        val soc = old.socNow().takeIf { !it.isNaN() } ?: return
        val sites = Site.build(r, ctxStations, ctxFilter)
        allSites = sites
        val nf = FreeDrive(r, sites, v, p, soc)
        val corridor = NavAlt.corridorSites()
        free = nf
        freeRoute = r
        ctxRoute = r
        freeCorridor = corridor
        refKm = null; refSoc = null; syncKm = Double.NaN
        NavAlt.reset()
        freeAlong = emptyList()
        message = if (NavAlt.flat) L("Yol tarifinin yolundasın; rakım alınamadı, yokuşlarda şarj tahmini iyimser olabilir")
            else L("Yol tarifinin yolundasın: istasyonlar ve şarj tahmini bu yola göre")
    }

    /** Serbest surus durum cumlesi ("Soyle" dugmesi). */
    fun freeStatus(): String {
        val f = free ?: return ""
        val soc = num(f.socNow())
        if (f.destinationReachable()) return L("Tahmini şarj yüzde {0}. Şarjın varışa yetiyor.", soc)
        val next = freeAhead.firstOrNull { it.reachable && it.distKm > 0.5 }
        val ls = f.lastSafe()
        return buildString {
            append(L("Tahmini şarj yüzde {0}, menzil yaklaşık {1} kilometre.", soc, num(f.rangeKm())))
            next?.let { append(L(" En yakın istasyon {0} kilometre sonra: {1}, {2} kilovat.", num(it.distKm), prettyName(it.site.name), num(it.site.maxKw()))) }
            ls?.let { append(L(" Menzilindeki son istasyon {0} kilometre sonra: {1}.", num(it.routeKm - f.km().let { k -> if (k.isNaN()) 0.0 else k }), prettyName(it.name))) }
        }
    }

    /** Daha iyi istasyon onerisini kabul et: once o istasyonda sarj, sonra yeni plan. */
    fun acceptOffer(context: Context, state: AppState) {
        val o = offer ?: return
        val after = o.after
        state.result = after.result
        state.planRoute = after.route
        state.planOffsetKm = after.fromKm
        state.resultTab = 0
        val first = TripMonitor.Target(prettyName(o.site.name), o.siteKm, o.site.lat, o.site.lon)
        val rest = after.result.stops.map { TripMonitor.Target(prettyName(it.site.name), after.fromKm + it.routeKm, it.site.lat, it.site.lon) }
        monitor = TripMonitor(state.route, listOf(first) + rest)
        targetSites = listOf(o.site) + after.result.stops.map { it.site }
        targetChargeMin = listOf(o.chargeMin) + after.result.stops.map { it.chargeMin }
        result = after.result
        planOffset = after.fromKm
        planResult = after.result
        planOffsetKm = after.fromKm
        lateral = listOf(o.site.lateralKm) + after.result.stops.map { it.site.lateralKm }
        plannedIds = (listOf(o.site.id) + after.result.stops.map { it.site.id }).toSet()
        nextName = first.name
        message = L("Önce {0}: {1}'e şarj", first.name, pct(o.departSocPct))
        offer = null
        // Yol tarifi yeni duragi hedef listesinden kendisi alir (uygulama ici)
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, TripService::class.java))
        clear()
    }

    internal fun clear() {
        active = false; monitor = null; missed = null; currentKm = null; nextName = null; nextDistKm = null; message = null
        NavAlt.reset(); freeRoute = null
        free = null; freeActive = false; offer = null; askSoc = null; freeAhead = emptyList(); carLat = null; carLon = null; carBearing = Double.NaN; carSpeedKmh = Double.NaN
        Nav.stop()
        // askCharge ve olcum kesimleri bilerek korunur: varis sorusu servis kapandiktan sonra yanitlanabilir
    }

    /** Servis calisiyorsa sesli soyletir. */
    fun say(context: Context, text: String) {
        if (active) context.startService(Intent(context, TripService::class.java).putExtra(TripService.EXTRA_SAY, text))
    }

    /** Kacan duraga geri donuluyor: alarm tekrarlanmaz, varis yine algilanir. */
    fun rearm(index: Int) { if (index >= 0) monitor?.rearm(index); missed = null }

    // ---- 0.65: aractan okunan sarjla planli yolculuk ----
    /** Gercek sarj − plan tahmini (aractan okunan son degerde). Tahminler bu kadar kaydirilir. */
    @Volatile private var liveShift = 0.0
    private var liveObsKm = Double.NaN
    private var autoReplanMs = 0L
    @Volatile private var replanning = false
    private val replanExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val mainH = android.os.Handler(android.os.Looper.getMainLooper())
    /** Duraga varista aractan okunan sarj (cikista sorulmadan kaydedilir). */
    internal var arriveCarSoc: Double? = null

    /** Plan tahmini + aractan olculen sapma. */
    fun predictedAt(fullKm: Double): Double? = expectedAt(fullKm)?.plus(liveShift)

    /**
     * Aractan okunan sarj planli yolculukta: tahminler kaydirilir, tuketim olcumune girer.
     * Siradaki duraga (yoksa varisa) guvenli payin altinda varilacaksa kalan yol kendiliginden yeniden planlanir
     * ve sesle bildirilir (en fazla 10 dk'da bir). Plan yalniz guvenlik icin degisir; fazla sarj durak silmez.
     */
    fun syncPlanned(context: Context, state: AppState, soc: Double) {
        val m = monitor ?: return
        val k = m.km().takeIf { !it.isNaN() } ?: return
        val exp = expectedAt(k) ?: return
        liveShift = soc - exp
        if (liveObsKm.isNaN() || k - liveObsKm >= 10) { observe(k, soc); refKm = k; refSoc = soc; liveObsKm = k }
        val r = result ?: return
        val n = m.nextStop()
        val targetKm = if (n >= 0) m.stops()[n].km else planOffset + r.totalKm
        val arrive = predictedAt(targetKm) ?: return
        if (n >= 0) nextExpectedSoc = arrive
        val p = ctxParams ?: return
        val reserve = if (n >= 0) p.reserveAtStationPct else p.reserveAtDestinationPct
        if (arrive >= reserve) return
        val now = System.currentTimeMillis()
        if (replanning || now - autoReplanMs < 10 * 60_000) return
        val route = ctxRoute ?: return
        val v = ctxVehicle ?: return
        autoReplanMs = now; replanning = true
        val stations = ctxStations; val excluded = ctxExcluded; val filter = ctxFilter; val params = p.copy()
        val app = context.applicationContext
        replanExec.execute {
            val rp = runCatching { Replanner.planFrom(route, stations, excluded, v, params, k, soc, filter) }.getOrNull()
            mainH.post {
                replanning = false
                if (!active || monitor == null) return@post
                if (rp == null || !rp.result.feasible) {
                    message = L("Pil planı karşılamıyor: uygulamayı aç")
                    say(app, L("Dikkat. Araçtaki şarj plana yetmiyor ve yeni plan bulunamadı. Hızını düşür, uygulamayı aç."))
                    return@post
                }
                state.checkIns.add(CheckIn(k, exp, soc, null, now, L("Araçtan okunan şarjla otomatik güncellendi")))
                state.result = rp.result
                state.planRoute = rp.route
                state.planOffsetKm = k
                state.resultRouteSource = state.routeSource
                configure(state)
                message = L("Plan araçtan okunan şarjla güncellendi")
                val first = rp.result.stops.firstOrNull()
                say(app, if (first != null) L("Şarj beklenenden düşük. Plan güncellendi. Sıradaki şarj durağı: {0}.", prettyName(first.site.name))
                    else L("Şarj beklenenden düşük. Plan güncellendi."))
            }
        }
    }

    /** Duraktan cikis / varis: arac sarji okunuyorsa soru sorulmadan kaydedilir. true: kaydedildi. */
    internal fun autoRecordCharge(): Boolean {
        val a = askCharge ?: return false
        if (!CarData.socFresh()) return false
        val now = CarData.socPct
        if (a.expDepart.isNaN()) recordCharge(now, null)
        else recordCharge(arriveCarSoc ?: a.expArrive, now)
        arriveCarSoc = null
        if (message == L("Plandan düşük şarjla çıktın: ‘Yoldayım’dan planı güncelle")) message = null
        return true
    }

    /** Planin tam rota km'sindeki tahmini sarji. */
    fun expectedAt(fullKm: Double): Double? {
        val r = result ?: return null
        val k = fullKm - planOffset
        return if (r.feasible && k >= 0 && k <= r.totalKm) Replanner.predictedSocAt(r, k) else null
    }

    internal fun onEvents(m: TripMonitor, events: List<TripMonitor.Event>): List<String> {
        val say = mutableListOf<String>()
        currentKm = m.km().takeIf { !it.isNaN() }
        currentKm?.let { anchor(it) }
        offRoute = m.isOffRoute()
        val n = m.nextStop()
        if (n >= 0) {
            val t = m.stops()[n]
            nextName = t.name
            nextDistKm = currentKm?.let { t.km - it }
            nextExpectedSoc = predictedAt(t.km)
        } else { nextName = null; nextDistKm = null }
        for (e in events) {
            val t = if (e.stop >= 0) m.stops()[e.stop] else null
            val soc = t?.let { predictedAt(it.km) }?.let { L(", tahmini şarj yüzde {0}", num(it)) } ?: ""
            when (e.kind) {
                TripMonitor.Kind.APPROACH_FAR -> say += L("{0} kilometre sonra şarj durağı: {1}{2}.", num(e.distKm), t!!.name, soc)
                TripMonitor.Kind.APPROACH_NEAR -> say += L("{0} kilometre sonra şarj durağı: {1}. Sağ şeride geç.", num(e.distKm), t!!.name)
                TripMonitor.Kind.APPROACH_EXIT -> say += L("Şimdi şarj durağı için çık: {0}.", t!!.name)
                TripMonitor.Kind.ARRIVED -> {
                    message = L("{0}: durağa varıldı", t!!.name)
                    arriveCarSoc = if (CarData.socFresh()) CarData.socPct else null
                    say += L("Şarj durağına vardın. Soket durumunu uygulamadan bildirebilirsin.")
                    targetSites.getOrNull(e.stop)?.let { askSocket = AskSocket(it, System.currentTimeMillis(), targetChargeMin.getOrElse(e.stop) { 0.0 }) }
                }
                TripMonitor.Kind.MISSED -> {
                    val km = currentKm ?: t!!.km
                    missed = Missed(e.stop, t!!.name, t.km, t.lat, t.lon, lateral.getOrElse(e.stop) { 0.0 }, km,
                        if (CarData.socFresh()) CarData.socPct else predictedAt(km))
                    say += L("Dikkat! {0} şarj durağını geçtin. Uygulamayı aç, seçenekleri gösteriyorum.", t.name)
                }
                TripMonitor.Kind.OFF_ROUTE -> message = L("Rotanın dışındasın")
                TripMonitor.Kind.BACK_ON_ROUTE -> message = null
                TripMonitor.Kind.LEFT_STOP -> {
                    // Sirayi bildirip "sarja basladim" denmediyse bekleme: durakta kalis - planli sarj - ~5 dk
                    queue?.let { q ->
                        val dwell = (System.currentTimeMillis() - q.arrivedAt) / 60000.0
                        crowdRef?.setWait(q.ts, maxOf(0.0, dwell - q.plannedChargeMin - 5))
                        queue = null
                    }
                    askSocket = null
                    askCharge = AskCharge(t!!.name, t.km, expectedAt(t.km - 0.05) ?: Double.NaN, expectedAt(t.km + 0.05) ?: Double.NaN)
                    autoRecordCharge()
                }
                TripMonitor.Kind.DESTINATION -> {
                    say += L("Varış noktasına ulaştın. Yolculuk modu kapanıyor.")
                    m.km().takeIf { !it.isNaN() }?.let { askCharge = AskCharge(L("Varış"), it, expectedAt(it) ?: Double.NaN, Double.NaN); autoRecordCharge() }
                }
            }
        }
        return say
    }
}

/** Yolculuk modu: sabit bildirimli konum servisi, kademeli sesli uyari, durak kacirma alarmi. */
class TripService : Service(), LocationListener, TextToSpeech.OnInitListener {
    companion object {
        const val EXTRA_SAY = "say"
        const val EXTRA_OPEN_RECOVERY = "open_recovery"
        private const val CH_TRIP = "trip"
        private const val CH_ALERT = "trip_alert"
        private const val ID_ONGOING = 41
        private const val ID_ALERT = 42
        private const val ID_OFFER = 43
        private const val ID_ASK = 44
    }

    private lateinit var lm: LocationManager
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private val pending = mutableListOf<String>()
    private var fast: Boolean? = null
    private var lastText = ""
    private var focus: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_TRIP, L("Yolculuk modu"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, L("Durak uyarıları"), NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
        })
        tts = TextToSpeech(this, this)
        // Medya sesi kapaliysa sesli komut duyulmaz: yolculuk basinda uyar
        val am = getSystemService(AudioManager::class.java)
        val vol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        NavTrace.event("volume", "music=$vol/${am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} ringer=${am.ringerMode}")
        if (vol == 0) Journey.message = L("Medya sesi kapalı: sesli komutlar duyulmaz. Ses tuşuyla medya sesini aç.")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, ID_ONGOING, ongoing(if (Journey.free != null) L("Serbest sürüş") else L("Yolculuk modu açık"), L("GPS bekleniyor…")),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
        intent?.getStringExtra(EXTRA_SAY)?.let { speak(it) }
        if (fast == null) listen(false)
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun listen(f: Boolean) {
        if (fast == f) return
        fast = f
        lm.removeUpdates(this)
        try {
            // Duraga uzakken seyrek (pil), yakinda ve rota disinda sik
            // Serbest surus: liste ve harita canli guncellenir (en seyrek 5 sn)
            val slowMs = if (Journey.free != null) 5_000L else 15_000L
            // Adim adim yol tarifinde saniyede bir konum
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, if (Nav.enabled) 1_000L else if (f) 2_000L else slowMs, 0f, this, Looper.getMainLooper())
            // GPS yokken (tunel, kapali alan) ag konumu yedek olarak kullanilir
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10_000L, 0f, this, Looper.getMainLooper())
            // Yol tarifi icin hemen baslangic: son bilinen (2 dk icinde) konumla tarif istenir
            if (Nav.enabled) listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
                .filter { System.currentTimeMillis() - it.time < 120_000 }
                .maxByOrNull { it.time }?.let { Nav.onCoarseFix(it.latitude, it.longitude) }
        } catch (e: Exception) {
            Journey.message = L("Konum alınamıyor: izin ya da GPS kapalı")
        }
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(Looper.getMainLooper())
    @Volatile private var evaluating = false

    private var lastGpsMs = 0L

    override fun onLocationChanged(loc: Location) {
        if (loc.provider == LocationManager.GPS_PROVIDER) lastGpsMs = System.currentTimeMillis()
        else if (System.currentTimeMillis() - lastGpsMs < 15_000 || (loc.hasAccuracy() && loc.accuracy > 500)) return
        val speed = if (loc.hasSpeed()) loc.speed * 3.6 else Double.NaN
        if (loc.provider == LocationManager.GPS_PROVIDER) {
            Journey.carLat = loc.latitude; Journey.carLon = loc.longitude; Journey.lastFixMs = System.currentTimeMillis()
            Journey.lastGpsFixMs = System.currentTimeMillis()
            if (loc.hasBearing() && loc.hasSpeed() && loc.speed > 2) Journey.carBearing = loc.bearing.toDouble()
            Journey.carSpeedKmh = speed
        }
        // GPS yokken (15 sn) ag konumu: harita arac konumunu gosterir, yol tarifi seridi guncellenir (sessiz)
        if (loc.provider != LocationManager.GPS_PROVIDER) { Journey.carLat = loc.latitude; Journey.carLon = loc.longitude; Journey.lastFixMs = System.currentTimeMillis() }
        if (Nav.enabled && loc.provider != LocationManager.GPS_PROVIDER) Nav.onCoarseFix(loc.latitude, loc.longitude,
            if (loc.hasAccuracy()) loc.accuracy.toDouble() else Double.NaN)
        if (Nav.enabled && loc.provider == LocationManager.GPS_PROVIDER) {
            Nav.onFix(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy.toDouble() else Double.NaN, speed,
                if (loc.hasBearing() && loc.hasSpeed() && loc.speed > 2) loc.bearing.toDouble() else Double.NaN).forEach { speak(it) }
        }
        Journey.free?.let { onFree(it, loc, speed); return }
        val m = Journey.monitor ?: return
        val events = m.update(loc.latitude, loc.longitude, loc.time, speed)
        val lines = Journey.onEvents(m, events)
        lines.forEach { speak(it) }
        if (events.any { it.kind == TripMonitor.Kind.APPROACH_NEAR || it.kind == TripMonitor.Kind.APPROACH_EXIT }) vibrate(longArrayOf(0, 300))
        events.firstOrNull { it.kind == TripMonitor.Kind.MISSED }?.let { missedAlert() }
        events.firstOrNull { it.kind == TripMonitor.Kind.LEFT_STOP }?.let { e -> if (Journey.askCharge != null) askSocAlert(m.stops()[e.stop].name) }
        if (events.any { it.kind == TripMonitor.Kind.DESTINATION }) { finishTrip(); return }
        checkOffer(m)
        val d = Journey.nextDistKm
        listen(Nav.enabled || (d != null && d < 20) || Journey.offRoute || Journey.missed != null || Journey.offer != null)
        val title = Journey.nextName?.let { L("Sıradaki durak: {0}", it) } ?: L("Varış noktasına")
        val text = buildString {
            d?.let { append(String.format(TR, L("%.0f km"), maxOf(it, 0.0))) }
            Journey.nextExpectedSoc?.let { append(L(" · tahmini {0}", pct(it))) }
            Journey.message?.let { append(" · ${it}") }
        }
        updateOngoing(title, text)
    }

    private fun updateOngoing(title: String, text: String) {
        if (title + text != lastText) {
            lastText = title + text
            getSystemService(NotificationManager::class.java).notify(ID_ONGOING, ongoing(title, text))
        }
    }

    private fun finishTrip() {
        Journey.clear()
        main.postDelayed({ stopSelf() }, 8_000)
    }

    /** Serbest surus: tahmini sarj, karar anlarinda anons. */
    private fun onFree(f: FreeDrive, loc: Location, speed: Double) {
        val events = f.update(loc.latitude, loc.longitude, loc.time, speed, Journey.announceKm)
        Journey.refreshFree(f)
        f.km().takeIf { !it.isNaN() }?.let { Journey.anchor(it) }
        for (e in events) {
            val name = e.site?.let { prettyName(it.name) } ?: ""
            when (e.kind) {
                FreeDrive.Kind.DESTINATION_REACHABLE -> speak(L("Tahmini şarjın varışa yetiyor. Gerekmedikçe uyarı vermeyeceğim."))
                FreeDrive.Kind.COMFORT_ZONE -> speak(
                    if (e.site != null) L("Tahmini şarjın yüzde {0}. Önümüzdeki 60 kilometrede {1} uygun istasyon var. İlki {2} kilometre sonra: {3}, {4} kilovat.", num(e.socAtSite), e.count, num(e.distKm), name, num(e.site.maxKw()))
                    else L("Tahmini şarjın yüzde {0}. Şarj için uygun bir istasyon aramaya başla.", num(e.socAtSite)))
                FreeDrive.Kind.GOOD_STATION_AHEAD -> speak(L("{0} kilometre sonra {1}: {2} kilovat", num(e.distKm), name, num(e.site!!.maxKw())) +
                    (e.site.priceTlKwh().takeIf { !it.isNaN() }?.let { L(", kilovatsaati {0} lira", String.format(TR, "%.2f", it).let { x -> if (tr.evrota.engine.I18n.en()) x else x.replace(",", " virgül ") }) } ?: "") + ".")
                FreeDrive.Kind.LAST_SAFE_FAR -> { vibrate(longArrayOf(0, 400, 200, 400)); speak(L("Dikkat. {0} kilometre sonra {1}, menzilindeki son istasyon. Geçersen sıradakine yetmeyebilir.", num(e.distKm), name)) }
                FreeDrive.Kind.LAST_SAFE_NEAR -> { vibrate(longArrayOf(0, 600, 200, 600)); speak(L("3 kilometre sonra son güvenli istasyon: {0}. Şarj için çık.", name)) }
                FreeDrive.Kind.PASSED_LAST_SAFE -> {
                    val s = e.site!!
                    Journey.missed = Journey.Missed(-1, name, s.routeKm, s.lat, s.lon, s.lateralKm, f.km(), f.socNow())
                    speak(L("Dikkat! Menzilindeki son istasyonu geçtin. Uygulamayı aç, seçenekleri gösteriyorum."))
                    missedAlert()
                }
                FreeDrive.Kind.PERIODIC -> speak(L("En yakın istasyon {0} kilometre sonra: {1}.", num(e.distKm), name))
                FreeDrive.Kind.STOPPED_AT_STATION -> {
                    Journey.message = L("{0}: durdun", name)
                    Journey.arriveCarSoc = if (CarData.socFresh()) CarData.socPct else null
                }
                FreeDrive.Kind.LEFT_STATION -> {
                    Journey.askCharge = Journey.AskCharge(name, e.site!!.routeKm, e.socAtSite, Journey.ctxParams?.maxChargePct ?: 80.0)
                    if (!Journey.autoRecordCharge()) askSocAlert(name)
                }
                FreeDrive.Kind.OFF_ROUTE -> Journey.message = L("Rotanın dışındasın")
                FreeDrive.Kind.BACK_ON_ROUTE -> Journey.message = null
                FreeDrive.Kind.DESTINATION -> {
                    Journey.askCharge = Journey.AskCharge(L("Varış"), f.km(), f.socNow(), Double.NaN)
                    Journey.autoRecordCharge()
                    speak(L("Varış noktasına ulaştın. Yolculuk modu kapanıyor.")); finishTrip(); return
                }
            }
        }
        val ls = f.lastSafe()
        val near = ls != null && !f.km().isNaN() && ls.routeKm - f.km() < 20
        listen(Nav.enabled || near || f.isOffRoute() || Journey.missed != null || (Journey.freeSoc ?: 100.0) <= FreeDrive.COMFORT_PCT + 5)
        updateOngoing(L("Serbest sürüş · tahmini {0}", pct(f.socNow())),
            if (f.destinationReachable()) L("Varışa yetiyor") else String.format(TR, L("≈ %.0f km menzil"), f.rangeKm()) +
                (ls?.let { L(" · son güvenli: {0}", prettyName(it.name)) } ?: ""))
    }

    /** Planli yolculuk: onumuzdeki 5,5–9 km'deki plan disi istasyon daha iyi mi? (arka planda, bir seferde bir aday) */
    private fun checkOffer(m: TripMonitor) {
        if (!Journey.offersOn || Journey.missed != null || evaluating) return
        val km = m.km().takeIf { !it.isNaN() } ?: return
        Journey.offer?.let { o ->
            if (km > o.siteKm + 1) Journey.offer = null
            return
        }
        val nextKm = m.nextStop().takeIf { it >= 0 }?.let { m.stops()[it].km } ?: return
        val route = Journey.ctxRoute ?: return
        val v = Journey.ctxVehicle ?: return
        val p = Journey.ctxParams ?: return
        val base = Journey.planResult ?: return
        evaluating = true
        worker.execute {
            try {
                val sites = Journey.allSites ?: Site.build(route, Journey.ctxStations, Journey.ctxFilter).also { Journey.allSites = it }
                val cand = sites.firstOrNull { s ->
                    val d = s.routeKm - km
                    d in 5.5..9.0 && s.routeKm < nextKm - 3 && s.id !in Journey.plannedIds && s.id !in Journey.evaluated
                }
                if (cand != null) {
                    Journey.evaluated.add(cand.id)
                    val arrive = Journey.expectedAt(cand.routeKm)
                    val offer = arrive?.let {
                        Opportunity.evaluate(route, Journey.ctxStations, Journey.ctxExcluded, v, p, base, Journey.planOffsetKm, cand, it, Journey.ctxFilter)
                    }
                    if (offer != null) main.post { announceOffer(offer) }
                }
            } catch (e: Exception) {
                // hesap hatasi yolculugu durdurmasin
            } finally { evaluating = false }
        }
    }

    private fun announceOffer(o: Opportunity.Offer) {
        if (Journey.missed != null || Journey.monitor == null) return
        Journey.offer = o
        val name = prettyName(o.site.name)
        val gain = when {
            o.savedMin >= Opportunity.MIN_SAVED_MIN -> L("kalan yolu yaklaşık {0} dakika kısaltır", num(o.savedMin))
            else -> L("yaklaşık {0} lira daha ucuz", num(o.savedTl))
        }
        val d = Journey.currentKm?.let { o.siteKm - it } ?: 5.0
        speak(L("{0} kilometre sonra {1}, {2} kilovat: {3}. Girmek istersen uygulamadan onayla.", num(d), name, num(o.site.maxKw()), gain))
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_ev_station)
            .setContentTitle(L("Daha iyi istasyon: {0}", name))
            .setContentText(gain.replaceFirstChar { it.uppercase() })
            .setAutoCancel(true)
            .setContentIntent(openApp(false))
            .build()
        try { getSystemService(NotificationManager::class.java).notify(ID_OFFER, n) } catch (_: SecurityException) {}
    }

    private fun askSocAlert(name: String) {
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_battery_charging)
            .setContentTitle(L("Şarj kaç?"))
            .setContentText(L("{0}: geliş ve çıkış şarjını gir; tahminler ve tüketim ölçümü düzelsin", name))
            .setAutoCancel(true)
            .setContentIntent(openApp(false))
            .build()
        try { getSystemService(NotificationManager::class.java).notify(ID_ASK, n) } catch (_: SecurityException) {}
    }

    private fun openApp(recovery: Boolean): PendingIntent {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (recovery) i.putExtra(EXTRA_OPEN_RECOVERY, true)
        return PendingIntent.getActivity(this, if (recovery) 2 else 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun ongoing(title: String, text: String): Notification =
        NotificationCompat.Builder(this, CH_TRIP)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(false))
            .build()

    private fun missedAlert() {
        val m = Journey.missed ?: return
        vibrate(longArrayOf(0, 600, 200, 600, 200, 600))
        val n = NotificationCompat.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_report)
            .setContentTitle(L("Şarj durağını geçtin"))
            .setContentText(L("{0}: seçenekleri görmek için dokun", m.name))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp(true))
            .build()
        try { getSystemService(NotificationManager::class.java).notify(ID_ALERT, n) } catch (_: SecurityException) {}
    }

    private fun vibrate(pattern: LongArray) {
        val v = getSystemService(Vibrator::class.java) ?: return
        try { v.vibrate(VibrationEffect.createWaveform(pattern, -1)) } catch (_: Exception) {}
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            NavTrace.event("tts", "init_fail $status")
            Journey.message = L("Sesli komut çalışmıyor: ses motoru başlatılamadı. Ayarlar → Sesli uyarılar → ‘Sesli komutu dene’.")
        }
        if (status == TextToSpeech.SUCCESS) {
            val r = t.setLanguage(tr.evrota.engine.I18n.locale())
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            NavTrace.event("tts", "lang=$r engine=${t.defaultEngine} ready=$ttsReady")
            if (!ttsReady) Journey.message = L("Sesli komut çalışmıyor: telefonda bu dil için ses paketi yok. Ayarlar → Sesli uyarılar → ‘Sesli komutu dene’.")
            t.setAudioAttributes(navAttrs())
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { releaseFocus() }
                @Deprecated("eski API") override fun onError(id: String?) { releaseFocus() }
            })
            if (ttsReady) { pending.forEach { speak(it) }; pending.clear() }
        }
    }

    private fun navAttrs() = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    private fun speak(text: String) {
        val t = tts
        if (t == null || !ttsReady) { pending += text; NavTrace.event("tts_pending", text); return }
        // Diger sesler (muzik, Google Maps) kisa sure kisilir
        val am = getSystemService(AudioManager::class.java)
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(navAttrs()).build()
        focus = req
        am.requestAudioFocus(req)
        t.speak(text, TextToSpeech.QUEUE_ADD, Bundle(), "r2g-" + System.nanoTime())
    }

    private fun releaseFocus() {
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
    }

    override fun onDestroy() {
        lm.removeUpdates(this)
        tts?.shutdown()
        worker.shutdownNow()
        releaseFocus()
        Journey.active = false
        super.onDestroy()
    }

    // Eski Android surumleri icin bos uygulamalar
    @Deprecated("eski API") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { Journey.message = L("GPS kapalı") }
}
