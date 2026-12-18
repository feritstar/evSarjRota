package tr.evrota.app

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import tr.evrota.engine.PlanResult
import tr.evrota.engine.Route

/** OpenStreetMap haritasi: rota cizgisi ve sarj duraklari. */
@Composable
fun RouteMap(route: Route, result: PlanResult?, modifier: Modifier = Modifier, pins: List<MapPin> = emptyList(),
             focus: DoubleArray? = null, onFocused: () -> Unit = {}, onGo: ((MapPin) -> Unit)? = null,
             showAllState: AppState? = null) {
    var selKeys by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Set<String>?>(null) }
    val onTap: (List<MapPin>) -> Unit = androidx.compose.runtime.remember { { l -> selKeys = l.map { pinKey(it) }.toSet() } }
    var planDeg by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0f) }
    val planMap = androidx.compose.runtime.remember { arrayOfNulls<MapView>(1) }
    androidx.compose.foundation.layout.Box(modifier) {
        RouteMapView(route, result, Modifier.fillMaxSize(), pins, focus, onFocused, onTap, { planDeg = it }, planMap)
        if (kotlin.math.abs(normDeg(planDeg)) > 1f) CompassButton(planDeg, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(12.dp)) {
            planMap[0]?.let { it.mapOrientation = 0f; it.invalidate() }; planDeg = 0f
        }
        selKeys?.let { keys ->
            val sel = pins.filter { pinKey(it) in keys }
            if (sel.isEmpty()) selKeys = null
            else PinCard(sel, Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(12.dp),
                onClose = { selKeys = null }, onPick = { selKeys = setOf(pinKey(it)) }, onGo = onGo)
        }
        if (selKeys == null && showAllState != null) androidx.compose.foundation.layout.Column(
            Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(8.dp)
                .background(androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.9f), rc(10))
                .padding(horizontal = 6.dp, vertical = 2.dp)) {
            ShowAllToggle(showAllState)
            if (pins.isNotEmpty()) PinLegend(Modifier.padding(start = 6.dp, bottom = 4.dp), free = false)
        }
    }
}

