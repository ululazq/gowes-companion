package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideTraceTest {
    private val start = 1_767_913_200_000L
    private val points = listOf(
        TracePoint(-6.59712, 106.80605, start, 118),
        TracePoint(-6.59700, 106.80620, start + 4_000),
        TracePoint(-6.59690, 106.80641, start + 8_000, 121),
    )

    @Test
    fun `jalur terbaca lagi dengan jam dan detak jantungnya`() {
        assertEquals(points, RideTrace.decode(RideTrace.encode(points)))
        assertEquals(emptyList<TracePoint>(), RideTrace.decode(""))
        assertEquals("", RideTrace.encode(emptyList()))
    }

    @Test
    fun `istirahat tidak memutus jalur, pindah jauh tanpa sinyal iya`() {
        val rested = points + points.last().copy(at = start + 1_800_000)
        assertEquals(1, RideTrace.segments(rested).size)
        val jumped = points + TracePoint(-6.65, 106.85, start + 600_000)
        assertEquals(listOf(3, 1), RideTrace.segments(jumped).map { it.size })
    }

    @Test
    fun `GPX yang ditulis bisa dibaca lagi`() {
        val xml = Gpx.write("Ride <pagi> & sore", points)
        val route = Gpx.read(xml.byteInputStream())!!
        assertEquals("Ride <pagi> & sore", route.name)
        assertEquals(points.map { GeoPoint(it.lat, it.lon) }, route.points)
        assertTrue("<time>2026-01-08T23:00:04Z</time>" in xml)
        assertTrue("<gpxtpx:hr>121</gpxtpx:hr>" in xml)
    }

    @Test
    fun `titik dekat khatulistiwa tidak ditulis dengan notasi ilmiah`() {
        val xml = Gpx.write("Pontianak", listOf(TracePoint(-0.00002, 109.32, start), TracePoint(0.00001, 109.321, start + 5_000)))
        assertTrue("lat=\"-0.00002\"" in xml)
    }
}
