package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val today = LocalDate.of(2026, 1, 9)

private fun ride(
    daysAgo: Long, km: Double, speed: Double = 20.0, gainM: Int? = null, hr: Int? = null, eat: Int = 0, ignored: Int = 0,
) = CoachRide(today.minusDays(daysAgo), km / speed * 60, km, gainM, hr, eat, ignored)

class TimeTargetTest {
    @Test
    fun `tanpa cukup ride memakai kecepatan dari pengaturan`() {
        val time = TimeTarget.estimate(57.0, null, listOf(ride(1, 40.0), ride(3, 40.0)), today, 19.0)
        assertEquals(PaceSource.SETTINGS, time.source)
        assertEquals(180, time.expectedMin)
        // 180 x 1,2 = 216, dibulatkan ke atas ke 15 menit terdekat
        assertEquals(225, time.targetMin)
    }

    @Test
    fun `COT memakai ride sendiri dengan cadangan 10 persen`() {
        val rides = listOf(ride(1, 60.0), ride(8, 60.0), ride(15, 60.0))
        val time = TimeTarget.estimate(60.0, null, rides, today, 30.0)
        assertEquals(PaceSource.RECENT, time.source)
        assertEquals(180, time.expectedMin)
        assertEquals(210, time.targetMin)
        assertFalse(time.beyondLongest)
    }

    @Test
    fun `ride yang lambat ikut memperlebar COT`() {
        val rides = listOf(ride(1, 60.0, 24.0), ride(8, 60.0, 20.0), ride(15, 60.0, 15.0), ride(20, 60.0, 15.0), ride(22, 60.0, 20.0))
        val time = TimeTarget.estimate(60.0, null, rides, today, 19.0)
        assertEquals(180, time.expectedMin)
        assertEquals(240, time.targetMin)
    }

    @Test
    fun `jarak lebih jauh melambat dan cadangannya jadi 20 persen`() {
        val rides = listOf(ride(1, 50.0), ride(8, 50.0), ride(15, 50.0))
        val time = TimeTarget.estimate(100.0, null, rides, today, 19.0)
        // 150 menit x 2 pangkat 1,06
        assertEquals(313, time.expectedMin)
        assertEquals(390, time.targetMin)
        assertTrue(time.beyondLongest)
    }

    @Test
    fun `tanjakan 1000 m setara 30 km datar`() {
        val rides = listOf(ride(1, 90.0), ride(8, 90.0), ride(15, 90.0))
        assertEquals(270, TimeTarget.estimate(60.0, 1000, rides, today, 19.0).expectedMin)
    }

    @Test
    fun `ride yang lupa diselesaikan tidak merusak perkiraan`() {
        val rides = listOf(ride(1, 60.0), ride(8, 60.0), ride(15, 60.0), ride(2, 60.0, speed = 4.0))
        assertEquals(180, TimeTarget.estimate(60.0, null, rides, today, 19.0).expectedMin)
    }

    @Test
    fun `batas event dibandingkan dengan perkiraan dan COT`() {
        val time = RideTime(100.0, 300, 330, PaceSource.RECENT, 5, false)
        assertEquals(CotStatus.AMAN, TimeTarget.check(time, 330).status)
        assertEquals(CotStatus.MEPET, TimeTarget.check(time, 310).status)
        val short = TimeTarget.check(time, 240)
        assertEquals(CotStatus.TIDAK_MUAT, short.status)
        assertEquals(25.0, short.neededKmh, 0.001)
    }

    @Test
    fun `batas audax hanya muncul di jarak resminya`() {
        assertEquals(100 to 450, TimeTarget.audaxLimit(102.0))
        assertEquals(200 to 810, TimeTarget.audaxLimit(203.0))
        assertNull(TimeTarget.audaxLimit(120.0))
    }

    @Test
    fun `tabel jarak berhenti di dua kali ride terpanjang`() {
        val rides = listOf(ride(1, 40.0), ride(8, 40.0), ride(15, 40.0))
        assertEquals(listOf(30.0, 50.0, 75.0), TimeTarget.ladder(rides, today, 19.0).map { it.km })
        assertEquals(listOf(30.0, 50.0), TimeTarget.ladder(listOf(ride(1, 12.0)), today, 19.0).map { it.km })
    }
}

class LongRideTest {
    @Test
    fun `ride berikutnya paling jauh 10 persen di atas ride terpanjang 30 hari`() {
        assertEquals(66, LongRide.nextMaxKm(listOf(ride(3, 40.0), ride(20, 60.0), ride(40, 90.0)), today))
    }

