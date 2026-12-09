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
import tr.evrota.engine.PlanResult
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

    internal var monitor: TripMonitor? = null
    private var result: PlanResult? = null
    private var planOffset = 0.0
    private var lateral = emptyList<Double>()

    /** Etkin plani izlemeye al (yeni planda ya da kurtarma planinda yeniden cagrilir). */
    fun configure(state: AppState) {
        val r = state.result ?: return
        val targets = r.stops.map { TripMonitor.Target(prettyName(it.site.name), state.planOffsetKm + it.routeKm, it.site.lat, it.site.lon) }
        monitor = TripMonitor(state.route, targets)
        result = r
        planOffset = state.planOffsetKm
        lateral = r.stops.map { it.site.lateralKm }
        cruiseKmh = r.paramsUsed.cruiseKmh
        missed = null
        offRoute = false
        nextName = targets.firstOrNull()?.name
        nextDistKm = null
        nextExpectedSoc = r.stops.firstOrNull()?.arriveSocPct
        message = if (cruiseKmh < 110) "Önerilen azami hız: ${num(cruiseKmh)} km/h" else null
    }

    fun start(context: Context, state: AppState) {
        configure(state)
        ContextCompat.startForegroundService(context, Intent(context, TripService::class.java))
        active = true
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, TripService::class.java))
        clear()
    }

    internal fun clear() {
        active = false; monitor = null; missed = null; currentKm = null; nextName = null; nextDistKm = null; message = null
    }

    /** Servis calisiyorsa sesli soyletir. */
    fun say(context: Context, text: String) {
        if (active) context.startService(Intent(context, TripService::class.java).putExtra(TripService.EXTRA_SAY, text))
    }

    /** Kacan duraga geri donuluyor: alarm tekrarlanmaz, varis yine algilanir. */
    fun rearm(index: Int) { monitor?.rearm(index); missed = null }

    /** Planin tam rota km'sindeki tahmini sarji. */
    fun expectedAt(fullKm: Double): Double? {
        val r = result ?: return null
        val k = fullKm - planOffset
        return if (r.feasible && k >= 0 && k <= r.totalKm) Replanner.predictedSocAt(r, k) else null
    }

    internal fun onEvents(m: TripMonitor, events: List<TripMonitor.Event>): List<String> {
        val say = mutableListOf<String>()
        currentKm = m.km().takeIf { !it.isNaN() }
        offRoute = m.isOffRoute()
        val n = m.nextStop()
        if (n >= 0) {
            val t = m.stops()[n]
            nextName = t.name
            nextDistKm = currentKm?.let { t.km - it }
            nextExpectedSoc = expectedAt(t.km)
        } else { nextName = null; nextDistKm = null }
        for (e in events) {
            val t = if (e.stop >= 0) m.stops()[e.stop] else null
            val soc = t?.let { expectedAt(it.km) }?.let { ", tahmini şarj yüzde ${num(it)}" } ?: ""
            when (e.kind) {
                TripMonitor.Kind.APPROACH_FAR -> say += "${num(e.distKm)} kilometre sonra şarj durağı: ${t!!.name}$soc."
                TripMonitor.Kind.APPROACH_NEAR -> say += "${num(e.distKm)} kilometre sonra şarj durağı: ${t!!.name}. Sağ şeride geç."
                TripMonitor.Kind.APPROACH_EXIT -> say += "Şimdi şarj durağı için çık: ${t!!.name}."
                TripMonitor.Kind.ARRIVED -> { message = "${t!!.name}: durağa varıldı"; say += "Şarj durağına vardın." }
                TripMonitor.Kind.MISSED -> {
                    val km = currentKm ?: t!!.km
                    missed = Missed(e.stop, t!!.name, t.km, t.lat, t.lon, lateral.getOrElse(e.stop) { 0.0 }, km, expectedAt(km))
                    say += "Dikkat! ${t.name} şarj durağını geçtin. Uygulamayı aç, seçenekleri gösteriyorum."
                }
                TripMonitor.Kind.OFF_ROUTE -> message = "Rotanın dışındasın"
                TripMonitor.Kind.BACK_ON_ROUTE -> message = null
                TripMonitor.Kind.DESTINATION -> say += "Varış noktasına ulaştın. Yolculuk modu kapanıyor."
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
        nm.createNotificationChannel(NotificationChannel(CH_TRIP, "Yolculuk modu", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Durak uyarıları", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
        })
        tts = TextToSpeech(this, this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, ID_ONGOING, ongoing("Yolculuk modu açık", "GPS bekleniyor…"),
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
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, if (f) 2_000L else 15_000L, 0f, this, Looper.getMainLooper())
        } catch (e: Exception) {
            Journey.message = "Konum alınamıyor: izin ya da GPS kapalı"
        }
    }

    override fun onLocationChanged(loc: Location) {
        val m = Journey.monitor ?: return
        val speed = if (loc.hasSpeed()) loc.speed * 3.6 else Double.NaN
        val events = m.update(loc.latitude, loc.longitude, loc.time, speed)
        val lines = Journey.onEvents(m, events)
        lines.forEach { speak(it) }
        if (events.any { it.kind == TripMonitor.Kind.APPROACH_NEAR || it.kind == TripMonitor.Kind.APPROACH_EXIT }) vibrate(longArrayOf(0, 300))
        events.firstOrNull { it.kind == TripMonitor.Kind.MISSED }?.let { missedAlert() }
        if (events.any { it.kind == TripMonitor.Kind.DESTINATION }) {
            Journey.clear()
            android.os.Handler(Looper.getMainLooper()).postDelayed({ stopSelf() }, 8_000)
            return
        }
        val d = Journey.nextDistKm
        listen((d != null && d < 20) || Journey.offRoute || Journey.missed != null)
        val title = Journey.nextName?.let { "Sıradaki durak: $it" } ?: "Varış noktasına"
        val text = buildString {
            d?.let { append(String.format(TR, "%.0f km", maxOf(it, 0.0))) }
            Journey.nextExpectedSoc?.let { append(" · tahmini ${pct(it)}") }
            Journey.message?.let { append(" · $it") }
        }
        if (title + text != lastText) {
            lastText = title + text
            getSystemService(NotificationManager::class.java).notify(ID_ONGOING, ongoing(title, text))
        }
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
            .setContentTitle("Şarj durağını geçtin")
            .setContentText("${m.name}: seçenekleri görmek için dokun")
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
        if (status == TextToSpeech.SUCCESS) {
            val r = t.setLanguage(Locale.forLanguageTag("tr-TR"))
            ttsReady = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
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
        if (t == null || !ttsReady) { pending += text; return }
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
        releaseFocus()
        Journey.active = false
        super.onDestroy()
    }

    // Eski Android surumleri icin bos uygulamalar
    @Deprecated("eski API") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) { Journey.message = "GPS kapalı" }
}
