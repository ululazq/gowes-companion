package com.ululazq.gowescompanion.domain

import java.io.BufferedReader
import kotlin.math.floor
import kotlin.math.hypot

enum class SpotKind(val code: Char, val label: String) {
    MINIMARKET('m', "Minimarket"), MASJID('j', "Masjid"), SPBU('s', "SPBU"), BENGKEL('b', "Bengkel"),
    MAKAN('w', "Tempat makan"), PENGINAPAN('h', "Penginapan"),
}

/** Kota atau kecamatan, dipakai untuk menamai lokasi di rute. */
data class Town(val name: String, val point: GeoPoint)

data class Spot(val kind: SpotKind, val name: String, val point: GeoPoint)

/** Tempat di dekat rute. [atM] letaknya di rute, jadi jalan yang dilewati dua kali menghasilkan dua. [offM] jarak lurusnya dari rute. */
data class RouteSpot(val spot: Spot, val atM: Double, val left: Boolean, val offM: Double = 0.0) {
    val roadside get() = offM <= RouteSpots.ROADSIDE_M
}

/** [longestGapKm] jarak terjauh tanpa tempat sejenis, dihitung juga dari start dan sampai finis. */
data class SpotSummary(val kind: SpotKind, val count: Int, val longestGapKm: Double)

object RouteSpots {
    const val ROADSIDE_M = 150.0
    private const val SAME_PASS_M = 1_000.0
    private const val MIN_CELL_M = 500.0
    private const val DEGREE_M = 108_000.0
    private const val SAMPLE_M = 300.0
    private const val DETOUR_M = 500.0
    private const val SLEEP_DETOUR_M = 5_000.0
    private const val TOWN_MARGIN = 0.12
    private const val TOWN = 'k'

    fun roadside(kind: SpotKind): Double = ROADSIDE_M

    /** Rencana boleh mampir sedikit ke luar rute, dan lebih jauh lagi untuk menginap. */
    fun detour(kind: SpotKind): Double = if (kind == SpotKind.PENGINAPAN) SLEEP_DETOUR_M else DETOUR_M

    /** Membaca data singgah baris per baris, karena isinya se-Indonesia. Barisnya urut dari selatan. */
    fun read(input: BufferedReader, line: List<GeoPoint>, reach: (SpotKind) -> Double = ::roadside): List<Spot> =
        rows(input, line, SpotKind.entries.maxOf(reach) / DEGREE_M) { code, name, point ->
            SpotKind.entries.firstOrNull { it.code == code }?.let { Spot(it, name, point) }
        }

    fun towns(input: BufferedReader, line: List<GeoPoint>): List<Town> =
        rows(input, line, TOWN_MARGIN) { code, name, point -> if (code == TOWN) Town(name, point) else null }

    private inline fun <T : Any> rows(input: BufferedReader, line: List<GeoPoint>, margin: Double, make: (Char, String, GeoPoint) -> T?): List<T> {
        if (line.isEmpty()) return emptyList()
        val south = line.minOf { it.lat } - margin
        val north = line.maxOf { it.lat } + margin
        val west = line.minOf { it.lon } - margin
        val east = line.maxOf { it.lon } + margin
        val found = mutableListOf<T>()
        while (true) {
            val row = input.readLine() ?: break
            val a = row.indexOf(',')
            val b = row.indexOf(',', a + 1)
            val c = row.indexOf(',', b + 1)
            if (a != 1 || b < 0 || c < 0) continue
            val lat = (row.substring(2, b).toIntOrNull() ?: continue) / 1e5
            if (lat > north) break
            if (lat < south) continue
            val lon = (row.substring(b + 1, c).toIntOrNull() ?: continue) / 1e5
            if (lon !in west..east) continue
            make(row[0], row.substring(c + 1), GeoPoint(lat, lon))?.let(found::add)
        }
        return found
    }

    private class Hit(val atM: Double, val offM: Double, val left: Boolean)