    @Test
    fun `setelah jeda batasnya turun`() {
        assertEquals(48, LongRide.nextMaxKm(listOf(ride(15, 60.0)), today))
        assertEquals(36, LongRide.nextMaxKm(listOf(ride(35, 60.0), ride(80, 100.0)), today))
        assertNull(LongRide.nextMaxKm(listOf(ride(95, 60.0)), today))
    }

    @Test
    fun `rencana naik bertahap, minggu keempat ringan, minggu terakhir taper`() {
        val plan = LongRide.buildUp(100.0, LocalDate.of(2026, 3, 1), listOf(ride(3, 50.0)), today)!!
        // 9 Januari 2026 hari Jumat. Event Minggu 1 Maret, jadi minggunya mulai Senin 23 Februari.
        assertEquals(LocalDate.of(2026, 1, 12), plan.weeks.first().monday)
        assertEquals(LocalDate.of(2026, 2, 16), plan.weeks.last().monday)
        assertEquals(listOf(55, 60, 66, 46, 73, 36), plan.weeks.map { it.km })
        assertEquals(
            listOf(WeekKind.NAIK, WeekKind.NAIK, WeekKind.NAIK, WeekKind.RINGAN, WeekKind.NAIK, WeekKind.TAPER),
            plan.weeks.map { it.kind },
        )
        assertEquals(73, plan.reachKm)
        assertTrue(plan.enough)
    }

    @Test
    fun `waktu terlalu pendek dikatakan apa adanya`() {
        val plan = LongRide.buildUp(200.0, LocalDate.of(2026, 1, 25), listOf(ride(3, 50.0)), today)!!
        assertFalse(plan.enough)
        assertEquals(50, plan.reachKm)
        assertEquals(71, plan.realisticKm)
    }

    @Test
    fun `tanpa tanggal ke depan atau tanpa ride tidak ada rencana`() {
        assertNull(LongRide.buildUp(100.0, today, listOf(ride(3, 50.0)), today))
        assertNull(LongRide.buildUp(100.0, today.plusDays(60), emptyList(), today))
    }
}

class CoachTest {
    private fun advise(vararg rides: CoachRide) = Coach.advise(rides.toList(), today, zone2Upper = 140)

    @Test
    fun `riwayat kosong tidak menghasilkan saran karangan`() {
        assertEquals(listOf(Advice.NeedRides(0, 3)), advise())
        assertEquals(listOf(Advice.NeedRides(2, 3)), advise(ride(1, 40.0), ride(8, 40.0)))
    }

    @Test
    fun `ride rutin dan wajar tidak dicari-cari salahnya`() {
        assertEquals(emptyList<Advice>(), advise(ride(1, 44.0), ride(8, 42.0), ride(15, 41.0), ride(22, 40.0)))
    }

    @Test
    fun `lonjakan jarak disebut dengan angkanya`() {
        val advice = advise(ride(2, 80.0), ride(9, 50.0), ride(16, 48.0), ride(23, 50.0))
        assertEquals(listOf(Advice.Spike(today.minusDays(2), 80.0, 50.0)), advice)
    }

    @Test
    fun `jeda dua minggu menyarankan mulai pendek`() {
        assertEquals(listOf(Advice.Comeback(16, 40)), advise(ride(16, 50.0), ride(23, 50.0), ride(30, 50.0)))
    }

    @Test
    fun `makan kurang dihitung per jam dari pengingat`() {
        val advice = advise(
            ride(1, 60.0, eat = 2, ignored = 3), ride(8, 60.0, eat = 2, ignored = 3), ride(15, 60.0), ride(22, 60.0),
        ).single() as Advice.EatMore
        assertEquals(4 / 6.0, advice.itemsPerHour, 0.001)
        assertEquals(18, advice.gramPerHour)
        assertEquals(2, advice.rides)
    }

    @Test
    fun `terlalu sering di atas Zone 2`() {
        val advice = advise(ride(1, 40.0, hr = 152), ride(8, 40.0, hr = 149), ride(15, 40.0, hr = 138), ride(22, 40.0, hr = 135))
        assertEquals(listOf(Advice.TooHard(2, 4)), advice)
    }

