package tr.evrota.app

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import tr.evrota.engine.Guidance
import tr.evrota.engine.Navigator
import tr.evrota.engine.Route

/**
 * Adim adim yol tarifi (telefon tarafi): aracin konumundan kalan duraklar / ara noktalar / varis icin
 * Valhalla'dan yol tarifi alir, Navigator ile izler, rotadan cikinca ve hedefler degisince yeniden hesaplar.
 * Tum cagrilar ana is parcaciginda (TripService konum dinleyicisi); ag istegi ayri is parcaciginda.
 */
object Nav {
    /** Ekrandaki tarif seridi. */
    data class Banner(val type: Int, val dist: String, val text: String, val then: String?, val remaining: String?,
                      val distM: Double = Double.NaN, val remainingKm: Double = Double.NaN, val remainingMin: Double = Double.NaN,
                      val roundaboutExit: Int = 0, val thenType: Int = 0, val thenText: String? = null,
                      /** Anlamli serit bilgisi (yoksa bos): soldan saga. */
                      val lanes: List<Guidance.Lane> = emptyList())

    /** Arac ekraninda cizilecek tarif cizgisi [enlem, boylam] (yoksa null). */
    fun polyline(): List<DoubleArray>? = navigator?.guidance()?.pts
    /** Navigator'in cizgi uzerindeki konumu (km). */
    fun alongKm(): Double = navigator?.alongKm() ?: Double.NaN

    var enabled by mutableStateOf(false)
        private set
    var banner by mutableStateOf<Banner?>(null)
    var status by mutableStateOf<String?>(null)
    /** Bulunulan yerdeki hiz siniri (km/h; bilinmiyorsa 0). OSM verisi; bilinmeyen yerde gosterilmez. */
    var speedLimit by mutableStateOf(0)
        private set
    @Volatile private var limits: tr.evrota.engine.SpeedLimits = tr.evrota.engine.SpeedLimits.EMPTY
    /** Son yol tarifi istegi basarisiz (seritte "Başka haritada aç" gosterilir). */
    var failed by mutableStateOf(false)

    private var route: Route? = null
    /** Kullanicinin listeden sectigi istasyon: once oraya gidilir, varinca (150 m) kalkar. */
    private var detour: DoubleArray? = null
    /** Arac ekranindan baslatilan yolculuk: ayar kapali olsa da yol tarifi acilir (yalnizca o yolculuk). */
    var forceOnce = false
    private var useTolls: Double? = null
    private var navigator: Navigator? = null
    /** Mevcut tarifin hedefleri (imza): degisince yeniden hesaplanir. */
    private var targetsSig = ""
    @Volatile private var fetching = false
    private var lastFetchMs = 0L
    private var failMs = 0L
    private var rerouteSaid = false
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** Sesli komutlar (Ayarlar); kapaliyken tarif ekranda surer, yalniz ses yok. */
    var voiceOn = true

    fun start(state: AppState) {
        // Yol tarifi her yolculukta uygulama icinde (Google Haritalar acilmaz)
        enabled = true
        voiceOn = state.voiceGuidance
        forceOnce = false
        detour = null
        route = state.route
        useTolls = if (state.route.id.contains("-free")) 0.0 else null
        navigator = null; targetsSig = ""; banner = null; status = L("Yol tarifi hazırlanıyor…")
        lastFetchMs = 0; failMs = 0; rerouteSaid = false
        NavTrace.start(state.lastTripPoints?.let { RouteRepository.tripName(it) } ?: "")
        NavTrace.event("voice", if (voiceOn) "on" else "off")
    }

    fun stop() {
        if (enabled) NavTrace.stop()
        detour = null
        enabled = false; navigator = null; banner = null; status = null; targetsSig = ""
        limits = tr.evrota.engine.SpeedLimits.EMPTY; speedLimit = 0
    }

    /** Ayardan sesli komutlar acilip kapatilinca (yolculuk surerken de gecerli). */
    fun setVoice(on: Boolean) { voiceOn = on }

    /** Siradaki hedef (yol tarifi alinamazsa haritada gostermek icin). */
    fun firstTarget(): DoubleArray? = targets().firstOrNull()

