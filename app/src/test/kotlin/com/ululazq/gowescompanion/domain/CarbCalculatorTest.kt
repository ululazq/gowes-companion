package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarbCalculatorTest {
    @Test
    fun `tiga jam butuh 120 sampai 180 gram dan 6 item`() {
        val need = CarbCalculator.need(180)
        assertEquals(120, need.minGram)
        assertEquals(180, need.maxGram)
        assertEquals(6, need.mealCount)
    }

    @Test
    fun `daftar belanja tiga jam sesuai daftar bawaan`() {
        val list = CarbCalculator.shoppingList(180)
        assertEquals(2, list[Food.ROTI])
        assertEquals(2, list[Food.PISANG])
        assertEquals(2, list[Food.COKLAT])
        assertEquals(1, list[Food.KURMA])
        assertEquals(0, list[Food.GEL])
        assertEquals(1, list[Food.ISOTONIK])
        assertEquals(1, list[Food.AIR])
        assertEquals(214, CarbCalculator.totalGram(list))
    }

    @Test
    fun `daftar belanja selalu cukup untuk semua durasi wajar`() {
        for (minutes in 30..CarbCalculator.MAX_DURATION_MIN step 15) {
            val list = CarbCalculator.shoppingList(minutes)
            val need = CarbCalculator.need(minutes)
            assertTrue("item kurang di $minutes menit", CarbCalculator.mealItems(list) >= need.mealCount)
            assertTrue("karbo kurang di $minutes menit", CarbCalculator.totalGram(list) >= need.minGram)
        }
    }

    @Test
    fun `daftar belanja naik untuk ride lebih lama`() {
        val short = CarbCalculator.totalGram(CarbCalculator.shoppingList(90))
        val long = CarbCalculator.totalGram(CarbCalculator.shoppingList(300))
        assertTrue(short < 214)
        assertTrue(long > 214)
    }

    @Test
    fun `jarak diubah jadi durasi memakai kecepatan`() {
        assertEquals(240, CarbCalculator.plannedMinutes(null, 80.0, 20.0))
    }

    @Test
    fun `durasi dan jarak sama-sama diisi memakai yang lebih lama`() {
        assertEquals(240, CarbCalculator.plannedMinutes(180, 80.0, 20.0))
        assertEquals(300, CarbCalculator.plannedMinutes(300, 80.0, 20.0))
    }

    @Test
    fun `input kosong atau tidak masuk akal ditolak`() {
        assertNull(CarbCalculator.plannedMinutes(null, null, 19.0))
        assertNull(CarbCalculator.plannedMinutes(0, 0.0, 19.0))
        assertNull(CarbCalculator.plannedMinutes(13 * 60, null, 19.0))
    }

    @Test
    fun `status bekal mengikuti batas gram`() {
        val need = CarbCalculator.need(180)
        assertEquals(CarbStatus.KURANG, need.statusOf(119))
        assertEquals(CarbStatus.CUKUP, need.statusOf(120))
        assertEquals(CarbStatus.CUKUP, need.statusOf(180))
        assertEquals(CarbStatus.LEBIH, need.statusOf(181))
    }
}
