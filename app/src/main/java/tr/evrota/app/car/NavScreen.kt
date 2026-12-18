package tr.evrota.app.car

import tr.evrota.app.L
import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.model.Template
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.TimeZone
import tr.evrota.app.Journey
import tr.evrota.app.Nav
import tr.evrota.engine.Guidance

/**
 * Arac ekraninda adim adim navigasyon: kendi cizdigimiz harita + manevra karti + kalan yol/sure.
 * Veri telefondaki Nav'dan gelir (yol tarifi, yeniden hesaplama, sesli komutlar orada).
 */
class NavScreen(carContext: CarContext, private val renderer: CarMapRenderer, private val onLeave: () -> Unit) :
    Screen(carContext), DefaultLifecycleObserver {
    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var navStarted = false
    private var lastSig = ""
    private val nm: NavigationManager? = try { carContext.getCarService(NavigationManager::class.java) } catch (e: Exception) { null }

    private val tick = object : Runnable {
        override fun run() {
            if (!started) return
            // Yol tarifi bittiyse (varis, kapatildi) listeye don
            if (!Nav.enabled || (Nav.banner == null && Nav.status == null)) { finishNav(); screenManager.pop(); return }
            Journey.carLat?.let { la -> Journey.carLon?.let { lo -> renderer.car = doubleArrayOf(la, lo, Journey.carBearing) } }
            if (Journey.active) renderer.pins = journeyPins(carContext)
            val b = Nav.banner
            val sig = "${b?.type}|${b?.dist}|${b?.text}|${b?.remaining}|${b?.lanes?.size}|${Nav.status}"
            if (sig != lastSig) { lastSig = sig; invalidate(); updateTrip() }
            renderer.requestRender()
            main.postDelayed(this, 1_000)
        }
    }

    init { lifecycle.addObserver(this) }

    override fun onStart(owner: LifecycleOwner) {
        started = true
        try {
            nm?.setNavigationManagerCallback(object : NavigationManagerCallback {
                // Host baska bir navigasyonu baslatti ya da kullanici durdurdu: tarifi kapat
                override fun onStopNavigation() { Nav.stop(); main.post { if (screenManager.top === this@NavScreen) screenManager.pop() } }
            })
            nm?.navigationStarted(); navStarted = true
        } catch (e: Exception) { }
        main.post(tick)
    }

    override fun onStop(owner: LifecycleOwner) {
        started = false
        main.removeCallbacks(tick)
    }

    override fun onDestroy(owner: LifecycleOwner) { finishNav() }

    private fun finishNav() {
        if (!navStarted) return
        navStarted = false
        try { nm?.navigationEnded(); nm?.clearNavigationManagerCallback() } catch (e: Exception) { }
    }

    private fun estimate(): TravelEstimate? {
        val b = Nav.banner ?: return null
        if (b.remainingKm.isNaN() || b.remainingMin.isNaN()) return null
        val arrive = System.currentTimeMillis() + (b.remainingMin * 60_000).toLong()
        return TravelEstimate.Builder(distance(b.remainingKm * 1000), DateTimeWithZone.create(arrive, TimeZone.getDefault()))
            .setRemainingTimeSeconds((b.remainingMin * 60).toLong())
            .setRemainingTimeColor(CarColor.GREEN)
            .build()
    }

    private fun step(type: Int, text: String, exit: Int, lanes: List<Guidance.Lane> = emptyList()): Step {
        val m = Maneuver.Builder(carType(type, exit)).setIcon(CarMapRenderer.textIcon(carContext, Nav.arrow(type)))
        if (exit > 0 && (type == Guidance.ROUNDABOUT_ENTER)) m.setRoundaboutExitNumber(exit)
        val sb = Step.Builder(text).setManeuver(m.build())
        // Serit yonlendirmesi: host seritleri bu resimle gosterir; yonler gosterge paneli icin
        if (lanes.isNotEmpty()) try {
            lanes.forEach { l ->
                val lb = androidx.car.app.navigation.model.Lane.Builder()
                l.indications.ifEmpty { listOf("straight") }.forEach { ind -> lb.addDirection(androidx.car.app.navigation.model.LaneDirection.create(laneShape(ind), l.valid)) }
                sb.addLane(lb.build())
            }
            sb.setLanesImage(lanesImage(lanes))
        } catch (e: Exception) { }
        return sb.build()
    }

    /** Serit resmi: uygun seritler beyaz, digerleri gri; yan yana. */
    private fun lanesImage(lanes: List<Guidance.Lane>): androidx.car.app.model.CarIcon {
        val cell = 72; val h = 96
        val bmp = android.graphics.Bitmap.createBitmap(cell * lanes.size, h, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.textAlign = android.graphics.Paint.Align.CENTER; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        lanes.forEachIndexed { i, l ->
            val g = Nav.laneGlyph(l)
            p.textSize = if (g.length > 1) 34f else 60f
            p.color = if (l.valid) 0xFFFFFFFF.toInt() else 0xFF777777.toInt()
            c.drawText(g, cell * i + cell / 2f, h / 2f - (p.descent() + p.ascent()) / 2, p)
        }
        return androidx.car.app.model.CarIcon.Builder(androidx.core.graphics.drawable.IconCompat.createWithBitmap(bmp)).build()
    }

    private fun updateTrip() {
        val b = Nav.banner ?: return
        val e = estimate() ?: return
        if (b.type < 0) return
        try {
            nm?.updateTrip(Trip.Builder()
                .addStep(step(b.type, b.text, b.roundaboutExit, b.lanes), e)
                .addDestination(Destination.Builder().setName(L("Varış")).build(), e)
                .build())
        } catch (ex: Exception) { }
    }

    override fun onGetTemplate(): Template {
        val b = Nav.banner
        val t = NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder()
                .addAction(Action.Builder().setTitle(L("« İstasyonlar")).setOnClickListener { onLeave(); screenManager.pop() }.build())
                .build())
            .setMapActionStrip(mapStrip(carContext, renderer))
        when {
            b == null -> t.setNavigationInfo(MessageInfo.Builder(Nav.status ?: L("Yol tarifi hazırlanıyor…")).build())
            b.type < 0 -> t.setNavigationInfo(RoutingInfo.Builder().setLoading(true).build())
            else -> {
                val ri = RoutingInfo.Builder().setCurrentStep(step(b.type, b.text, b.roundaboutExit, b.lanes), distance(b.distM))
                if (b.thenType > 0 && b.thenText != null) ri.setNextStep(step(b.thenType, b.thenText, 0))
                t.setNavigationInfo(ri.build())
                estimate()?.let { t.setDestinationTravelEstimate(it) }
            }
        }
        return t.build()
    }

    companion object {
        fun distance(m: Double): Distance = when {
            m.isNaN() -> Distance.create(0.0, Distance.UNIT_METERS)
            m < 1000 -> Distance.create(if (m >= 200) Math.round(m / 50.0) * 50.0 else Math.round(m / 10.0) * 10.0, Distance.UNIT_METERS)
            m < 10_000 -> Distance.create(Math.round(m / 100.0) / 10.0, Distance.UNIT_KILOMETERS_P1)
            else -> Distance.create(Math.round(m / 1000.0).toDouble(), Distance.UNIT_KILOMETERS)
        }

        fun laneShape(ind: String): Int = when (ind) {
            "sharp left" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_SHARP_LEFT
            "left" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_NORMAL_LEFT
            "slight left" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_SLIGHT_LEFT
            "slight right" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_SLIGHT_RIGHT
            "right" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_NORMAL_RIGHT
            "sharp right" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_SHARP_RIGHT
            "uturn" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_U_TURN_LEFT
            "straight" -> androidx.car.app.navigation.model.LaneDirection.SHAPE_STRAIGHT
            else -> androidx.car.app.navigation.model.LaneDirection.SHAPE_UNKNOWN
        }

        /** Valhalla manevra turu -> Android Auto manevra turu (Turkiye: sagdan trafik, donel kavsak saat yonu tersine). */
        fun carType(t: Int, exit: Int): Int = when (t) {
            Guidance.RIGHT -> Maneuver.TYPE_TURN_NORMAL_RIGHT
            Guidance.LEFT -> Maneuver.TYPE_TURN_NORMAL_LEFT
            Guidance.SLIGHT_RIGHT -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
            Guidance.SLIGHT_LEFT -> Maneuver.TYPE_TURN_SLIGHT_LEFT
            Guidance.SHARP_RIGHT -> Maneuver.TYPE_TURN_SHARP_RIGHT
            Guidance.SHARP_LEFT -> Maneuver.TYPE_TURN_SHARP_LEFT
            Guidance.UTURN_LEFT -> Maneuver.TYPE_U_TURN_LEFT
            Guidance.UTURN_RIGHT -> Maneuver.TYPE_U_TURN_RIGHT
            Guidance.RAMP_RIGHT -> Maneuver.TYPE_ON_RAMP_NORMAL_RIGHT
            Guidance.RAMP_LEFT -> Maneuver.TYPE_ON_RAMP_NORMAL_LEFT
            Guidance.EXIT_RIGHT -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
            Guidance.EXIT_LEFT -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT
            Guidance.STAY_RIGHT -> Maneuver.TYPE_KEEP_RIGHT
            Guidance.STAY_LEFT -> Maneuver.TYPE_KEEP_LEFT
            Guidance.MERGE_RIGHT -> Maneuver.TYPE_MERGE_RIGHT
            Guidance.MERGE_LEFT -> Maneuver.TYPE_MERGE_LEFT
            Guidance.MERGE -> Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED
            Guidance.ROUNDABOUT_ENTER -> if (exit > 0) Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW else Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
            Guidance.ROUNDABOUT_EXIT -> Maneuver.TYPE_ROUNDABOUT_EXIT_CCW
            Guidance.FERRY_ENTER -> Maneuver.TYPE_FERRY_BOAT
            Guidance.DESTINATION -> Maneuver.TYPE_DESTINATION
            Guidance.DESTINATION_LEFT -> Maneuver.TYPE_DESTINATION_LEFT
            Guidance.DESTINATION_RIGHT -> Maneuver.TYPE_DESTINATION_RIGHT
            Guidance.CONTINUE, Guidance.STAY_STRAIGHT, Guidance.BECOMES, Guidance.RAMP_STRAIGHT -> Maneuver.TYPE_STRAIGHT
            else -> Maneuver.TYPE_UNKNOWN
        }
    }
}
