package com.ululazq.gowescompanion.domain

import kotlin.math.min
import kotlin.math.roundToInt

/** Menit dihitung dari start. [latestMin] null kalau rencananya tanpa COT, [restMin] lama berhenti setelah sampai. */
data class PacePoint(val km: Double, val expectedMin: Int, val latestMin: Int? = null, val restMin: Int = 0)

/** [nextStatus] null kalau titik berikutnya tidak punya batas waktu. */
data class PaceProgress(
    val next: PacePoint,
    val leftKm: Double,
    val nextEtaMin: Int,
    val nextStatus: CotStatus?,
    val finishKm: Double,
    val finishEtaMin: Int,
)

sealed interface PaceWarning {
    data class Point(val km: Double, val etaAt: Long, val latestAt: Long) : PaceWarning
    data class Prayer(val etaAt: Long, val limitAt: Long) : PaceWarning
}

object Pacing {
    val STEP_KM = 5..50
    val REST_MIN = 0..30

    /** Istirahat di semua titik paling banyak memakan bagian ini dari total waktu. */
    private const val MAX_REST_SHARE = 0.3

    /** Di awal ride, kecepatan rata-rata belum menggambarkan apa-apa. */
    private const val TRUST_KM = 5.0
    private const val TRUST_MIN = 15.0
    private const val TIGHT_MIN = 10
    private const val MINUTE_MS = 60_000L

    /**
     * Tenaga dianggap rata sepanjang rute: ruas yang menanjak mendapat waktu lebih banyak.
     * [climbs] adalah tanjakan terkumpul tiap km dari [RouteMath.climbs]. Kalau kosong, [gainM] dibagi rata.
     */
    fun points(
        km: Double, gainM: Int?, climbs: List<Int>, expectedMin: Int, limitMin: Int, stepKm: Int, restMin: Int,
    ): List<PacePoint> {
        val marks = generateSequence(stepKm) { it + stepKm }
            .map { it.toDouble() }
            .takeWhile { it <= km - stepKm * 0.3 }
            .toList()
        val rest = if (marks.isEmpty()) 0
        else min(restMin, (min(expectedMin, limitMin) * MAX_REST_SHARE / marks.size).toInt())
        val totalRest = rest * marks.size
        val totalFlat = flat(km, km, gainM, climbs)
        fun arrival(totalMin: Int, at: Double, stopsBefore: Int): Double =
            (totalMin - totalRest) * flat(at, km, gainM, climbs) / totalFlat + rest * stopsBefore
        return (marks + km).mapIndexed { i, at ->
            PacePoint(
                km = at,
                expectedMin = arrival(expectedMin, at, i).roundToInt(),
                latestMin = (arrival(limitMin, at, i) + 1e-6).toInt(),
                restMin = if (i < marks.size) rest else 0,
            )
        }
    }

    private fun flat(at: Double, totalKm: Double, gainM: Int?, climbs: List<Int>): Double {
        val climbed = if (climbs.isEmpty()) (gainM ?: 0) * at / totalKm else climbAt(climbs, at)
        return TimeTarget.flatKm(at, climbed.roundToInt())
    }

    private fun climbAt(climbs: List<Int>, km: Double): Double {
        val low = km.toInt().coerceAtMost(climbs.lastIndex)
        val high = (low + 1).coerceAtMost(climbs.lastIndex)
        return climbs[low] + (climbs[high] - climbs[low]) * (km - low).coerceAtMost(1.0)
    }

    /** Null kalau tidak ada target, atau target jaraknya sudah terlewati. */
    fun progress(points: List<PacePoint>, km: Double, elapsedMin: Double): PaceProgress? {
        val next = points.firstOrNull { it.km > km + 0.05 } ?: return null
        val plannedNow = plannedAt(points, km, next)
        val pace = if (km >= TRUST_KM && elapsedMin >= TRUST_MIN && plannedNow > 0) (elapsedMin / plannedNow).coerceIn(0.5, 2.0) else 1.0
        fun eta(point: PacePoint) = (elapsedMin + (point.expectedMin - plannedNow) * pace).roundToInt()
        val nextEta = eta(next)
        return PaceProgress(
            next = next,
            leftKm = next.km - km,
            nextEtaMin = nextEta,
            nextStatus = next.latestMin?.let { latest ->
                when {
                    nextEta > latest -> CotStatus.TIDAK_MUAT
                    latest - nextEta < TIGHT_MIN -> CotStatus.MEPET
                    else -> CotStatus.AMAN
                }
            },
            finishKm = points.last().km,
            finishEtaMin = eta(points.last()),
        )
    }

    private fun plannedAt(points: List<PacePoint>, km: Double, next: PacePoint): Double {
        val before = points.lastOrNull { it.km < next.km }
        val fromKm = before?.km ?: 0.0
        val leftAt = before?.let { it.expectedMin + it.restMin } ?: 0
        val share = ((km - fromKm) / (next.km - fromKm)).coerceIn(0.0, 1.0)
        return leftAt + (next.expectedMin - leftAt) * share
    }

    /** Tiap titik diperingatkan sekali saja, begitu juga batas sholat. */
    fun warnings(
        points: List<PacePoint>, km: Double, startedAt: Long, now: Long, cotLimitAt: Long?, warnedKm: Double, warnedCot: Boolean,
    ): List<PaceWarning> {
        if (km < TRUST_KM) return emptyList()
        val progress = progress(points, km, (now - startedAt) / MINUTE_MS.toDouble()) ?: return emptyList()
        fun at(minutes: Int) = startedAt + minutes * MINUTE_MS
        return buildList {
            val latest = progress.next.latestMin
            if (latest != null && progress.nextStatus == CotStatus.TIDAK_MUAT && progress.next.km > warnedKm) {
                add(PaceWarning.Point(progress.next.km, at(progress.nextEtaMin), at(latest)))
            }
            val finishAt = at(progress.finishEtaMin)
            if (cotLimitAt != null && !warnedCot && finishAt > cotLimitAt) add(PaceWarning.Prayer(finishAt, cotLimitAt))
        }
    }

    fun encode(points: List<PacePoint>): String =
        points.joinToString(";") { "${it.km},${it.expectedMin},${it.latestMin ?: ""},${it.restMin}" }

    fun decode(text: String): List<PacePoint> = text.split(';').mapNotNull { part ->
        val cells = part.split(',')
        PacePoint(
            km = cells.getOrNull(0)?.toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null,
            expectedMin = cells.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null,
            latestMin = cells.getOrNull(2)?.toIntOrNull(),
            restMin = cells.getOrNull(3)?.toIntOrNull() ?: 0,
        )
    }
}
