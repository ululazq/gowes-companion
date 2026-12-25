package com.ululazq.gowescompanion.domain

private const val MINUTE = 60_000L

/** Satu penghitung mundur. [intervalMin] null berarti pengingat ini dimatikan. */
data class ReminderTimer(
    val intervalMin: Int?,
    val nextAt: Long?,
    val count: Int = 0,
    val ignored: Int = 0,
    val pendingSince: Long? = null,
    val turn: Int = 0,
    val lastDoneAt: Long? = null,
) {
    fun isDue(now: Long): Boolean = nextAt != null && now >= nextAt

    fun fire(now: Long): ReminderTimer {
        val missed = if (pendingSince != null) 1 else 0
        return copy(nextAt = nextFrom(now), ignored = ignored + missed, turn = turn + missed, pendingSince = now)
    }

    /** Ketukan kedua dalam 5 detik dianggap tombol tertekan dua kali karena jalan bergelombang. */
    fun done(now: Long): ReminderTimer =
        if (lastDoneAt != null && now - lastDoneAt < 5_000L) {
            this
        } else {
            copy(nextAt = nextFrom(now), count = count + 1, turn = turn + 1, pendingSince = null, lastDoneAt = now)
        }

    fun snooze(now: Long, minutes: Int): ReminderTimer =
        if (intervalMin == null) this else copy(nextAt = now + minutes * MINUTE, pendingSince = null)

    /** Pengingat terakhir baru dihitung diabaikan kalau sudah lewat 5 menit saat ride selesai. */
    fun ignoredAt(end: Long): Int =
        ignored + if (pendingSince != null && end - pendingSince >= 5 * MINUTE) 1 else 0

    private fun nextFrom(now: Long): Long? = intervalMin?.let { now + it * MINUTE }

    companion object {
        fun start(now: Long, intervalMin: Int?) = ReminderTimer(intervalMin, intervalMin?.let { now + it * MINUTE })
    }
}

data class RideState(
    val startedAt: Long,
    val eat: ReminderTimer,
    val drink: ReminderTimer,
    val cotLimitAt: Long? = null,
    val cotWarned: Boolean = false,
)

sealed interface RideEvent {
    data class Eat(val message: String, val number: Int) : RideEvent
    data class Drink(val message: String, val number: Int) : RideEvent
    data class Cot(val limitAt: Long) : RideEvent
}

data class TickResult(val state: RideState, val events: List<RideEvent>)

object RideEngine {
    const val SNOOZE_MIN = 10

    /** Jeda supaya getar makan dan minum tidak bertumpuk saat jatuh di menit yang sama. */
    const val STAGGER_MS = MINUTE

    val eatMessages = listOf(
        "Makan sekarang: roti/pisang",
        "Makan sekarang: kurma/coklat bar",
        "Makan sekarang: gel EJ Sport kalau kaki mulai kosong",
    )
    val drinkMessages = listOf(
        "Minum 3-4 teguk",
        "Minum 3-4 teguk, selingi isotonik",
    )

    fun start(now: Long, eatIntervalMin: Int?, drinkIntervalMin: Int?, cotLimitAt: Long?) = RideState(
        startedAt = now,
        eat = ReminderTimer.start(now, eatIntervalMin),
        drink = ReminderTimer.start(now, drinkIntervalMin),
        cotLimitAt = cotLimitAt,
    )

    fun tick(state: RideState, now: Long): TickResult {
        var next = state
        val events = mutableListOf<RideEvent>()

        val eatDue = next.eat.isDue(now)
        if (eatDue) {
            val eat = next.eat.fire(now)
            next = next.copy(eat = eat)
            events += RideEvent.Eat(eatMessages[eat.turn % eatMessages.size], eat.count + 1)
        }
        if (next.drink.isDue(now)) {
            if (eatDue) {
                next = next.copy(drink = next.drink.copy(nextAt = now + STAGGER_MS))
            } else {
                val drink = next.drink.fire(now)
                next = next.copy(drink = drink)
                events += RideEvent.Drink(drinkMessages[drink.turn % drinkMessages.size], drink.count + 1)
            }
        }
        val warnAt = cotWarnAt(next)
        if (warnAt != null && now >= warnAt) {
            next = next.copy(cotWarned = true)
            events += RideEvent.Cot(requireNotNull(next.cotLimitAt))
        }
        return TickResult(next, events)
    }

    /** Waktu paling dekat saat [tick] perlu dipanggil lagi. */
    fun nextWakeAt(state: RideState): Long? =
        listOfNotNull(state.eat.nextAt, state.drink.nextAt, cotWarnAt(state)).minOrNull()

    /** Melanjutkan ride yang terlanjur diselesaikan. Jadwal yang sudah lewat dimulai ulang dari sekarang. */
    fun resume(state: RideState, now: Long): RideState = state.copy(
        eat = state.eat.restartIfPast(now),
        drink = state.drink.restartIfPast(now),
    )

    private fun ReminderTimer.restartIfPast(now: Long) =
        if (isDue(now)) copy(nextAt = intervalMin?.let { now + it * MINUTE }) else this

    private fun cotWarnAt(state: RideState): Long? =
        state.cotLimitAt?.takeIf { !state.cotWarned }?.minus(PrayerCot.WARN_BEFORE_MIN * MINUTE)
}
