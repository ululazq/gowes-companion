package com.ululazq.gowescompanion.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ululazq.gowescompanion.data.Http
import com.ululazq.gowescompanion.data.OfflineMap
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.WarnaPeta
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
private const val LOAD_MS = 8_000L
private const val START = "berangkat"
private const val DESTINATION = "tujuan"
private const val STOPS = "lewat"

/** Posisi kamera disimpan di luar peta, supaya peta yang digambar ulang tidak kembali ke kota awal. */
class MapCamera(var lat: Double, var lon: Double, var zoom: Double)

/**
 * Peta untuk memilih titik. Daerah yang sudah diunduh digambar dari HP, sisanya dari OpenFreeMap.
 * Peta tidak pernah digeser ke posisi GPS, karena potongan yang diminta memberi tahu servernya daerah yang dibuka.
 */
@Composable
fun StreetMap(
    camera: MapCamera,
    offline: OfflineMap?,
    start: GeoPoint?,
    destination: GeoPoint?,
    stops: List<GeoPoint>,
    focus: GeoPoint?,
    onTap: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val tap by rememberUpdatedState(onTap)
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var failed by remember { mutableStateOf(false) }
    var center by remember { mutableStateOf(GeoPoint(camera.lat, camera.lon)) }
    val local = offline?.covers(center.lat, center.lon)
    val view = remember { createMap(context, camera, colors.background) }
    MapLifecycle(view)

    LaunchedEffect(view) {
        view.addOnDidFailLoadingMapListener { failed = true }
        view.addOnDidFinishLoadingMapListener { failed = false }
        view.getMapAsync { ready ->
            map = ready
            ready.uiSettings.isRotateGesturesEnabled = false
            ready.uiSettings.isTiltGesturesEnabled = false
            ready.addOnMapClickListener { at ->
                tap(GeoPoint(at.latitude, at.longitude))
                true
            }
            ready.addOnCameraIdleListener {
                val now = ready.cameraPosition
                now.target?.let {
                    camera.lat = it.latitude
                    camera.lon = it.longitude
                    center = GeoPoint(it.latitude, it.longitude)
                }
                camera.zoom = now.zoom
            }
        }
    }
    LaunchedEffect(map, offline, local) {
        val ready = map ?: return@LaunchedEffect
        if (offline == null || local == null) return@LaunchedEffect
        style = null
        failed = false
        ready.setStyle(Style.Builder().run { if (local) fromJson(offline.style) else fromUri(STYLE_URL) }) { loaded ->
            loaded.recolor(colors)
            listOf(START, STOPS, DESTINATION).forEach { loaded.addSource(GeoJsonSource(it)) }
            loaded.addLayer(
                CircleLayer("$START-titik", START).withProperties(
                    circleRadius(8f), circleColor(colors.background.toArgb()),
                    circleStrokeWidth(4f), circleStrokeColor(colors.onSurface.toArgb()),
                ),
            )
            loaded.addLayer(
                CircleLayer("$STOPS-titik", STOPS).withProperties(
                    circleRadius(8f), circleColor(colors.onSurface.toArgb()),
                    circleStrokeWidth(4f), circleStrokeColor(colors.background.toArgb()),
                ),
            )
            loaded.addLayer(
                CircleLayer("$DESTINATION-titik", DESTINATION).withProperties(
                    circleRadius(11f), circleColor(colors.onSurface.toArgb()),
                    circleStrokeWidth(5f), circleStrokeColor(colors.background.toArgb()),
                ),
            )
            style = loaded
        }
        // Tanpa internet, MapLibre menunggu terus dan tidak melapor gagal
        delay(LOAD_MS)
        if (style == null) failed = true
    }
    LaunchedEffect(style, start) { style?.show(START, listOfNotNull(start)) }
    LaunchedEffect(style, stops) { style?.show(STOPS, stops) }
    LaunchedEffect(style, destination) { style?.show(DESTINATION, listOfNotNull(destination)) }
    LaunchedEffect(map, focus) {
        if (focus != null) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(focus.lat, focus.lon), 14.0))
    }

    Box(modifier) {
        AndroidView({ view }, Modifier.fillMaxSize().semantics { contentDescription = "Peta. Ketuk untuk memilih titik." })
        if (failed) {
            Surface(Modifier.align(Alignment.Center).padding(Jarak.l), shape = MaterialTheme.shapes.large, color = colors.surface) {
                BodyText("Peta tidak bisa dimuat. Cek internet, atau unduh daerah ini di Lainnya, Peta offline.", Modifier.padding(Jarak.m))
            }
        }
        MapSource(
            if (local == true) "© OpenMapTiles, data OpenStreetMap" else "OpenFreeMap © OpenMapTiles, data OpenStreetMap",
            Modifier.align(Alignment.BottomEnd),
        )
    }
}

