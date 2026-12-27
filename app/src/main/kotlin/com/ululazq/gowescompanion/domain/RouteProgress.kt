package com.ululazq.gowescompanion.domain

import kotlin.math.ceil
import kotlin.math.exp

/**
 * Perkiraan bagian penghitungan rute yang sudah selesai, 0 sampai 1.
 * Garis depan pencarian bisa lama diam di satu tempat, jadi digabung dengan jumlah ruas jalan yang sudah diperiksa.
 * Angkanya dicocokkan ke 13 rute 9 sampai 940 km di Jawa.
 */
class RouteProgress(points: List<GeoPoint>, private val runs: Int = 1) {
    /** Tiap ruas dicari kasar dulu, lalu dipastikan yang terbaik, lalu ditulis petunjuk beloknya. */
    enum class Phase { ROUGH, EXACT, WRITING }

    private val legs = points.zipWithNext { a, b -> RouteMath.distanceKm(a, b).coerceAtLeast(MIN_LEG_KM) }
    private val ends = points.drop(1)
    private var run = 0
    private var at: Triple<Int, Int, Phase>? = null
    private var linksBefore = 0
    private var reach = 0.0
    private var best = 0.0

    /** [found] jumlah ruas yang jalurnya sudah ketemu, [front] garis depan pencarian, [links] ruas jalan yang sudah diperiksa. */
    fun update(phase: Phase, found: Int, front: List<GeoPoint>, links: Int): Double {
        val searching = phase != Phase.WRITING
        // Jalan lain baru dicari setelah rute terpendeknya selesai
        if (searching && found >= legs.size) run = runs - 1
        val leg = if (searching) found % legs.size else (found - 1).coerceIn(legs.indices)
        val now = Triple(run, leg, phase)
        if (now != at) {
            at = now
            linksBefore = links
            reach = 0.0
        }
        if (searching) front.minOfOrNull { RouteMath.distanceKm(it, ends[leg]) }?.let { reach = maxOf(reach, 1 - it / legs[leg]) }
        val linksPerKm = (links - linksBefore) / legs[leg]
        val done = when (phase) {
            Phase.ROUGH -> ROUGH_SHARE * mix(linksPerKm / ROUGH_LINKS)
            Phase.EXACT -> ROUGH_SHARE + EXACT_SHARE * mix(linksPerKm / EXACT_LINKS)
            Phase.WRITING -> if (found == 0) 0.0 else ROUGH_SHARE + EXACT_SHARE
        }
        best = maxOf(best, (run + (legs.take(leg).sum() + legs[leg] * done) / legs.sum()) / runs)
        return best
    }

    private fun mix(work: Double) = REACH_WEIGHT * reach + (1 - REACH_WEIGHT) * (1 - exp(-work))

    companion object {
        private const val MIN_LEG_KM = 0.1
        private const val ROUGH_SHARE = 0.38
        private const val EXACT_SHARE = 0.58
        private const val REACH_WEIGHT = 0.3
        private const val ROUGH_LINKS = 3_000
        private const val EXACT_LINKS = 6_000
        private const val MIN_SHARE = 0.15
        private const val MIN_ELAPSED_MS = 5_000

        /** Sisa waktu dibulatkan ke atas. Null selama belum cukup data untuk diperkirakan. */
        fun minutesLeft(elapsedMs: Long, share: Double): Int? =
            if (elapsedMs < MIN_ELAPSED_MS || share < MIN_SHARE) null else ceil(elapsedMs * (1 - share) / share / 60_000).toInt()
    }
}
