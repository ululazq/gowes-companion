package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.OfflineMap
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.ride.RidePosition
import com.ululazq.gowescompanion.ui.theme.Jarak
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val ROUTE = "rute"
private const val FAR = 13.0
private const val NEAR = 18.0

/** Posisi digambar di bawah tengah, supaya jalan di depan terlihat lebih jauh. */
private const val AHEAD = 0.3f

/**
 * Peta selama ride. Hanya memakai file di HP, karena peta online akan memberi tahu servernya posisi user.
 * Arah gowes selalu di atas, dan petanya mengikuti posisi sendiri.
 */
@Composable
fun RideMap(
    offline: OfflineMap,
    position: RidePosition?,
    start: GeoPoint,
    line: List<GeoPoint>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var height by remember { mutableStateOf(0) }
    var zoom by rememberSaveable { mutableDoubleStateOf(16.0) }
    val view = remember { createMap(context, MapCamera(start.lat, start.lon, zoom), colors.background).apply { setMaximumFps(20) } }
    MapLifecycle(view)

    LaunchedEffect(view) { view.getMapAsync { map = it } }
    LaunchedEffect(map, offline) {
        style = null
        map?.setStyle(Style.Builder().fromJson(offline.style)) { loaded ->
            loaded.recolor(colors)
            loaded.addSource(GeoJsonSource(ROUTE))
            val route = listOf("tepi" to 11f, "garis" to 6f).map { (name, width) ->
                LineLayer("$ROUTE-$name", ROUTE).withProperties(
                    lineColor((if (name == "tepi") colors.background else colors.onSurface).toArgb()), lineWidth(width),
                    lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
                )
            }
            // Di atas semua jalan, tapi di bawah nama tempat
            var below = loaded.layers.last { it !is SymbolLayer }.id
            route.forEach {
                loaded.addLayerAbove(it, below)
                below = it.id
            }
            style = loaded
        }
    }
    LaunchedEffect(style, line) {
        if (line.size > 1) {
            style?.getSourceAs<GeoJsonSource>(ROUTE)?.setGeoJson(LineString.fromLngLats(line.map { Point.fromLngLat(it.lon, it.lat) }))
        }
    }
    LaunchedEffect(map, position, zoom, height) {
        val at = position?.point ?: start
        val camera = CameraPosition.Builder()
            .target(LatLng(at.lat, at.lon))
            .zoom(zoom)
            .bearing(position?.heading ?: 0.0)
            .padding(0.0, height * AHEAD.toDouble(), 0.0, 0.0)
            .build()
        map?.animateCamera(CameraUpdateFactory.newCameraPosition(camera), 1_000)
    }

    Box(modifier.clip(MaterialTheme.shapes.large).onSizeChanged { height = it.height }) {
        AndroidView({ view }, Modifier.fillMaxSize())
        // Menahan sentuhan supaya jari yang menggeser layar tidak ikut menggeser petanya
        Box(Modifier.fillMaxSize().pointerInput(Unit) {}.semantics { contentDescription = "Peta posisimu. Arah gowes di atas." })
        if (position != null) {
            Marker(position.heading != null, Modifier.align(BiasAlignment(0f, AHEAD)))
        }
        Surface(Modifier.align(Alignment.TopStart).padding(Jarak.sm), shape = MaterialTheme.shapes.medium, color = colors.surface) {
            TextAction("Tutup peta", onClose)
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(Jarak.s)) {
            ZoomButton(R.drawable.ic_add, "Perbesar peta", zoom < NEAR) { zoom++ }
            ZoomButton(R.drawable.ic_remove, "Perkecil peta", zoom > FAR) { zoom-- }
        }
        MapSource("© OpenMapTiles, data OpenStreetMap", Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun Marker(moving: Boolean, modifier: Modifier) {
    val fill = MaterialTheme.colorScheme.onSurface
    val edge = MaterialTheme.colorScheme.background
    Canvas(modifier.size(44.dp)) {
        val s = size.width
        if (!moving) {
            drawCircle(edge, s * 0.32f)
            drawCircle(fill, s * 0.2f)
            return@Canvas
        }
        val arrow = Path().apply {
            moveTo(s * 0.5f, s * 0.12f)
            lineTo(s * 0.8f, s * 0.84f)
            lineTo(s * 0.5f, s * 0.68f)
            lineTo(s * 0.2f, s * 0.84f)
            close()
        }
        drawPath(arrow, edge, style = Stroke(s * 0.22f, join = StrokeJoin.Round))
        drawPath(arrow, fill)
    }
}

@Composable
private fun ZoomButton(icon: Int, name: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(Modifier.padding(Jarak.xs), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface) {
        IconButton(onClick, Modifier.size(48.dp), enabled = enabled) { Icon(painterResource(icon), contentDescription = name) }
    }
}