@Composable
private fun RouteMapView(route: Route, result: PlanResult?, modifier: Modifier, pins: List<MapPin>,
                         focus: DoubleArray?, onFocused: () -> Unit, onTap: (List<MapPin>) -> Unit,
                         onRotated: (Float) -> Unit, mapOut: Array<MapView?>) {
    val dark = LocalDark.current
    val holder = androidx.compose.runtime.remember { arrayOf<List<MapPin>>(emptyList()) }
    val lastDraw = androidx.compose.runtime.remember { longArrayOf(0L) }
    AndroidView(
        // Harita gorunumu kendi alaninin disina cizebiliyor (sekme cubugunu orter); kirpiyoruz.
        modifier = modifier.clipToBounds(),
        onRelease = { it.onDetach() },
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                // Karolar ekran yogunluguna gore: her telefonda harita yazilari ayni boyda (~112 dp karo)
                tilesScaleFactor = mapTileScale(ctx)
                setMultiTouchControls(true)
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                controller.setZoom(7.0)
                controller.setCenter(GeoPoint(38.3, 31.2))
                // Koridor istasyonlari: yakinlastirinca/kaydirinca kumeler yeniden
                addMapListener(object : org.osmdroid.events.MapListener {
                    override fun onScroll(event: org.osmdroid.events.ScrollEvent?): Boolean {
                        val t = System.currentTimeMillis()
                        if (t - lastDraw[0] > 250) { lastDraw[0] = t; drawPinClusters(this@apply, holder[0], onTap) }
                        return false
                    }
                    override fun onZoom(event: org.osmdroid.events.ZoomEvent?): Boolean { drawPinClusters(this@apply, holder[0], onTap) ; return false }
                })
                // Koyu temada harita karolari: renkler ters cevrilip ton 180 derece dondurulur (su mavi, park yesil kalir)
                if (dark) overlayManager.tilesOverlay.setColorFilter(darkTileFilter())
            }
        },
        update = { map ->
            mapOut[0] = map
            // Koridor isaretleri (id "st") korunur: drawPinClusters gunceller; acik balon bos kalmasin
            map.overlays.removeAll { !(it is Marker && it.id == "st") && it !is org.osmdroid.views.overlay.gestures.RotationGestureOverlay }
            // Iki parmakla dondurme (Google Haritalar gibi)
            if (map.overlays.none { it is org.osmdroid.views.overlay.gestures.RotationGestureOverlay })
                map.overlays.add(object : org.osmdroid.views.overlay.gestures.RotationGestureOverlay(map) {
                    override fun onRotate(deltaAngle: Float) { super.onRotate(deltaAngle); onRotated(map.mapOrientation) }
                }.apply { isEnabled = true })
            val points = route.vertices.map { GeoPoint(it.lat, it.lon) }

            val line = Polyline(map)
            line.setPoints(points)
            line.outlinePaint.color = 0xFF1565C0.toInt()
            line.outlinePaint.strokeWidth = 9f
            map.overlays.add(line)

            val start = Marker(map)
            start.position = points.first()
            start.title = L("Başlangıç: ") + route.start().name
            start.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            map.overlays.add(start)

            val end = Marker(map)
            end.position = points.last()
            end.title = L("Varış: ") + route.end().name
            end.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            map.overlays.add(end)

            result?.stops?.forEachIndexed { i, s ->
                val m = Marker(map)
                m.position = GeoPoint(s.site.lat, s.site.lon)
                m.title = L("{0}. durak: {1}", i + 1, s.site.name)
                m.snippet = String.format(TR, L("%%%.0f → %%%.0f, ~%.0f dk"), s.arriveSocPct, s.departSocPct, s.chargeMin)
                m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                map.overlays.add(m)
            }

            // Koridor istasyonlari duraklarin altinda (durak simgeleri ustte kalsin)
            holder[0] = pins
            drawPinClusters(map, pins, onTap)
            val stopMarkers = map.overlays.filter { it is Marker && it.id != "st" }
            map.overlays.removeAll(stopMarkers); map.overlays.addAll(stopMarkers)
            map.post {
                if (map.width > 0 && map.height > 0) {
                    if (focus != null) {
                        map.controller.setZoom(14.0)
                        map.controller.setCenter(GeoPoint(focus[0], focus[1]))
                        onFocused()
                    } else if (map.tag !== route) {
                        // Rotaya sigdirma yalniz rota degisince: kullanicinin yakinlastirmasi bozulmasin
                        map.tag = route
                        map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), false, 60)
                    }
                    drawPinClusters(map, holder[0], onTap)
                    val sm = map.overlays.filter { it is Marker && it.id != "st" }
                    map.overlays.removeAll(sm); map.overlays.addAll(sm)
                }
            }
            map.invalidate()
        }
    )
}

/** osmdroid ayarlari (telefon ekrani ve Android Auto ortak): kullanici ajani, onbellek uygulama klasorunde. */
fun initOsmdroid(ctx: android.content.Context) {
    val cfg = org.osmdroid.config.Configuration.getInstance()
    cfg.load(ctx, ctx.getSharedPreferences("osmdroid", android.content.Context.MODE_PRIVATE))
    cfg.setUserAgentValue(ctx.packageName)
    cfg.setOsmdroidBasePath(java.io.File(ctx.cacheDir, "osmdroid"))
    cfg.setOsmdroidTileCache(java.io.File(ctx.cacheDir, "osmdroid/tiles"))
}

internal fun darkTileFilter(): android.graphics.ColorMatrixColorFilter {
    val invert = android.graphics.ColorMatrix(floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    ))
    val hue180 = android.graphics.ColorMatrix(floatArrayOf(
        -0.574f, 1.43f, 0.144f, 0f, 0f,
        0.426f, 0.43f, 0.144f, 0f, 0f,
        0.426f, 1.43f, -0.856f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    ))
    invert.postConcat(hue180)
    return android.graphics.ColorMatrixColorFilter(invert)
}

