package com.ululazq.gowescompanion.domain

import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrayerCotTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val dzuhur = LocalTime.of(11, 56)
    private val start = LocalTime.of(5, 30)

    @Test
    fun `batas finis adalah jam sholat dikurangi buffer`() {
        val result = PrayerCot.evaluate(dzuhur, start, 45, 180)
        assertEquals(LocalTime.of(11, 11), result.latestFinish)
        assertEquals(LocalTime.of(8, 30), result.estimatedFinish)
        assertEquals(CotStatus.AMAN, result.status)
    }

    @Test
    fun `mepet kalau sisa kurang dari 15 menit`() {
        assertEquals(CotStatus.AMAN, PrayerCot.evaluate(dzuhur, start, 45, 326).status)
        assertEquals(CotStatus.MEPET, PrayerCot.evaluate(dzuhur, start, 45, 327).status)
        assertEquals(CotStatus.MEPET, PrayerCot.evaluate(dzuhur, start, 45, 341).status)
    }

    @Test
    fun `tidak muat menyarankan durasi yang muat`() {
        val result = PrayerCot.evaluate(dzuhur, LocalTime.of(9, 0), 45, 180)
        assertEquals(CotStatus.TIDAK_MUAT, result.status)
        assertEquals(130, result.maxDurationMin)
    }

    @Test
    fun `buffer lebih besar dari jarak waktu berarti tidak ada durasi yang muat`() {
        val result = PrayerCot.evaluate(dzuhur, LocalTime.of(11, 30), 45, 30)
        assertEquals(CotStatus.TIDAK_MUAT, result.status)
        assertEquals(0, result.maxDurationMin)
    }

    @Test
    fun `jam sholat sebelum start dianggap salah isi`() {
        assertEquals(CotStatus.CEK_JAM, PrayerCot.evaluate(LocalTime.of(4, 30), start, 45, 60).status)
    }

    @Test
    fun `melewati tengah malam tetap terhitung`() {
        val result = PrayerCot.evaluate(LocalTime.of(4, 30), LocalTime.of(20, 0), 45, 120)
        assertEquals(CotStatus.AMAN, result.status)
        assertEquals(LocalTime.of(22, 0), result.estimatedFinish)
    }

    @Test
    fun `batas aman sesi memakai hari yang sama`() {
        val rideStart = ZonedDateTime.of(2026, 1, 9, 5, 30, 0, 0, zone).toInstant().toEpochMilli()
        val expected = ZonedDateTime.of(2026, 1, 9, 11, 11, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(expected, PrayerCot.limitMillis(rideStart, dzuhur, 45, zone))
    }

    @Test
    fun `jam sholat yang sudah lewat tidak dipakai untuk sesi sore`() {
        val rideStart = ZonedDateTime.of(2026, 1, 9, 15, 30, 0, 0, zone).toInstant().toEpochMilli()
        assertNull(PrayerCot.limitMillis(rideStart, dzuhur, 45, zone))
    }
}
