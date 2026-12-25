package com.ululazq.gowescompanion.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrayerTimesTest {
    private val wib = ZoneId.of("Asia/Jakarta")
    private val wita = ZoneId.of("Asia/Makassar")
    private val wit = ZoneId.of("Asia/Jayapura")

    /** Angka pembanding diambil dari jadwal Kemenag 2026 lewat api.myquran.com. */
    @Test
    fun `selisih dengan jadwal Kemenag paling banyak satu menit`() {
        val makassar = Place("Makassar", -5.1486, 119.4319)
        val aceh = Place("Banda Aceh", 5.5577, 95.3222)
        val jayapura = Place("Jayapura", -2.5337, 140.7181)
        official(Place.JAKARTA, wib, "2026-01-09", "04:24 12:03 15:28 18:17 19:31")
        official(Place.JAKARTA, wib, "2026-06-21", "04:40 11:58 15:19 17:51 19:05")
        official(Place.JAKARTA, wib, "2026-12-26", "04:16 11:57 15:23 18:11 19:26")
        official(makassar, wita, "2026-03-20", "04:52 12:13 15:21 18:16 19:25")
        official(aceh, wib, "2026-06-21", "05:04 12:44 16:10 18:57 20:13")
        official(jayapura, wit, "2026-09-23", "04:12 11:33 14:37 17:36 18:44")
    }

    @Test
    fun `start subuh menunggu Dzuhur`() {
        val next = PrayerTimes.next(LocalDateTime.of(2026, 12, 26, 5, 30), Place.JAKARTA, wib)
        assertEquals(Prayer.DZUHUR, next.prayer)
    }

    @Test
    fun `tepat di jam sholat berarti sholat berikutnya`() {
        val dzuhur = PrayerTimes.of(LocalDate.of(2026, 12, 26), Place.JAKARTA, wib).getValue(Prayer.DZUHUR)
        val next = PrayerTimes.next(LocalDate.of(2026, 12, 26).atTime(dzuhur), Place.JAKARTA, wib)
        assertEquals(Prayer.ASHAR, next.prayer)
    }

    @Test
    fun `setelah Isya berarti Subuh besok`() {
        val next = PrayerTimes.next(LocalDateTime.of(2026, 12, 31, 21, 0), Place.JAKARTA, wib)
        assertEquals(Prayer.SUBUH, next.prayer)
        assertEquals(PrayerTimes.of(LocalDate.of(2027, 1, 1), Place.JAKARTA, wib)[Prayer.SUBUH], next.time)
    }

    private fun official(place: Place, zone: ZoneId, date: String, times: String) {
        val ours = PrayerTimes.of(LocalDate.parse(date), place, zone)
        Prayer.entries.zip(times.split(" ").map(LocalTime::parse)).forEach { (prayer, expected) ->
            val off = ours.getValue(prayer).toSecondOfDay() / 60 - expected.toSecondOfDay() / 60
            assertTrue("${place.name} $date $prayer: ${ours[prayer]} bukan $expected", abs(off) <= 1)
        }
    }
}
