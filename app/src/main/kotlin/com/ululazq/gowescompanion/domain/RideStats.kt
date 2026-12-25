package com.ululazq.gowescompanion.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class RideDistance(val date: LocalDate, val km: Double)

data class RideTotals(val weekKm: Double, val monthKm: Double, val longestKm: Double?)

object RideStats {
    /** Minggu dihitung mulai Senin. */
    fun totals(rides: List<RideDistance>, today: LocalDate): RideTotals {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val firstOfMonth = today.withDayOfMonth(1)
        val untilToday = rides.filter { !it.date.isAfter(today) }
        return RideTotals(
            weekKm = untilToday.filter { !it.date.isBefore(monday) }.sumOf { it.km },
            monthKm = untilToday.filter { !it.date.isBefore(firstOfMonth) }.sumOf { it.km },
            longestKm = rides.maxOfOrNull { it.km },
        )
    }
}