/** Bir harita noktasi: istasyon (numarali) ya da arac. */
internal fun dotIcon(ctx: android.content.Context, fill: Int, label: String?, sizeDp: Int, hollow: Boolean = false): android.graphics.drawable.BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val px = (sizeDp * d).toInt()
    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    // Bos (hollow): acik zemin, renkli halka, koyu yazi; dolu isaretlerden (duraklar) kolayca ayrilir
    p.color = if (hollow) fill else 0xFFFFFFFF.toInt(); c.drawCircle(px / 2f, px / 2f, px / 2f, p)
    p.color = if (hollow) 0xFFECEFF1.toInt() else fill; c.drawCircle(px / 2f, px / 2f, px / 2f - (if (hollow) 3f else 2.5f) * d, p)
    if (label != null) {
        p.color = if (hollow) 0xFF37474F.toInt() else 0xFFFFFFFF.toInt(); p.textSize = px * 0.48f; p.textAlign = android.graphics.Paint.Align.CENTER
        p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        c.drawText(label, px / 2f, px / 2f - (p.descent() + p.ascent()) / 2, p)
    }
    return android.graphics.drawable.BitmapDrawable(ctx.resources, bmp)
}

/** Canli haritadaki istasyon / durak isareti. */
data class MapPin(val lat: Double, val lon: Double, val count: Int, val color: Int, val title: String, val distKm: Double, val kw: Double,
                  /** Balonda gosterilen ayrinti (isletmeci, AC/DC soketler, konum turu); satirlar <br> ile. */
                  val detail: String? = null,
                  /** Bos daire: planli rotada durak olmayan koridor istasyonlari, serbest surusta karsi yondekiler. */
                  val hollow: Boolean = false,
                  /** Bilgi kartinda gosterilen istasyon noktasi (isletmeci, soketler, gidis yonu). */
                  val site: tr.evrota.engine.Site? = null)

/** Isaretin kalici kimligi: konum (kart secimi bununla izlenir, mesafe degisse de). */
fun pinKey(p: MapPin): String = String.format(java.util.Locale.ROOT, "%.5f,%.5f", p.lat, p.lon)

fun aheadPins(ahead: List<tr.evrota.engine.FreeDrive.Ahead>): List<MapPin> = ahead.map { a ->
    MapPin(a.site.lat, a.site.lon, a.site.stations.size,
        if (!a.reachable) 0xFF9E9E9E.toInt() else if (a.lastSafe) 0xFFE08A00.toInt() else 0xFF2E9E6A.toInt(),
        prettyName(a.site.name), a.distKm, a.site.maxKw())
}

/**
 * Isaretler: ekranda ust uste binenler (36 dp'den yakin) tek dairede birlesir,
 * dairede toplam istasyon sayisi yazar (tek istasyonlu tek nokta = duz nokta).
 */
/** Kumedeki rengin onceligi: dolu (durak) once; son guvenli > yonunde > uzak > karsi yon > yetmez. */
private fun pinRank(p: MapPin): Int = (if (p.hollow) 10 else 0) + when (p.color) {
    PIN_SAFE -> 0
    PIN_SAME -> 1
    PIN_OFF -> 2
    PIN_OPPOSITE -> 3
    PIN_SHORT -> 4
    else -> 5
}

/** Isaretin kimligi ve cizili simgesi: yeniden cizimde ayni nokta silinmeden guncellenir. */
private class PinTag(val key: String, var icon: String, var pins: List<MapPin>)

private val iconCache = object : LinkedHashMap<String, android.graphics.drawable.BitmapDrawable>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, android.graphics.drawable.BitmapDrawable>?) = size > 120
}

/**
 * Isaretler: ekranda ust uste binenler (36 dp'den yakin) tek dairede birlesir, dairede istasyon sayisi yazar.
 * Her cizimde isaretler silinip yeniden kurulmaz; ayni yerdeki isaret korunur, yalniz simgesi guncellenir.
 * Dokunulan isaretin istasyonlari onTap ile bildirilir (kart haritanin ustunde, Compose ile).
 */
