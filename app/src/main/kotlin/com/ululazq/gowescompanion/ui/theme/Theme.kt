package com.ululazq.gowescompanion.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ululazq.gowescompanion.R

private val Aspal = Color(0xFF14181A)
private val Marka = Color(0xFFFFC629)
private val Putih = Color(0xFFF2F0E8)
private val Kerikil = Color(0xFFB9C0BF)
private val Hijau = Color(0xFF7BD88F)
private val Merah = Color(0xFFFF8A75)

private val Colors = darkColorScheme(
    primary = Marka,
    onPrimary = Color(0xFF1B1500),
    primaryContainer = Color(0xFF3D3209),
    onPrimaryContainer = Color(0xFFFFE08A),
    secondary = Kerikil,
    onSecondary = Aspal,
    secondaryContainer = Color(0xFF3D3209),
    onSecondaryContainer = Color(0xFFFFE08A),
    tertiary = Hijau,
    onTertiary = Color(0xFF0B2413),
    tertiaryContainer = Color(0xFF1D3A26),
    onTertiaryContainer = Color(0xFFB4EFC2),
    error = Merah,
    onError = Color(0xFF2E0A05),
    errorContainer = Color(0xFF4A1D14),
    onErrorContainer = Color(0xFFFFC9BE),
    background = Aspal,
    onBackground = Putih,
    surface = Aspal,
    onSurface = Putih,
    surfaceVariant = Color(0xFF2A3236),
    onSurfaceVariant = Kerikil,
    outline = Color(0xFF8F9B9E),
    outlineVariant = Color(0xFF3A4448),
    surfaceContainerLowest = Color(0xFF0F1214),
    surfaceContainerLow = Color(0xFF191E21),
    surfaceContainer = Color(0xFF1E2427),
    surfaceContainerHigh = Color(0xFF242B2F),
    surfaceContainerHighest = Color(0xFF2A3236),
)

private val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)
private val BarlowRapat = FontFamily(Font(R.font.barlow_semicondensed_bold, FontWeight.Bold))

/** Angka memakai lebar tetap (tnum) supaya hitung mundur tidak bergoyang tiap detik. */
private fun besar(size: Int, line: Int) = TextStyle(
    fontFamily = BarlowRapat,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontFeatureSettings = "tnum",
)

private fun teks(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Barlow, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val Type = Typography(
    displayLarge = besar(96, 96),
    displayMedium = besar(56, 60),
    displaySmall = besar(40, 44),
    headlineLarge = besar(36, 40),
    headlineMedium = besar(30, 36),
    headlineSmall = besar(26, 32),
    titleLarge = teks(22, 28, FontWeight.SemiBold),
    titleMedium = teks(20, 26, FontWeight.SemiBold),
    titleSmall = teks(18, 24, FontWeight.SemiBold),
    bodyLarge = teks(18, 26),
    bodyMedium = teks(16, 24),
    bodySmall = teks(15, 20),
    labelLarge = teks(18, 24, FontWeight.SemiBold),
    labelMedium = teks(14, 18, FontWeight.Medium),
    labelSmall = teks(13, 16, FontWeight.Medium),
)

private val Bentuk = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

object Jarak {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
}

@Composable
fun GowesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, shapes = Bentuk, content = content)
}
