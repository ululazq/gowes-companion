package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class MaintenanceTest {
    private val rides = listOf(RideKm(100, 50.0), RideKm(200, 70.0), RideKm(300, 60.0))

    @Test
    fun `km dihitung sejak perawatan terakhir`() {
        assertEquals(180.0, Maintenance.kmSince(rides, null), 0.0)
        assertEquals(130.0, Maintenance.kmSince(rides, 200), 0.0)
        assertEquals(0.0, Maintenance.kmSince(rides, 301), 0.0)
    }

    @Test
    fun `odometer tidak menghitung ride sebelum angkanya dicatat`() {
        assertEquals(1060.0, Maintenance.odometer(rides, 1000.0, 250), 0.0)
        assertEquals(180.0, Maintenance.odometer(rides, null, null), 0.0)
    }

    @Test
    fun `status berubah di 90 persen dan di batasnya`() {
        assertEquals(ServiceStatus.AMAN, Maintenance.status(179.9, 200))
        assertEquals(ServiceStatus.SEGERA, Maintenance.status(180.0, 200))
        assertEquals(ServiceStatus.WAKTUNYA, Maintenance.status(200.0, 200))
    }
}
