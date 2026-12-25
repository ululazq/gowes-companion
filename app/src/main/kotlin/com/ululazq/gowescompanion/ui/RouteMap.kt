package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ululazq.gowescompanion.domain.GeoPoint
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.ui.theme.Jarak

private val MapHeight = 300.dp
private val MapPadding = 24.dp

/** Bentuk rute saja, tanpa peta jalan. Gambar jalan harus diunduh dari internet, dan app ini tidak punya izinnya. */
@Composable
fun RouteMap(points: List<GeoPoint>, description: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val background = colors.surfaceContainer
    val line = colors.onSurface
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val fitted = remember(points, maxWidth, density) {
            with(density) { RouteMath.fit(points, (maxWidth - MapPadding * 2).toPx(), (MapHeight - MapPadding * 2).toPx()) }
        }
        val barKm = with(density) { RouteMath.scaleBarKm(120.dp.toPx() * fitted.kmPerPx) }
        val barWidth = with(density) { (barKm / fitted.kmPerPx).toFloat().toDp() }

        Column(verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(MapHeight)
                    .clip(MaterialTheme.shapes.large)
                    .background(background)
                    .semantics { contentDescription = description },
            ) {
                val pad = MapPadding.toPx()
                fun at(i: Int) = Offset(pad + fitted.x[i], pad + fitted.y[i])
                val path = Path().apply {
                    points.indices.forEach { i ->
                        val p = at(i)
                        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                }
                drawPath(path, line, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                val finish = at(points.lastIndex)
                val half = 9.dp.toPx()
                val corner = Offset(finish.x - half, finish.y - half)
                drawRect(background, corner, Size(half * 2, half * 2))
                drawRect(line, corner, Size(half * 2, half * 2), style = Stroke(3.dp.toPx()))
                drawCircle(background, 8.dp.toPx(), at(0))
                drawCircle(line, 6.dp.toPx(), at(0))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Jarak.s), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.width(barWidth).height(12.dp)) {
                    val stroke = 2.dp.toPx()
                    val y = size.height - stroke / 2
                    drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
                    drawLine(line, Offset(stroke / 2, 0f), Offset(stroke / 2, size.height), stroke)
                    drawLine(line, Offset(size.width - stroke / 2, 0f), Offset(size.width - stroke / 2, size.height), stroke)
                }
                Text(
                    if (barKm < 1) "${(barKm * 1000).toInt()} m" else "${formatNumber(barKm)} km",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            BodyText("Titik bulat: start. Kotak: finis. Utara di atas.", Modifier.padding(bottom = Jarak.xs))
        }
    }
}
