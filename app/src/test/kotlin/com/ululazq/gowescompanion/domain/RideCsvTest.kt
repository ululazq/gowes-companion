package com.ululazq.gowescompanion.domain

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideCsvTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val stravaHeader = "Activity ID,Activity Date,Activity Name,Activity Type,Activity Description,Elapsed Time,Distance," +
        "Max Heart Rate,Filename,Elapsed Time,Moving Time,Distance,Elevation Gain,Max Heart Rate,Average Heart Rate"

    private fun millis(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun `ekspor lalu impor lagi menghasilkan ride yang sama`() {
        val rides = listOf(
            RideLog(
                startedAt = millis("2026-01-08T22:30:00Z"), endedAt = millis("2026-01-09T01:40:00Z"),
                distanceKm = 58.29, hrAvg = 138, hrMax = 165, elevationM = 210, eatCount = 5, drinkCount = 11,
                eatIgnored = 1, drinkIgnored = 2, verdict = Verdict.GAS,
                notes = "Kaki enteng, \"mantap\"\nangin kencang", effort = 7, complaints = setOf(Complaint.KRAM, Complaint.LUTUT),
            ),
            RideLog(startedAt = millis("2026-01-10T22:30:00Z"), endedAt = millis("2026-01-10T23:00:00Z")),
        )
        val file = RideCsv.read(RideCsv.write(rides, jakarta))!!
        assertEquals(rides, file.rides)
        assertEquals(0, file.unreadable)
    }

    @Test
    fun `waktu ekspor memakai jam setempat`() {
        val text = RideCsv.write(listOf(RideLog(millis("2026-01-08T22:30:00Z"), millis("2026-01-08T23:00:00Z"))), jakarta)
        assertTrue(text.contains("2026-01-09T05:30:00+07:00"))
    }

    @Test
    fun `Strava memakai kolom jarak kedua dalam meter dan jam UTC`() {
        val file = RideCsv.read(
            "$stravaHeader\n" +
                "1,\"Jan 8, 2026, 10:30:05 PM\",\"Pagi, santai\",Ride,,11400,58.29,165,a.gpx,11400.0,10800.0,58290.4,210.6,165.0,138.4\n" +
                "2,\"Jan 9, 2026, 11:00:00 AM\",Lari,Run,,1800,5.00,,b.gpx,1800.0,1700.0,5000,,,\n" +
                "3,\"Jan 9, 2026, 11:00:00 AM\",Zwift,Virtual Ride,,1800,20.00,,c.gpx,1800.0,1700.0,20000,,,\n" +
                "4,tanggal rusak,Rusak,Ride,,1800,20.00,,d.gpx,1800.0,1700.0,20000,,,\n",
        )!!
        val ride = file.rides.single()
        assertEquals(millis("2026-01-08T22:30:05Z"), ride.startedAt)
        assertEquals(11_400_000L, ride.endedAt - ride.startedAt)
        assertEquals(58.29, ride.distanceKm!!, 0.001)
        assertEquals(138, ride.hrAvg)
        assertEquals(211, ride.elevationM)
        assertEquals("Pagi, santai", ride.notes)
        assertEquals(RideSource.STRAVA, ride.source)
        assertEquals(2, file.otherActivities)
        assertEquals(1, file.unreadable)
    }

    @Test
    fun `Strava tanpa HR dan jarak dibiarkan kosong`() {
        val ride = RideCsv.read("$stravaHeader\n1,\"8 Jan 2026, 22:30:05\",Pagi,Gravel Ride,,600,0,,,600,600,0,,,\n")!!.rides.single()
        assertNull(ride.distanceKm)
        assertNull(ride.hrAvg)
        assertNull(ride.elevationM)
    }

    @Test
    fun `CSV dari versi lama tanpa kolom capek tetap terbaca`() {
        val text = RideCsv.write(listOf(RideLog(millis("2026-01-08T22:30:00Z"), millis("2026-01-08T23:00:00Z"), distanceKm = 12.0)), jakarta)
        val old = text.trim().lines().joinToString("\n") { it.split(',').dropLast(2).joinToString(",") }
        val ride = RideCsv.read(old)!!.rides.single()
        assertEquals(12.0, ride.distanceKm!!, 0.0)
        assertNull(ride.effort)
        assertTrue(ride.complaints.isEmpty())
    }

    @Test
    fun `file lain ditolak`() {
        assertNull(RideCsv.read("nama,alamat\na,b\n"))
        assertNull(RideCsv.read(""))
    }
}
