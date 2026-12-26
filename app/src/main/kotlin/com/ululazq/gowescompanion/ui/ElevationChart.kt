package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlin.math.roundToInt

/** Beda tinggi yang lebih kecil dari ini digambar landai, supaya rute datar tidak terlihat bergunung-gunung. */
private const val MIN_SPAN_M = 100

/** [highestM] puncak yang sebenarnya, karena titik di [heights] bisa melewatkannya beberapa meter. */
@Composable
fun ElevationChart(heights: List<Int>, distanceKm: Double, highestM: Int?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val low = heights.min()
    val high = maxOf(heights.max(), highestM ?: Int.MIN_VALUE)
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.surface).padding(Jarak.m)
            .clearAndSetSemantics { contentDescription = "Grafik ketinggian, terendah $low m dan tertinggi $high m" },
        verticalArrangement = Arrangement.spacedBy(Jarak.s),
    ) {
        Text("Tertinggi $high m", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val span = maxOf(high - low, MIN_SPAN_M).toFloat()
            // Satu kolom piksel bisa berisi beberapa titik, dan yang digambar yang tertinggi supaya puncaknya tidak hilang
            val columns = minOf(size.width.toInt(), heights.size).coerceAtLeast(2)
            fun y(height: Int) = size.height - (height - low) / span * size.height
            fun x(i: Int) = size.width * i / (columns - 1)
            val line = Path()
            repeat(columns) { i ->
                val from = i * heights.size / columns
                val until = ((i + 1) * heights.size / columns).coerceAtLeast(from + 1)
                val height = (from until until).maxOf { heights[it] }
                if (i == 0) line.moveTo(0f, y(height)) else line.lineTo(x(i), y(height))
            }
            val area = Path().apply {
                addPath(line)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(area, colors.surfaceVariant)
            drawPath(line, colors.onSurface, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
            drawLine(colors.onSurfaceVariant, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0", "${(distanceKm / 2).roundToInt()}", "${distanceKm.roundToInt()} km").forEach {
                Text(it, style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            }
        }
        Text("Terendah $low m", style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
    }
}
