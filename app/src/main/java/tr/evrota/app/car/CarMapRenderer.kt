package tr.evrota.app.car

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.View
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import tr.evrota.app.Journey
import tr.evrota.app.Nav
import tr.evrota.app.darkTileFilter
import tr.evrota.app.dotIcon
import tr.evrota.app.initOsmdroid

/**
 * Android Auto haritasi: host'un verdigi yuzeye (Surface) osmdroid haritasini kendimiz cizeriz.
 * Ekranda olmayan bir MapView olculur, yerlestirilir ve her guncellemede yuzeyin tuvaline cizilir.
 * Harita araci izler (gorunur alanin ortasina yakin); kullanici kaydirirsa 15 sn sonra araca doner.
 */
class CarMapRenderer(private val ctx: CarContext) : SurfaceCallback {
    private val main = Handler(Looper.getMainLooper())
    private var surface: Surface? = null
    private var width = 0
    private var height = 0
    private var visible: Rect? = null
    private var lastRender = 0L
    private var pending = false
    private var userMovedMs = 0L
    private var zoom = 15.0
    private var lastRouteSig = 0
    private val icons = HashMap<String, android.graphics.drawable.BitmapDrawable>()
    private fun icon(color: Int, label: String?, size: Int) = icons.getOrPut("${color}/${label}/${size}") { dotIcon(ctx, color, label, size) }

    /** Haritada gosterilecek istasyonlar (ekran listesiyle ayni). */
    var stations: List<CarStation> = emptyList()
    /** 0.59: telefonla ayni isaretler (yon renkleri, kumeleme, sade/tam secimi). Bos degilse stations yerine cizilir. */
    var pins: List<tr.evrota.app.MapPin> = emptyList()
        set(v) { field = v; requestRender() }
    /** Aracin konumu ve yonu. */
    var car: DoubleArray? = null
        set(v) { field = v; requestRender() }

    data class CarStation(val lat: Double, val lon: Double, val count: Int, val color: Int)

