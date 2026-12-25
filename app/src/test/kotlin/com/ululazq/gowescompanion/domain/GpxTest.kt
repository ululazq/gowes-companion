package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxTest {
    private fun read(xml: String) = Gpx.read(xml.byteInputStream())

    @Test
    fun `membaca nama dan titik track`() {
        val route = read(
            """<?xml version="1.0"?><gpx xmlns="http://www.topografix.com/GPX/1/1"><metadata><name>File</name></metadata>
            <wpt lat="1" lon="1"><name>Warung</name></wpt>
            <trk><name>Sentul &amp; balik</name><trkseg>
            <trkpt lat="-6.50" lon="106.80"><ele>100</ele></trkpt>
            <trkpt lat="-6.51" lon="106.80"><ele>150.5</ele></trkpt>
            <trkpt lat="rusak" lon="106.80"/></trkseg></trk></gpx>""",
        )!!
        assertEquals("Sentul & balik", route.name)
        assertEquals(listOf(GeoPoint(-6.50, 106.80, 100.0), GeoPoint(-6.51, 106.80, 150.5)), route.points)
    }

    @Test
    fun `memakai titik rute kalau tidak ada track`() {
        val route = read("""<gpx><metadata><name>Rencana</name></metadata><rte><rtept lat="1" lon="2"/><rtept lat="1" lon="3"/></rte></gpx>""")!!
        assertEquals("Rencana", route.name)
        assertEquals(2, route.points.size)
    }

    @Test
    fun `file rusak atau kosong ditolak`() {
        assertNull(read("bukan xml"))
        assertNull(read("<gpx><trk>"))
        assertNull(read("<gpx></gpx>"))
    }

    @Test
    fun `jarak satu derajat lintang sekitar 111 km`() {
        assertEquals(111.19, RouteMath.stats(listOf(GeoPoint(0.0, 106.0), GeoPoint(1.0, 106.0))).distanceKm, 0.01)
    }

    @Test
    fun `tanjakan mengabaikan goyangan GPS kecil`() {
        val points = listOf(100.0, 101.0, 99.5, 101.0, 120.0, 90.0, 95.0).map { GeoPoint(0.0, 0.0, it) }
        val stats = RouteMath.stats(points)
        assertEquals(25, stats.gainM)
        assertEquals(120, stats.highestM)
        assertNull(RouteMath.stats(listOf(GeoPoint(0.0, 0.0), GeoPoint(0.0, 1.0))).gainM)
    }

    @Test
    fun `rute panjang diringkas tanpa kehilangan start dan finis`() {
        val points = List(20_000) { GeoPoint(-6.0 + it / 1e5, 106.0) }
        val thin = RouteMath.thin(points)
        assertTrue(thin.size in 700..801)
        assertEquals(points.first(), thin.first())
        assertEquals(points.last(), thin.last())
    }

    @Test
    fun `titik yang disimpan bisa dibaca lagi`() {
        val points = listOf(GeoPoint(-6.20876, 106.84559), GeoPoint(-6.3, 107.0))
        assertEquals(points, RouteMath.decode(RouteMath.encode(points)))
    }

    @Test
    fun `peta menghadap utara dan muat di layar`() {
        val fitted = RouteMath.fit(listOf(GeoPoint(-6.0, 106.0), GeoPoint(-7.0, 106.0), GeoPoint(-7.0, 106.5)), 300f, 200f)
        assertTrue(fitted.y[0] < fitted.y[1])
        assertTrue(fitted.x[2] > fitted.x[1])
        assertTrue(fitted.x.all { it in 0f..300f } && fitted.y.all { it in -0.01f..200.01f })
        assertEquals(111.195, (fitted.y[1] - fitted.y[0]) * fitted.kmPerPx, 0.1)
    }

    @Test
    fun `garis skala memakai angka bulat`() {
        assertEquals(5.0, RouteMath.scaleBarKm(8.0), 0.0)
        assertEquals(0.05, RouteMath.scaleBarKm(0.06), 0.0)
    }
}