    @Test
    fun `minggu kosong dihitung dalam 4 minggu terakhir`() {
        assertEquals(listOf(Advice.RideRegularly(2)), advise(ride(1, 40.0), ride(3, 40.0), ride(10, 40.0)))
    }

    @Test
    fun `sesi berat baru disarankan setelah rutin dan semuanya santai`() {
        val easy = (0L until 8).map { ride(1 + it * 3, 40.0, hr = 132) }
        assertEquals(listOf(Advice.AddHardRide(8)), advise(*easy.toTypedArray()))
    }

    @Test
    fun `efisiensi membandingkan 28 hari terakhir dengan dua bulan sebelumnya`() {
        val before = listOf(30L, 40L, 50L, 60L).map { ride(it, 40.0, speed = 20.0, hr = 138) }
        val now = listOf(1L, 8L, 15L, 22L).map { ride(it, 40.0, speed = 22.0, hr = 138) }
        assertEquals(listOf(Advice.Efficiency(10)), advise(*(now + before).toTypedArray()))
    }
}

class EffortTest {
    private fun rated(daysAgo: Long, effort: Int, km: Double = 40.0, hr: Int? = null, eat: Int = 0, vararg complaints: Complaint) =
        ride(daysAgo, km, hr = hr, eat = eat).copy(effort = effort, complaints = complaints.toSet())

    private fun advise(vararg rides: CoachRide) = Coach.advise(rides.toList(), today, zone2Upper = 140)

    @Test
    fun `nilai capek menggantikan HR yang kosong`() {
        val advice = advise(rated(1, 6), rated(8, 6), rated(15, 3)).filterIsInstance<Advice.TooHard>().single()
        assertEquals(Advice.TooHard(hard = 2, total = 3, fromEffort = true), advice)
        // HR rendah menang atas nilai capek
        assertTrue(advise(rated(1, 6, hr = 130), rated(8, 6, hr = 130), rated(15, 3)).none { it is Advice.TooHard })
    }

    @Test
    fun `tiga ride berat berturut-turut disarankan santai`() {
        assertTrue(advise(rated(1, 7), rated(4, 8), rated(9, 9)).any { it is Advice.Tired })
        assertTrue(advise(rated(1, 4), rated(4, 8), rated(9, 9)).none { it is Advice.Tired })
        assertTrue(advise(rated(1, 7), rated(4, 8), rated(20, 9)).none { it is Advice.Tired })
    }

    @Test
    fun `keluhan sekali belum jadi pola`() {
        assertTrue(advise(rated(1, 5, complaints = arrayOf(Complaint.KRAM)), rated(8, 3), rated(15, 3)).none { it is Advice.Pattern })
    }

    @Test
    fun `kram yang hanya muncul di ride panjang disebut lamanya`() {
        val pattern = advise(
            rated(1, 6, km = 80.0, complaints = arrayOf(Complaint.KRAM)), rated(8, 3), rated(15, 3),
            rated(22, 6, km = 90.0, complaints = arrayOf(Complaint.KRAM)),
        ).filterIsInstance<Advice.Pattern>().single()
        assertEquals(Advice.Pattern(Complaint.KRAM, times = 2, rated = 4, overMin = 240, lowEating = false), pattern)
    }

    @Test
    fun `lemas dengan makan sedikit ditandai`() {
        val lemas = arrayOf(Complaint.LEMAS)
        val pattern = advise(rated(1, 6, eat = 1, complaints = lemas), rated(8, 6, eat = 1, complaints = lemas), rated(15, 3))
            .filterIsInstance<Advice.Pattern>().single()
        assertTrue(pattern.lowEating)
    }

    @Test
    fun `pusing selalu didahulukan`() {
        val both = arrayOf(Complaint.KRAM, Complaint.LUTUT, Complaint.PUSING)
        val patterns = advise(
            rated(1, 6, complaints = both), rated(8, 6, complaints = both), rated(15, 5, complaints = arrayOf(Complaint.KRAM, Complaint.LUTUT)),
        ).filterIsInstance<Advice.Pattern>()
        assertEquals(listOf(Complaint.PUSING, Complaint.KRAM), patterns.map { it.complaint })
    }

    @Test
    fun `keluhan tersimpan dan terbaca utuh`() {
        val all = Complaint.entries.toSet()
        assertEquals(all, Complaint.decode(Complaint.encode(all)))
        assertEquals(setOf(Complaint.KRAM), Complaint.decode("KRAM NGANTUK"))
        assertTrue(Complaint.decode("").isEmpty())
    }
}
