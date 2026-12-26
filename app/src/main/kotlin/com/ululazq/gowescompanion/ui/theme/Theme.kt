package com.ululazq.gowescompanion.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val Bentuk = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

object Jarak {
    val xs = 4.dp
    val s = 8.dp
    val sm = 12.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
}

@Composable
fun GowesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Warna, typography = Huruf, shapes = Bentuk, content = content)
}

/** Membungkus komponen Material yang warna aktifnya bawaan primary, supaya tidak ikut hijau. */
@Composable
fun KontrolNetral(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = WarnaKontrol, content = content)
}