    private val map: MapView by lazy {
        initOsmdroid(ctx)
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            isTilesScaledToDpi = true
            setMultiTouchControls(false)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(zoom)
            controller.setCenter(GeoPoint(39.92, 32.85))
            // Ekranda olmayan haritada karo yuklenince invalidate ise yaramaz: kendimiz yeniden cizeriz
            tileProvider.tileRequestCompleteHandlers.add(Handler(Looper.getMainLooper()) { requestRender(); true })
        }
    }

    override fun onSurfaceAvailable(c: SurfaceContainer) {
        surface = c.surface
        width = c.width; height = c.height
        if (width <= 0 || height <= 0) return
        map.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        map.layout(0, 0, width, height)
        requestRender()
    }

    override fun onSurfaceDestroyed(c: SurfaceContainer) { surface = null }
    override fun onVisibleAreaChanged(r: Rect) { visible = r; requestRender() }
    override fun onStableAreaChanged(r: Rect) { if (visible == null) visible = r; requestRender() }

    override fun onScroll(dx: Float, dy: Float) {
        map.scrollBy(dx.toInt(), dy.toInt())
        userMovedMs = System.currentTimeMillis()
        requestRender()
    }

    override fun onScale(fx: Float, fy: Float, scale: Float) {
        zoom = (zoom + Math.log(scale.toDouble()) / Math.log(2.0)).coerceIn(5.0, 19.0)
        manualZoomMs = System.currentTimeMillis()
        map.controller.setZoom(zoom)
        requestRender()
    }

    fun zoomBy(d: Double) { zoom = (zoom + d).coerceIn(5.0, 19.0); map.controller.setZoom(zoom); manualZoomMs = System.currentTimeMillis(); requestRender() }
    /** Elle yakinlastirma: bir sure hiza gore olcek devreye girmez. */
    private var manualZoomMs = 0L
    fun recenter() { userMovedMs = 0; requestRender() }

    /** En fazla saniyede 5 cizim. */
    fun requestRender() {
        if (pending) return
        val wait = maxOf(0L, 200 - (System.currentTimeMillis() - lastRender))
        pending = true
        main.postDelayed({ pending = false; render() }, wait)
    }

    private fun render() {
        val s = surface ?: return
        if (!s.isValid || width <= 0) return
        lastRender = System.currentTimeMillis()
        try {
            updateOverlays()
            val c = s.lockCanvas(null)
            try {
                c.drawColor(if (ctx.isDarkMode) 0xFF101418.toInt() else 0xFFEDEDED.toInt())
                map.draw(c)
                drawSpeedLimit(c)
            } finally { s.unlockCanvasAndPost(c) }
        } catch (e: Exception) { }
    }

    /** Hiz siniri levhasi: gorunur alanin sol altinda; asiliyorsa ici kirmizi. Bilinmiyorsa cizilmez. */
    private fun drawSpeedLimit(c: Canvas) {
        val lim = if (Nav.enabled) Nav.speedLimit else 0
        if (lim <= 0) return
        val v = visible ?: Rect(0, 0, width, height)
        val r = (minOf(v.width(), v.height()) * 0.075f).coerceIn(26f, 60f)
        val cx = v.left + r + r * 0.5f; val cy = v.bottom - r - r * 0.5f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val over = !Journey.carSpeedKmh.isNaN() && Journey.carSpeedKmh > lim + 5
        p.color = if (over) 0xFFFFCDD2.toInt() else 0xFFFFFFFF.toInt(); p.style = Paint.Style.FILL
        c.drawCircle(cx, cy, r, p)
        p.color = 0xFFD32F2F.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.18f
        c.drawCircle(cx, cy, r - p.strokeWidth / 2, p)
        p.style = Paint.Style.FILL; p.color = 0xFF111111.toInt(); p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = r * (if (lim >= 100) 0.78f else 0.95f)
        c.drawText(lim.toString(), cx, cy - (p.descent() + p.ascent()) / 2, p)
    }

    private fun updateOverlays() {
        val m = map
        m.overlayManager.tilesOverlay.setColorFilter(if (ctx.isDarkMode) darkTileFilter() else null)
        // Gorunur alan ortasi: host'un kartlari haritanin bir bolumunu kaplar
        // Gorunur alan ortasi (host kartlari haritanin bir bolumunu kaplar); navigasyonda arac bu alanin alt kismina
        val nav = Nav.enabled && Nav.polyline() != null
        val headingUp = nav && tr.evrota.app.AppState.get(ctx).mapHeadingUp
        val v = visible ?: Rect(0, 0, width, height)
        if (System.currentTimeMillis() - userMovedMs > 15_000) {
            m.setMapCenterOffset(v.centerX() - width / 2, v.centerY() - height / 2 + if (nav) (v.height() * 0.25).toInt() else 0)
            val cb = car?.let { if (it.size > 2) it[2] else Double.NaN } ?: Double.NaN
            val target = if (headingUp && !cb.isNaN()) (-cb).toFloat() else if (headingUp) m.mapOrientation else 0f
            if (Math.abs(target - m.mapOrientation) > 0.5f) m.mapOrientation = target
            if (nav && System.currentTimeMillis() - manualZoomMs > 60_000) tr.evrota.app.speedZoom(Journey.carSpeedKmh)?.let { z ->
                if (Math.abs(zoom - z) >= 0.4) { zoom = z; m.controller.setZoom(zoom) }
            }
        }
        val line = Nav.polyline() ?: Journey.ctxRoute?.vertices?.map { doubleArrayOf(it.lat, it.lon) }
        val sig = System.identityHashCode(line)
        if (sig != lastRouteSig) {
            lastRouteSig = sig
            m.overlays.removeAll { it is Polyline }
            if (line != null && line.size > 1) {
                val pl = Polyline(m)
                pl.setPoints(line.map { GeoPoint(it[0], it[1]) })
                pl.outlinePaint.color = 0xFF1E88E5.toInt()
                pl.outlinePaint.strokeWidth = 14f
                pl.outlinePaint.strokeCap = Paint.Cap.ROUND
                m.overlays.add(0, pl)
            }
        }
        m.overlays.removeAll { it is Marker && it.id == "car" }
        // Istasyonlar telefondaki kurallarla (kumeleme, renk, gorunen alan); stations eski yol (yedek)
        val pinList = if (pins.isNotEmpty()) pins else stations.map {
            tr.evrota.app.MapPin(it.lat, it.lon, it.count, it.color, "", 0.0, 0.0)
        }
        tr.evrota.app.drawPinClusters(m, pinList, null)
        val c = car
        if (c != null) {
            val mk = Marker(m)
            mk.id = "car"
            mk.position = GeoPoint(c[0], c[1])
            // Secilen arac simgesi, gidis yonune dondurulmus (yon 5 derecelik adimlarla onbellekte)
            val st = tr.evrota.app.AppState.get(ctx)
            // Ekran duzleminde yon: harita donukse fark kadar
            val b = if (c.size > 2 && !c[2].isNaN()) Math.round((c[2] + m.mapOrientation) / 5.0) * 5.0 else Double.NaN
            val col = tr.evrota.app.CAR_COLORS[st.carIconColor.coerceIn(0, tr.evrota.app.CAR_COLORS.size - 1)].first
            mk.icon = icons.getOrPut("car/${st.carIconStyle}/${col}/${b}") {
                android.graphics.drawable.BitmapDrawable(ctx.resources, tr.evrota.app.carIcon(ctx, st.carIconStyle, col, b, 40))
            }
            mk.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            m.overlays.add(mk)
            if (System.currentTimeMillis() - userMovedMs > 15_000) m.controller.setCenter(GeoPoint(c[0], c[1]))
        }
    }

    companion object {
        /** Metinden simge (manevra oku, +, − ...): beyaz, saydam zemin. */
        fun textIcon(ctx: CarContext, text: String, tint: Int = 0xFFFFFFFF.toInt()): CarIcon {
            val px = 128
            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = tint; p.textSize = px * 0.8f; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
            c.drawText(text, px / 2f, px / 2f - (p.descent() + p.ascent()) / 2, p)
            return CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build()
        }
    }
}
