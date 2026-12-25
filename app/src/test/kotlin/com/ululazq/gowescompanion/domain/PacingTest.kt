package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PacingTest {
    private fun flat(km: Double, expected: Int, limit: Int, step: Int = 25, rest: Int = 10) =
        Pacing.points(km, null, emptyList(), expected, limit, step, rest)

    @Test
    fun `rute datar dibagi rata dengan istirahat di tiap titik`() {
        val points = flat(100.0, expected = 330, limit = 450)
        assertEquals(listOf(25.0, 50.0, 75.0, 100.0), points.map { it.km })
        // 300 menit gowes, 75 menit tiap 25 km, ditambah istirahat di titik sebelumnya
        assertEquals(listOf(75, 160, 245, 330), points.map { it.expectedMin })
        assertEquals(listOf(105, 220, 335, 450), points.map { it.latestMin })
        assertEquals(listOf(10, 10, 10, 0), points.map { it.restMin })
    }

    @Test
    fun `titik yang terlalu dekat finis dihapus`() {
        assertEquals(listOf(25.0, 55.0), flat(55.0, 180, 200).map { it.km })
        assertEquals(listOf(25.0, 50.0, 58.0), flat(58.0, 180, 200).map { it.km })
        assertEquals(listOf(20.0), flat(20.0, 60, 70).map { it.km })
    }

    @Test
    fun `istirahat tidak pernah melebihi 30 persen waktunya`() {
        val points = flat(100.0, expected = 300, limit = 300, step = 5, rest = 30)
        assertTrue(points.sumOf { it.restMin } <= 90)
        assertEquals(300, points.last().expectedMin)
        assertTrue(points.zipWithNext().all { (a, b) -> b.expectedMin >= a.expectedMin + a.restMin })
    }

    @Test
    fun `ruas menanjak mendapat waktu lebih banyak`() {
        val climbs = List(51) { if (it <= 25) 0 else (it - 25) * 20 } + 500
        val hilly = Pacing.points(50.0, 500, climbs, expectedMin = 195, limitMin = 240, stepKm = 25, restMin = 0)
        // 25 km datar lawan 25 km + 500 m yang setara 40 km
        assertEquals(75, hilly.first().expectedMin)
        val spread = Pacing.points(50.0, 500, emptyList(), 195, 240, 25, 0)
        assertEquals(98, spread.first().expectedMin)
    }

    @Test
    fun `perkiraan mengikuti kecepatan yang sebenarnya`() {
        val points = flat(100.0, expected = 330, limit = 450)
        // Rencananya 60 menit di km 20, kenyataannya 90 menit
        val slow = Pacing.progress(points, 20.0, 90.0)!!
        assertEquals(25.0, slow.next.km, 0.0)
        assertEquals(113, slow.nextEtaMin)
        assertEquals(CotStatus.TIDAK_MUAT, slow.nextStatus)
        assertEquals(495, slow.finishEtaMin)

        val onTime = Pacing.progress(points, 20.0, 60.0)!!
        assertEquals(75, onTime.nextEtaMin)
        assertEquals(CotStatus.AMAN, onTime.nextStatus)
        assertEquals(330, onTime.finishEtaMin)
    }

    @Test
    fun `km awal belum dipakai menilai kecepatan`() {
        val points = flat(100.0, expected = 330, limit = 450)
        assertEquals(338, Pacing.progress(points, 1.0, 11.0)!!.finishEtaMin)
    }

    @Test
    fun `istirahat di titik sudah dihitung setelah titiknya lewat`() {
        val points = flat(50.0, expected = 160, limit = 200)
        assertEquals(160, Pacing.progress(points, 25.0, 85.0)!!.finishEtaMin)
        assertNull(Pacing.progress(points, 50.0, 160.0))
        assertNull(Pacing.progress(emptyList(), 10.0, 30.0))
    }

    @Test
    fun `peringatan keluar sekali untuk tiap titik dan sekali untuk sholat`() {
        val points = flat(100.0, expected = 330, limit = 450)
        val now = 90 * 60_000L
        val limit = 480 * 60_000L
        val warnings = Pacing.warnings(points, 20.0, 0, now, limit, warnedKm = 0.0, warnedCot = false)
        assertEquals(listOf(PaceWarning.Point(25.0, 113 * 60_000L, 105 * 60_000L), PaceWarning.Prayer(495 * 60_000L, limit)), warnings)
        assertTrue(Pacing.warnings(points, 20.0, 0, now, limit, warnedKm = 25.0, warnedCot = true).isEmpty())
        assertTrue(Pacing.warnings(points, 4.0, 0, now, limit, warnedKm = 0.0, warnedCot = false).isEmpty())
    }

    @Test
    fun `target tersimpan dan terbaca utuh`() {
        val points = flat(58.3, 180, 210) + PacePoint(70.0, 220)
        assertEquals(points, Pacing.decode(Pacing.encode(points)))
        assertEquals(emptyList<PacePoint>(), Pacing.decode(""))
        assertEquals(emptyList<PacePoint>(), Pacing.decode("rusak;1,x"))
    }

    @Test
    fun `tanjakan terkumpul tiap km`() {
        val points = (0..30).map { GeoPoint(-6.2 + it * 0.1 / 111.195, 106.8, elevation = if (it <= 10) 10.0 else 10.0 + (it - 10) * 5) }
        val climbs = RouteMath.climbs(points)
        assertEquals(0, climbs[0])
        assertEquals(100, climbs.last())
        assertTrue(climbs[1] <= 5)
        assertEquals(climbs.sorted(), climbs)
        assertEquals(RouteMath.stats(points).gainM, climbs.last())
        assertTrue(RouteMath.climbs(points.map { it.copy(elevation = null) }).isEmpty())
    }
}
