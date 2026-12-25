package com.ululazq.gowescompanion.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.ReminderTimer
import com.ululazq.gowescompanion.domain.RideState
import com.ululazq.gowescompanion.domain.Verdict

enum class ChecklistGroup(val label: String) {
    BADAN("Badan"),
    SEPEDA("Sepeda"),
    BEKAL("Bekal"),
    TAS("Tas"),
    DARURAT("Darurat"),
}

@Entity(tableName = "checklist_items")
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: ChecklistGroup,
    val name: String,
    val note: String? = null,
    val required: Boolean = true,
    val checked: Boolean = false,
    /** Barang yang belum dimiliki tidak menahan status siap berangkat. */
    val notOwned: Boolean = false,
    val fromCalculator: Boolean = false,
)

/** Satu baris per hari. [date] memakai format ISO, misalnya 2026-01-09. */
@Entity(tableName = "conditions")
data class DayConditions(
    @PrimaryKey val date: String,
    val iqAir: Int?,
    val weatherCom: Int?,
    val aqi: Int,
    val rain: Rain,
    val verdict: Verdict,
)

/** Sesi yang sedang berjalan dan log ride memakai tabel yang sama. [endedAt] null berarti masih berjalan. */
@Entity(tableName = "rides")
data class Ride(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    @Embedded(prefix = "eat_") val eat: ReminderTimer,
    @Embedded(prefix = "drink_") val drink: ReminderTimer,
    val cotLimitAt: Long? = null,
    val cotWarned: Boolean = false,
    val verdict: Verdict? = null,
    val distanceKm: Double? = null,
    val hrAvg: Int? = null,
    val hrMax: Int? = null,
    val notes: String = "",
) {
    fun state() = RideState(startedAt, eat, drink, cotLimitAt, cotWarned)

    fun with(state: RideState) =
        copy(eat = state.eat, drink = state.drink, cotLimitAt = state.cotLimitAt, cotWarned = state.cotWarned)
}
