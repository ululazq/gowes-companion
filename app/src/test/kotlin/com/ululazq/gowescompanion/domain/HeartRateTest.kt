package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeartRateTest {
    private fun parse(vararg bytes: Int) = HeartRate.parse(ByteArray(bytes.size) { bytes[it].toByte() })

    @Test
    fun `angka satu dan dua byte terbaca`() {
        assertEquals(142, parse(0x00, 142))
        assertEquals(200, parse(0x16, 200, 0x10, 0x03))
        assertEquals(180, parse(0x01, 180, 0))
    }

    @Test
    fun `band yang tidak menempel dan data rusak diabaikan`() {
        assertNull(parse(0x04, 90))
        assertNull(parse(0x00, 0))
        assertNull(parse(0x01, 180))
        assertNull(parse(0x01, 0, 2))
        assertNull(parse(0x00))
        assertNull(parse())
    }

    @Test
    fun `rata-rata dihitung menurut lamanya`() {
        val totals = HeartTotals().add(120, 30, 140).add(150, 10, 140)
        assertEquals(128, totals.avg)
        assertEquals(150, totals.max)
        assertEquals(10, totals.aboveSec)
        assertNull(HeartTotals().avg)
    }

    @Test
    fun `log hanya diisi kalau hampir seluruh ride terbaca`() {
        val hour = HeartTotals(seconds = 3600, beats = 1, max = 1)
        assertTrue(hour.covers(70 * 60_000L))
        assertFalse(hour.covers(90 * 60_000L))
        assertFalse(HeartTotals(seconds = 30).covers(30_000L))
    }

    @Test
    fun `peringatan muncul setelah 3 menit dan tidak diulang terus`() {
        val guard = ZoneGuard()
        val alerts = (0..1200 step 5).filter { sec -> guard.shouldAlert(150, 140, sec * 1000L) }
        assertEquals(listOf(180, 780), alerts)
    }

    @Test
    fun `turun sebentar satu dua bpm tidak mengulang hitungan, istirahat iya`() {
        val dip = ZoneGuard()
        assertTrue((0..180 step 5).any { sec -> dip.shouldAlert(if (sec == 90) 139 else 150, 140, sec * 1000L) })
        val rest = ZoneGuard()
        assertFalse((0..240 step 5).any { sec -> rest.shouldAlert(if (sec == 90) 120 else 150, 140, sec * 1000L) })
        val lost = ZoneGuard()
        assertFalse((0..240 step 5).any { sec -> if (sec == 90) lost.lost(); lost.shouldAlert(150, 140, sec * 1000L) })
    }
}
