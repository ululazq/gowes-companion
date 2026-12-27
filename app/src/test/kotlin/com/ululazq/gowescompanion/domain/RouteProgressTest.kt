package com.ululazq.gowescompanion.domain

import com.ululazq.gowescompanion.domain.RouteProgress.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteProgressTest {
    private val jakarta = GeoPoint(-6.1935, 106.8231)
    private val bandung = GeoPoint(-6.9217, 107.6070)
    private val cirebon = GeoPoint(-6.7100, 108.5570)

    @Test
    fun naikTerusSampaiHampirSelesai() {
        val progress = RouteProgress(listOf(jakarta, bandung))
        val half = GeoPoint(-6.5576, 107.2150)
        val shown = listOf(
            progress.update(Phase.WRITING, 0, emptyList(), 0),
            progress.update(Phase.ROUGH, 0, listOf(GeoPoint(-6.3000, 106.9400)), 1_000),
            progress.update(Phase.ROUGH, 0, listOf(jakarta, half), 500_000),
            progress.update(Phase.EXACT, 0, listOf(jakarta), 1_600_000),
            progress.update(Phase.EXACT, 0, listOf(half), 2_700_000),
            progress.update(Phase.EXACT, 0, listOf(bandung), 3_800_000),
            progress.update(Phase.WRITING, 1, emptyList(), 3_900_000),
        )
        assertEquals(0.0, shown.first(), 0.0)
        assertEquals(shown.sorted(), shown)
        assertEquals(shown.size, shown.toSet().size)
        assertEquals(0.96, shown.last(), 0.001)
    }

    @Test
    fun tetapNaikSaatGarisDepanDiam() {
        val progress = RouteProgress(listOf(jakarta, bandung))
        progress.update(Phase.ROUGH, 0, listOf(jakarta), 0)
        val before = progress.update(Phase.ROUGH, 0, listOf(jakarta), 100_000)
        assertTrue(progress.update(Phase.ROUGH, 0, listOf(jakarta), 200_000) > before + 0.01)
    }

    @Test
    fun tidakPernahMundur() {
        val progress = RouteProgress(listOf(jakarta, bandung))
        val near = progress.update(Phase.EXACT, 0, listOf(bandung), 1_000)
        assertEquals(near, progress.update(Phase.EXACT, 0, listOf(jakarta), 1_000), 0.0)
    }

    @Test
    fun ruasDihitungMenurutJaraknya() {
        val progress = RouteProgress(listOf(jakarta, bandung, cirebon))
        val first = RouteMath.distanceKm(jakarta, bandung)
        val share = first / (first + RouteMath.distanceKm(bandung, cirebon))
        assertEquals(share, progress.update(Phase.ROUGH, 1, listOf(bandung), 5_000), 0.001)
    }

    @Test
    fun jalanLainDicariSetelahRutePertama() {
        val progress = RouteProgress(listOf(jakarta, bandung), runs = 2)
        assertEquals(0.48, progress.update(Phase.WRITING, 1, emptyList(), 1_000_000), 0.001)
        assertEquals(0.5, progress.update(Phase.ROUGH, 1, listOf(jakarta), 1_000_000), 0.001)
        assertEquals(0.98, progress.update(Phase.WRITING, 1, emptyList(), 2_000_000), 0.001)
    }

    @Test
    fun titikYangSamaTidakMembuatAngkaRusak() {
        val shown = RouteProgress(listOf(jakarta, jakarta)).update(Phase.ROUGH, 0, listOf(bandung), 10)
        assertTrue(shown in 0.0..1.0)
    }

    @Test
    fun sisaWaktu() {
        assertNull(RouteProgress.minutesLeft(2_000, 0.5))
        assertNull(RouteProgress.minutesLeft(60_000, 0.1))
        assertEquals(3, RouteProgress.minutesLeft(60_000, 0.25))
        assertEquals(1, RouteProgress.minutesLeft(60_000, 0.9))
    }
}