    fun along(route: GuideRoute, spots: List<Spot>, reach: (SpotKind) -> Double = ::roadside): List<RouteSpot> {
        if (route.points.size < 2) return emptyList()
        val grids = SpotKind.entries.map { maxOf(reach(it), MIN_CELL_M) / DEGREE_M }.distinct().associateWith { cellsOf(route, it) }
        return spots.flatMap { spot ->
            val reachM = reach(spot.kind)
            val size = maxOf(reachM, MIN_CELL_M) / DEGREE_M
            val cells = grids.getValue(size)
            val row = cell(spot.point.lat, size)
            val column = cell(spot.point.lon, size)
            val near = sortedSetOf<Int>()
            for (r in row - 1..row + 1) for (c in column - 1..column + 1) cells[key(r, c)]?.let(near::addAll)
            passes(near.map { hit(route, it, spot.point) }.filter { it.offM <= reachM }).map { RouteSpot(spot, it.atM, it.left, it.offM) }
        }.sortedBy { it.atM }
    }

    /** Potongan rute per kotak selebar jangkauan, supaya tiap tempat cukup dibandingkan dengan kotak tetangganya. */
    private fun cellsOf(route: GuideRoute, size: Double): Map<Long, List<Int>> {
        val cells = HashMap<Long, MutableList<Int>>()
        for (i in 0 until route.points.lastIndex) {
            val a = route.points[i]
            val b = route.points[i + 1]
            val steps = ((route.at[i + 1] - route.at[i]) / SAMPLE_M).toInt() + 1
            for (s in 0..steps) {
                val t = s.toDouble() / steps
                val list = cells.getOrPut(key(cell(a.lat + (b.lat - a.lat) * t, size), cell(a.lon + (b.lon - a.lon) * t, size))) { mutableListOf() }
                if (list.lastOrNull() != i) list += i
            }
        }
        return cells
    }

    private fun cell(degrees: Double, size: Double) = floor(degrees / size).toInt()
    private fun key(row: Int, column: Int) = row.toLong() * 100_000 + column

    private fun hit(route: GuideRoute, i: Int, spot: GeoPoint): Hit {
        val ax = Bearing.east(spot, route.points[i])
        val ay = Bearing.north(spot, route.points[i])
        val dx = Bearing.east(spot, route.points[i + 1]) - ax
        val dy = Bearing.north(spot, route.points[i + 1]) - ay
        val length2 = dx * dx + dy * dy
        val t = if (length2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / length2).coerceIn(0.0, 1.0)
        return Hit(route.at[i] + (route.at[i + 1] - route.at[i]) * t, hypot(ax + dx * t, ay + dy * t), left = dy * ax - dx * ay > 0)
    }

    /** Titik terdekat tiap kali rute melewati tempat itu. */
    private fun passes(hits: List<Hit>): List<Hit> {
        val best = mutableListOf<Hit>()
        var lastM = Double.NEGATIVE_INFINITY
        hits.forEach { hit ->
            if (hit.atM - lastM > SAME_PASS_M) best += hit
            else if (hit.offM < best.last().offM) best[best.lastIndex] = hit
            lastM = hit.atM
        }
        return best
    }

    /** Yang terdekat di depan untuk tiap jenis. Penginapan hanya perlu saat menyusun rencana. */
    fun ahead(spots: List<RouteSpot>, alongM: Double): List<RouteSpot> =
        (SpotKind.entries - SpotKind.PENGINAPAN).mapNotNull { kind -> spots.firstOrNull { it.spot.kind == kind && it.atM > alongM } }.sortedBy { it.atM }

    fun summary(spots: List<RouteSpot>, lengthM: Double): List<SpotSummary> = SpotKind.entries.map { kind ->
        val at = spots.filter { it.spot.kind == kind }.map { it.atM }
        val gap = (listOf(0.0) + at + lengthM).zipWithNext { a, b -> b - a }.max()
        SpotSummary(kind, at.size, gap / 1000)
    }
}
