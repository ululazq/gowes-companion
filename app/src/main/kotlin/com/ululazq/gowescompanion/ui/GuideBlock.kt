package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ululazq.gowescompanion.domain.GuidePhase
import com.ululazq.gowescompanion.domain.GuideState
import com.ululazq.gowescompanion.domain.GuideText
import com.ululazq.gowescompanion.domain.TurnKind
import com.ululazq.gowescompanion.ride.GpsStatus
import com.ululazq.gowescompanion.ride.GuideView
import com.ululazq.gowescompanion.ui.theme.Jarak
import kotlin.math.cos
import kotlin.math.sin

/** Lebih lama dari ini, jarak ke belokan sudah tidak bisa dipercaya. */
private const val STALE_MS = 20_000L

/** [arrow] null berarti arahnya tidak diketahui. */
private class Guidance(
    val big: String,
    val label: String,
    val more: String? = null,
    val arrow: Float? = null,
    val kind: TurnKind? = null,
    val exit: Int = 0,
    val alert: Boolean = false,
)

@Composable
fun GuideBlock(view: GuideView?, gps: GpsUi, now: Long) {
    val guidance = guidance(view, gps, now)
    val line = if (guidance.alert) Nada.PERINGATAN.color else MaterialTheme.colorScheme.onSurface
    val spoken = listOfNotNull(guidance.label, guidance.big, guidance.more).joinToString(", ")
    val short = windowSize().let { it.height < ShortWindow && it.width > it.height }
    GroupCard {
        Column(Modifier.fillMaxWidth().padding(horizontal = Jarak.m, vertical = if (short) Jarak.s else Jarak.m), verticalArrangement = Arrangement.spacedBy(Jarak.sm)) {
            Row(
                Modifier.clearAndSetSemantics {
                    contentDescription = spoken
                    if (guidance.alert) liveRegion = LiveRegionMode.Polite
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Jarak.m),
            ) {
                if (guidance.kind != null || guidance.arrow != null) {
                    TurnArrow(guidance.kind ?: TurnKind.LURUS, guidance.exit, line, Modifier.size(if (short) 80.dp else 96.dp).rotate(guidance.arrow ?: 0f))
                }
                // HP miring hanya menyisakan ruang setinggi satu baris
                if (short) {
                    Distance(guidance, line, Modifier.weight(1f, fill = false))
                    Direction(guidance, Modifier.weight(1f))
                } else {
                    Column(Modifier.weight(1f)) {
                        Distance(guidance, line)
                        Direction(guidance)
                    }
                }
            }
            view?.state?.takeIf { it.phase == GuidePhase.DI_RUTE }?.let { Ahead(it) }
        }
    }
}

@Composable
private fun Distance(guidance: Guidance, alertColor: Color, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.displayMedium
    Text(
        guidance.big, modifier, style = style, color = if (guidance.alert) alertColor else Color.Unspecified, maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = style.fontSize),
    )
}

