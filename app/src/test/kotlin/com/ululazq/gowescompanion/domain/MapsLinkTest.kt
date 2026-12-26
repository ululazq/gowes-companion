package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapsLinkTest {
    private val monas = GeoPoint(-6.1754, 106.8272)

    @Test
    fun `link diambil dari teks yang dibagikan Google Maps`() {
        val shared = "Rute ke Blitar\nUntuk rute terbaik, buka https://maps.app.goo.gl/AbCdEf123."
        assertEquals("https://maps.app.goo.gl/AbCdEf123", MapsLink.find(shared))
        assertTrue(MapsLink.isShort("https://maps.app.goo.gl/AbCdEf123"))
        assertEquals("https://www.google.co.id/maps/dir/a/b", MapsLink.find("https://www.google.co.id/maps/dir/a/b"))
        assertNull(MapsLink.find("Monas"))
    }

    @Test
    fun `alamat yang hanya mirip Google tidak dibuka`() {
        listOf(
            "https://maps.app.goo.gl.contoh.com/x", "https://contoh.com/maps.app.goo.gl/x", "https://google.com@contoh.com/maps/dir/a/b",
            "https://goo.gl/lain", "https://www.google.com/search?q=maps", "https://google.contoh/maps/dir/a/b", "https://maps.app.goo.gl:8080/x",
        ).forEach { assertNull(it, MapsLink.find(it)) }
        assertFalse(MapsLink.isFull("ftp://www.google.com/maps/dir/a/b"))
    }

    @Test
    fun `rute dari lokasi pengirim ke sebuah alamat`() {
        val trip = MapsLink.read(
            "https://www.google.com/maps/dir/-6.1754,106.8272/Alun-Alun+Blitar,+X2CM%2B59M,+Kec.+Kepanjenkidul/@-7.39,108.55,9z/" +
                "data=!4m11!4m10!1m1!4e1!1m5!1m1!1s0x2e78:0xcbfd!2m2!1d112.1609!2d-8.0983!3e9!5i2?entry=tts&g_ep=abc",
        )!!
        assertEquals(MapsSpot(null, monas), trip.start)
        assertEquals("Alun-Alun Blitar, X2CM+59M, Kec. Kepanjenkidul", trip.destination.name)
        assertEquals(GeoPoint(-8.0983, 112.1609), trip.destination.point)
        assertEquals(emptyList<MapsSpot>(), trip.stops)
    }

    @Test
    fun `titik lewat dan garis yang digeser ikut berurutan`() {
        val trip = MapsLink.read(
            "https://www.google.com/maps/dir/Monas/Bogor/Bandung/@-6.5,107.1,9z/data=!3m1!4b1!4m22!4m21" +
                "!1m10!1m1!1s0x1:0x2!2m2!1d106.8272!2d-6.1754!3m4!1m2!1d106.83!2d-6.4!3s0x3:0x4" +
                "!1m5!1m1!1s0x5:0x6!2m2!1d106.8!2d-6.6!1m2!2m1!1sBandung!3e1",
        )!!
        assertEquals(MapsSpot("Monas", monas), trip.start)
        assertEquals(listOf(MapsSpot(null, GeoPoint(-6.4, 106.83)), MapsSpot("Bogor", GeoPoint(-6.6, 106.8))), trip.stops)
        assertEquals("Tanpa koordinat, namanya tetap terbaca", MapsSpot("Bandung", null), trip.destination)
    }

    @Test
    fun `berangkat dari lokasi yang tidak disebut berarti dari posisi HP`() {
        val trip = MapsLink.read("https://www.google.com/maps/dir//Bogor/@-6.5,107.1,9z/data=!4m8!4m7!1m0!1m5!1m1!1s0x5:0x6!2m2!1d106.8!2d-6.6")!!
        assertNull(trip.start)
        assertEquals(MapsSpot("Bogor", GeoPoint(-6.6, 106.8)), trip.destination)
    }

    @Test
    fun `link satu tempat jadi tujuan`() {
        val place = MapsLink.read("https://www.google.com/maps/place/Monas/@-6.17,106.82,17z/data=!3m1!4b1!4m6!3m5!1s0x1:0x2!8m2!3d-6.1754!4d106.8272!16zL20")!!
        assertEquals(MapsTrip(null, emptyList(), MapsSpot("Monas", monas)), place)
        assertEquals(monas, MapsLink.read("https://maps.google.com/?q=-6.1754,106.8272")!!.destination.point)
        assertEquals(monas, MapsLink.read("https://www.google.com/maps/search/-6.1754,+106.8272?entry=tts")!!.destination.point)
        assertEquals("Monas", MapsLink.read("https://www.google.com/maps?q=Monas&ftid=0x1:0x2")!!.destination.name)
    }

    @Test
    fun `link api dengan titik lewat`() {
        val trip = MapsLink.read("https://www.google.com/maps/dir/?api=1&origin=-6.1754%2C106.8272&destination=Bandung&waypoints=Bogor%7C-6.7%2C107.0")!!
        assertEquals(monas, trip.start?.point)
        assertEquals(listOf("Bogor", null), trip.stops.map { it.name })
        assertEquals("Bandung", trip.destination.name)
    }

    @Test
    fun `link tanpa tujuan atau rusak tidak membuat app berhenti`() {
        assertNull(MapsLink.read("https://www.google.com/maps/@-6.1,106.8,12z"))
        assertNull(MapsLink.read("https://www.google.com/maps/dir///"))
        assertNull(MapsLink.read("https://maps.app.goo.gl/AbC"))
        assertEquals("%zz", MapsLink.read("https://www.google.com/maps/dir/a/%zz/data=!4m99!4m99!1m9!x!2m2!1dabc")!!.destination.name)
        assertNull(MapsLink.read("https://www.google.com/maps/dir/a/b/data=!4m5!4m4!1m0!1m2!2m1!1d999!2d999")!!.destination.point)
    }
}
