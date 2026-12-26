package com.ululazq.gowescompanion.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class RideDistance(val date: LocalDate, val km: Double)

data class RideTotals(val weekKm: Double, val monthKm: Double, val longestKm: Double?)

object RideStats {
    /** Km tiap hari di minggu ini, Senin sampai Minggu. */
    fun week(rides: List<RideDistance>, today: LocalDate): List<Double> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L..6L).map { offset ->
            val day = monday.plusDays(offset)
            if (day.isAfter(today)) 0.0 else rides.filter { it.date == day }.sumOf { it.km }
        }
    }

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
