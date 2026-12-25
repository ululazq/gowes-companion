package com.ululazq.gowescompanion.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class LoggedRide(val id: Long, val startedAt: Long, val endedAt: Long)

/** [matches] berisi data dari file untuk ride yang sudah ada di log, dengan id ride sebagai kuncinya. */
data class ImportPlan(val new: List<RideLog>, val matches: Map<Long, RideLog>) {
    companion object {
        /** Ride yang sama sering direkam app ini dan Strava sekaligus. Waktunya yang dibandingkan, bukan namanya. */
        fun create(existing: List<LoggedRide>, incoming: List<RideLog>): ImportPlan {
            val unique = mutableListOf<RideLog>()
            incoming.sortedBy { it.startedAt }.forEach { ride ->
                if (unique.none { sameRide(it.startedAt, it.endedAt, ride.startedAt, ride.endedAt) }) unique += ride
            }
            val byMatch = unique.groupBy { ride ->
                existing.find { sameRide(it.startedAt, it.endedAt, ride.startedAt, ride.endedAt) }?.id
            }
            return ImportPlan(
                new = byMatch[null].orEmpty(),
                matches = byMatch.entries.mapNotNull { (id, parts) -> id?.let { it to join(parts) } }.toMap(),
            )
        }

        private fun sameRide(startA: Long, endA: Long, startB: Long, endB: Long): Boolean {
            val overlap = min(endA, endB) - max(startA, startB)
            val shorter = min(endA - startA, endB - startB)
            return overlap >= 0 && overlap * 2 >= shorter
        }

        /** Satu ride di app bisa terekam sebagai beberapa aktivitas Strava, misalnya karena dijeda saat istirahat. */
        private fun join(parts: List<RideLog>): RideLog {
            if (parts.size == 1) return parts.single()
            val withHr = parts.filter { it.hrAvg != null && it.endedAt > it.startedAt }
            val hrTime = withHr.sumOf { it.endedAt - it.startedAt }
            return parts.first().copy(
                endedAt = parts.maxOf { it.endedAt },
                distanceKm = parts.mapNotNull { it.distanceKm }.takeIf { it.isNotEmpty() }?.sum(),
                elevationM = parts.mapNotNull { it.elevationM }.takeIf { it.isNotEmpty() }?.sum(),
                hrMax = parts.mapNotNull { it.hrMax }.maxOrNull(),
                hrAvg = if (hrTime == 0L) null
                else (withHr.sumOf { (it.hrAvg ?: 0).toDouble() * (it.endedAt - it.startedAt) } / hrTime).roundToInt(),
            )
        }
    }
}
