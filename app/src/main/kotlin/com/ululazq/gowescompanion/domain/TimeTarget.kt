package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** Ride di log yang punya jarak, siap dipakai pelatih. [minutes] sudah termasuk berhenti. */
data class CoachRide(
    val date: LocalDate,
    val minutes: Double,
    val km: Double,
    val gainM: Int? = null,
    val hrAvg: Int? = null,
    val eatCount: Int = 0,
    val eatIgnored: Int = 0,
    val fromApp: Boolean = true,
    /** Nilai capek 1 sampai 10 dari user. */
    val effort: Int? = null,
    val complaints: Set<Complaint> = emptySet(),
) {
    /** Jarak ditambah tanjakan yang disetarakan jadi km datar. */
    val flatKm: Double get() = TimeTarget.flatKm(km, gainM)
    val flatSpeed: Double get() = flatKm / (minutes / 60)
}

/** [RECENT] 90 hari terakhir, [OLD] sampai setahun, [SETTINGS] kecepatan yang diisi user karena datanya belum cukup. */
enum class PaceSource { RECENT, OLD, SETTINGS }

/** [expectedMin] waktu yang paling mungkin, [targetMin] COT yang disarankan. */
data class RideTime(
    val km: Double,
    val expectedMin: Int,
    val targetMin: Int,
    val source: PaceSource,
    val basedOn: Int,
    val beyondLongest: Boolean,
)

data class EventLimit(val limitMin: Int, val status: CotStatus, val neededKmh: Double)

object TimeTarget {
    /**
     * 100 m tanjakan memakan waktu setara 3 km datar. Hitungan fisika untuk pesepeda 20-26 km/jam
     * di tanjakan 4-6 persen memberi 2,4 sampai 5 km.
     */
    private const val FLAT_KM_PER_100_M = 3.0

    /** Pangkat Riegel: makin jauh, rata-ratanya makin pelan. */
    private const val FATIGUE = 1.06
    private const val NEAREST = 8
    const val MIN_RIDES = 3
    const val RECENT_DAYS = 90L
    private const val OLD_DAYS = 365L
    private const val MARGIN = 1.10
    private const val MARGIN_UNKNOWN = 1.20
    private const val STEP_MIN = 15

    /** Batas waktu Audax Randonneurs Indonesia, dalam menit. */
    private val audax = listOf(100 to 450, 200 to 810, 300 to 1200, 400 to 1620, 600 to 2400)
    private val commonKm = listOf(30.0, 50.0, 75.0, 100.0, 150.0, 200.0)

    fun flatKm(km: Double, gainM: Int?): Double = km + (gainM ?: 0) / 100.0 * FLAT_KM_PER_100_M

    /** Ride terlalu pendek, atau yang lupa diselesaikan, tidak menggambarkan kecepatan long ride. */
    fun usable(ride: CoachRide): Boolean = ride.km >= 10 && ride.minutes >= 30 && ride.flatSpeed in 8.0..45.0

    fun estimate(km: Double, gainM: Int?, rides: List<CoachRide>, today: LocalDate, fallbackKmh: Double): RideTime {
        val goal = flatKm(km, gainM)
        val past = rides.filter { usable(it) && !it.date.isAfter(today) }
        val recent = past.filter { it.date > today.minusDays(RECENT_DAYS) }
        val old = past.filter { it.date > today.minusDays(OLD_DAYS) }
        val (pool, source) = when {
            recent.size >= MIN_RIDES -> recent to PaceSource.RECENT
            old.size >= MIN_RIDES -> old to PaceSource.OLD
            else -> emptyList<CoachRide>() to PaceSource.SETTINGS
        }
        if (source == PaceSource.SETTINGS) {
            val expected = goal / fallbackKmh * 60
            return RideTime(km, expected.roundToInt(), roundUp(expected * MARGIN_UNKNOWN), source, 0, beyondLongest = false)
        }
        val times = pool
            .sortedWith(compareBy<CoachRide> { abs(ln(goal / it.flatKm)) }.thenByDescending { it.date })
            .take(NEAREST)
            .map { predict(it, goal) }
            .sorted()
        val beyond = goal > pool.maxOf { it.flatKm } * LongRide.SAFE_STEP
        val expected = quantile(times, 0.5)
        val margin = if (beyond || source == PaceSource.OLD) MARGIN_UNKNOWN else MARGIN
        return RideTime(
            km, expected.roundToInt(), roundUp(max(quantile(times, 0.75), expected * margin)), source, times.size, beyond,
        )
    }

    /** Untuk target yang lebih pendek, kecepatannya tidak dinaikkan supaya COT tidak terlalu optimistis. */
    private fun predict(ride: CoachRide, goal: Double): Double {
        val ratio = goal / ride.flatKm
        return ride.minutes * if (ratio > 1) ratio.pow(FATIGUE) else ratio
    }

    fun check(time: RideTime, limitMin: Int): EventLimit = EventLimit(
        limitMin,
        when {
            limitMin >= time.targetMin -> CotStatus.AMAN
            limitMin >= time.expectedMin -> CotStatus.MEPET
            else -> CotStatus.TIDAK_MUAT
        },
        neededKmh = time.km / (limitMin / 60.0),
    )

    /** Rute audax biasanya sedikit lebih panjang dari angka resminya, tapi batas waktunya tetap. */
    fun audaxLimit(km: Double): Pair<Int, Int>? = audax.find { (nominal, _) -> km in nominal * 0.98..nominal * 1.07 }

    /** Jarak umum sampai dua kali ride terpanjang, supaya tabelnya tidak menebak terlalu jauh. */
    fun ladder(rides: List<CoachRide>, today: LocalDate, fallbackKmh: Double): List<RideTime> {
        val longest = rides.filter(::usable).maxOfOrNull { it.km } ?: 50.0
        return commonKm.filter { it <= max(longest * 2, 50.0) }.map { estimate(it, null, rides, today, fallbackKmh) }
    }

    private fun roundUp(minutes: Double): Int = ceil(minutes / STEP_MIN).toInt() * STEP_MIN

    private fun quantile(sorted: List<Double>, q: Double): Double {
        val at = (sorted.size - 1) * q
        val low = at.toInt()
        val high = minOf(low + 1, sorted.lastIndex)
        return sorted[low] + (sorted[high] - sorted[low]) * (at - low)
    }
}
