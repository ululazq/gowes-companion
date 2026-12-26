package com.ululazq.gowescompanion.domain

import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopRouteTest {
    private val home = GeoPoint(-6.9, 107.6)

    /** Titik contoh dalam kelipatan 100 m ke timur dan ke utara. */
    private fun p(east: Int, north: Int) = Bearing.move(Bearing.move(home, east * 100.0, 90.0), north * 100.0, 0.0)

    private fun km(points: List<GeoPoint>) = RoutedPath(points, emptyList()).lengthKm

    @Test
    fun `gang buntu yang dimasuki lalu ditinggalkan dibuang dari rute`() {
        val path = RoutedPath(
            listOf(p(0, 0), p(5, 0), p(5, 3), p(5, 4), p(5, 3), p(5, 0), p(10, 0)),
            listOf(TurnMark(1, TurnKind.KIRI), TurnMark(3, TurnKind.PUTAR_BALIK), TurnMark(5, TurnKind.KIRI)),
        )
        val clean = PathShape.withoutSpurs(path)
        assertEquals(listOf(p(0, 0), p(5, 0), p(10, 0)), clean.points)
        assertEquals("Jalannya jadi lurus, jadi tidak ada belokan yang tersisa", emptyList<TurnMark>(), clean.turns)
    }

    @Test
    fun `belokan di mulut gang buntu dihitung ulang dan belokan lain tetap`() {
        val path = RoutedPath(
            listOf(p(0, 0), p(5, 0), p(5, 3), p(5, 0), p(5, -5), p(9, -5)),
            listOf(TurnMark(1, TurnKind.KIRI), TurnMark(2, TurnKind.PUTAR_BALIK), TurnMark(4, TurnKind.KIRI)),
        )
        val clean = PathShape.withoutSpurs(path)
        assertEquals(listOf(p(0, 0), p(5, 0), p(5, -5), p(9, -5)), clean.points)
        assertEquals(listOf(TurnMark(1, TurnKind.KANAN), TurnMark(2, TurnKind.KIRI)), clean.turns)
    }

    @Test
    fun `jalan keluar rumah yang dilewati lagi saat pulang tidak dibuang`() {
        val points = listOf(p(0, 0), p(3, 0), p(3, 5), p(8, 5), p(8, 0), p(3, 0), p(0, 0))
        assertEquals(points, PathShape.withoutSpurs(RoutedPath(points, emptyList())).points)
        assertEquals(3.0 / 26, PathShape.repeatedShare(points), 0.001)
    }

    @Test
    fun `berangkat dan pulang disambung dengan petunjuk di ujungnya`() {
        val out = RoutedPath(listOf(p(0, 0), p(5, 0), p(5, 5)), listOf(TurnMark(1, TurnKind.KIRI)))
        val back = RoutedPath(listOf(p(5, 5), p(5, 0), p(0, 0)), listOf(TurnMark(1, TurnKind.KANAN)))
        val both = out + back
        assertEquals(5, both.points.size)
        assertEquals(listOf(TurnMark(1, TurnKind.KIRI), TurnMark(2, TurnKind.PUTAR_BALIK), TurnMark(3, TurnKind.KANAN)), both.turns)
    }

    @Test
    fun `lingkaran kembali ke titik berangkat dan condong ke arah yang dipilih`() {
        val east = LoopSearch.circle(home, 5_000.0, 90.0)
        assertEquals(home, east.first())
        assertEquals(home, east.last())
        assertTrue(east.drop(1).dropLast(1).all { it.lon > home.lon })
        assertTrue("Titik pertama di selatan, supaya arahnya berlawanan jarum jam", east[1].lat < home.lat)
    }

    @Test
    fun `jarak rute memutar disesuaikan sampai pas`() = runBlocking {
        var asked = 0
        val path = LoopSearch(home, 60.0, listOf(0.0)).run { stops ->
            asked++
            // Jalan sungguhan berkelok, jadi di contoh ini tiap ruas dibuat jauh lebih panjang dari garis lurusnya
            RoutedPath(stops.zipWithNext { a, b -> listOf(a, Bearing.move(a, RouteMath.distanceKm(a, b) * 800, 0.0)) }.flatten() + stops.last(), emptyList())
        }!!
        assertTrue("${path.lengthKm} km", abs(path.lengthKm - 60) <= 6)
        assertTrue(asked in 2..3)
    }

    @Test
    fun `arah yang jalannya diulang terus diganti arah lain`() = runBlocking {
        val path = LoopSearch(home, 40.0, listOf(0.0, 180.0)).run { stops ->
            val north = stops[1].lat + stops[2].lat > home.lat * 2
            if (north) RoutedPath(listOf(home, stops[2], stops[3], stops[4], stops[3], stops[1], stops[2], home), emptyList())
            else RoutedPath(stops, emptyList())
        }!!
        assertTrue(path.points.minOf { it.lat } < home.lat - 0.02)
        assertEquals(0.0, PathShape.repeatedShare(path.points), 0.001)
    }

    @Test
    fun `tidak ada jalan berarti tidak ada rute memutar`() = runBlocking {
        assertNull(LoopSearch(home, 60.0, LoopSearch.bearings(LoopDirection.BEBAS, 10.0)).run { null })
        // Hanya ada satu jalan pendek bolak-balik
        assertNull(LoopSearch(home, 60.0, listOf(0.0)).run { RoutedPath(listOf(home, p(9, 0), home), emptyList()) })
    }

    @Test
    fun `arah bebas mencoba empat penjuru`() {
        assertEquals(listOf(300.0, 120.0, 30.0, 210.0), LoopSearch.bearings(LoopDirection.BEBAS, 300.0))
        assertEquals(listOf(0.0, 30.0, 330.0), LoopSearch.bearings(LoopDirection.UTARA, 300.0))
    }

    @Test
    fun `jalan kembali menuju bagian rute di depan bukan ke finis`() {
        // Rute 20 km ke timur, user keluar di km 5 lalu berjalan 300 m di utaranya
        val route = GuideRoute((0..200).map { p(it, 0) }, emptyList())
        val index = Rejoin.target(route, p(54, 3), 5_000.0)
        assertEquals(p(54, 0), route.points[index])
        assertEquals("Mundur tidak boleh, walau lebih dekat", p(51, 0), route.points[Rejoin.target(route, p(45, 3), 5_000.0)])
        assertEquals(200, Rejoin.target(route, p(199, 3), 19_980.0))
    }

    @Test
    fun `sisa rute dan belokannya disambung setelah jalan kembali`() {
        val old = GuideLine(listOf(p(0, 0), p(10, 0), p(20, 0), p(20, 10)), listOf(TurnMark(1, TurnKind.LURUS), TurnMark(2, TurnKind.KIRI)))
        val back = GuideLine(listOf(p(5, 5), p(10, 5), p(10, 0)), listOf(TurnMark(1, TurnKind.KANAN)))
        val line = Rejoin.splice(back, old, 1)
        assertEquals(listOf(p(5, 5), p(10, 5), p(10, 0), p(20, 0), p(20, 10)), line.points)
        assertEquals(listOf(TurnMark(1, TurnKind.KANAN), TurnMark(2, TurnKind.KIRI), TurnMark(3, TurnKind.KIRI)), line.turns)
        assertEquals(1.0 + 1.0 + 1.0, km(line.points), 0.01)
    }

    @Test
    fun `tanjakan rute gabungan memakai sisa tanjakan rute lama`() {
        // Rute lama 4,5 km: 0, 10, 20, 120, 220, 250. Kembali ke rute di km 2 setelah 1,5 km yang naik 30 m
        val climbs = Rejoin.climbs(listOf(0, 20, 30), 1.5, listOf(0, 10, 20, 120, 220, 250), 4.5, 2.0)
        assertEquals(listOf(0, 20, 80, 180, 260, 260), climbs)
        assertEquals(emptyList<Int>(), Rejoin.climbs(listOf(0, 20, 30), 1.5, emptyList(), 4.5, 2.0))
    }
}
