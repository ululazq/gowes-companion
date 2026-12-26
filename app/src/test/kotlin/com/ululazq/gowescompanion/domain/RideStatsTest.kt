package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideStatsTest {
    @Test
    fun `total minggu mulai Senin dan total bulan mulai tanggal 1`() {
        val wednesday = LocalDate.of(2026, 1, 7)
        val rides = listOf(
            RideDistance(LocalDate.of(2025, 12, 31), 40.0),
            RideDistance(LocalDate.of(2026, 1, 4), 30.0),
            RideDistance(LocalDate.of(2026, 1, 5), 20.0),
            RideDistance(wednesday, 10.0),
        )
        val totals = RideStats.totals(rides, wednesday)
        assertEquals(30.0, totals.weekKm, 0.001)
        assertEquals(60.0, totals.monthKm, 0.001)
        assertEquals(40.0, totals.longestKm!!, 0.001)
    }

    @Test
    fun `km per hari dijumlah dan urut dari Senin`() {
        val thursday = LocalDate.of(2026, 1, 8)
        val rides = listOf(
            RideDistance(LocalDate.of(2026, 1, 4), 30.0),
            RideDistance(LocalDate.of(2026, 1, 6), 20.0),
            RideDistance(LocalDate.of(2026, 1, 6), 8.5),
            RideDistance(thursday, 66.1),
            RideDistance(LocalDate.of(2026, 1, 9), 99.0),
        )
        assertEquals(listOf(0.0, 28.5, 0.0, 66.1, 0.0, 0.0, 0.0), RideStats.week(rides, thursday))
    }

    @Test
    fun `riwayat kosong tidak mengarang angka`() {
        val totals = RideStats.totals(emptyList(), LocalDate.of(2026, 1, 7))
        assertEquals(0.0, totals.weekKm, 0.0)
        assertNull(totals.longestKm)
    }
}
