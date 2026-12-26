package com.ululazq.gowescompanion.domain

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideTest {
    /** Meter ke timur dan ke utara dari satu titik contoh. */
    private fun at(east: Double, north: Double, ele: Double? = null) =
        GeoPoint(-6.9 + north / 111_195.0, 107.6 + east / (111_195.0 * cos(Math.toRadians(-6.9))), ele)

    private fun line(vararg corners: Pair<Int, Int>, step: Double = 10.0): List<GeoPoint> = buildList {
        corners.toList().zipWithNext { (ax, ay), (bx, by) ->
            val length = hypot((bx - ax).toDouble(), (by - ay).toDouble())
            val n = (length / step).toInt()
            repeat(n) { i -> add(at(ax + (bx - ax) * i / n.toDouble(), ay + (by - ay) * i / n.toDouble())) }
        }
        corners.last().let { (x, y) -> add(at(x.toDouble(), y.toDouble())) }
    }

    private fun routeOf(points: List<GeoPoint>): GuideRoute = GuideBuilder.fromTrack(points).let { GuideRoute(it.points, it.turns) }

    private class Ride(route: GuideRoute, startM: Double? = null) {
        private val follower = RouteFollower(route, startM)
        private var time = 1_000_000L
        val events = mutableListOf<GuideEvent>()
        lateinit var state: GuideState

        fun go(points: List<GeoPoint>, stepS: Int = 3): Ride {
            points.forEach { p ->
                time += stepS * 1000L
                follower.step(GpsFix(time, p.lat, p.lon, 5f)).let { state = it.state; events += it.events }
            }
            return this
        }
    }

    private fun Ride.turnings() = events.filterIsInstance<GuideEvent.Turning>()

    @Test fun `belok siku dikenali kiri dan kanan`() {
        val route = routeOf(line(0 to 0, 0 to 500, 400 to 500, 400 to 900))
        assertEquals(listOf(TurnKind.KANAN, TurnKind.KIRI), route.turns.map { it.kind })
        assertEquals(500.0, route.turns[0].atM, 5.0)
        assertEquals(900.0, route.turns[1].atM, 5.0)
    }

    @Test fun `belok serong dan putar balik dibedakan`() {
        assertEquals(TurnKind.SERONG_KANAN, routeOf(line(0 to 0, 0 to 500, 300 to 800)).turns.single().kind)
        assertEquals(TurnKind.PUTAR_BALIK, routeOf(line(0 to 0, 0 to 500, 0 to 0)).turns.single().kind)
    }

    @Test fun `tikungan melengkung tidak dianggap belokan`() {
        val curve = (0..90).map { at(100 * (1 - cos(Math.toRadians(it.toDouble()))), 300 + 100 * sin(Math.toRadians(it.toDouble()))) }
        val points = line(0 to 0, 0 to 300) + curve + line(100 to 400, 600 to 400)
        assertEquals(emptyList<Turn>(), routeOf(points).turns)
    }

    @Test fun `goyangan GPS kecil di jalan lurus tidak jadi belokan`() {
        val points = line(0 to 0, 0 to 2000).mapIndexed { i, p -> GeoPoint(p.lat, p.lon + if (i % 2 == 0) 8e-6 else -8e-6) }
        val route = routeOf(points)
        assertEquals(emptyList<Turn>(), route.turns)
        assertTrue(route.points.size < 10)
    }

    @Test fun `garis ringkas tetap sepanjang aslinya dan bentuk teksnya bisa dibaca lagi`() {
        val points = line(0 to 0, 0 to 500, 400 to 500, 400 to 900)
        val built = GuideBuilder.fromTrack(points)
        val again = GuideRoute(RouteMath.decode(RouteMath.encode(built.points)), GuideLine.decodeTurns(GuideLine.encodeTurns(built.turns)))
        assertEquals(1300.0, again.lengthM, 5.0)
        assertEquals(2, again.turns.size)
        assertEquals(emptyList<TurnMark>(), GuideLine.decodeTurns(""))
    }

    @Test fun `titik belok dari penghitung rute tidak hilang saat diringkas`() {
        val points = line(0 to 0, 0 to 1000)
        val built = GuideBuilder.fromRouter(points, listOf(TurnMark(40, TurnKind.AMBIL_KIRI), TurnMark(999, TurnKind.KIRI)))
        assertEquals(1, built.turns.size)
        assertEquals(points[40], built.points[built.turns[0].index])
        assertEquals(3, built.points.size)
    }

    @Test fun `tiap belokan diingatkan dua kali lalu sampai`() {
        val points = line(0 to 0, 0 to 800, 700 to 800, step = 20.0)
        val ride = Ride(routeOf(points)).go(points)
        assertEquals(listOf(false, true), ride.turnings().map { it.now })
        assertTrue(ride.turnings()[0].next.inM in 100.0..200.0)
        assertTrue(ride.turnings()[1].next.inM <= 80.0)
        assertEquals(GuideEvent.Arrived, ride.events.last())
        assertEquals(GuidePhase.SAMPAI, ride.state.phase)
        assertEquals(1, ride.events.count { it == GuideEvent.Arrived })
    }

    @Test fun `dua belokan rapat digabung`() {
        val points = line(0 to 0, 0 to 800, 40 to 800, 40 to 1500)
        val ride = Ride(routeOf(points)).go(line(0 to 0, 0 to 790, step = 20.0))
        val first = ride.turnings().first()
        assertEquals(TurnKind.KANAN, first.next.turn.kind)
        assertEquals(TurnKind.KIRI, first.next.then?.kind)
        assertTrue(GuideText.spoken(first).endsWith("belok kanan, lalu belok kiri"))
    }

    @Test fun `keluar rute diberi tahu sekali dan arahnya benar`() {
        val points = line(0 to 0, 0 to 3000)
        val ride = Ride(routeOf(points)).go(line(0 to 0, 0 to 600, step = 20.0) + line(20 to 600, 300 to 600, step = 20.0))
        val left = ride.events.filterIsInstance<GuideEvent.LeftRoute>().single()
        assertTrue(left.wayBack.distanceM in 40.0..150.0)
        assertEquals("di belakang", GuideText.side(left.wayBack))
        assertEquals(GuidePhase.KELUAR, ride.state.phase)
        ride.go(line(300 to 620, 0 to 900, 0 to 1200, step = 20.0))
        assertEquals(1, ride.events.count { it == GuideEvent.BackOnRoute })
        assertEquals(GuidePhase.DI_RUTE, ride.state.phase)
        assertEquals(1200.0, ride.state.alongM, 40.0)
    }

    @Test fun `berhenti dengan sinyal bergoyang tidak dianggap keluar`() {
        val ride = Ride(routeOf(line(0 to 0, 0 to 3000))).go(line(0 to 0, 0 to 600, step = 20.0))
        ride.go(List(60) { i -> at(if (i % 7 == 0) 34.0 else 28.0, 600.0) })
        assertEquals(emptyList<GuideEvent>(), ride.events)
    }

    @Test fun `rute memutar dimulai dari awal bukan dari finis`() {
        val loop = line(0 to 0, 0 to 1000, 1000 to 1000, 1000 to 0, 0 to 0)
        val ride = Ride(routeOf(loop)).go(line(0 to 0, 0 to 300, step = 20.0))
        assertEquals(300.0, ride.state.alongM, 30.0)
        assertFalse(ride.events.contains(GuideEvent.Arrived))
        ride.go(line(0 to 320, 0 to 1000, 1000 to 1000, 1000 to 0, 0 to 0, step = 20.0))
        assertEquals(GuidePhase.SAMPAI, ride.state.phase)
        assertFalse(ride.events.any { it is GuideEvent.LeftRoute || it == GuideEvent.WrongWay })
    }

    @Test fun `rute pulang pergi di jalan yang sama tidak tertukar`() {
        val there = line(0 to 0, 0 to 1500, 0 to 0, step = 20.0)
        val ride = Ride(routeOf(there)).go(line(0 to 0, 0 to 1400, step = 20.0))
        assertEquals(1400.0, ride.state.alongM, 30.0)
        ride.go(line(0 to 1420, 0 to 1500, 0 to 700, step = 20.0))
        assertEquals(2300.0, ride.state.alongM, 40.0)
        assertFalse(ride.events.contains(GuideEvent.WrongWay))
    }

    @Test fun `persimpangan rute dengan dirinya sendiri tidak meloncat`() {
        val eight = line(0 to 0, 0 to 1000, 500 to 1000, 500 to 500, -500 to 500)
        val ride = Ride(routeOf(eight)).go(line(0 to 0, 0 to 700, step = 20.0))
        assertEquals(700.0, ride.state.alongM, 30.0)
        ride.go(line(0 to 720, 0 to 1000, 500 to 1000, 500 to 500, -200 to 500, step = 20.0))
        assertEquals(2700.0, ride.state.alongM, 40.0)
    }

    @Test fun `arah terbalik diberi tahu sekali`() {
        val ride = Ride(routeOf(line(0 to 0, 0 to 3000))).go(line(0 to 0, 0 to 1000, 0 to 500, step = 20.0))
        assertEquals(1, ride.events.count { it == GuideEvent.WrongWay })
        assertEquals(GuidePhase.TERBALIK, ride.state.phase)
        ride.go(line(0 to 520, 0 to 700, step = 20.0))
        assertEquals(GuidePhase.DI_RUTE, ride.state.phase)
    }

    @Test fun `memotong jalan menyambung di bagian berikutnya`() {
        val route = routeOf(line(0 to 0, 0 to 1000, 1000 to 1000, 1000 to 3000))
        val ride = Ride(route).go(line(0 to 0, 0 to 400, 1000 to 1400, 1000 to 1800, step = 20.0))
        assertEquals(GuidePhase.DI_RUTE, ride.state.phase)
        assertEquals(2800.0, ride.state.alongM, 40.0)
    }

    @Test fun `belum di rute menunjuk ke awal rute`() {
        val ride = Ride(routeOf(line(0 to 0, 0 to 3000))).go(line(-900 to 0, -600 to 0, step = 20.0))
        assertEquals(GuidePhase.MENUJU_RUTE, ride.state.phase)
        assertEquals(600.0, ride.state.wayBack!!.distanceM, 10.0)
        assertEquals("lurus di depan", GuideText.side(ride.state.wayBack!!))
        assertEquals(emptyList<GuideEvent>(), ride.events)
    }

    @Test fun `dilanjutkan di tengah rute pulang pergi memakai jarak tersimpan`() {
        val route = routeOf(line(0 to 0, 0 to 1500, 0 to 0))
        assertEquals(2300.0, Ride(route, startM = 2250.0).go(listOf(at(0.0, 700.0))).state.alongM, 20.0)
        assertEquals(700.0, Ride(route, startM = 650.0).go(listOf(at(0.0, 700.0))).state.alongM, 20.0)
    }

    @Test fun `tanjakan di depan dan yang sedang dilewati`() {
        val route = GuideRoute(line(0 to 0, 0 to 6000), emptyList(), climbs = listOf(0, 2, 4, 64, 124, 126, 128), climbKm = 6.0)
        val ahead = route.climbAhead(500.0)!!
        assertEquals(1500.0, ahead.startsInM, 20.0)
        assertEquals(120, ahead.gainM)
        assertEquals(2000.0, ahead.lengthM, 20.0)
        val inside = route.climbAhead(2500.0)!!
        assertEquals(0.0, inside.startsInM, 1.0)
        assertEquals(90, inside.gainM)
        assertNull(route.climbAhead(4500.0))
        assertNull(GuideRoute(line(0 to 0, 0 to 100), emptyList()).climbAhead(0.0))
    }

    @Test fun `hasil BRouter dibaca lengkap`() {
        val json = """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{"track-length":"300",
            "voicehints":[[1,5,0,7.0,86],[2,14,-2,87.0,-85],[2,16,0,5.0,0]]},"geometry":{"type":"LineString",
            "coordinates":[[107.61,-6.91,715.75],[107.62,-6.91,716.0],[107.62,-6.92]]}}]}"""
        val path = RouterJson.read(json)
        assertEquals(3, path.points.size)
        assertEquals(715.75, path.points[0].elevation!!, 0.0)
        assertEquals(listOf(TurnMark(1, TurnKind.KANAN), TurnMark(2, TurnKind.BUNDARAN, 2)), path.turns)
        assertEquals("Bundaran, keluar ke-2", GuideText.turn(Turn(0.0, TurnKind.BUNDARAN, 2)))
    }

    @Test fun `hasil cari tempat memakai nama dan daerahnya`() {
        val json = """{"features":[{"properties":{"name":"Lembang","county":"Bandung Barat","state":"Jawa Barat"},
            "geometry":{"coordinates":[107.617,-6.811]}},{"properties":{"street":"Jalan Contoh","city":"Bandung"},
            "geometry":{"coordinates":[107.6,-6.9]}},{"properties":{"country":"Indonesia"},"geometry":{"coordinates":[1,1]}}]}"""
        val spots = SpotJson.read(json)
        assertEquals(listOf("Lembang", "Jalan Contoh"), spots.map { it.name })
        assertEquals("Bandung Barat, Jawa Barat", spots[0].detail)
        assertEquals(-6.811, spots[0].point.lat, 0.0)
    }

    @Test fun `nama kotak data jalan`() {
        assertEquals("E105_S10", RoadTiles.name(-6.9, 107.6))
        assertEquals("E110_S10", RoadTiles.name(-7.5, 110.4))
        assertEquals("E95_N0", RoadTiles.name(3.6, 98.7))
        assertEquals("W5_N50", RoadTiles.name(51.5, -0.1))
        assertEquals(setOf("E105_S10"), RoadTiles.between(at(0.0, 0.0), at(20_000.0, 0.0)))
        assertEquals(setOf("E105_S10", "E110_S10"), RoadTiles.between(GeoPoint(-7.0, 109.9), GeoPoint(-7.0, 110.1)))
    }

    @Test fun `kalimat jarak`() {
        assertEquals("200 m", GuideText.distance(210.0))
        assertEquals("30 m", GuideText.distance(33.0))
        assertEquals("1,2 km", GuideText.distance(1210.0))
        assertEquals("ke arah barat laut", GuideText.side(WayBack(10.0, 315.0, null)))
        assertEquals("ke arah utara", GuideText.side(WayBack(10.0, 350.0, null)))
        assertNotNull(GuideText.title(GuideEvent.Arrived))
    }
}
