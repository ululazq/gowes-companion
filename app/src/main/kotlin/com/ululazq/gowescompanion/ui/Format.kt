package com.ululazq.gowescompanion.ui

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

private val id: Locale = Locale.forLanguageTag("id-ID")
private val clock = DateTimeFormatter.ofPattern("HH.mm", id)
private val longDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", id)
private val dayDate = DateTimeFormatter.ofPattern("EEE, d MMM", id)
private val shortDate = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", id)

fun formatClock(time: LocalTime): String = clock.format(time)

fun formatClock(millis: Long): String = clock.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

fun formatClockRange(from: Long, until: Long): String = "${formatClock(from)}-${formatClock(until)}"

fun formatLongDate(date: LocalDate): String = longDate.format(date)

/** Contoh: Jum, 9 Jan. */
fun formatDay(date: LocalDate): String = dayDate.format(date)

fun formatShortDate(date: LocalDate): String = shortDate.format(date)

fun localDateOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()

fun formatMinutes(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "$rest menit"
        rest == 0 -> "$hours jam"
        else -> "$hours jam $rest menit"
    }
}

fun formatDuration(millis: Long): String = formatMinutes((millis / 60_000L).toInt().coerceAtLeast(0))

/** Contoh: 3j 29m, untuk kolom sempit. */
fun formatCompactDuration(millis: Long): String {
    val minutes = (millis / 60_000L).coerceAtLeast(0)
    return if (minutes < 60) "${minutes}m" else "${minutes / 60}j ${minutes % 60}m"
}

/** Contoh: 1:05:09. */
fun formatStopwatch(millis: Long): String {
    val s = (millis / 1000).coerceAtLeast(0)
    return String.format(id, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
}

/** Contoh: 04:59, dibulatkan ke atas supaya 00:00 tepat saat pengingat bunyi. */
fun formatCountdown(untilMillis: Long): String {
    val s = ceil(untilMillis.coerceAtLeast(0) / 1000.0).toLong()
    return String.format(id, "%02d:%02d", s / 60, s % 60)
}

fun minutesUntil(at: Long, now: Long): Int = ceil((at - now).coerceAtLeast(0) / 60_000.0).toInt()

/** Angka dengan koma desimal dan tanpa nol berlebih: 58,29 atau 70. */
fun formatNumber(value: Double): String =
    String.format(id, "%.2f", value).trimEnd('0').trimEnd(',')

/** Satu angka di belakang koma, cukup untuk jarak yang terus bertambah. */
fun formatKm(value: Double): String = String.format(id, "%.1f", value).removeSuffix(",0")

/** Ukuran unduhan. Spasinya tidak bisa dipatah, supaya satuannya tidak pindah baris. */
fun formatSize(megabytes: Double): String =
    if (megabytes < 1000) "${ceil(megabytes).toInt()}\u00A0MB" else "${formatKm(megabytes / 1000)}\u00A0GB"

fun parseNumber(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
