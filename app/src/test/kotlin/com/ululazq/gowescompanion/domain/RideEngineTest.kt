package com.ululazq.gowescompanion.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideEngineTest {
    private val t0 = 1_000_000_000L
    private fun min(m: Int) = t0 + m * 60_000L
    private fun ride(eat: Int? = 30, drink: Int? = 15, cot: Long? = null) = RideEngine.start(t0, eat, drink, cot)

    @Test
    fun `jadwal pertama minum menit 15 dan makan menit 30`() {
        val state = ride()
        assertEquals(min(30), state.eat.nextAt)
        assertEquals(min(15), state.drink.nextAt)
        assertEquals(min(15), RideEngine.nextWakeAt(state))
    }

    @Test
    fun `sebelum waktunya tidak ada pengingat`() {
        assertTrue(RideEngine.tick(ride(), min(15) - 1).events.isEmpty())
    }

    @Test
    fun `pengingat tidak muncul dua kali untuk jadwal yang sama`() {
        val first = RideEngine.tick(ride(), min(15))
        assertEquals(1, first.events.size)
        assertTrue(RideEngine.tick(first.state, min(15) + 500).events.isEmpty())
        assertEquals(min(30), first.state.drink.nextAt)
    }

    @Test
    fun `makan dan minum bersamaan dipisah satu menit`() {
        val at30 = RideEngine.tick(RideEngine.tick(ride(), min(15)).state, min(30))
        assertTrue(at30.events.single() is RideEvent.Eat)
        assertTrue(RideEngine.tick(at30.state, min(31)).events.single() is RideEvent.Drink)
    }

    @Test
    fun `isi pengingat makan bergiliran`() {
        var state = ride(drink = null)
        val messages = (1..4).map { i ->
            val result = RideEngine.tick(state, min(30 * i))
            state = result.state.copy(eat = result.state.eat.done(min(30 * i)))
            (result.events.single() as RideEvent.Eat).message
        }
        assertEquals(RideEngine.eatMessages + RideEngine.eatMessages.first(), messages)
    }

    @Test
    fun `sudah makan mengulang timer dari saat ditekan`() {
        val eaten = RideEngine.tick(ride(drink = null), min(30)).state.eat.done(min(33))
        assertEquals(min(63), eaten.nextAt)
        assertEquals(1, eaten.count)
        assertNull(eaten.pendingSince)
        assertEquals(0, eaten.ignoredAt(min(90)))
    }

    @Test
    fun `tombol tertekan dua kali hanya dihitung sekali`() {
        val twice = ride().eat.done(min(20)).done(min(20) + 1_200)
        assertEquals(1, twice.count)
        assertEquals(2, twice.done(min(21)).count)
    }

    @Test
    fun `tunda 10 menit tidak dihitung diabaikan dan isinya tetap sama`() {
        val fired = RideEngine.tick(ride(drink = null), min(30))
        val snoozed = fired.state.copy(eat = fired.state.eat.snooze(min(31), RideEngine.SNOOZE_MIN))
        assertEquals(min(41), snoozed.eat.nextAt)
        val again = RideEngine.tick(snoozed, min(41))
        assertEquals(fired.events, again.events)
        assertEquals(0, again.state.eat.ignored)
    }

    @Test
    fun `pengingat tanpa respons dihitung diabaikan`() {
        val second = RideEngine.tick(RideEngine.tick(ride(drink = null), min(30)).state, min(60)).state
        assertEquals(1, second.eat.ignored)
        assertEquals(1, second.eat.ignoredAt(min(62)))
        assertEquals(2, second.eat.ignoredAt(min(65)))
    }

    @Test
    fun `pengingat yang dimatikan tidak pernah muncul`() {
        val result = RideEngine.tick(ride(eat = null, drink = null), min(500))
        assertTrue(result.events.isEmpty())
        assertNull(RideEngine.nextWakeAt(result.state))
    }

    @Test
    fun `peringatan COT muncul sekali 30 menit sebelum batas`() {
        val state = ride(eat = null, drink = null, cot = min(120))
        assertEquals(min(90), RideEngine.nextWakeAt(state))
        assertTrue(RideEngine.tick(state, min(90) - 1).events.isEmpty())
        val warned = RideEngine.tick(state, min(90))
        assertEquals(listOf(RideEvent.Cot(min(120))), warned.events)
        assertTrue(RideEngine.tick(warned.state, min(100)).events.isEmpty())
    }

    @Test
    fun `HP mati lama hanya memunculkan satu pengingat susulan`() {
        val late = RideEngine.tick(ride(drink = null), min(200))
        assertEquals(1, late.events.size)
        assertEquals(min(230), late.state.eat.nextAt)
    }

    @Test
    fun `lanjutkan ride memulai ulang jadwal yang sudah lewat`() {
        val resumed = RideEngine.resume(ride(), min(20))
        assertEquals(min(35), resumed.drink.nextAt)
        assertEquals(min(30), resumed.eat.nextAt)
    }
}
