package com.ululazq.gowescompanion.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ululazq.gowescompanion.data.Http
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.ui.theme.Jarak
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
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
private const val START = "berangkat"
private const val DESTINATION = "tujuan"

/** Posisi kamera disimpan di luar peta, supaya peta yang digambar ulang tidak kembali ke kota awal. */
class MapCamera(var lat: Double, var lon: Double, var zoom: Double)

/**
 * Peta jalan dari OpenFreeMap. Peta tidak pernah digeser ke posisi GPS, karena potongan peta yang diminta
 * memberi tahu servernya daerah mana yang sedang dibuka.
 */
@Composable
fun StreetMap(
    camera: MapCamera,
    start: GeoPoint?,
    destination: GeoPoint?,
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
    val view = remember { createMap(context, camera) }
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
                }
                camera.zoom = now.zoom
            }
            ready.setStyle(Style.Builder().fromUri(STYLE_URL)) { loaded ->
                listOf(START, DESTINATION).forEach { loaded.addSource(GeoJsonSource(it)) }
                loaded.addLayer(
                    CircleLayer("$START-titik", START).withProperties(
                        circleRadius(8f), circleColor(colors.background.toArgb()),
                        circleStrokeWidth(4f), circleStrokeColor(colors.onSurface.toArgb()),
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
        }
    }
    LaunchedEffect(style, start) { style?.show(START, start) }
    LaunchedEffect(style, destination) { style?.show(DESTINATION, destination) }
    LaunchedEffect(map, focus) {
        if (focus != null) map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(focus.lat, focus.lon), 14.0))
    }

    Box(modifier) {
        AndroidView({ view }, Modifier.fillMaxSize().semantics { contentDescription = "Peta. Ketuk untuk memilih titik." })
        if (failed) {
            Surface(Modifier.align(Alignment.Center).padding(Jarak.l), shape = MaterialTheme.shapes.large, color = colors.surface) {
                BodyText("Peta tidak bisa dimuat. Cek internet, lalu buka layar ini lagi.", Modifier.padding(Jarak.m))
            }
        }
        // Lisensi data petanya mewajibkan sumbernya terlihat
        Surface(Modifier.align(Alignment.BottomEnd), color = colors.background.copy(alpha = 0.8f)) {
            Text(
                "OpenFreeMap © OpenMapTiles, data OpenStreetMap",
                Modifier.padding(horizontal = Jarak.s, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

private fun Style.show(source: String, point: GeoPoint?) {
    val features = if (point == null) emptyList() else listOf(Feature.fromGeometry(Point.fromLngLat(point.lon, point.lat)))
    getSourceAs<GeoJsonSource>(source)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

private fun createMap(context: Context, camera: MapCamera): MapView {
    MapLibre.getInstance(context)
    HttpRequestUtil.setOkHttpClient(mapClient)
    val options = MapLibreMapOptions.createFromAttributes(context)
        .textureMode(true)
        .logoEnabled(false)
        .compassEnabled(false)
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
private fun MapLifecycle(view: MapView) {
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
