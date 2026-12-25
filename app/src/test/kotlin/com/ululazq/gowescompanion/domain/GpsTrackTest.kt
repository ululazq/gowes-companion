package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsTrackTest {
    private val degreePerKm = 1 / 111.195

    private fun fix(seconds: Int, km: Double, accuracy: Float = 5f) = GpsFix(seconds * 1000L, -6.2 + km * degreePerKm, 106.8, accuracy)

    private fun track(fixes: List<GpsFix>) = fixes.fold(TrackTotals(), GpsTrack::add)

    /** Gowes lurus dengan satu titik tiap 3 detik. */
    private fun straight(minutes: Int, kmh: Double, fromSecond: Int = 0, fromKm: Double = 0.0) =
        (0..minutes * 20).map { fix(fromSecond + it * 3, fromKm + kmh * it * 3 / 3600) }

    @Test
    fun `satu jam 24 km per jam tercatat 24 km`() {
        val totals = track(straight(60, 24.0))
        assertEquals(24.0, totals.distanceKm, 0.05)
        assertEquals(24.0, totals.movingKmh!!, 0.2)
        assertEquals(0.0, totals.gapKm, 0.0)
    }

    @Test
    fun `titik yang bergoyang saat berhenti tidak menambah jarak`() {
        val wobble = listOf(0.0, 0.004, -0.005, 0.006, -0.003)
        val totals = track((0..600).map { fix(it * 3, wobble[it % wobble.size]) })
        assertEquals(0.0, totals.distanceKm, 0.0)
        assertEquals(1_800_000L, totals.seenAt)
    }

    @Test
    fun `waktu berhenti tidak masuk rata-rata jalan`() {
        val first = straight(30, 24.0)
        val rest = (1..400).map { fix(1800 + it * 3, 12.0) }
        val second = straight(30, 24.0, fromSecond = 3003, fromKm = 12.0)
        val totals = track(first + rest + second)
        assertEquals(24.0, totals.distanceKm, 0.05)
        assertEquals(24.0, totals.movingKmh!!, 0.5)
    }

    @Test
    fun `titik tidak akurat dan lompatan mustahil dibuang`() {
        val good = straight(5, 24.0)
        val before = track(good)
        assertEquals(before, GpsTrack.add(before, fix(303, 2.5, accuracy = 80f)))
        assertEquals(before, GpsTrack.add(before, fix(303, 9.0)))
        assertEquals(before, GpsTrack.add(before, good.first()))
    }

    @Test
    fun `sinyal hilang ditarik lurus dan ditandai`() {
        val totals = track(straight(30, 24.0) + straight(30, 24.0, fromSecond = 2400, fromKm = 16.0))
        assertEquals(28.0, totals.distanceKm, 0.05)
        assertEquals(4.0, totals.gapKm, 0.05)
        assertEquals(TrackCoverage.SEMPAT_HILANG, GpsTrack.coverage(totals, 0, 4_200_000))
    }

    @Test
    fun `jarak hanya dianggap lengkap kalau terekam dari awal sampai akhir`() {
        val totals = track(straight(60, 24.0))
        assertEquals(TrackCoverage.LENGKAP, GpsTrack.coverage(totals, -60_000, 3_660_000))
        assertEquals(TrackCoverage.TELAT_MULAI, GpsTrack.coverage(totals, -600_000, 3_660_000))
        assertEquals(TrackCoverage.BERHENTI_DULUAN, GpsTrack.coverage(totals, 0, 7_200_000))
        assertNull(GpsTrack.coverage(TrackTotals(), 0, 1))
        assertNull(GpsTrack.coverage(track(listOf(fix(0, 0.0))), 0, 1))
    }

    @Test
    fun `rata-rata jalan belum ada di menit pertama`() {
        assertNull(track(straight(0, 24.0)).movingKmh)
        assertTrue(track(straight(2, 24.0)).movingKmh != null)
    }
}
