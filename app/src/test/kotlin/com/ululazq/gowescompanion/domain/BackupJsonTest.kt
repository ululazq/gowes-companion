package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupJsonTest {
    private val rides = BackupTable(
        listOf("id", "startedAt", "distanceKm", "notes", "hrAvg"),
        listOf(listOf(1L, 1_767_913_200_000L, 58.29, "Kaki \"enteng\"\nangin; kencang", null), listOf(2L, 5L, 60.5, "", 138L)),
    )
    private val settings = mapOf("gps" to true, "splitKm" to 25, "speed" to 19.0, "goal_day" to 20_462L, "place_name" to "Kota Bandung")
    private val backup = Backup(3, 1_767_900_000_000L, settings, mapOf("rides" to rides, "routes" to BackupTable(listOf("id"), emptyList())))

    @Test
    fun `cadangan terbaca lagi dengan isi dan tipe yang sama`() {
        val read = BackupJson.read(BackupJson.write(backup))!!
        assertEquals(3, read.schema)
        assertEquals(backup.createdAt, read.createdAt)
        assertEquals(settings, read.settings)
        assertEquals(rides.columns, read.tables.getValue("rides").columns)
        assertEquals(rides.rows, read.tables.getValue("rides").rows)
        assertEquals(2, read.count("rides"))
        assertEquals(0, read.count("routes"))
        assertEquals(0, read.count("tidak_ada"))
    }

    @Test
    fun `file lain dan file terpotong ditolak`() {
        assertNull(BackupJson.read(""))
        assertNull(BackupJson.read("mulai,selesai\n1,2"))
        assertNull(BackupJson.read("""{"app":"lain","jenis":"cadangan"}"""))
        assertNull(BackupJson.read(BackupJson.write(backup).dropLast(40)))
        assertNull(BackupJson.read(BackupJson.write(backup).replace("[2,5,", "[2,")))
    }
}
