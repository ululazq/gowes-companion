package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.domain.RouteMath
import com.ululazq.gowescompanion.ui.theme.GayaSatuan
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.angkaKartu

fun withUnit(value: String, unit: String?): AnnotatedString = buildAnnotatedString {
    append(value)
    if (unit != null) withStyle(GayaSatuan) { append(" $unit") }
}

/** Label kecil di atas angka besar. Keduanya mengecil sendiri kalau kolomnya sempit, supaya tidak patah di tengah kata. */
@Composable
fun Stat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    unit: String? = null,
    style: TextStyle = MaterialTheme.typography.headlineMedium,
    color: Color = Color.Unspecified,
) {
    Column(modifier) {
        val small = MaterialTheme.typography.bodyMedium
        Text(
            label,
            style = small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = small.fontSize),
        )
        StatValue(value, unit, style, color)
    }
}

@Composable
fun StatValue(value: String, unit: String?, style: TextStyle, color: Color = Color.Unspecified) = Text(
    withUnit(value, unit),
    style = style,
    color = color,
    maxLines = 1,
    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = style.fontSize),
)

/** Kolom sama lebar, angkanya sejajar di garis bawah. */
@Composable
fun StatRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(Jarak.s),
        content = content,
    )
}

@Composable
fun TapCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier.clip(shape).clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.fillMaxWidth().padding(Jarak.m), content = content)
    }
}

/** Peringatan satu baris. Penjelasannya ada di layar yang dibuka. */
@Composable
fun AlertRow(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.large
    Surface(
        modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button, onClick = onClick),
        shape = shape,
        color = Nada.PERINGATAN.cardColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            Modifier.heightIn(min = 56.dp).padding(horizontal = Jarak.m, vertical = Jarak.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Jarak.sm),
        ) {
            Icon(painterResource(Nada.PERINGATAN.icon), contentDescription = null, tint = Nada.PERINGATAN.color)
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Chevron()
        }
    }
}

@Composable
fun Chevron(modifier: Modifier = Modifier) = Icon(
    painterResource(R.drawable.ic_chevron_right),
    contentDescription = null,
    modifier = modifier,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Baris menu dengan ikon. Di huruf besar, nilainya turun ke bawah judul. */
@Composable
fun MenuRow(@DrawableRes icon: Int, title: String, onClick: () -> Unit, value: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Jarak.m, vertical = Jarak.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Jarak.m),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.padding(end = Jarak.s), style = MaterialTheme.typography.titleMedium)
            value()
        }
        Chevron()
    }
}

/** Penjelasan yang baru terbuka saat diketuk. */
@Composable
fun MoreInfo(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    GroupCard(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = if (open) "Terbuka" else "Tertutup" }
                .heightIn(min = 56.dp)
                .padding(horizontal = Jarak.m, vertical = Jarak.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Jarak.s),
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Chevron(Modifier.rotate(if (open) 270f else 90f))
        }
        if (open) {
            Column(
                Modifier.fillMaxWidth().padding(start = Jarak.m, end = Jarak.m, bottom = Jarak.m),
                verticalArrangement = Arrangement.spacedBy(Jarak.sm),
                content = content,
            )
        }
    }
}

/** Kartu ride atau rute: nama, garis jalurnya, lalu angka-angkanya. */
@Composable
fun JourneyCard(
    title: String,
    path: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    stats: @Composable RowScope.() -> Unit,
) {
    TapCard(onClick, modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(Jarak.m)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail != null) BodyText(detail)
            }
            RouteThumb(path)
        }
        StatRow(Modifier.padding(top = Jarak.sm), stats)
    }
}

@Composable
fun RowScope.CardStat(label: String, value: String, unit: String? = null) =
    Stat(label, value, Modifier.weight(1f), unit, MaterialTheme.typography.angkaKartu)

@Composable
private fun RouteThumb(path: String) {
    val points = remember(path) { RouteMath.decode(path) }
    if (points.size < 2) return
    val line = MaterialTheme.colorScheme.onSurface
    Canvas(
        Modifier
            .size(84.dp, 64.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        val pad = 10.dp.toPx()
        val fitted = RouteMath.fit(points, size.width - pad * 2, size.height - pad * 2)
        val shape = Path().apply {
            points.indices.forEach { i ->
                val x = pad + fitted.x[i]
                val y = pad + fitted.y[i]
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        drawPath(shape, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
