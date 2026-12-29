package fi.commuther.ui

import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import fi.commuther.core.GeoPoint
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.util.GeoPoint as OsmPoint

private fun GeoPoint.osm() = OsmPoint(lat, lon)

/** OpenStreetMap with an optional route line and markers. The view zooms to a new route. */
@Composable
fun RouteMap(
    route: List<GeoPoint>,
    modifier: Modifier = Modifier,
    markers: List<GeoPoint> = emptyList(),
    onTap: ((GeoPoint) -> Unit)? = null,
    /** Share of the route's height to leave free above it, for controls laid over the map. */
    headroom: Double = 0.0,
) {
    val shown = remember { arrayOfNulls<List<GeoPoint>>(1) }
    Box(modifier.clipToBounds()) {
        AndroidView(
            modifier = Modifier.matchParentSize(),
            factory = { context ->
                MapView(context).apply {
                    setTileSource(TileSourceFactory.MAPNIK)
                    setMultiTouchControls(true)
                    zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
                    controller.setZoom(12.0)
                    controller.setCenter(OsmPoint(60.1845, 24.89))
                }
            },
            update = { map ->
                map.overlays.clear()
                if (onTap != null) {
                    map.overlays.add(
                        MapEventsOverlay(object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: OsmPoint): Boolean {
                                onTap(GeoPoint(p.latitude, p.longitude))
                                return true
                            }

                            override fun longPressHelper(p: OsmPoint) = false
                        }),
                    )
                }
                if (route.size >= 2) {
                    val line = Polyline(map)
                    line.setPoints(route.map { it.osm() })
                    line.outlinePaint.color = Color.rgb(58, 0, 210)
                    line.outlinePaint.strokeWidth = 10f
                    map.overlays.add(line)
                }
                markers.forEachIndexed { index, point ->
                    val marker = Marker(map)
                    marker.position = point.osm()
                    marker.title = if (index == 0) "Start" else "Finish"
                    marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    map.overlays.add(marker)
                }
                if (route.size >= 2 && shown[0] != route) {
                    shown[0] = route
                    val tight = BoundingBox.fromGeoPoints(route.map { it.osm() })
                    // A flat east–west route still needs room, so use its width as a floor.
                    val span = maxOf(tight.latNorth - tight.latSouth, (tight.lonEast - tight.lonWest) * 0.25)
                    val box = BoundingBox(
                        tight.latNorth + span * headroom, tight.lonEast, tight.latSouth, tight.lonWest,
                    )
                    map.addOnFirstLayoutListener { _, _, _, _, _ -> map.zoomToBoundingBox(box, false, 60) }
                    if (map.width > 0) map.zoomToBoundingBox(box, false, 60)
                }
                map.invalidate()
            },
            onRelease = { it.onDetach() },
        )
        Text(
            "© OpenStreetMap contributors",
            fontSize = 10.sp,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                .padding(horizontal = 4.dp),
        )
    }
}