/** Lisensi data petanya mewajibkan sumbernya terlihat. */
@Composable
internal fun MapSource(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // Di huruf HP terbesar, tulisan ini tidak boleh menutupi petanya
    val style = MaterialTheme.typography.labelSmall.let { style ->
        val scale = LocalDensity.current.fontScale
        style.copy(fontSize = style.fontSize * (scale.coerceAtMost(1.2f) / scale))
    }
    Surface(modifier, color = colors.background.copy(alpha = 0.8f)) {
        Text(
            text,
            Modifier.padding(horizontal = Jarak.s, vertical = 2.dp),
            style = style,
            color = colors.onSurfaceVariant,
        )
    }
}

private fun Style.show(source: String, points: List<GeoPoint>) {
    val features = points.map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }
    getSourceAs<GeoJsonSource>(source)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Gaya gelap bawaan OpenFreeMap hampir hitam semua, jadi tidak terbaca di luar ruangan. */
internal fun Style.recolor(colors: ColorScheme) = layers.forEach { layer ->
    val id = layer.id
    when (layer) {
        is BackgroundLayer -> layer.setProperties(backgroundColor(colors.background.toArgb()))
        is FillLayer -> layer.setProperties(
            fillColor(
                when {
                    "water" in id -> WarnaPeta.air
                    "wood" in id || "park" in id -> WarnaPeta.hijauan
                    else -> colors.surface
                }.toArgb(),
            ),
        )
        is LineLayer -> layer.setProperties(
            lineColor(
                when {
                    "casing" in id -> colors.background
                    "waterway" in id -> WarnaPeta.air
                    "motorway" in id -> WarnaPeta.tol
                    "highway_major" in id -> WarnaPeta.jalanBesar
                    "highway_minor" in id -> WarnaPeta.jalanKecil
                    else -> colors.outline
                }.toArgb(),
            ),
        )
        is SymbolLayer -> {
            layer.setProperties(textHaloColor(colors.background.toArgb()), textHaloWidth(1.5f))
            if ("place" in id) layer.setProperties(textColor(colors.onSurface.toArgb()), textSize(14f))
            else layer.setProperties(textColor(colors.onSurfaceVariant.toArgb()), textSize(12f))
        }
    }
}

internal fun createMap(context: Context, camera: MapCamera, background: Color): MapView {
    MapLibre.getInstance(context)
    HttpRequestUtil.setOkHttpClient(mapClient)
    val options = MapLibreMapOptions.createFromAttributes(context)
        .textureMode(true)
        .foregroundLoadColor(background.toArgb())
        .logoEnabled(false)
        .compassEnabled(false)
        .attributionEnabled(false)
        .camera(CameraPosition.Builder().target(LatLng(camera.lat, camera.lon)).zoom(camera.zoom).build())
    return MapView(context, options)
}

/** Bawaan MapLibre menyebut nama paket app dan versi HP. */
private val mapClient by lazy {
    OkHttpClient.Builder()
        .addNetworkInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", Http.USER_AGENT).build()) }
        .build()
}

/** MapView masih memakai siklus hidup lama yang harus diteruskan satu per satu dan dibongkar berurutan. */
@Composable
internal fun MapLifecycle(view: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, view) {
        var started = false
        var resumed = false
        fun pause() {
            if (resumed) view.onPause()
            resumed = false
        }
        fun stop() {
            pause()
            if (started) view.onStop()
            started = false
        }
        view.onCreate(null)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (!started) {
                    view.onStart()
                    started = true
                }
                Lifecycle.Event.ON_RESUME -> if (!resumed) {
                    view.onResume()
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE -> pause()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
            view.onDestroy()
        }
    }
}