@Composable
private fun Direction(guidance: Guidance, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(guidance.label, style = MaterialTheme.typography.titleLarge)
        guidance.more?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun guidance(view: GuideView?, gps: GpsUi, now: Long): Guidance {
    if (!gps.on || gps.status == GpsStatus.LOCATION_OFF) return Guidance("GPS mati", "Nyalakan GPS supaya arahnya muncul", alert = true)
    if (view == null) return Guidance("Mencari posisi", "Arah muncul begitu ada sinyal GPS")
    if (view.state.phase == GuidePhase.SAMPAI) return Guidance("Sampai", "Rutenya selesai")
    if (now - view.at > STALE_MS) return Guidance("Sinyal hilang", "Arah muncul lagi begitu sinyal GPS kembali", alert = true)
    val state = view.state
    val back = state.wayBack
    return when (state.phase) {
        GuidePhase.TERBALIK -> Guidance("Putar balik", "Arahmu terbalik dari rute", kind = TurnKind.PUTAR_BALIK, alert = true)
        GuidePhase.KELUAR -> Guidance(
            back?.let { GuideText.distance(it.distanceM) }.orEmpty(),
            back?.let { "Rute ${GuideText.side(it)}" }.orEmpty(),
            if (view.rerouting) "Menghitung rute baru..." else "Kamu keluar dari rute",
            arrow = back?.side?.toFloat(), alert = true,
        )
        GuidePhase.MENUJU_RUTE -> Guidance(
            back?.let { GuideText.distance(it.distanceM) }.orEmpty(),
            back?.let { "Rute ${GuideText.side(it)}" }.orEmpty(),
            "Panduan mulai begitu kamu sampai di rute", arrow = back?.side?.toFloat(),
        )
        else -> {
            val next = state.next
            if (next == null) Guidance(GuideText.distance(state.leftM), "Ikuti jalan sampai tujuan", kind = TurnKind.LURUS)
            else Guidance(
                GuideText.distance(next.inM), GuideText.turn(next.turn), GuideText.then(next),
                kind = next.turn.kind, exit = next.turn.exit,
            )
        }
    }
}

@Composable
private fun Ahead(state: GuideState) {
    StatRow {
        Stat("Sisa rute", formatKm(state.leftM / 1000), Modifier.weight(1f), unit = "km")
        state.climb?.let { climb ->
            if (climb.startsInM < 50) {
                Stat("Sisa tanjakan", "${climb.gainM}", Modifier.weight(1f), unit = "m")
            } else {
                Stat("Nanjak ${climb.gainM} m", GuideText.distance(climb.startsInM).substringBefore(' '), Modifier.weight(1f), unit = unitOf(climb.startsInM))
            }
        }
    }
}

private fun unitOf(m: Double) = GuideText.distance(m).substringAfter(' ') + " lagi"

/** Satu gambar untuk semua arah: batang dari bawah, lalu ujungnya mengikuti sudut belok. */
@Composable
private fun TurnArrow(kind: TurnKind, exit: Int, color: Color, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            when (kind) {
                TurnKind.PUTAR_BALIK -> uTurn(color)
                TurnKind.BUNDARAN -> roundabout(color)
                else -> bend(kind.angle, color)
            }
        }
        if (kind == TurnKind.BUNDARAN && exit > 0) Text("$exit", style = MaterialTheme.typography.headlineSmall, color = color)
    }
}

private fun DrawScope.pen() = Stroke(size.width * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun Path.head(end: Offset, degrees: Double, length: Float) {
    listOf(degrees - 140, degrees + 140).forEach { side ->
        moveTo(end.x, end.y)
        val r = Math.toRadians(side)
        lineTo(end.x + length * sin(r).toFloat(), end.y - length * cos(r).toFloat())
    }
}

private fun DrawScope.bend(angle: Int, color: Color) {
    val s = size.width
    val r = Math.toRadians(angle.toDouble())
    // Digeser ke seberang arah belok supaya gambarnya tetap di tengah
    val x = s * 0.5f - s * 0.2f * sin(r).toFloat()
    val knee = Offset(x, if (angle == 0) s * 0.5f else s * 0.48f)
    val end = Offset(knee.x + s * 0.38f * sin(r).toFloat(), knee.y - s * 0.38f * cos(r).toFloat())
    val path = Path().apply {
        moveTo(x, s * 0.9f)
        lineTo(knee.x, knee.y)
        lineTo(end.x, end.y)
        head(end, angle.toDouble(), s * 0.24f)
    }
    drawPath(path, color, style = pen())
}

private fun DrawScope.uTurn(color: Color) {
    val s = size.width
    val path = Path().apply {
        moveTo(s * 0.7f, s * 0.88f)
        lineTo(s * 0.7f, s * 0.36f)
        arcTo(Rect(s * 0.3f, s * 0.16f, s * 0.7f, s * 0.56f), 0f, -180f, false)
        val end = Offset(s * 0.3f, s * 0.72f)
        lineTo(end.x, end.y)
        head(end, 180.0, s * 0.22f)
    }
    drawPath(path, color, style = pen())
}

private fun DrawScope.roundabout(color: Color) {
    val s = size.width
    drawCircle(color, s * 0.28f, Offset(s * 0.5f, s * 0.5f), style = Stroke(s * 0.09f))
    drawLine(color, Offset(s * 0.5f, s * 0.96f), Offset(s * 0.5f, s * 0.8f), s * 0.12f, StrokeCap.Round)
}
