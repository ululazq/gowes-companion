package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.ui.theme.Jarak

/** Arti sebuah status. Warnanya hanya untuk aksen, dan selalu ditemani ikon serta teks. */
enum class Nada(@param:DrawableRes val icon: Int) {
    AMAN(R.drawable.ic_check_circle),
    PERINGATAN(R.drawable.ic_warning),
    BAHAYA(R.drawable.ic_block),
    NETRAL(R.drawable.ic_info);

    val color: Color
        @Composable get() = with(MaterialTheme.colorScheme) {
            when (this@Nada) {
                AMAN -> primary
                PERINGATAN -> tertiary
                BAHAYA -> error
                NETRAL -> onSurfaceVariant
            }
        }

    /** Kabar baik tidak perlu teks berwarna. Yang perlu diperhatikan saja. */
    val textColor: Color
        @Composable get() = if (needsAttention) color else MaterialTheme.colorScheme.onSurface

    private val needsAttention get() = this == PERINGATAN || this == BAHAYA

    val cardColor: Color
        @Composable get() = with(MaterialTheme.colorScheme) { if (needsAttention) surfaceVariant else surface }

    /** Kebalikan warna kartunya, supaya chip tidak menyatu dengan latar. */
    val chipColor: Color
        @Composable get() = with(MaterialTheme.colorScheme) { if (needsAttention) surface else surfaceVariant }
}

/** Kartu putusan atau peringatan: permukaan tenang, garis aksen di kiri, ikon, lalu judul. */
@Composable
fun StatusCard(
    nada: Nada,
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    @DrawableRes icon: Int = nada.icon,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.large
    val accent = nada.color
    Surface(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)),
        shape = shape,
        color = nada.cardColor,
        contentColor = colors.onSurface,
    ) {
        Column(
            Modifier
                .drawBehind { if (nada != Nada.NETRAL) drawRect(accent, size = Size(4.dp.toPx(), size.height)) }
                .padding(Jarak.m),
            verticalArrangement = Arrangement.spacedBy(Jarak.s),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Jarak.sm)) {
                Icon(painterResource(icon), contentDescription = null, tint = accent)
                Text(title, style = titleStyle, color = nada.textColor)
            }
            if (detail != null) BodyText(detail)
            content()
        }
    }
}

/** Satu baris status di dalam layar atau kartu. */
@Composable
fun StatusText(nada: Nada, text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleSmall) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Jarak.s)) {
        Icon(painterResource(nada.icon), contentDescription = null, tint = nada.color)
        Text(text, Modifier.padding(top = 2.dp), style = style, color = nada.textColor)
    }
}

/** Kartu berisi baris-baris. Tiap baris mengatur jarak sampingnya sendiri supaya area sentuhnya selebar kartu. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GroupPart(first = true, last = true, modifier, content)
}

/** Potongan kartu untuk daftar panjang yang digambar per baris. */
@Composable
fun GroupPart(first: Boolean, last: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val flat = CornerSize(0.dp)
    val card = MaterialTheme.shapes.large
    Surface(
        modifier.fillMaxWidth(),
        shape = card.copy(
            topStart = if (first) card.topStart else flat,
            topEnd = if (first) card.topEnd else flat,
            bottomStart = if (last) card.bottomStart else flat,
            bottomEnd = if (last) card.bottomEnd else flat,
        ),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(content = content)
    }
}

/** Kartu untuk angka dan penjelasan. */
@Composable
fun InfoCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    GroupCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(Jarak.m), verticalArrangement = Arrangement.spacedBy(Jarak.xs), content = content)
    }
}

@Composable
fun RowDivider() = HorizontalDivider(Modifier.padding(horizontal = Jarak.m), color = MaterialTheme.colorScheme.outline)

/** Data ringkas yang tidak bisa ditekan. */
@Composable
fun DataChip(text: String, color: Color) {
    Surface(shape = MaterialTheme.shapes.small, color = color, contentColor = MaterialTheme.colorScheme.onSurface) {
        Text(text, Modifier.padding(horizontal = Jarak.sm, vertical = 6.dp), style = MaterialTheme.typography.titleSmall)
    }
}
