package com.ululazq.gowescompanion.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

// Widget tidak bisa membaca tema Compose, jadi nilai yang sama ditulis juga di res/values/colors.xml
private val Latar = Color(0xFF0F1419)
private val Permukaan = Color(0xFF171E26)
private val PermukaanKedua = Color(0xFF1F2933)
private val Garis = Color(0xFF2E3A45)
private val Teks = Color(0xFFE8EEF2)
private val TeksKedua = Color(0xFF9FB0BC)
private val Hijau = Color(0xFF7DD87D)
private val DiAtasHijau = Color(0xFF0B1F0B)
private val Amber = Color(0xFFE8B34B)
private val Merah = Color(0xFFE5736B)

/** primary: aksi utama, tab aktif, dan status aman. tertiary: peringatan. error: bahaya. */
internal val Warna = darkColorScheme(
    primary = Hijau,
    onPrimary = DiAtasHijau,
    primaryContainer = PermukaanKedua,
    onPrimaryContainer = Teks,
    secondary = TeksKedua,
    onSecondary = Latar,
    secondaryContainer = PermukaanKedua,
    onSecondaryContainer = Teks,
    tertiary = Amber,
    onTertiary = Latar,
    tertiaryContainer = PermukaanKedua,
    onTertiaryContainer = Teks,
    error = Merah,
    onError = Latar,
    errorContainer = PermukaanKedua,
    onErrorContainer = Teks,
    background = Latar,
    onBackground = Teks,
    surface = Permukaan,
    onSurface = Teks,
    surfaceVariant = PermukaanKedua,
    onSurfaceVariant = TeksKedua,
    surfaceTint = Permukaan,
    outline = Garis,
    outlineVariant = Garis,
    surfaceBright = PermukaanKedua,
    surfaceDim = Latar,
    surfaceContainerLowest = Latar,
    surfaceContainerLow = Permukaan,
    surfaceContainer = PermukaanKedua,
    surfaceContainerHigh = PermukaanKedua,
    surfaceContainerHighest = PermukaanKedua,
)

/** Warna peta jalan. Jalan besar paling terang, supaya kota tetap dikenali di luar ruangan. */
internal object WarnaPeta {
    val air = Color(0xFF1E3A4C)
    val hijauan = Color(0xFF17261F)
    val jalanKecil = Color(0xFF3B4955)
    val jalanBesar = Color(0xFF6B7C89)
    val tol = TeksKedua
}

/** Untuk sakelar, centang, dan kolom isian. Hijau disimpan untuk aksi utama, dan bingkainya harus lebih terang dari garis pemisah. */
internal val WarnaKontrol = Warna.copy(primary = Teks, onPrimary = Latar, outline = TeksKedua)