    /** Kalan hedefler: siradaki duraklar ve onumuzdeki ara noktalar km sirasiyla, en sonda varis. */
    private fun targets(): List<DoubleArray> {
        val r = route ?: return emptyList()
        val items = ArrayList<Pair<Double, DoubleArray>>()
        val m = Journey.monitor
        val curKm: Double
        if (m != null) {
            curKm = m.km().takeIf { !it.isNaN() } ?: 0.0
            val n = m.nextStop()
            if (n >= 0) for (i in n until m.stops().size) { val t = m.stops()[i]; items += t.km to doubleArrayOf(t.lat, t.lon) }
        } else curKm = Journey.free?.km()?.takeIf { !it.isNaN() } ?: 0.0
        // Kullanicinin ara noktalari (bolum baslangiclari)
        for (i in 1 until r.sections.size) {
            val p = r.sections[i].points.first()
            val km = r.project(p.lat, p.lon).km
            if (km > curKm + 0.5) items += km to doubleArrayOf(p.lat, p.lon)
        }
        val last = r.vertices.last()
        val out = items.sortedBy { it.first }.map { it.second }.toMutableList()
        detour?.let { out.add(0, it) }
        out += doubleArrayOf(last.lat, last.lon)
        return out
    }

    /** Listeden secilen istasyona yol tarifi (yolculuk surerken); hedef imzasi degistigi icin hemen yeniden hesaplanir. */
    fun detourTo(lat: Double, lon: Double) {
        if (!enabled) return
        detour = doubleArrayOf(lat, lon)
        lastFetchMs = 0
        status = L("Yol tarifi istasyona hesaplanıyor…")
    }

    private fun sig(t: List<DoubleArray>) = t.joinToString(";") { String.format(Locale.US, "%.4f,%.4f", it[0], it[1]) }

    /**
     * Ag (baz istasyonu/Wi-Fi) konumu: henuz tarif yoksa hemen istenir. Bina icinde/otoparkta GPS gec gelir;
     * yaklasik baslangic yeterli, GPS gelince sapma varsa zaten yeniden hesaplanir.
     */
    fun onCoarseFix(lat: Double, lon: Double, accuracyM: Double = Double.NaN) {
        if (!enabled || fetching) return
        // Tarif varken GPS yoksa (bina ici, tunel): ag konumu da tarife uygulanir; yanlis anons olmasin diye sessiz
        if (navigator != null) { onFix(lat, lon, if (accuracyM.isNaN()) 100.0 else accuracyM, Double.NaN, Double.NaN, coarse = true); return }
        NavTrace.fix(lat, lon, accuracyM, Double.NaN, Double.NaN, true, null)
        val now = System.currentTimeMillis()
        if (now - lastFetchMs < 5_000 || now - failMs < 30_000) return
        val t = targets()
        if (t.isNotEmpty()) fetch(lat, lon, Double.NaN, t, sig(t))
    }

    /** Konum guncellemesi: soylenecek cumleler. */
    fun onFix(lat: Double, lon: Double, accuracyM: Double, speedKmh: Double, bearing: Double, coarse: Boolean = false): List<String> {
        if (!enabled) return emptyList()
        val say = ArrayList<String>()
        val now = System.currentTimeMillis()
        detour?.let { if (tr.evrota.engine.Geo.distKm(lat, lon, it[0], it[1]) < 0.15) detour = null }
        val t = targets()
        val s = sig(t)
        val nav = navigator
        val off = nav?.isOffRoute() == true
        val needFetch = nav == null || s != targetsSig || off
        if (needFetch && !fetching && t.isNotEmpty() && now - lastFetchMs > (if (nav == null) 5_000 else 15_000) && now - failMs > 30_000) {
            if (off && !rerouteSaid) { say += L("Rota yeniden hesaplanıyor."); rerouteSaid = true }
            NavTrace.event("why", when { nav == null -> "first"; off -> "offroute"; else -> "targets" })
            fetch(lat, lon, bearing, t, s)
        }
        var st: Navigator.State? = null
        if (nav != null) {
            st = apply(nav, lat, lon, accuracyM, speedKmh)
            if (!st.offRoute) rerouteSaid = false
            if (!(needFetch && s != targetsSig)) say += st.speak  // hedef degistiyse eski tarif konusmaz
        }
        NavTrace.fix(lat, lon, accuracyM, speedKmh, bearing, coarse, st)
        if (!coarse) NavTrace.speak(say)
        return if (voiceOn) say else emptyList()
    }


    /** Konumu tarife uygular; serit ve hiz siniri guncellenir. */
    private fun apply(nav: Navigator, lat: Double, lon: Double, accuracyM: Double, speedKmh: Double): Navigator.State {
        val st = nav.update(lat, lon, accuracyM, speedKmh)
        speedLimit = if (st.offRoute) 0 else limits.at(st.alongKm)
        banner = when {
            st.offRoute -> Banner(-1, "", L("Rotanın dışındasın"), L("Yeniden hesaplanıyor…"), null)
            st.next < 0 -> null
            else -> {
                val g = nav.guidance()
                val m = g.maneuvers[st.next]
                val after = g.maneuvers.drop(st.next + 1).firstOrNull { !it.silent() }
                val near = after?.takeIf { (it.km - m.km) < 0.3 }
                Banner(m.type, Guidance.distShort(st.distToNextM), Guidance.phrase(m),
                    near?.let { L("Ardından ") + Guidance.action(it).replaceFirstChar { c -> c.lowercase(Locale.forLanguageTag("tr")) } },
                    st.remainingKm.takeIf { !it.isNaN() }?.let { String.format(TR, L("%.0f km · %s"), it, mins(st.remainingMin)) },
                    st.distToNextM, st.remainingKm, st.remainingMin, m.roundaboutExit, near?.type ?: 0, near?.let { Guidance.phrase(it) },
                    if (Guidance.lanesUseful(m.lanes) && st.distToNextM < 2000) m.lanes else emptyList())
            }
        }
        return st
    }

