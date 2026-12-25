package com.ululazq.gowescompanion.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class WeekKind { NAIK, RINGAN, TAPER }

/** [monday] adalah awal minggunya, [km] ride terpanjang di minggu itu. */
data class LongRideWeek(val monday: LocalDate, val km: Int, val kind: WeekKind)

/** [reachKm] ride terpanjang yang sempat dicapai sebelum event, [realisticKm] jarak event yang masuk akal dari situ. */
data class BuildUp(val weeks: List<LongRideWeek>, val reachKm: Int, val enough: Boolean, val realisticKm: Int)

object LongRide {
    /** Ride yang lebih dari 10 persen di atas ride terpanjang 30 hari terakhir dihitung sebagai lonjakan. */
    const val SAFE_STEP = 1.10
    const val WINDOW_DAYS = 30L

    /** Patokan umum pelatih: ride terpanjang 70 sampai 80 persen jarak event. */
    private const val READY_SHARE = 0.7
    private const val PEAK_SHARE = 0.8
    private const val EASY_SHARE = 0.7
    private const val TAPER_SHARE = 0.5

    const val BREAK_DAYS = 14
    private const val LONG_BREAK_DAYS = 28

    fun daysSinceLast(rides: List<CoachRide>, today: LocalDate): Int? =
        rides.filter { !it.date.isAfter(today) }.maxOfOrNull { it.date }?.let { ChronoUnit.DAYS.between(it, today).toInt() }

    /** Ride terpanjang dalam 30 hari terakhir. Kalau sedang jeda, 30 hari sebelum jeda itu. Null kalau jedanya lebih dari 90 hari. */
    fun longestKm(rides: List<CoachRide>, today: LocalDate): Double? {
        val gap = daysSinceLast(rides, today) ?: return null
        if (gap >= TimeTarget.RECENT_DAYS) return null
        val until = if (gap >= BREAK_DAYS) today.minusDays(gap.toLong()) else today
        return rides.filter { it.date > until.minusDays(WINDOW_DAYS) && !it.date.isAfter(until) }.maxOf { it.km }
    }

    /** Batas jarak ride berikutnya. Setelah jeda dua minggu mulai dari 80 persen, setelah empat minggu dari 60 persen. */
    fun nextMaxKm(rides: List<CoachRide>, today: LocalDate): Int? {
        val longest = longestKm(rides, today) ?: return null
        val gap = daysSinceLast(rides, today) ?: return null
        val share = when {
            gap >= LONG_BREAK_DAYS -> 0.6
            gap >= BREAK_DAYS -> 0.8
            else -> SAFE_STEP
        }
        return wholeKm(longest * share)
    }

    /** Null kalau tanggalnya sudah lewat, atau belum ada ride berjarak dalam 90 hari sebagai titik awal. */
    fun buildUp(goalKm: Double, eventDate: LocalDate, rides: List<CoachRide>, today: LocalDate): BuildUp? {
        if (!eventDate.isAfter(today)) return null
        val longest = longestKm(rides, today) ?: return null
        val nextMax = nextMaxKm(rides, today) ?: return null

        val firstMonday = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        val eventMonday = eventDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val count = ChronoUnit.WEEKS.between(firstMonday, eventMonday).toInt().coerceAtLeast(0)
        val peak = goalKm * PEAK_SHARE
        var current = nextMax / SAFE_STEP
        val weeks = (0 until count).map { i ->
            val (km, kind) = when {
                i == count - 1 -> min(current, goalKm) * TAPER_SHARE to WeekKind.TAPER
                i % 4 == 3 -> min(current, peak) * EASY_SHARE to WeekKind.RINGAN
                else -> {
                    if (current < peak) current = min(peak, current * SAFE_STEP)
                    min(current, peak) to WeekKind.NAIK
                }
            }
            LongRideWeek(firstMonday.plusWeeks(i.toLong()), wholeKm(km), kind)
        }
        val reach = max(current, longest)
        return BuildUp(weeks, wholeKm(reach), reach >= goalKm * READY_SHARE, wholeKm(reach / READY_SHARE))
    }

    /** Selisih kecil dari hitungan desimal tidak boleh membuat 55 km tampil sebagai 54. */
    private fun wholeKm(km: Double): Int = floor(km + 1e-6).toInt()
}
