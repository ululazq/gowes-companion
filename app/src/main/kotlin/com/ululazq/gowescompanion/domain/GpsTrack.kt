package com.ululazq.gowescompanion.domain

import kotlin.math.max

data class GpsFix(val at: Long, val lat: Double, val lon: Double, val accuracyM: Float)

/**
 * Hasil rekaman GPS satu ride. Jangkar adalah titik terakhir yang dihitung, [seenAt] sinyal bagus terakhir.
 * [gapKm] adalah jarak yang ditarik lurus karena sinyalnya sempat hilang.
 */
data class TrackTotals(
    val distanceKm: Double = 0.0,
    val movingMs: Long = 0,
    val gapKm: Double = 0.0,
    val firstAt: Long? = null,
    val seenAt: Long? = null,
    val anchorAt: Long? = null,
    val anchorLat: Double? = null,
    val anchorLon: Double? = null,
) {
    val movingKmh: Double? get() = if (movingMs < 60_000) null else distanceKm / (movingMs / HOUR_MS)
}

/** Selain [LENGKAP], jaraknya kurang dari yang sebenarnya dan tidak boleh masuk log tanpa dicek user. */
enum class TrackCoverage { LENGKAP, TELAT_MULAI, SEMPAT_HILANG, BERHENTI_DULUAN }

private const val HOUR_MS = 3_600_000.0

object GpsTrack {
    private const val MAX_ACCURACY_M = 35f

    /** Saat berhenti, titik GPS tetap bergoyang beberapa meter. Langkah di bawah ini tidak dihitung. */
    private const val MIN_STEP_M = 10.0
    private const val MAX_KMH = 90.0
    private const val MOVING_KMH = 4.0
    private const val GAP_MS = 120_000L
    private const val LATE_MS = 3 * 60_000L
    private const val EARLY_MS = 10 * 60_000L

    /** Mengembalikan [totals] yang sama kalau titiknya tidak bisa dipercaya. */
    fun add(totals: TrackTotals, fix: GpsFix): TrackTotals {
        if (fix.accuracyM > MAX_ACCURACY_M) return totals
        val seenAt = totals.seenAt
        val anchorAt = totals.anchorAt
        val lat = totals.anchorLat
        val lon = totals.anchorLon
        if (seenAt == null || anchorAt == null || lat == null || lon == null) {
            return totals.copy(firstAt = fix.at, seenAt = fix.at).anchoredAt(fix)
        }
        if (fix.at <= seenAt) return totals
        val km = RouteMath.distanceKm(GeoPoint(lat, lon), GeoPoint(fix.lat, fix.lon))
        if (km * 1000 < max(MIN_STEP_M, fix.accuracyM.toDouble())) return totals.copy(seenAt = fix.at)
        if (km / ((fix.at - seenAt) / HOUR_MS) > MAX_KMH) return totals
        val sinceAnchor = fix.at - anchorAt
        val moving = km / (sinceAnchor / HOUR_MS) >= MOVING_KMH
        return totals.copy(
            distanceKm = totals.distanceKm + km,
            movingMs = totals.movingMs + if (moving) sinceAnchor else 0,
            gapKm = totals.gapKm + if (fix.at - seenAt > GAP_MS) km else 0.0,
            seenAt = fix.at,
        ).anchoredAt(fix)
    }

    private fun TrackTotals.anchoredAt(fix: GpsFix) = copy(anchorAt = fix.at, anchorLat = fix.lat, anchorLon = fix.lon)

    /** Null berarti GPS tidak merekam apa pun yang berarti. */
    fun coverage(totals: TrackTotals, startedAt: Long, endedAt: Long): TrackCoverage? {
        val firstAt = totals.firstAt ?: return null
        val seenAt = totals.seenAt ?: return null
        return when {
            totals.distanceKm < 0.5 -> null
            firstAt - startedAt > LATE_MS -> TrackCoverage.TELAT_MULAI
            totals.gapKm > max(0.5, totals.distanceKm * 0.03) -> TrackCoverage.SEMPAT_HILANG
            endedAt - seenAt > EARLY_MS -> TrackCoverage.BERHENTI_DULUAN
            else -> TrackCoverage.LENGKAP
        }
    }
}