internal fun drawPinClusters(map: MapView, pins: List<MapPin>, onTap: ((List<MapPin>) -> Unit)?) {
    val proj = map.projection
    val minPx = 36 * map.context.resources.displayMetrics.density
    val clusters = ArrayList<Pair<android.graphics.Point, MutableList<MapPin>>>()
    // Yalniz gorunen alan (+ yarim ekran pay): rota boyunca yuzlerce istasyon olabilir
    val visible = if (map.width > 0 && map.height > 0) {
        val bb = map.boundingBox
        val dLa = (bb.latNorth - bb.latSouth) * 0.5; val dLo = (bb.lonEast - bb.lonWest) * 0.5
        pins.filter { it.lat <= bb.latNorth + dLa && it.lat >= bb.latSouth - dLa && it.lon <= bb.lonEast + dLo && it.lon >= bb.lonWest - dLo }
    } else pins
    for (a in visible.take(600)) {   // sira onemli: kumenin merkezi listede once gelen (yakin ya da durak)
        val pt = proj.toPixels(GeoPoint(a.lat, a.lon), null)
        val c = clusters.firstOrNull { Math.hypot((it.first.x - pt.x).toDouble(), (it.first.y - pt.y).toDouble()) < minPx }
        if (c != null) c.second.add(a) else clusters.add(pt to mutableListOf(a))
    }
    val existing = HashMap<String, Marker>()
    for (o in map.overlays) if (o is Marker && o.id == "st") (o.relatedObject as? PinTag)?.let { existing[it.key] = o }
    val kept = HashSet<Marker>()
    var changed = false
    for ((_, list) in clusters) {
        val a = list[0]
        val n = list.sumOf { it.count }
        val key = pinKey(a)
        val lead = list.minByOrNull { pinRank(it) } ?: a
        val hollow = list.all { it.hollow }
        val size = if (n > 99) 32 else if (n > 1) 28 else 24
        val iconKey = "${lead.color}|$n|$hollow|$size"
        var m = existing[key]
        if (m == null) {
            m = Marker(map)
            m.id = "st"
            m.position = GeoPoint(a.lat, a.lon)
            m.relatedObject = PinTag(key, "", list)
            m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            // 0.57: osmdroid balonu yok (yeniden cizimde sahipsiz kalip bos gorunuyordu); dokununca Compose karti acilir
            m.setInfoWindow(null)
            m.setOnMarkerClickListener { mk, _ -> (mk.relatedObject as? PinTag)?.let { onTap?.invoke(it.pins) }; true }
            // Arac isareti hep ustte kalsin
            val carIdx = map.overlays.indexOfFirst { it is Marker && it.id == "car" }
            if (carIdx >= 0) map.overlays.add(carIdx, m) else map.overlays.add(m)
            changed = true
        }
        val tag = m.relatedObject as PinTag
        tag.pins = list
        if (tag.icon != iconKey) {
            m.icon = iconCache.getOrPut(iconKey) { dotIcon(map.context, lead.color, "$n", size, hollow) }
            tag.icon = iconKey
            changed = true
        }
        kept.add(m)
    }
    val gone = map.overlays.filter { it is Marker && it.id == "st" && it !in kept }
    if (gone.isNotEmpty()) {
        map.overlays.removeAll(gone)
        changed = true
    }
    if (changed) map.invalidate()
}

/** Arac simgesi secenekleri (Ayarlar > Gorunum). */
val CAR_ICON_NAMES = listOf(L("Mavi ok"), L("Sarı ok"), L("Yarış arabası"), L("Otomobil"))
val CAR_COLORS = listOf(0xFFF5F5F5.toInt() to L("Beyaz"), 0xFF212121.toInt() to L("Siyah"), 0xFFD32F2F.toInt() to L("Kırmızı"),
    0xFF9E9E9E.toInt() to L("Gri"), 0xFF1E88E5.toInt() to L("Mavi"))

/**
 * Aracin haritadaki simgesi, gidis yonune (derece, kuzey 0, saat yonu) dondurulmus.
 * Yon bilinmiyorsa (NaN) oklar yerine nokta cizilir.
 */
