package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ElevationTest {
    private val home = GeoPoint(-6.9, 107.6)

    private fun track(vararg at: Pair<Double, Double>) = at.map { (km, height) -> Bearing.move(home, km * 1000, 90.0).copy(elevation = height) }

    @Test
    fun `ketinggian diambil tiap 200 meter`() {
        assertEquals(listOf(0, 20, 40, 60, 80, 100), Elevation.sample(track(0.0 to 0.0, 1.0001 to 100.0)))
        assertEquals(emptyList<Int>(), Elevation.sample(listOf(home, home)))
        val heights = listOf(3, -1, 250)
        assertEquals(heights, Elevation.decode(Elevation.encode(heights)))
        assertEquals(emptyList<Int>(), Elevation.decode(""))
    }

    @Test
    fun `tanjakan panjang ketemu dan jalan datar di depannya tidak ikut`() {
        // Datar 5 km, naik 300 m dalam 5 km, turun lagi
        val climb = Elevation.climbs(Elevation.sample(track(0.0 to 10.0, 5.0 to 10.0, 10.0 to 310.0, 15.001 to 10.0))).single()
        assertEquals(5.0, climb.fromKm, 0.3)
        assertEquals(10.0, climb.toKm, 0.3)
        assertEquals(300, climb.gainM)
        assertEquals(6.0, climb.grade, 0.3)
    }

    @Test
    fun `turunan kecil di tengah tidak memutus tanjakan`() {
        val heights = Elevation.sample(track(0.0 to 0.0, 3.0 to 150.0, 3.4 to 140.0, 6.0 to 300.0, 9.001 to 0.0))
        assertEquals(300, Elevation.climbs(heights).single().gainM)
        val two = Elevation.sample(track(0.0 to 0.0, 3.0 to 150.0, 6.0 to 0.0, 9.0 to 150.0, 12.001 to 0.0))
        assertEquals(2, Elevation.climbs(two).size)
    }

    @Test
    fun `gundukan kecil bukan tanjakan`() {
        assertEquals(emptyList<BigClimb>(), Elevation.climbs(Elevation.sample(track(0.0 to 0.0, 2.0 to 40.0, 4.0 to 0.0))))
        assertEquals(emptyList<BigClimb>(), Elevation.climbs(emptyList()))
        assertEquals("Terlalu landai", emptyList<BigClimb>(), Elevation.climbs(Elevation.sample(track(0.0 to 0.0, 20.0 to 100.0))))
    }
}
