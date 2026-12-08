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

private fun darkTileFilter(): android.graphics.ColorMatrixColorFilter {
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