fun carIcon(ctx: android.content.Context, style: Int, color: Int, bearing: Double, sizeDp: Int = 34): android.graphics.Bitmap {
    val d = ctx.resources.displayMetrics.density
    val px = (sizeDp * d).toInt()
    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val w = px.toFloat()
    if (bearing.isNaN() && style <= 1) {
        p.color = 0xFFFFFFFF.toInt(); c.drawCircle(w / 2, w / 2, w * 0.3f, p)
        p.color = if (style == 1) 0xFFFFC107.toInt() else 0xFF1E88E5.toInt(); c.drawCircle(w / 2, w / 2, w * 0.3f - 2.5f * d, p)
        return bmp
    }
    c.rotate(if (bearing.isNaN()) 0f else bearing.toFloat(), w / 2, w / 2)
    val path = android.graphics.Path()
    fun outline(fill: Int, stroke: Int = 0xFFFFFFFF.toInt(), sw: Float = 2.5f * d) {
        p.style = android.graphics.Paint.Style.FILL; p.color = fill; c.drawPath(path, p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = sw; p.strokeJoin = android.graphics.Paint.Join.ROUND; p.color = stroke; c.drawPath(path, p)
        p.style = android.graphics.Paint.Style.FILL
    }
    when (style) {
        0, 1 -> { // navigasyon oku
            path.moveTo(w * 0.5f, w * 0.1f); path.lineTo(w * 0.82f, w * 0.88f); path.lineTo(w * 0.5f, w * 0.7f); path.lineTo(w * 0.18f, w * 0.88f); path.close()
            outline(if (style == 1) 0xFFFFC107.toInt() else 0xFF1E88E5.toInt(), if (style == 1) 0xFF5D4037.toInt() else 0xFFFFFFFF.toInt())
        }
        2 -> { // ustten gorunus yaris arabasi: on kanat, govde, arka kanat, 4 teker
            p.color = 0xFF212121.toInt()
            listOf(0.22f to 0.24f, 0.78f to 0.24f, 0.2f to 0.72f, 0.8f to 0.72f).forEach { (x, y) ->
                c.drawRoundRect(w * (x - 0.07f), w * (y - 0.09f), w * (x + 0.07f), w * (y + 0.09f), 2 * d, 2 * d, p)
            }
            path.moveTo(w * 0.5f, w * 0.04f); path.lineTo(w * 0.58f, w * 0.3f); path.lineTo(w * 0.62f, w * 0.62f); path.lineTo(w * 0.58f, w * 0.86f)
            path.lineTo(w * 0.42f, w * 0.86f); path.lineTo(w * 0.38f, w * 0.62f); path.lineTo(w * 0.42f, w * 0.3f); path.close()
            outline(0xFFD32F2F.toInt(), 0xFFFFFFFF.toInt(), 1.5f * d)
            p.color = 0xFFD32F2F.toInt()
            c.drawRect(w * 0.26f, w * 0.08f, w * 0.74f, w * 0.13f, p)   // on kanat
            c.drawRect(w * 0.3f, w * 0.86f, w * 0.7f, w * 0.94f, p)     // arka kanat
            p.color = 0xFF212121.toInt(); c.drawCircle(w * 0.5f, w * 0.5f, w * 0.05f, p) // kokpit
        }
        else -> { // ustten gorunus otomobil
            val dark = (color and 0xFFFFFF) < 0x404040
            path.addRoundRect(w * 0.28f, w * 0.08f, w * 0.72f, w * 0.92f, w * 0.12f, w * 0.12f, android.graphics.Path.Direction.CW)
            outline(color, if (dark) 0xFFFFFFFF.toInt() else 0xFF424242.toInt(), 1.5f * d)
            p.color = 0xCC263238.toInt()
            c.drawRoundRect(w * 0.33f, w * 0.27f, w * 0.67f, w * 0.4f, 2 * d, 2 * d, p)   // on cam
            c.drawRoundRect(w * 0.34f, w * 0.72f, w * 0.66f, w * 0.8f, 2 * d, 2 * d, p)   // arka cam
            p.color = 0xFFFFF59D.toInt()
            c.drawCircle(w * 0.35f, w * 0.12f, w * 0.03f, p); c.drawCircle(w * 0.65f, w * 0.12f, w * 0.03f, p) // farlar
        }
    }
    return bmp
}

/**
 * Canli surus haritasi: rota (yol tarifi varsa onun cizgisi), aracin konumu ve yonu, istasyon/durak isaretleri.
 * Harita araci izler; kullanici kaydirirsa 20 sn sonra tekrar araca doner. Yol tarifinde daha yakin gosterir.
 */
/** Karo olcegi: 256 px karo ekranda ~112 dp olur. Yogun ekranli kucuk telefonlarda (S25) yazilar kuculup sikismaz. */
fun mapTileScale(ctx: android.content.Context): Float = (ctx.resources.displayMetrics.density * 112f / 256f).coerceIn(1f, 2f)

/** Hiza gore yakinlastirma: ~0 km/h 17, 50 km/h ~16, 120 km/h ~14,6 (yoksa null). */
fun speedZoom(kmh: Double): Double? = if (kmh.isNaN() || kmh < 0) null else (17.2 - kmh * 0.022).coerceIn(14.5, 17.0)

@Composable
fun LiveDriveMap(route: Route?, carLat: Double?, carLon: Double?, pins: List<MapPin>, modifier: Modifier = Modifier,
                 bearing: Double = Double.NaN, iconStyle: Int = 0, iconColor: Int = CAR_COLORS[0].first, navLine: List<DoubleArray>? = null,
                 navMode: Boolean = false, headingUp: Boolean = true, speedKmh: Double = Double.NaN,
                 onGo: ((MapPin) -> Unit)? = null) {
    val dark = LocalDark.current
    // Dokunulan isaretin istasyonlari (konum anahtariyla: mesafe her konumda tazelenir); null = kart kapali
    var selKeys by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Set<String>?>(null) }
    val onTap: (List<MapPin>) -> Unit = androidx.compose.runtime.remember { { l -> selKeys = l.map { pinKey(it) }.toSet() } }
    // Yakinlastirma degisince kumeler yeniden hesaplansin diye son liste burada tutulur
    val holder = androidx.compose.runtime.remember { arrayOf<List<MapPin>>(emptyList()) }
    val lastDraw = androidx.compose.runtime.remember { longArrayOf(0L) }
    val navOn = navLine != null || navMode
    // Elle gezinince takip 20 sn durur; "konumum" dugmesi hemen araca doner
    var movedAt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0L) }
    val mapRef = androidx.compose.runtime.remember { arrayOfNulls<MapView>(1) }
    // 0.60: elle dondurulen yon pusulaya dokunana kadar korunur; pusula haritanin kuzeyini gosterir
    val rotated = androidx.compose.runtime.remember { booleanArrayOf(false) }
    var compassDeg by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(0f) }
    var userRotated by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val appState = AppState.get(androidx.compose.ui.platform.LocalContext.current)
    androidx.compose.runtime.LaunchedEffect(movedAt) {
        if (movedAt > 0) { kotlinx.coroutines.delay(20_500); if (System.currentTimeMillis() - movedAt >= 20_000) movedAt = 0 }
    }
    androidx.compose.foundation.layout.Box(modifier) {
    AndroidView(
        modifier = Modifier.fillMaxSize().clipToBounds(),
        onRelease = { it.onDetach() },
        factory = { ctx ->
            MapView(ctx).apply {
                // 0.69: harita dikey/yatay duzen arasinda tasinirken pencereden bir an ayrilir; osmdroid varsayilan olarak
                // o anda kendini yok eder (sonra isaret eklerken cokuyordu). Yok etme yalniz onRelease'te.
                setDestroyMode(false)
                setTileSource(TileSourceFactory.MAPNIK)
                // Karolar ekran yogunluguna gore: her telefonda harita yazilari ayni boyda (~112 dp karo)
                tilesScaleFactor = mapTileScale(ctx)
                setMultiTouchControls(true)
                // Iki parmakla dondurme: verilen yon pusulaya dokunana kadar korunur (takip 20 sn sonra yine araca doner)
                overlays.add(object : org.osmdroid.views.overlay.gestures.RotationGestureOverlay(this) {
                    override fun onRotate(deltaAngle: Float) {
                        super.onRotate(deltaAngle)
                        rotated[0] = true; userRotated = true; compassDeg = mapOrientation
                    }
                }.apply { isEnabled = true })
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                addMapListener(object : org.osmdroid.events.MapListener {
                    // Kaydirinca yeni gorunen alanin istasyonlari (en fazla saniyede 4 kez)
                    override fun onScroll(event: org.osmdroid.events.ScrollEvent?): Boolean {
                        val t = System.currentTimeMillis()
                        if (t - lastDraw[0] > 250) { lastDraw[0] = t; drawPinClusters(this@apply, holder[0], onTap) }
                        return false
                    }
                    override fun onZoom(event: org.osmdroid.events.ZoomEvent?): Boolean { drawPinClusters(this@apply, holder[0], onTap); return false }
                })
                addOnFirstLayoutListener { _, _, _, _, _ -> drawPinClusters(this, holder[0], onTap) }
                controller.setZoom(if (navOn) 16.0 else 11.0)
                controller.setCenter(GeoPoint(carLat ?: 39.9, carLon ?: 32.85))
                if (dark) overlayManager.tilesOverlay.setColorFilter(darkTileFilter())
                if (route != null) {
                    val line = Polyline(this)
                    line.setPoints(route.vertices.map { GeoPoint(it.lat, it.lon) })
                    line.outlinePaint.color = 0xFF1565C0.toInt()
                    line.outlinePaint.strokeWidth = 9f
                    line.id = "route"
                    line.relatedObject = route
                    overlays.add(line)
                }
                setOnTouchListener { v, _ -> val t = System.currentTimeMillis(); v.tag = t; movedAt = t; false }
                mapRef[0] = this
            }
        },
        update = { map ->
            // 0.67: serbest surus tarifin yoluna tasininca ana cizgi de o yol olur
            if (route != null) (map.overlays.firstOrNull { it is Polyline && it.id == "route" } as? Polyline)?.let { l ->
                if (l.relatedObject !== route) { l.setPoints(route.vertices.map { GeoPoint(it.lat, it.lon) }); l.relatedObject = route; map.invalidate() }
            }
            // Yol tarifi cizgisi (sarj duragina sapmalar dahil gercek yol): degistiyse yenilenir
            val old = map.overlays.firstOrNull { it is Polyline && it.id == "nav" } as Polyline?
            if (navLine == null) { if (old != null) map.overlays.remove(old) }
            else if (old?.relatedObject !== navLine) {
                old?.let { map.overlays.remove(it) }
                val l = Polyline(map)
                l.setPoints(navLine.map { GeoPoint(it[0], it[1]) })
                l.outlinePaint.color = 0xFF29B6F6.toInt()
                l.outlinePaint.strokeWidth = 13f
                l.id = "nav"; l.relatedObject = navLine
                val ri = map.overlays.indexOfFirst { it is Polyline && it.id == "route" }
                map.overlays.add(if (ri >= 0) ri + 1 else 0, l)
                if (old == null && !navMode) map.controller.setZoom(16.0)
            }
            val touched = (map.tag as? Long) ?: 0L
            val follow = System.currentTimeMillis() - touched > 20_000
            // Navigasyonda: arac ekranin alt kisminda (onundeki yol gorunsun), istenirse harita gidis yonune doner
            if (follow) {
                map.setMapCenterOffset(0, if (navMode && map.height > 0) (map.height * 0.25).toInt() else 0)
                val target = if (navMode && headingUp && !bearing.isNaN()) (-bearing).toFloat() else if (navMode && headingUp) map.mapOrientation else 0f
                if (!rotated[0] && kotlin.math.abs(target - map.mapOrientation) > 0.5f) map.mapOrientation = target
                // Hiza gore olcek: otoyolda uzak, sehirde yakin (yalniz yol tarifinde; 0,4 adim esigi titremeyi onler)
                if (navMode) speedZoom(speedKmh)?.let { z ->
                    if (kotlin.math.abs(map.zoomLevelDouble - z) >= 0.4) map.controller.zoomTo(z, 900L)
                }
            }
            holder[0] = pins
            compassDeg = map.mapOrientation
            drawPinClusters(map, holder[0], onTap)
            map.overlays.removeAll { it is Marker && it.id == "car" }
            if (carLat != null && carLon != null) {
                val car = Marker(map)
                car.id = "car"
                car.position = GeoPoint(carLat, carLon)
                car.setInfoWindow(null)
                car.setOnMarkerClickListener { _, _ -> true }
                // Simge ekran duzleminde: harita donukse yon farki kadar cizilir (gidis yonu yukarida ise ok dik)
                val screenBearing = if (bearing.isNaN()) bearing else bearing + map.mapOrientation
                car.icon = android.graphics.drawable.BitmapDrawable(map.context.resources, carIcon(map.context, iconStyle, iconColor, screenBearing))
                car.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                map.overlays.add(car)
                if (follow) map.controller.animateTo(GeoPoint(carLat, carLon))
            }
            map.invalidate()
        }
    )
    selKeys?.let { keys ->
        val sel = pins.filter { pinKey(it) in keys }
        if (sel.isEmpty()) selKeys = null
        else PinCard(sel, Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 64.dp),
            onClose = { selKeys = null }, onPick = { selKeys = setOf(pinKey(it)) }, onGo = onGo?.let { g -> { p: MapPin -> selKeys = null; g(p) } })
    }
    // Pusula: harita donukse gorunur. Elle dondurulduyse otomatik yone doner; navigasyonda "yon yukari / kuzey yukari" degisir
    if (navMode || userRotated || kotlin.math.abs(normDeg(compassDeg)) > 1f) {
        CompassButton(compassDeg, Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(end = 10.dp, bottom = 66.dp)) {
            val m = mapRef[0]
            if (userRotated) {
                rotated[0] = false; userRotated = false
                if (m != null) {
                    val target = if (navMode && headingUp && !bearing.isNaN()) (-bearing).toFloat() else 0f
                    m.mapOrientation = target; compassDeg = target; m.invalidate()
                }
            } else if (navMode) {
                appState.mapHeadingUp = !appState.mapHeadingUp
                if (!appState.mapHeadingUp && m != null) { m.mapOrientation = 0f; compassDeg = 0f; m.invalidate() }
            } else if (m != null) { m.mapOrientation = 0f; compassDeg = 0f; m.invalidate() }
        }
    }
    if (movedAt > 0 && carLat != null && carLon != null) {
        val shape = androidx.compose.foundation.shape.CircleShape
        androidx.compose.foundation.layout.Box(
            Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(10.dp).size(46.dp)
                .shadow(4.dp, shape).background(androidx.compose.material3.MaterialTheme.colorScheme.surface, shape)
                .border(1.5.dp, Brand.cyan, shape)
                .clickable {
                    movedAt = 0
                    mapRef[0]?.let { m -> m.tag = 0L; m.controller.animateTo(GeoPoint(carLat, carLon)) }
                },
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) { Ico(R.drawable.ic_my_location, size = 24.dp, tint = Brand.cyan) }
    }
    }
}

