package com.ululazq.gowescompanion.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ululazq.gowescompanion.R

private val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)
private val BarlowRapat = FontFamily(Font(R.font.barlow_semicondensed_bold, FontWeight.Bold))

/** Angka memakai lebar tetap (tnum) supaya hitung mundur tidak bergoyang tiap detik. */
private fun gaya(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = if (weight == FontWeight.Bold) BarlowRapat else Barlow,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontFeatureSettings = "tnum",
)

/**
 * Ukurannya skala Material 3, dengan dua pengecualian: displayLarge khusus hitung mundur di layar ride,
 * dan labelSmall dinaikkan ke 12 supaya tidak ada teks yang lebih kecil dari itu.
 */
internal val Huruf = Typography(
    displayLarge = gaya(96, 96, FontWeight.Bold),
    displayMedium = gaya(45, 52, FontWeight.Bold),
    displaySmall = gaya(36, 44, FontWeight.Bold),
    headlineLarge = gaya(32, 40, FontWeight.Bold),
    headlineMedium = gaya(28, 36, FontWeight.Bold),
    headlineSmall = gaya(24, 32, FontWeight.SemiBold),
    titleLarge = gaya(22, 28, FontWeight.SemiBold),
    titleMedium = gaya(16, 24, FontWeight.SemiBold),
    titleSmall = gaya(14, 20, FontWeight.SemiBold),
    bodyLarge = gaya(16, 24),
    bodyMedium = gaya(14, 20),
    bodySmall = gaya(12, 16),
    labelLarge = gaya(14, 20, FontWeight.SemiBold),
    labelMedium = gaya(12, 16, FontWeight.Medium),
    labelSmall = gaya(12, 16, FontWeight.Medium),
)

/** Angka di kartu daftar, lebih kecil dari angka utama layar. */
val Typography.angkaKartu: TextStyle get() = titleLarge.copy(fontFamily = BarlowRapat, fontWeight = FontWeight.Bold)

/** Satuan di belakang angka. Ukurannya relatif, jadi ikut mengecil kalau angkanya mengecil. */
internal val GayaSatuan = SpanStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 0.58.em)

/** titleMedium yang ditebalkan, untuk tombol utama. */
val Typography.tombol: TextStyle get() = titleMedium.copy(fontFamily = BarlowRapat, fontWeight = FontWeight.Bold)
