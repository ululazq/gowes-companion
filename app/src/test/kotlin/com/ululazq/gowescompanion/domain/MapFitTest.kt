package com.ululazq.gowescompanion.domain

import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MapFitTest {
    @Test
    fun `seluruh lebar dunia pas di zoom 3 untuk layar 4096 dp`() {
        val fit = MapFit.of(listOf(GeoPoint(0.0, -180.0), GeoPoint(0.0, 180.0)), 4096.0, 4096.0)
        assertEquals(3.0, fit.zoom, 1e-9)
        assertEquals(0.0, fit.center.lat, 1e-9)
        assertEquals(0.0, fit.center.lon, 1e-9)
    }

    @Test
    fun `sisi yang paling sempit menentukan zoom`() {
        val line = listOf(GeoPoint(-6.2, 106.8), GeoPoint(-8.1, 112.2))
        val wide = MapFit.of(line, 300.0, 300.0)
        assertEquals(wide.zoom + 1, MapFit.of(line, 600.0, 600.0).zoom, 1e-9)
        assertEquals(wide.zoom, MapFit.of(line, 300.0, 900.0).zoom, 1e-9)
        assertEquals(-7.15, wide.center.lat, 0.02)
        assertEquals(109.5, wide.center.lon, 1e-9)
    }

    @Test
    fun `ruang untuk tombol di kanan menggeser rutenya ke kiri`() {
        val line = listOf(GeoPoint(0.0, 106.0), GeoPoint(0.0, 107.0))
        val fit = MapFit.of(line, 356.0, 300.0, right = 56.0)
        val dpPerDegree = 512 * 2.0.pow(fit.zoom) / 360
        assertEquals(300.0, dpPerDegree, 1e-6)
        assertEquals(-178.0, (106.0 - fit.center.lon) * dpPerDegree, 1e-6)
        assertEquals(122.0, (107.0 - fit.center.lon) * dpPerDegree, 1e-6)
    }

    @Test
    fun `rute sangat pendek tidak diperbesar berlebihan`() {
        assertEquals(15.0, MapFit.of(listOf(GeoPoint(-6.2, 106.8), GeoPoint(-6.2, 106.8)), 300.0, 300.0).zoom, 0.0)
    }

    @Test
    fun `titik di rute dicari dari jaraknya`() {
        val route = GuideRoute(listOf(GeoPoint(-6.0, 107.0), GeoPoint(-6.0, 107.1), GeoPoint(-6.1, 107.1)), emptyList())
        assertEquals(route.points.first(), route.pointAt(0.0))
        assertEquals(route.points.last(), route.pointAt(route.lengthM + 500))
        val half = route.pointAt(route.at[1] / 2)
        assertEquals(107.05, half.lon, 1e-6)
        assertTrue(half.lat == -6.0)
    }
}
