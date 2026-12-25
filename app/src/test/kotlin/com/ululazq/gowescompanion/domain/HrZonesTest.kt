package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HrZonesTest {
    @Test
    fun `Karvonen untuk istirahat 65 dan maks 183`() {
        val ranges = HrZones.karvonen(65, 183).map { it.fromBpm to it.toBpm }
        assertEquals(listOf(124 to 135, 136 to 147, 148 to 158, 159 to 170, 171 to 183), ranges)
    }

    @Test
    fun `zona bersambung tanpa celah`() {
        HrZones.karvonen(50, 190).zipWithNext { a, b -> assertEquals(a.toBpm + 1, b.fromBpm) }
    }

    @Test
    fun `angka tidak masuk akal ditolak`() {
        assertTrue(HrZones.isValid(65, 183))
        assertFalse(HrZones.isValid(100, 130))
        assertFalse(HrZones.isValid(0, 183))
    }
}
