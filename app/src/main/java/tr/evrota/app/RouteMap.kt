package tr.evrota.app

import androidx.compose.runtime.Composable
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
fun RouteMap(route: Route, result: PlanResult?, modifier: Modifier = Modifier) {
    val dark = LocalDark.current
    AndroidView(
        // Harita gorunumu kendi alaninin disina cizebiliyor (sekme cubugunu orter); kirpiyoruz.
        modifier = modifier.clipToBounds(),
        onRelease = { it.onDetach() },
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                controller.setZoom(7.0)
                controller.setCenter(GeoPoint(38.3, 31.2))
                // Koyu temada harita karolari: renkler ters cevrilip ton 180 derece dondurulur (su mavi, park yesil kalir)
                if (dark) overlayManager.tilesOverlay.setColorFilter(darkTileFilter())
            }
        },
        update = { map ->
            map.overlays.clear()
            val points = route.vertices.map { GeoPoint(it.lat, it.lon) }

            val line = Polyline(map)
            line.setPoints(points)
            line.outlinePaint.color = 0xFF1565C0.toInt()
            line.outlinePaint.strokeWidth = 9f
            map.overlays.add(line)

            val start = Marker(map)
            start.position = points.first()
            start.title = "Başlangıç: " + route.start().name
            start.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            map.overlays.add(start)

            val end = Marker(map)
            end.position = points.last()
            end.title = "Varış: " + route.end().name
            end.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            map.overlays.add(end)

            result?.stops?.forEachIndexed { i, s ->
                val m = Marker(map)
                m.position = GeoPoint(s.site.lat, s.site.lon)
                m.title = "${i + 1}. durak: ${s.site.name}"
                m.snippet = String.format(TR, "%%%.0f → %%%.0f, ~%.0f dk", s.arriveSocPct, s.departSocPct, s.chargeMin)
                m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                map.overlays.add(m)
            }

            map.post {
                if (map.width > 0 && map.height > 0) {
                    map.zoomToBoundingBox(BoundingBox.fromGeoPoints(points), false, 60)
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
internal fun dotIcon(ctx: android.content.Context, fill: Int, label: String?, sizeDp: Int): android.graphics.drawable.BitmapDrawable {
    val d = ctx.resources.displayMetrics.density
    val px = (sizeDp * d).toInt()
    val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    p.color = 0xFFFFFFFF.toInt(); c.drawCircle(px / 2f, px / 2f, px / 2f, p)
    p.color = fill; c.drawCircle(px / 2f, px / 2f, px / 2f - 2.5f * d, p)
    if (label != null) {
        p.color = 0xFFFFFFFF.toInt(); p.textSize = px * 0.48f; p.textAlign = android.graphics.Paint.Align.CENTER
        p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        c.drawText(label, px / 2f, px / 2f - (p.descent() + p.ascent()) / 2, p)
    }
    return android.graphics.drawable.BitmapDrawable(ctx.resources, bmp)
}

/**
 * Istasyon isaretleri: ekranda ust uste binenler (36 dp'den yakin) tek dairede birlesir,
 * dairede toplam istasyon sayisi yazar (tek istasyonlu tek nokta = duz nokta).
 */
private fun drawStationClusters(map: MapView, ahead: List<tr.evrota.engine.FreeDrive.Ahead>) {
    map.overlays.removeAll { it is Marker && it.id == "st" }
    val proj = map.projection
    val minPx = 36 * map.context.resources.displayMetrics.density
    val clusters = ArrayList<Pair<android.graphics.Point, MutableList<tr.evrota.engine.FreeDrive.Ahead>>>()
    for (a in ahead) {   // mesafe sirasinda: kumenin merkezi en yakin istasyon
        val pt = proj.toPixels(GeoPoint(a.site.lat, a.site.lon), null)
        val c = clusters.firstOrNull { Math.hypot((it.first.x - pt.x).toDouble(), (it.first.y - pt.y).toDouble()) < minPx }
        if (c != null) c.second.add(a) else clusters.add(pt to mutableListOf(a))
    }
    for ((_, list) in clusters) {
        val a = list[0]
        val n = list.sumOf { it.site.stations.size }
        val m = Marker(map)
        m.id = "st"
        m.position = GeoPoint(a.site.lat, a.site.lon)
        if (list.size == 1) {
            m.title = prettyName(a.site.name) + if (n > 1) " ($n istasyon)" else ""
            m.snippet = String.format(TR, "%.0f km · %.0f kW", a.distKm, a.site.maxKw())
        } else {
            m.title = "${list.size} nokta · $n istasyon"
            m.snippet = list.take(4).joinToString("<br>") { String.format(TR, "%.0f km · %s", it.distKm, prettyName(it.site.name)) } +
                (if (list.size > 4) "<br>…" else "")
        }
        val color = if (!a.reachable) 0xFF9E9E9E.toInt() else if (list.any { it.lastSafe }) 0xFFE08A00.toInt() else 0xFF2E9E6A.toInt()
        m.icon = dotIcon(map.context, color, if (n > 1) "$n" else null, if (n > 1) (if (n > 99) 32 else 28) else 18)
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        // Arac isareti hep ustte kalsin
        val carIdx = map.overlays.indexOfFirst { it is Marker && it.id == "car" }
        if (carIdx >= 0) map.overlays.add(carIdx, m) else map.overlays.add(m)
    }
    map.invalidate()
}

/**
 * Canli surus haritasi: rota, aracin konumu ve yakin istasyonlar (ust uste binenler birlesir).
 * Harita araci izler; kullanici kaydirirsa 20 sn sonra tekrar araca doner.
 */
@Composable
fun LiveDriveMap(route: Route?, carLat: Double?, carLon: Double?, ahead: List<tr.evrota.engine.FreeDrive.Ahead>, modifier: Modifier = Modifier) {
    val dark = LocalDark.current
    // Yakinlastirma degisince kumeler yeniden hesaplansin diye son liste burada tutulur
    val holder = androidx.compose.runtime.remember { arrayOf<List<tr.evrota.engine.FreeDrive.Ahead>>(emptyList()) }
    AndroidView(
        modifier = modifier.clipToBounds(),
        onRelease = { it.onDetach() },
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                setMultiTouchControls(true)
                zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
                addMapListener(object : org.osmdroid.events.MapListener {
                    override fun onScroll(event: org.osmdroid.events.ScrollEvent?) = false
                    override fun onZoom(event: org.osmdroid.events.ZoomEvent?): Boolean { drawStationClusters(this@apply, holder[0]); return false }
                })
                addOnFirstLayoutListener { _, _, _, _, _ -> drawStationClusters(this, holder[0]) }
                controller.setZoom(11.0)
                controller.setCenter(GeoPoint(carLat ?: 39.9, carLon ?: 32.85))
                if (dark) overlayManager.tilesOverlay.setColorFilter(darkTileFilter())
                if (route != null) {
                    val line = Polyline(this)
                    line.setPoints(route.vertices.map { GeoPoint(it.lat, it.lon) })
                    line.outlinePaint.color = 0xFF1565C0.toInt()
                    line.outlinePaint.strokeWidth = 9f
                    line.id = "route"
                    overlays.add(line)
                }
                setOnTouchListener { v, _ -> v.tag = System.currentTimeMillis(); false }
            }
        },
        update = { map ->
            holder[0] = ahead.take(8)
            drawStationClusters(map, holder[0])
            map.overlays.removeAll { it is Marker && it.id == "car" }
            if (carLat != null && carLon != null) {
                val car = Marker(map)
                car.id = "car"
                car.position = GeoPoint(carLat, carLon)
                car.title = "Aracın konumu"
                car.icon = dotIcon(map.context, 0xFF1E88E5.toInt(), null, 22)
                car.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                map.overlays.add(car)
                val touched = (map.tag as? Long) ?: 0L
                if (System.currentTimeMillis() - touched > 20_000) map.controller.animateTo(GeoPoint(carLat, carLon))
            }
            map.invalidate()
        }
    )
}