/** -180..180 araligina indirgenmis aci. */
internal fun normDeg(d: Float): Float { var x = d % 360f; if (x > 180f) x -= 360f; if (x < -180f) x += 360f; return x }

/** Pusula dugmesi: kirmizi uc haritanin kuzeyini gosterir (harita ne kadar donukse o kadar doner). */
@Composable
internal fun CompassButton(mapOrientation: Float, modifier: Modifier, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.CircleShape
    val bg = androidx.compose.material3.MaterialTheme.colorScheme.surface
    val ink = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    androidx.compose.foundation.layout.Box(
        modifier.size(46.dp).shadow(4.dp, shape).background(bg, shape)
            .border(1.5.dp, androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClickLabel = L("Haritayı kuzeye ya da gidiş yönüne çevir"), onClick = onClick)
            .semantics { contentDescription = L("Pusula") },
        contentAlignment = androidx.compose.ui.Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(30.dp).rotate(mapOrientation)) {
            val w = size.width; val h = size.height; val cx = w / 2
            val north = androidx.compose.ui.graphics.Path().apply { moveTo(cx, 0f); lineTo(cx + w * 0.18f, h / 2); lineTo(cx - w * 0.18f, h / 2); close() }
            val south = androidx.compose.ui.graphics.Path().apply { moveTo(cx, h); lineTo(cx + w * 0.18f, h / 2); lineTo(cx - w * 0.18f, h / 2); close() }
            drawPath(north, androidx.compose.ui.graphics.Color(0xFFE53935))
            drawPath(south, ink.copy(alpha = 0.55f))
        }
    }
}