    private fun mins(m: Double): String = if (m.isNaN()) "" else if (m < 60) L("{0} dk", m.toInt()) else L("{0} sa {1} dk", (m / 60).toInt(), (m % 60).toInt())

    private fun fetch(lat: Double, lon: Double, bearing: Double, t: List<DoubleArray>, s: String) {
        fetching = true
        lastFetchMs = System.currentTimeMillis()
        val pts = listOf(doubleArrayOf(lat, lon)) + t
        NavTrace.request(pts, bearing, if (detour != null) "detour" else "")
        val body = Guidance.request(pts, bearing, useTolls,
            if (RouteRepository.avoidHighways) 0.0 else null, if (RouteRepository.avoidFerries) 0.0 else null)
        worker.execute {
            try {
                val g = Guidance.parse(RouteRepository.httpPost(RouteRepository.VALHALLA, body))
                NavTrace.route(g)
                main.post {
                    if (enabled) {
                        val n = Navigator(g)
                        navigator = n; targetsSig = s; status = null; failed = false; limits = tr.evrota.engine.SpeedLimits.EMPTY; speedLimit = 0
                        // Seridi hemen goster (GPS gelmese de: bina ici, otopark); konum yeni konumla guncellenir
                        apply(n, lat, lon, Double.NaN, Double.NaN)
                    }
                    fetching = false
                }
                // Hiz siniri: ayri istek; basarisizsa gosterge gizli kalir (tarif etkilenmez)
                try {
                    val sl = tr.evrota.engine.SpeedLimits.parse(
                        RouteRepository.httpPost(RouteRepository.VALHALLA.replace("/route", "/trace_attributes"), tr.evrota.engine.SpeedLimits.request(g.pts)),
                        g.totalKm)
                    main.post { if (enabled && navigator?.guidance() === g) limits = sl }
                } catch (e: Exception) { }
            } catch (e: Exception) {
                NavTrace.event("fail", e.message ?: e.javaClass.simpleName)
                main.post {
                    failMs = System.currentTimeMillis(); fetching = false
                    failed = true
                    status = L("Yol tarifi alınamadı ({0}); 30 sn sonra yeniden denenecek", e.message ?: L("bağlantı"))
                }
            }
        }
    }

    /** Serit oku: serit birden fazla yone gidiyorsa oklar yan yana ("↑↱"). */
    fun laneGlyph(l: Guidance.Lane): String = l.indications.ifEmpty { listOf("straight") }.joinToString("") {
        when (it) {
            "sharp left" -> "↙"; "left" -> "↰"; "slight left" -> "↖"; "slight right" -> "↗"; "right" -> "↱"
            "sharp right" -> "↘"; "uturn" -> "↶"; else -> "↑"
        }
    }

    /** Ekranda manevra simgesi (yazi karakteri ile). */
    fun arrow(type: Int): String = when (type) {
        -1 -> "⚠"
        Guidance.RIGHT -> "↱"
        Guidance.LEFT -> "↰"
        Guidance.SLIGHT_RIGHT, Guidance.EXIT_RIGHT, Guidance.STAY_RIGHT, Guidance.RAMP_RIGHT, Guidance.MERGE_RIGHT -> "↗"
        Guidance.SLIGHT_LEFT, Guidance.EXIT_LEFT, Guidance.STAY_LEFT, Guidance.RAMP_LEFT, Guidance.MERGE_LEFT -> "↖"
        Guidance.SHARP_RIGHT -> "↘"
        Guidance.SHARP_LEFT -> "↙"
        Guidance.UTURN_LEFT, Guidance.UTURN_RIGHT -> "↶"
        Guidance.ROUNDABOUT_ENTER, Guidance.ROUNDABOUT_EXIT -> "↻"
        Guidance.DESTINATION, Guidance.DESTINATION_LEFT, Guidance.DESTINATION_RIGHT -> "◉"
        Guidance.FERRY_ENTER, Guidance.FERRY_EXIT -> "⛴"
        else -> "↑"
    }
}


