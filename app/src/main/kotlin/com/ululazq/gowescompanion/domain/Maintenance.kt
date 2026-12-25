package com.ululazq.gowescompanion.domain

enum class ServiceStatus { AMAN, SEGERA, WAKTUNYA }

data class RideKm(val startedAt: Long, val km: Double)

object Maintenance {
    private const val SOON_FROM = 0.9

    /** Dihitung dari tanggal, jadi mengimpor ride lama tidak membuat perawatan yang baru dikerjakan terlihat lewat. */
    fun kmSince(rides: List<RideKm>, since: Long?): Double =
        rides.filter { since == null || it.startedAt >= since }.sumOf { it.km }

    /** [readingKm] adalah angka odometer yang dicatat user pada waktu [readAt]. */
    fun odometer(rides: List<RideKm>, readingKm: Double?, readAt: Long?): Double =
        if (readingKm == null) kmSince(rides, null) else readingKm + kmSince(rides, readAt)

    fun status(usedKm: Double, intervalKm: Int): ServiceStatus = when {
        usedKm >= intervalKm -> ServiceStatus.WAKTUNYA
        usedKm >= intervalKm * SOON_FROM -> ServiceStatus.SEGERA
        else -> ServiceStatus.AMAN
    }
}
