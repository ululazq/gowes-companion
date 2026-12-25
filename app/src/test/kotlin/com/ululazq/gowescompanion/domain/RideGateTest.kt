package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RideGateTest {
    @Test
    fun `memakai angka AQI tertinggi`() {
        assertEquals(142, RideGate.effectiveAqi(88, 142))
        assertEquals(88, RideGate.effectiveAqi(88, null))
        assertNull(RideGate.effectiveAqi(null, null))
    }

    @Test
    fun `batas AQI saat kering`() {
        assertEquals(Verdict.GAS, RideGate.decide(99, Rain.KERING))
        assertEquals(Verdict.EASY_SPIN, RideGate.decide(100, Rain.KERING))
        assertEquals(Verdict.EASY_SPIN, RideGate.decide(150, Rain.KERING))
        assertEquals(Verdict.SKIP_AQI, RideGate.decide(151, Rain.KERING))
    }

    @Test
    fun `hujan deras dan petir menunda walau AQI bagus`() {
        assertEquals(Verdict.TUNDA_HUJAN, RideGate.decide(30, Rain.HUJAN_DERAS))
        assertEquals(Verdict.TUNDA_HUJAN, RideGate.decide(120, Rain.PETIR))
    }

    @Test
    fun `gerimis boleh jalan hati-hati kalau AQI bagus`() {
        assertEquals(Verdict.GAS_HATI_HATI, RideGate.decide(60, Rain.GERIMIS))
        assertEquals(Verdict.EASY_SPIN, RideGate.decide(110, Rain.GERIMIS))
    }

    @Test
    fun `AQI di atas 150 tetap skip walau juga petir`() {
        assertEquals(Verdict.SKIP_AQI, RideGate.decide(180, Rain.PETIR))
    }
}
