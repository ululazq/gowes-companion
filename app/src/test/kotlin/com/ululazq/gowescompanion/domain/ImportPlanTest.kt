package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPlanTest {
    private fun ride(startMin: Long, endMin: Long, km: Double? = null, hr: Int? = null) =
        RideLog(startMin * 60_000, endMin * 60_000, distanceKm = km, hrAvg = hr)

    @Test
    fun `ride yang waktunya bertumpuk dianggap ride yang sama`() {
        val plan = ImportPlan.create(listOf(LoggedRide(7, 0, 180 * 60_000)), listOf(ride(3, 175, 58.0), ride(2000, 2060, 20.0)))
        assertEquals(58.0, plan.matches.getValue(7).distanceKm!!, 0.0)
        assertEquals(listOf(20.0), plan.new.map { it.distanceKm })
    }

    @Test
    fun `mengimpor file yang sama dua kali tidak menambah ride`() {
        val file = listOf(ride(0, 60, 20.0), ride(100, 160, 25.0))
        val saved = file.mapIndexed { i, r -> LoggedRide(i.toLong(), r.startedAt, r.endedAt) }
        assertTrue(ImportPlan.create(saved, file).new.isEmpty())
    }

    @Test
    fun `satu ride yang terekam dua potong dijumlahkan`() {
        val plan = ImportPlan.create(listOf(LoggedRide(1, 0, 200 * 60_000)), listOf(ride(0, 100, 30.0, 130), ride(120, 170, 15.0, 145)))
        val match = plan.matches.getValue(1)
        assertEquals(45.0, match.distanceKm!!, 0.001)
        assertEquals(135, match.hrAvg)
    }

    @Test
    fun `rekaman ganda di dalam file hanya dihitung sekali`() {
        assertEquals(1, ImportPlan.create(emptyList(), listOf(ride(0, 60, 20.0), ride(1, 61, 20.1))).new.size)
    }

    @Test
    fun `ride yang berurutan tanpa jeda tetap dua ride`() {
        assertEquals(2, ImportPlan.create(emptyList(), listOf(ride(0, 60), ride(60, 120))).new.size)
    }
}