/** Ustte manevra seridi: simge, mesafe, cumle; altinda "ardından ..." ve kalan yol. */
@Composable
fun NavBanner(overlay: Boolean = false) {
    if (!Nav.enabled) return
    val b = Nav.banner
    val st = Nav.status
    if (b == null && st == null) return
    val warn = b == null || b.type == -1
    // Haritada kompakt; dokununca 5 sn tam kart (cumle, "ardından", kalan yol, seritler)
    var expanded by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(expanded) { if (expanded) { kotlinx.coroutines.delay(5_000); expanded = false } }
    if (overlay && b != null && !expanded) { CompactNavBanner(b, warn) { expanded = true }; return }
    // Harita ustunde: yuvarlak koseli yari saydam kart; durum metni (ör. "hazırlanıyor") yalnizca kucuk bir etiket
    val bg = if (warn) Tone.warnBg else MaterialTheme.colorScheme.primaryContainer
    val mod = if (overlay) Modifier.padding(8.dp).clickable { expanded = false }.then(if (b == null) Modifier else Modifier.fillMaxWidth())
        .shadow(4.dp, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        .background(bg.copy(alpha = 0.94f), androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
        .padding(horizontal = 12.dp, vertical = if (b == null) 4.dp else 6.dp)
    else Modifier.fillMaxWidth().background(bg).padding(horizontal = 12.dp, vertical = 6.dp)
    Row(
        mod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (b == null) {
            Text(st ?: "", style = if (overlay) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                color = Tone.warn, maxLines = if (overlay) 1 else 2, overflow = TextOverflow.Ellipsis,
                modifier = if (overlay) Modifier.weight(1f, fill = false) else Modifier.weight(1f))
            // Yalnizca yol servisi yanit vermezse: elle, siradaki hedefi baska haritada acma (otomatik acilmaz)
            if (Nav.failed) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.material3.TextButton(onClick = {
                    Nav.firstTarget()?.let { openPoint(ctx, it[0], it[1], L("Hedef")) }
                }) { Text(L("Başka haritada aç")) }
            }
            return@Row
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
            Text(Nav.arrow(b.type), fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                color = if (warn) Tone.warn else MaterialTheme.colorScheme.onPrimaryContainer)
            if (b.dist.isNotEmpty()) Text(b.dist, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(b.text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, color = if (warn) Tone.warn else MaterialTheme.colorScheme.onPrimaryContainer)
            val sub = listOfNotNull(b.then, b.remaining).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
            // Seritler: uygun olanlar parlak, digerleri soluk
            if (b.lanes.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                b.lanes.forEach { l ->
                    Text(Nav.laneGlyph(l), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                        modifier = Modifier.background(
                            if (l.valid) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent,
                            androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = if (l.valid) 1f else 0.35f))
                }
            }
        }
    }
}


/**
 * Harita ustunde kompakt tarif: tek satir, yalnizca icerik kadar genis (harita gorunur kalir).
 * Donuse 2 km'den fazla varsa yalnizca ok ve mesafe; 2 km icinde cumle de eklenir,
 * 800 m icinde seritler ve (yakin ikinci manevra varsa) "ardından" oku.
 */
@Composable
private fun CompactNavBanner(b: Nav.Banner, warn: Boolean, onTap: () -> Unit) {
    val far = !warn && !b.distM.isNaN() && b.distM > 2000
    val near = !warn && !b.distM.isNaN() && b.distM <= 800
    val fg = if (warn) Tone.warn else MaterialTheme.colorScheme.onPrimaryContainer
    val bg = if (warn) Tone.warnBg else MaterialTheme.colorScheme.primaryContainer
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Row(
        Modifier.padding(6.dp).widthIn(max = 560.dp)
            .shadow(3.dp, shape).background(bg.copy(alpha = 0.92f), shape)
            .clip(shape).clickable(onClick = onTap)
            .padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!warn) Text(Nav.arrow(b.type), fontSize = if (far) 18.sp else 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, color = fg)
        if (b.dist.isNotEmpty()) Text(b.dist, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, color = fg)
        if (!far) Text(b.text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, color = fg, modifier = Modifier.weight(1f, fill = false))
        if (near && b.thenType != 0) Text("· " + Nav.arrow(b.thenType), fontSize = 16.sp, maxLines = 1, color = fg.copy(alpha = 0.8f))
        if (near && b.lanes.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            b.lanes.forEach { l ->
                Text(Nav.laneGlyph(l), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    modifier = Modifier.background(
                        if (l.valid) fg.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent,
                        androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).padding(horizontal = 3.dp),
                    color = fg.copy(alpha = if (l.valid) 1f else 0.35f))
            }
        }
    }
}
