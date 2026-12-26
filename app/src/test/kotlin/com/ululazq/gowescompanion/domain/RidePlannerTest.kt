package com.ululazq.gowescompanion.domain

import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RidePlannerTest {
    private val home = GeoPoint(-6.9, 107.6)
    private val monday = LocalDate.of(2027, 1, 4)

    private fun line(km: Int) = GuideRoute((0..km).map { Bearing.move(home, it * 1000.0, 90.0) }, emptyList())
    private fun at(kind: SpotKind, km: Double, name: String = kind.label, off: Double = 0.0) =
        RouteSpot(Spot(kind, name, Bearing.move(home, km * 1000, 90.0)), km * 1000, true, off)

    private fun input(
        km: Int, spots: List<RouteSpot>? = emptyList(), climbs: List<Int> = emptyList(), start: LocalTime = LocalTime.of(6, 0), dayKm: Int = 100,
    ) = PlanInput(
        line(km), km.toDouble(), climbs, null, 20.0, monday.atTime(start), dayKm, LocalTime.of(17, 0), spots,
        listOf(Town("Kota Awal", home)), ZoneId.of("Asia/Jakarta"),
    )

    @Test
    fun `ride pendek tidak perlu berhenti`() {
        val day = RidePlanner.plan(input(20))!!.days.single()
        assertEquals(emptyList<PlanStop>(), day.stops)
        assertEquals(60, day.movingMin)
        assertEquals(monday.atTime(7, 0), day.end)
        assertEquals("Kota Awal", RidePlanner.plan(input(5))!!.days.single().town)
        assertNull("Kotanya terlalu jauh dari finis", day.town)
    }

    @Test
    fun `istirahat di minimarket yang paling dekat dengan 90 menit`() {
        val spots = listOf(at(SpotKind.MINIMARKET, 10.0), at(SpotKind.MASJID, 30.0), at(SpotKind.MINIMARKET, 26.0), at(SpotKind.MINIMARKET, 31.0)).sortedBy { it.atM }
        val stop = RidePlanner.plan(input(55, spots))!!.days.single().stops.first()
        assertEquals(31.0, stop.km, 0.3)
        assertEquals(SpotKind.MINIMARKET, stop.spot?.spot?.kind)
        assertEquals(15, stop.minutes)
    }

    @Test
    fun `istirahat ditunda sedikit kalau tempatnya baru ada di depan`() {
        val stops = RidePlanner.plan(input(80, listOf(at(SpotKind.SPBU, 40.0))))!!.days.single().stops
        assertEquals(40.0, stops.first().km, 0.1)
        assertEquals(SpotKind.SPBU, stops.first().spot?.spot?.kind)
        val tooFar = RidePlanner.plan(input(80, listOf(at(SpotKind.SPBU, 45.0))))!!.days.single().stops
        assertNull(tooFar.first().spot)
    }

    @Test
    fun `yang di pinggir jalan menang dari yang harus mampir`() {
        val spots = listOf(at(SpotKind.MINIMARKET, 30.0, "Mampir", off = 450.0), at(SpotKind.MINIMARKET, 30.5, "Pinggir"))
        assertEquals("Pinggir", RidePlanner.plan(input(55, spots))!!.days.single().stops.first().spot?.spot?.name)
        assertEquals("Mampir", RidePlanner.plan(input(55, spots.take(1)))!!.days.single().stops.first().spot?.spot?.name)
    }

    @Test
    fun `makan siang memilih masjid yang dekat tempat makan`() {
        fun noon(spots: List<RouteSpot>) =
            RidePlanner.plan(input(100, spots, start = LocalTime.of(8, 0)))!!.days.single().stops.single { Prayer.DZUHUR in it.prayers }
        val mosques = (1..99).map { at(SpotKind.MASJID, it.toDouble(), "Masjid $it") }
        val plain = noon(mosques).km
        val eat = at(SpotKind.MAKAN, plain + 3, "Warung")
        val near = noon((mosques + eat).sortedBy { it.atM })
        assertEquals("Warung", near.food?.spot?.name)
        assertTrue("${near.km}", near.km > plain)
        val alone = noon(listOf(eat))
        assertEquals("Tanpa masjid, berhentinya di tempat makan", "Warung", alone.spot?.spot?.name)
        assertNull(alone.food)
    }

    @Test
    fun `tanpa tempat yang tercatat istirahat tetap dijadwalkan`() {
        val stops = RidePlanner.plan(input(55))!!.days.single().stops
        assertEquals(1, stops.size)
        assertNull(stops.single().spot)
        assertEquals(35.0, stops.single().km, 0.5)
    }

    @Test
    fun `Dzuhur di masjid berikutnya sekalian makan`() {
        val spots = (1..99).map { at(SpotKind.MASJID, it + 0.5, "Masjid $it") } + (5..95 step 5).map { at(SpotKind.MAKAN, it + 0.6, "Warung $it") }
        val day = RidePlanner.plan(input(100, spots.sortedBy { it.atM }, start = LocalTime.of(8, 0)))!!.days.single()
        val noon = day.stops.single { Prayer.DZUHUR in it.prayers }
        val dzuhur = PrayerTimes.of(monday, Place("", home.lat, home.lon + 0.45), ZoneId.of("Asia/Jakarta")).getValue(Prayer.DZUHUR)
        assertTrue("${noon.at} sesudah $dzuhur", noon.at.toLocalTime() >= dzuhur && noon.at.toLocalTime() < dzuhur.plusMinutes(10))
        assertEquals(SpotKind.MASJID, noon.spot?.spot?.kind)
        assertEquals(60, noon.minutes)
        assertTrue(noon.meal)
        assertTrue("Subuh sudah lewat sebelum berangkat", day.stops.none { Prayer.SUBUH in it.prayers })
        val beforeNoon = day.stops.last { it.at < noon.at }
        assertTrue("Tidak berhenti dua kali berdekatan", noon.km - beforeNoon.km > 15)
    }

    @Test
    fun `jam lewat menghitung tanjakan dan lama berhenti`() {
        // 100 m tanjakan per km di 10 km pertama setara 30 km datar tambahan
        val climbs = (0..20).map { minOf(it, 10) * 100 } + 1000
        val flat = RidePlanner.plan(input(20))!!
        val hilly = RidePlanner.plan(input(20, climbs = climbs))!!
        assertEquals(60, flat.movingMin)
        assertEquals(150, hilly.movingMin)
        assertEquals(1000, hilly.days.single().gainM)
        val day = hilly.days.single()
        assertEquals(day.movingMin + day.stops.sumOf { it.minutes }, Duration.between(day.start, day.end).toMinutes().toInt())
    }

    @Test
    fun `rute jauh dibagi rata dan menginap di penginapan terdekat`() {
        val spots = listOf(at(SpotKind.PENGINAPAN, 70.0, "Jauh"), at(SpotKind.PENGINAPAN, 105.0, "Pas"), at(SpotKind.PENGINAPAN, 212.0, "Pas 2"))
        val plan = RidePlanner.plan(input(330, spots))!!
        assertEquals(3, plan.days.size)
        assertEquals(listOf("Pas", "Pas 2", null), plan.days.map { it.sleep?.spot?.name })
        assertEquals(105.0, plan.days[0].toKm, 0.1)
        assertEquals(330.0, plan.days.last().toKm, 0.1)
        plan.days.zipWithNext { a, b ->
            assertEquals(a.toKm, b.fromKm, 0.001)
            assertEquals(a.start.plusDays(1), b.start)
        }
        plan.days.forEach { assertTrue("${it.end}", it.end.toLocalTime() <= LocalTime.of(17, 30)) }
    }

    @Test
    fun `hari digeser ke kota yang ada penginapannya asal belum terlalu sore`() {
        val town = listOf(at(SpotKind.PENGINAPAN, 130.0, "Kota", off = 3_000.0))
        assertEquals("Kota", RidePlanner.plan(input(330, town))!!.days[0].sleep?.spot?.name)
        // 110 km dari jam 9 sudah sampai sekitar jam 17, jadi 20 km lagi terlalu malam
        val late = RidePlanner.plan(input(330, town, start = LocalTime.of(9, 0)))!!.days[0]
        assertNull(late.sleep)
        assertTrue("${late.end}", late.end.toLocalTime() <= LocalTime.of(17, 0))
    }

    @Test
    fun `sisa sedikit diselesaikan hari itu juga`() {
        assertEquals(1, RidePlanner.plan(input(124))!!.days.size)
        assertEquals(2, RidePlanner.plan(input(130))!!.days.size)
    }

    @Test
    fun `berangkat sore tetap maju dan rencananya selalu sampai`() {
        val plan = RidePlanner.plan(input(500, start = LocalTime.of(16, 30)))!!
        assertTrue(plan.days.all { it.km > 10 })
        assertEquals(500.0, plan.days.last().toKm, 0.1)
    }

    @Test
    fun `ruas tanpa minimarket dan jam gelap ditandai`() {
        val spots = listOf(at(SpotKind.MINIMARKET, 20.0), at(SpotKind.MAKAN, 60.0))
        val day = RidePlanner.plan(input(70, spots))!!.days.single()
        assertEquals(20.0, day.dry!!.fromKm, 0.1)
        assertEquals(60.0, day.dry!!.toKm, 0.1)
        assertEquals(120, day.dry!!.minutes)
        assertNull("Belum ada datanya, jadi tidak ditebak", RidePlanner.plan(input(70, null))!!.days.single().dry)
        assertFalse(day.dark)
        assertTrue(RidePlanner.plan(input(20, start = LocalTime.of(4, 30)))!!.days.single().dark)
        assertTrue(RidePlanner.plan(input(40, start = LocalTime.of(16, 30)))!!.days.single().dark)
    }

    @Test
    fun `rute kosong tidak direncanakan`() {
        assertNull(RidePlanner.plan(input(0)))
        assertNotNull(RidePlanner.plan(input(1)))
    }
}
