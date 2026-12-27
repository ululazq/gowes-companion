package com.ululazq.gowescompanion.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.data.OfflineMap
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.MapFit
import java.time.LocalDateTime
import kotlin.math.hypot
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory.iconAllowOverlap
import org.maplibre.android.style.layers.PropertyFactory.iconIgnorePlacement
import org.maplibre.android.style.layers.PropertyFactory.iconImage
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private const val STOPS = "berhenti"
private const val CHOSEN = "dipilih"
private const val IMAGE = "gambar"
private const val TAP_DP = 28

/** Tempat berhenti menurut rencana ride. [place] letak tempatnya, atau titik di rute kalau tidak ada yang tercatat. */
data class MapStop(val at: LocalDateTime, val title: String, val detail: String, val place: GeoPoint, val sleep: Boolean, val day: Int)

/** Garis rute dan tempat berhentinya di peta jalan. Angkanya digambar sendiri supaya tetap muncul tanpa font peta. */
@Composable
internal fun RouteStreetMap(
    state: MapState,
    camera: MapCamera,
    offline: OfflineMap?,
    line: List<GeoPoint>,
    stops: List<MapStop>,
    chosen: Int?,
    onChoose: (Int) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    onDevice: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    BaseMap(
        state, camera, offline, description,
        onTap = { at ->
            val screen = state.map?.projection
            if (screen != null) {
                val finger = screen.toScreenLocation(at)
                val near = stops.indices.map { i ->
                    val p = screen.toScreenLocation(LatLng(stops[i].place.lat, stops[i].place.lon))
                    i to hypot(p.x - finger.x, p.y - finger.y)
                }.minByOrNull { it.second }
                if (near != null && near.second <= with(density) { TAP_DP.dp.toPx() }) onChoose(near.first)
            }
        },
        dress = { style ->
            style.addRouteLine(colors)
            style.addSource(GeoJsonSource(STOPS))
            style.addDot("$STOPS-titik", STOPS, 5f, 2f, colors.onSurface, colors.background)
            style.addStart(colors)
            style.addDestination(colors)
            style.addSource(GeoJsonSource(CHOSEN))
            // Angka yang bertumpuk disembunyikan sampai petanya diperbesar, titiknya tetap ada
            style.addLayer(SymbolLayer("$STOPS-angka", STOPS).withProperties(iconImage(Expression.get(IMAGE)), iconAllowOverlap(false)))
            style.addLayer(
                SymbolLayer("$CHOSEN-angka", CHOSEN).withProperties(iconImage(Expression.get(IMAGE)), iconAllowOverlap(true), iconIgnorePlacement(true)),
            )
        },
        modifier = modifier, onDevice = onDevice, keepRoute = true,
    )
    LaunchedEffect(state.style, line) {
        val style = state.style ?: return@LaunchedEffect
        style.showRoute(line)
        style.showEnds(line)
    }
    LaunchedEffect(state.style, stops) {
        val style = state.style ?: return@LaunchedEffect
        stops.forEachIndexed { i, stop -> style.addImage("$STOPS-$i", badge(context, colors, i + 1, stop.sleep, chosen = false)) }
        style.showBadges(STOPS, stops.mapIndexed { i, stop -> "$STOPS-$i" to stop.place })
    }
    LaunchedEffect(state.style, stops, chosen) {
        val style = state.style ?: return@LaunchedEffect
        val stop = chosen?.let(stops::getOrNull)
        if (chosen != null && stop != null) style.addImage(CHOSEN, badge(context, colors, chosen + 1, stop.sleep, chosen = true))
        style.showBadges(CHOSEN, listOfNotNull(stop?.let { CHOSEN to it.place }))
    }
}

private fun Style.showBadges(source: String, badges: List<Pair<String, GeoPoint>>) {
    val features = badges.map { (image, at) ->
        Feature.fromGeometry(Point.fromLngLat(at.lon, at.lat)).apply { addStringProperty(IMAGE, image) }
    }
    getSourceAs<GeoJsonSource>(source)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Menginap dibuat kotak, supaya beda dari istirahat tanpa mengandalkan warna. */
private fun badge(context: Context, colors: ColorScheme, number: Int, sleep: Boolean, chosen: Boolean): Bitmap {
    val dp = context.resources.displayMetrics.density
    val size = (if (chosen) 44 else 32) * dp
    val edge = 3 * dp
    val bitmap = createBitmap(size.toInt(), size.toInt())
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun shape(inset: Float, color: Int) {
        paint.color = color
        val corner = if (sleep) size * 0.2f else size / 2
        canvas.drawRoundRect(inset, inset, size - inset, size - inset, corner, corner, paint)
    }
    val light = colors.onSurface.toArgb()
    val dark = colors.background.toArgb()
    shape(0f, if (chosen) dark else light)
    shape(edge, if (chosen) light else dark)
    paint.color = if (chosen) dark else light
    paint.typeface = ResourcesCompat.getFont(context, R.font.barlow_semicondensed_bold)
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = size * if (number < 100) 0.52f else 0.4f
    canvas.drawText("$number", size / 2, size / 2 - (paint.ascent() + paint.descent()) / 2, paint)
    return bitmap
}

/** Kamera yang memuat seluruh rute. [rightDp] lebar tombol di sisi kanan yang tidak boleh menutupi rutenya. */
internal fun fitRoute(line: List<GeoPoint>, widthDp: Float, heightDp: Float, rightDp: Float = 0f): MapCamera {
    val margin = 64.0
    val fit = MapFit.of(line, (widthDp - margin).coerceAtLeast(margin), (heightDp - margin).coerceAtLeast(margin), rightDp.toDouble())
    return MapCamera(fit.center.lat, fit.center.lon, fit.zoom)
}

/** Peta diam di Detail rute. Hanya dari file di HP, jadi membuka detail tidak memberi tahu server mana pun. */
@Composable
fun RoutePreviewMap(offline: OfflineMap, line: List<GeoPoint>, stops: List<MapStop>, description: String, onOpen: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp).clip(MaterialTheme.shapes.large)) {
        val camera = remember(line, maxWidth) { fitRoute(line, maxWidth.value, maxHeight.value) }
        RouteStreetMap(remember { MapState() }, camera, offline, line, stops, null, {}, description, Modifier.fillMaxSize(), onDevice = true)
        // Menahan sentuhan supaya jari yang menggulir layar tidak menggeser petanya
        Box(Modifier.fillMaxSize().clickable(onClickLabel = "Buka peta", onClick = onOpen).semantics { contentDescription = description })
    }
}
