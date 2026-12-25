package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Satu saran beserta angka dari log yang memicunya. */
sealed interface Advice {
    /** Belum cukup ride untuk memberi saran apa pun. */
    data class NeedRides(val have: Int, val need: Int) : Advice
    data class Comeback(val days: Int, val maxKm: Int) : Advice
    data class Spike(val date: LocalDate, val km: Double, val longestBeforeKm: Double) : Advice
    data class EatMore(val itemsPerHour: Double, val gramPerHour: Int, val rides: Int) : Advice
    data class RideRegularly(val emptyWeeks: Int) : Advice

    /** [fromEffort] berarti sebagian dinilai dari capeknya, karena HR-nya tidak ada. */
    data class TooHard(val hard: Int, val total: Int, val fromEffort: Boolean = false) : Advice

    /** Beberapa ride terakhir berturut-turut terasa berat. */
    data class Tired(val rides: Int) : Advice

    /** Keluhan yang berulang. [overMin] diisi kalau hanya muncul di ride selama itu atau lebih. */
    data class Pattern(
        val complaint: Complaint, val times: Int, val rated: Int, val overMin: Int?, val lowEating: Boolean,
    ) : Advice

    data class AddHardRide(val rides: Int) : Advice

    /** Perubahan jarak per detak dalam persen, dibanding dua bulan sebelumnya. */
    data class Efficiency(val percent: Int) : Advice
}

/** Aturan tetap, tanpa AI. Saran hanya keluar kalau datanya cukup, urut dari yang paling penting. */
object Coach {
    const val MONTH_DAYS = 28L
    private const val SPIKE_KM = 20.0
    private const val MIN_ITEMS_PER_HOUR = 1.5
    private const val GRAM_PER_ITEM = 27
    private const val EFFICIENCY_PERCENT = 5

    /** Seiler dan Kjerland 2006: nilai 4 ke bawah setara zona santai, 7 ke atas zona berat. */
    private const val EASY_EFFORT_MAX = 4
    private const val HARD_EFFORT = 7
    private const val TIRED_RIDES = 3
    private const val TIRED_DAYS = 14L
    private const val SHOWN_PATTERNS = 2

    fun advise(rides: List<CoachRide>, today: LocalDate, zone2Upper: Int): List<Advice> {
        val past = rides.filter { !it.date.isAfter(today) }.sortedByDescending { it.date }
        val recent = past.within(today, TimeTarget.RECENT_DAYS)
        if (recent.size < TimeTarget.MIN_RIDES) return listOf(Advice.NeedRides(recent.size, TimeTarget.MIN_RIDES))

        val month = past.within(today, MONTH_DAYS)
        val comeback = comeback(recent, today)
        val spike = spike(past, today)
        val tooHard = tooHard(month, zone2Upper)
        return listOfNotNull(
            comeback,
            spike,
            tired(past, today),
            eatMore(month),
            if (comeback == null) rideRegularly(past, today) else null,
            tooHard,
            if (comeback == null && spike == null) addHardRide(month, zone2Upper) else null,
            efficiency(past, today),
        ) + patterns(recent)
    }

    private fun comeback(recent: List<CoachRide>, today: LocalDate): Advice? {
        val days = LongRide.daysSinceLast(recent, today) ?: return null
        if (days < LongRide.BREAK_DAYS) return null
        return Advice.Comeback(days, LongRide.nextMaxKm(recent, today) ?: return null)
    }

    private fun spike(past: List<CoachRide>, today: LocalDate): Advice? = past.within(today, 7).firstNotNullOfOrNull { ride ->
        val before = past
            .filter { it.date < ride.date && it.date >= ride.date.minusDays(LongRide.WINDOW_DAYS) }
            .maxOfOrNull { it.km }
        if (before != null && ride.km >= SPIKE_KM && ride.km > before * LongRide.SAFE_STEP) Advice.Spike(ride.date, ride.km, before)
        else null
    }

    /** Ride tanpa satu pun pengingat makan tidak ikut dihitung, karena artinya makannya memang tidak dicatat. */
    private fun eatMore(month: List<CoachRide>): Advice? {
        val logged = month.filter { it.minutes >= 90 && it.logsEating }.take(5)
        if (logged.size < 2) return null
        val perHour = itemsPerHour(logged)
        return if (perHour < MIN_ITEMS_PER_HOUR) Advice.EatMore(perHour, (perHour * GRAM_PER_ITEM).roundToInt(), logged.size) else null
    }

