package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteAheadTest {
    private val home = GeoPoint(-6.9, 107.6)
    private val start = 1_800_000_000_000L

    /** Titik contoh dalam meter ke timur dan ke utara. */
    private fun p(east: Int, north: Int) = Bearing.move(Bearing.move(home, east.toDouble(), 90.0), north.toDouble(), 0.0)

    private fun hours(count: Int = 24, kmh: Double = 18.0, from: Double? = 180.0) =
        List(count) { HourForecast(start + it * 3_600_000L, null, null, null, null, windKmh = kmh, windFrom = from) }

    @Test
    fun `angin dari arah tujuan berarti lawan angin`() {
        assertEquals(20.0, WindMath.headwind(20.0, from = 90.0, heading = 90.0), 0.01)
        assertEquals(-20.0, WindMath.headwind(20.0, from = 270.0, heading = 90.0), 0.01)
        assertEquals(0.0, WindMath.headwind(20.0, from = 0.0, heading = 90.0), 0.01)
    }

    @Test
    fun `rute pulang pergi memisahkan angin berangkat dan pulang`() {
        // Ke utara 20 km lalu balik, dengan angin dari selatan
        val route = GuideRoute(listOf(p(0, 0), p(0, 20_000), p(0, 0)), emptyList())
        val wind = WindMath.along(route, hours(), start, 20.0)!!
        assertEquals(-18, wind.go)
        assertEquals(18, wind.back)
        assertEquals(listOf(-18, 18), wind.stretches.map { it.head })
        assertEquals(20.0, wind.stretches[0].toKm, 0.1)
        assertEquals("Berangkat didorong angin 18 km/jam, pulang lawan angin 18 km/jam", WindText.summary(wind))
    }

    @Test
    fun `angin mengikuti jam lewatnya`() {
        val turning = hours(4).mapIndexed { i, hour -> hour.copy(windFrom = if (i < 1) 180.0 else 0.0) }
        val route = GuideRoute(listOf(p(0, 0), p(0, 20_000), p(0, 40_000)), emptyList())
        val wind = WindMath.along(route, turning, start, 20.0)!!
        assertNull(wind.go)
        assertEquals(listOf(-18, 18), wind.stretches.map { it.head })
        assertEquals("Rata-rata angin hampir tidak terasa", WindText.summary(wind))
    }

    @Test
    fun `tanpa arah atau di luar jam prakiraan tidak ditebak`() {
        val route = GuideRoute(listOf(p(0, 0), p(0, 40_000)), emptyList())
        assertNull(WindMath.along(route, hours(from = null), start, 20.0))
        assertNull(WindMath.along(route, hours(count = 1), start, 20.0))
        assertNull(WindMath.along(route, hours(), start - 3_600_000L, 20.0))
        assertNull(WindMath.along(route, emptyList(), start, 20.0))
    }

    private fun row(code: Char, at: GeoPoint, name: String) = "$code,${Math.round(at.lat * 1e5)},${Math.round(at.lon * 1e5)},$name"

    @Test
    fun `tempat di pinggir rute punya jarak dan sisi jalan`() {
        val line = listOf(p(0, 0), p(10_000, 0))
        val rows = listOf(
            row('j', p(2_000, -5_000), "Terlalu jauh"),
            row('m', p(3_000, -40), "Kanan"),
            row('m', p(20_000, 0), "Lewat finis"),
            row('m', p(1_000, 50), "Kiri"),
            row('s', p(8_000, 100), "SPBU"),
            "baris rusak",
            row('x', p(5_000, 0), "Jenis baru"),
        ).sortedBy { it.split(',').getOrNull(1)?.toIntOrNull() ?: 0 }
        val spots = RouteSpots.along(GuideRoute(line, emptyList()), RouteSpots.read(rows.joinToString("\n").reader().buffered(), line))
        assertEquals(listOf("Kiri", "Kanan", "SPBU"), spots.map { it.spot.name })
        assertEquals(listOf(true, false, true), spots.map { it.left })
        assertEquals(1_000.0, spots[0].atM, 5.0)

        val ahead = RouteSpots.ahead(spots, 1_200.0)
        assertEquals(listOf("Kanan", "SPBU"), ahead.map { it.spot.name })
        val summary = RouteSpots.summary(spots, 10_000.0)
        assertEquals(SpotKind.entries, summary.map { it.kind })
        assertEquals(2, summary[0].count)
        assertEquals("Dari minimarket terakhir sampai finis", 7.0, summary[0].longestGapKm, 0.01)
        assertEquals("Tidak ada masjid sama sekali", 10.0, summary[1].longestGapKm, 0.01)
    }

    @Test
    fun `rencana mencari lebih jauh dari rute, penginapan paling jauh`() {
        val line = listOf(p(0, 0), p(10_000, 0))
        val rows = listOf(row('m', p(3_000, -700), "Jauh"), row('m', p(5_000, -450), "Mampir"), row('h', p(6_000, 1_900), "Inap"), row('h', p(7_000, 2_300), "Inap jauh"))
        fun find(reach: (SpotKind) -> Double) = RouteSpots.along(
            GuideRoute(line, emptyList()), RouteSpots.read(rows.joinToString("\n").reader().buffered(), line, reach), reach,
        )
        val spots = find(RouteSpots::detour)
        assertEquals(listOf("Mampir", "Inap"), spots.map { it.spot.name })
        assertEquals(450.0, spots[0].offM, 5.0)
        assertTrue(!spots[0].roadside)
        assertEquals(emptyList<RouteSpot>(), find(RouteSpots::roadside))
    }

    @Test
    fun `tempat yang dilewati dua kali muncul dua kali`() {
        val route = GuideRoute(listOf(p(0, 0), p(10_000, 0), p(0, 0)), emptyList())
        val spots = RouteSpots.along(route, listOf(Spot(SpotKind.MASJID, "Masjid", p(2_000, 30))))
        assertEquals(2, spots.size)
        assertTrue(spots[0].left)
        assertTrue(!spots[1].left)
        assertEquals(18_000.0, RouteSpots.ahead(spots, 2_100.0).single().atM, 5.0)
    }
}
