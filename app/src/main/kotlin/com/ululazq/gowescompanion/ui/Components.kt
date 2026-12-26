package com.ululazq.gowescompanion.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ululazq.gowescompanion.R
import com.ululazq.gowescompanion.ui.theme.Jarak
import com.ululazq.gowescompanion.ui.theme.KontrolNetral
import com.ululazq.gowescompanion.ui.theme.tombol

private val MaxContentWidth = 640.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Kembali")
                        }
                    }
                },
                actions = actions,
                expandedHeight = 72.dp,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

/** Kolom yang bisa digulir, naik saat keyboard muncul, dan tidak melebar di layar besar. */
@Composable
fun ScreenColumn(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    spacing: Dp = Jarak.sm,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = MaxContentWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Jarak.m)
                .padding(top = Jarak.s, bottom = Jarak.xl),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

@Composable
fun <T> LoadableContent(state: Loadable<T>, padding: PaddingValues, content: @Composable (T) -> Unit) {
    when (state) {
        Loadable.Loading -> CenterMessage("Membuka data di HP...", padding)
        Loadable.Failed -> CenterMessage(
            "Data di HP tidak bisa dibaca. Tutup app lalu buka lagi. Kalau tetap begini, cek sisa penyimpanan HP.",
            padding,
        )
        is Loadable.Ready -> content(state.data)
    }
}

@Composable
fun CenterMessage(text: String, padding: PaddingValues, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(padding).padding(Jarak.l), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(top = Jarak.sm).semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = 56.dp,
    style: TextStyle = MaterialTheme.typography.tombol,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
    ) {
        Text(text, style = style, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = 56.dp,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight),
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Tombol teks. Netral, karena hijau hanya untuk aksi utama. */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    TextButton(
        onClick,
        modifier.heightIn(min = 48.dp),
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.padding(end = Jarak.s))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Garis putus-putus seperti marka jalan, motif khas app ini. Ruas yang terisi lebih tebal dan terang,
 * jadi bedanya tetap terbaca tanpa mengandalkan warna.
 */
@Composable
fun MarkaBar(filled: Int, total: Int, description: String, modifier: Modifier = Modifier, height: Dp = 16.dp) {
    // Satu warna saja. Bedanya terisi dan kosong terbaca dari tebal garis.
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier
            .fillMaxWidth()
            .heightIn(min = height, max = height)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        if (total <= 0) return@Canvas
        val slot = size.width / total
        val dash = slot * 0.68f
        repeat(total) { i ->
            val isOn = i < filled
            val h = if (isOn) size.height else size.height * 0.3f
            drawRect(
                color = color,
                topLeft = Offset(i * slot, (size.height - h) / 2),
                size = Size(dash, h),
            )
        }
    }
}

@Composable
fun LinkRow(title: String, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier, alert: Boolean = false) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = Jarak.m, vertical = Jarak.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Jarak.s),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (alert) StatusText(Nada.PERINGATAN, detail, Modifier.padding(top = Jarak.xs))
            else BodyText(detail)
        }
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    sidePadding: Dp = Jarak.m,
) {
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = sidePadding, vertical = Jarak.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Jarak.m),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) BodyText(detail)
        }
        KontrolNetral { Switch(checked = checked, onCheckedChange = null) }
    }
}

/** [name] dibacakan TalkBack pada tombol, misalnya "Tambah pisang". */
@Composable
fun StepperRow(
    title: String,
    value: String,
    name: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    canMinus: Boolean = true,
    canPlus: Boolean = true,
) {
    Row(
        // Tombol ikon punya ruang kosong sendiri, jadi sisi kanannya cukup sedikit
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Jarak.m, end = Jarak.xs, top = Jarak.xs, bottom = Jarak.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = Jarak.s)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) BodyText(detail)
        }
        IconButton(onClick = onMinus, enabled = canMinus) {
            Icon(painterResource(R.drawable.ic_remove), contentDescription = "Kurangi $name")
        }
        Text(
            value,
            modifier = Modifier.widthIn(min = 40.dp),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        IconButton(onClick = onPlus, enabled = canPlus) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = "Tambah $name")
        }
    }
}

@Composable
fun NumberField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    unit: String? = null,
    error: String? = null,
    hint: String? = null,
    decimal: Boolean = false,
) {
    val support = error ?: hint
    KontrolNetral {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = modifier.fillMaxWidth(),
            label = { Text(label) },
            suffix = unit?.let { { Text(it) } },
            trailingIcon = error?.let { { Icon(painterResource(R.drawable.ic_warning), contentDescription = null) } },
            isError = error != null,
            supportingText = support?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } },
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium,
            shape = MaterialTheme.shapes.small,
        )
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismiss: String = "Batal",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextAction(confirm, onConfirm) },
        dismissButton = { TextAction(dismiss, onDismiss) },
    )
}