    private fun rideRegularly(past: List<CoachRide>, today: LocalDate): Advice? {
        val empty = (0L until 4).count { week -> past.none { ChronoUnit.DAYS.between(it.date, today) / 7 == week } }
        return if (empty >= 2) Advice.RideRegularly(empty) else null
    }

    private fun tooHard(month: List<CoachRide>, zone2Upper: Int): Advice? {
        val rated = month.filter { it.isHard(zone2Upper) != null }
        val hard = rated.count { it.isHard(zone2Upper) == true }
        return if (rated.size >= 3 && hard >= 2 && hard * 3 > rated.size) Advice.TooHard(hard, rated.size, rated.any { it.hrAvg == null })
        else null
    }

    /** HR didahulukan. Nilai capek hanya dipakai kalau HR-nya tidak ada. */
    private fun CoachRide.isHard(zone2Upper: Int): Boolean? =
        hrAvg?.let { it > zone2Upper } ?: effort?.let { it > EASY_EFFORT_MAX }

    private fun tired(past: List<CoachRide>, today: LocalDate): Advice? {
        val last = past.within(today, TIRED_DAYS).filter { it.effort != null }.take(TIRED_RIDES)
        return if (last.size == TIRED_RIDES && last.all { (it.effort ?: 0) >= HARD_EFFORT }) Advice.Tired(TIRED_RIDES) else null
    }

    /** Hanya ride yang dinilai user yang dibandingkan. Ride tanpa penilaian belum tentu bebas keluhan. */
    private fun patterns(recent: List<CoachRide>): List<Advice> {
        val rated = recent.filter { it.effort != null || it.complaints.isNotEmpty() }
        return Complaint.entries.mapNotNull { complaint ->
            val (hit, clear) = rated.partition { complaint in it.complaints }
            if (hit.size < 2) return@mapNotNull null
            val shortest = hit.minOf { it.minutes }
            val onlyLong = shortest >= 60 && clear.size >= 2 && clear.all { it.minutes < shortest }
            val eating = hit.filter { it.logsEating }
            Advice.Pattern(
                complaint = complaint,
                times = hit.size,
                rated = rated.size,
                overMin = if (onlyLong) (shortest / 30).toInt() * 30 else null,
                lowEating = eating.size >= 2 && itemsPerHour(eating) < MIN_ITEMS_PER_HOUR,
            )
        }.sortedWith(compareByDescending<Advice.Pattern> { it.complaint == Complaint.PUSING }.thenByDescending { it.times }).take(SHOWN_PATTERNS)
    }

    private val CoachRide.logsEating: Boolean get() = fromApp && eatCount + eatIgnored > 0

    private fun itemsPerHour(rides: List<CoachRide>): Double = rides.sumOf { it.eatCount } / (rides.sumOf { it.minutes } / 60)

    /** Baru disarankan kalau sudah rutin: 8 ride dalam 4 minggu dan semuanya santai. */
    private fun addHardRide(month: List<CoachRide>, zone2Upper: Int): Advice? {
        val rated = month.mapNotNull { it.isHard(zone2Upper) }
        return if (rated.size >= 8 && rated.none { it }) Advice.AddHardRide(rated.size) else null
    }

    private fun efficiency(past: List<CoachRide>, today: LocalDate): Advice? {
        val rides = past.filter { it.hrAvg != null && TimeTarget.usable(it) }
        val now = rides.within(today, MONTH_DAYS)
        val before = rides.within(today, MONTH_DAYS * 3) - now.toSet()
        if (now.size < 4 || before.size < 4) return null
        val change = (median(now.map(::perBeat)) / median(before.map(::perBeat)) - 1) * 100
        return change.roundToInt().takeIf { it >= EFFICIENCY_PERCENT || it <= -EFFICIENCY_PERCENT }?.let(Advice::Efficiency)
    }

    private fun perBeat(ride: CoachRide): Double = ride.flatSpeed / (ride.hrAvg ?: 1)

    private fun List<CoachRide>.within(today: LocalDate, days: Long) =
        filter { it.date > today.minusDays(days) && !it.date.isAfter(today) }

    private fun median(values: List<Double>): Double = values.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
}
