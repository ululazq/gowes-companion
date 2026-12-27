package com.ululazq.gowescompanion.ui

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.backgroundColor
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.fillColor
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloColor
import org.maplibre.android.style.layers.PropertyFactory.textHaloWidth
import org.maplibre.android.style.layers.PropertyFactory.textSize
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val STYLE_URL = "https://tiles.openfreemap.org/styles/dark"
private const val LOAD_MS = 8_000L
private const val START = "berangkat"
private const val DESTINATION = "tujuan"
private const val STOPS = "lewat"
private const val ROUTE = "rute"

/** Peta yang pernah dibuka mungkin masih tersimpan, jadi tanpa internet tetap dicoba sebentar. */
private const val CACHE_MS = 2_000L
private const val PLAIN_STYLE = """{"version":8,"sources":{},"layers":[{"id":"background","type":"background"}]}"""

/** Posisi kamera disimpan di luar peta, supaya peta yang digambar ulang tidak kembali ke kota awal. */
class MapCamera(var lat: Double, var lon: Double, var zoom: Double)

/** Isi peta yang sedang tampil. [style] null selama gayanya dimuat. */
@Stable
internal class MapState {
    var map by mutableStateOf<MapLibreMap?>(null)
    var style by mutableStateOf<Style?>(null)
    var failed by mutableStateOf(false)
}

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
    val colors = MaterialTheme.colorScheme
    val state = remember { MapState() }
    BaseMap(
        state, camera, offline, "Peta. Ketuk untuk memilih titik.",
        onTap = { onTap(GeoPoint(it.latitude, it.longitude)) },
        dress = { style ->
            style.addStart(colors)
            style.addSource(GeoJsonSource(STOPS))
            style.addDot("$STOPS-titik", STOPS, 8f, 4f, colors.onSurface, colors.background)
            style.addDestination(colors)
        },
        modifier = modifier,
    )
    // Dibaca lagi di dalam efek, karena MapLibre crash kalau gaya yang baru saja diganti masih dipakai
    LaunchedEffect(state.style, start) { state.style?.show(START, listOfNotNull(start)) }
    LaunchedEffect(state.style, stops) { state.style?.show(STOPS, stops) }
    LaunchedEffect(state.style, destination) { state.style?.show(DESTINATION, listOfNotNull(destination)) }
    LaunchedEffect(state.map, focus) {
        if (focus != null) state.map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(focus.lat, focus.lon), 14.0))
    }
}

/**
 * [dress] menambah lapisan sendiri tiap gaya petanya dimuat. [onDevice] hanya memakai file di HP.
 * [keepRoute] tetap menggambar lapisan itu di latar kosong kalau peta jalannya tidak bisa dimuat.
 */
@Composable
internal fun BaseMap(
    state: MapState,
    camera: MapCamera,
    offline: OfflineMap?,
    description: String,
    onTap: (LatLng) -> Unit,
    dress: (Style) -> Unit,
    modifier: Modifier = Modifier,
    onDevice: Boolean = false,
    keepRoute: Boolean = false,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val tap by rememberUpdatedState(onTap)
    var center by remember { mutableStateOf(GeoPoint(camera.lat, camera.lon)) }
    var plain by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val local = if (onDevice) true else offline?.covers(center.lat, center.lon)
    val view = remember { createMap(context, camera, colors.background) }
    MapLifecycle(view)

    // MapLibre mengisi keterangannya sendiri dalam bahasa Inggris, dan itu yang dibaca TalkBack
    LaunchedEffect(view, description) { view.contentDescription = description }
    LaunchedEffect(view) {
        view.addOnDidFailLoadingMapListener { state.failed = true }
        view.addOnDidFinishLoadingMapListener { state.failed = plain }
        view.getMapAsync { ready ->
            state.map = ready
            ready.uiSettings.isRotateGesturesEnabled = false
            ready.uiSettings.isTiltGesturesEnabled = false
            ready.addOnMapClickListener { at ->
                tap(at)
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
    LaunchedEffect(state.map, offline, local, attempt) {
        val ready = state.map ?: return@LaunchedEffect
        if (offline == null || local == null) return@LaunchedEffect
        state.style = null
        state.failed = false
        plain = false
        val dressed = Style.OnStyleLoaded { loaded ->
            loaded.recolor(colors)
            dress(loaded)
            state.style = loaded
        }
        ready.setStyle(Style.Builder().run { if (local) fromJson(offline.style) else fromUri(STYLE_URL) }, dressed)
        // Tanpa internet, MapLibre menunggu terus dan tidak melapor gagal
        delay(if (context.isOnline()) LOAD_MS else CACHE_MS)
        if (state.style != null) return@LaunchedEffect
        state.failed = true
        if (keepRoute) {
            plain = true
            ready.setStyle(Style.Builder().fromJson(PLAIN_STYLE), dressed)
        }
    }

    Box(modifier) {
        AndroidView({ view }, Modifier.fillMaxSize())
        if (state.failed) {
            Surface(
                Modifier.align(if (keepRoute) Alignment.TopCenter else Alignment.Center).padding(if (keepRoute) Jarak.sm else Jarak.l),
                shape = MaterialTheme.shapes.large, color = colors.surface,
            ) {
                Column(Modifier.padding(Jarak.m)) {
                    BodyText("Peta tidak bisa dimuat. Cek internet, atau unduh daerah ini di Lainnya, Peta offline.")
                    if (keepRoute) TextAction("Muat lagi", { attempt++ })
                }
            }
        }
        MapSource(
            if (local == true) "© OpenMapTiles, data OpenStreetMap" else "OpenFreeMap © OpenMapTiles, data OpenStreetMap",
            Modifier.align(Alignment.BottomEnd),
        )
    }
}

private fun Context.isOnline() = getSystemService(ConnectivityManager::class.java).activeNetwork != null

internal fun Style.addDot(id: String, source: String, radius: Float, edgeWidth: Float, fill: Color, edge: Color) = addLayer(
    CircleLayer(id, source).withProperties(
        circleRadius(radius), circleColor(fill.toArgb()), circleStrokeWidth(edgeWidth), circleStrokeColor(edge.toArgb()),
    ),
)

internal fun Style.addStart(colors: ColorScheme) {
    addSource(GeoJsonSource(START))
    addDot("$START-titik", START, 8f, 4f, colors.background, colors.onSurface)
}

internal fun Style.addDestination(colors: ColorScheme) {
    addSource(GeoJsonSource(DESTINATION))
    addDot("$DESTINATION-titik", DESTINATION, 11f, 5f, colors.onSurface, colors.background)
}

internal fun Style.showEnds(line: List<GeoPoint>) {
    show(START, line.take(1))
    show(DESTINATION, line.takeLast(1))
}

/** Di atas semua jalan, tapi di bawah nama tempat. */
internal fun Style.addRouteLine(colors: ColorScheme) {
    addSource(GeoJsonSource(ROUTE))
    var below = layers.last { it !is SymbolLayer }.id
    listOf("tepi" to 11f, "garis" to 6f).forEach { (name, width) ->
        val layer = LineLayer("$ROUTE-$name", ROUTE).withProperties(
            lineColor((if (name == "tepi") colors.background else colors.onSurface).toArgb()), lineWidth(width),
            lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        )
        addLayerAbove(layer, below)
        below = layer.id
    }
}

internal fun Style.showRoute(line: List<GeoPoint>) {
    if (line.size > 1) getSourceAs<GeoJsonSource>(ROUTE)?.setGeoJson(LineString.fromLngLats(line.map { Point.fromLngLat(it.lon, it.lat) }))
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
