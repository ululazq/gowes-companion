package com.ululazq.gowescompanion.domain

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.tan

/** Tengah dan zoom peta supaya semua titik terlihat. */
data class MapFit(val center: GeoPoint, val zoom: Double) {
    companion object {
        /** Di zoom 0, seluruh dunia selebar ini di MapLibre. */
        private const val WORLD_DP = 512.0
        private const val MIN_ZOOM = 3.0
        private const val MAX_ZOOM = 15.0

        /** Ukuran dalam dp, sudah dikurangi jarak tepi. [right] bagian kanan [width] yang harus kosong. */
        fun of(points: List<GeoPoint>, width: Double, height: Double, right: Double = 0.0): MapFit {
            val west = points.minOf { it.lon }
            val east = points.maxOf { it.lon }
            val top = points.minOf { y(it.lat) }
            val bottom = points.maxOf { y(it.lat) }
            val zoom = minOf(fit(width - right, (east - west) / 360), fit(height, bottom - top)).coerceIn(MIN_ZOOM, MAX_ZOOM)
            val shift = right / 2 / (WORLD_DP * 2.0.pow(zoom)) * 360
            return MapFit(GeoPoint(lat((top + bottom) / 2), (west + east) / 2 + shift), zoom)
        }

        private fun fit(space: Double, share: Double) = if (share <= 0) MAX_ZOOM else log2(space.coerceAtLeast(1.0) / WORLD_DP / share)

        /** Letak di peta Mercator, 0 di utara sampai 1 di selatan. */
        private fun y(lat: Double) = (1 - ln(tan(PI / 4 + Math.toRadians(lat) / 2)) / PI) / 2
        private fun lat(y: Double) = Math.toDegrees(2 * atan(exp((1 - 2 * y) * PI)) - PI / 2)
    }
}
