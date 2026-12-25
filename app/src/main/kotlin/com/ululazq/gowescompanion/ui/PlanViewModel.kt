package com.ululazq.gowescompanion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ululazq.gowescompanion.data.ChecklistRepository
import com.ululazq.gowescompanion.data.Settings
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.CarbNeed
import com.ululazq.gowescompanion.domain.CotResult
import com.ululazq.gowescompanion.domain.Food
import com.ululazq.gowescompanion.domain.NextPrayer
import com.ululazq.gowescompanion.domain.PaceSource
import com.ululazq.gowescompanion.domain.PrayerCot
import com.ululazq.gowescompanion.domain.RideTime
import com.ululazq.gowescompanion.ui.theme.Jarak
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlanForm(val duration: String, val distance: String, val speed: String) {
    val durationMin get() = parseNumber(duration)?.takeIf { it in 0.25..12.0 }?.let { (it * 60).roundToInt() }
    val distanceKm get() = parseNumber(distance)?.takeIf { it in 1.0..400.0 }
    val speedKmh get() = parseNumber(speed)?.takeIf { it in 5.0..50.0 }

    val durationError get() = "Isi 0,25 sampai 12 jam".takeIf { duration.isNotBlank() && durationMin == null }
    val distanceError get() = "Isi 1 sampai 400 km".takeIf { distance.isNotBlank() && distanceKm == null }
    val speedError get() = "Isi 5 sampai 50 km/jam".takeIf { speedKmh == null }
}

/** Jumlah yang diubah user hanya berlaku untuk durasi [forMinutes]. Ganti rencana berarti hitung ulang. */
private data class EditedList(val forMinutes: Int, val list: Map<Food, Int>)

data class PlanUi(val form: PlanForm, val settings: Settings, val shopping: Map<Food, Int>) {
    val planned: Int? = settings.plannedMinutes
    val need: CarbNeed? = planned?.let(CarbCalculator::need)
    val totalGram: Int = CarbCalculator.totalGram(shopping)
    val mealItems: Int = CarbCalculator.mealItems(shopping)
    val today: LocalDate = LocalDate.now()
    val prayer: NextPrayer? = settings.nextPrayer(today.atTime(settings.startTime))
    val cot: CotResult? = settings.cotResult(prayer)
}

fun Settings.cotResult(prayer: NextPrayer?): CotResult? {
    val planned = plannedMinutes ?: return null
    return PrayerCot.evaluate(prayer?.time ?: return null, startTime, bufferMin, planned)
}

/** Dipakai bersama oleh layar Bekal dan COT, supaya durasi rencananya selalu sama. */
class PlanViewModel(
    private val settings: SettingsRepository,
    private val checklist: ChecklistRepository,
) : ViewModel() {
    private val form = MutableStateFlow<PlanForm?>(null)
    private val edited = MutableStateFlow<EditedList?>(null)

    val ui = combine(form.filterNotNull(), settings.settings, edited) { form, s, edited ->
        val planned = s.plannedMinutes
        val shopping = when {
            planned == null -> emptyMap()
            edited?.forMinutes == planned -> edited.list
            else -> CarbCalculator.shoppingList(planned)
        }
        PlanUi(form, s, shopping)
    }.loadableIn(this)

    init { reload() }

    /** Dipanggil lagi setelah cadangan dipulihkan, karena isian di layar tidak mengikuti pengaturan dengan sendirinya. */
    fun reload() {
        viewModelScope.launch {
            val s = settings.settings.first()
            form.value = PlanForm(
                duration = s.planDurationMin?.let { formatNumber(it / 60.0) }.orEmpty(),
                distance = s.planDistanceKm?.let(::formatNumber).orEmpty(),
                speed = formatNumber(s.speedKmh),
            )
        }
    }

    fun edit(change: (PlanForm) -> PlanForm) {
        val next = change(form.value ?: return)
        form.value = next
        viewModelScope.launch {
            settings.update {
                it.copy(
                    planDurationMin = next.durationMin,
                    planDistanceKm = next.distanceKm,
                    speedKmh = next.speedKmh ?: it.speedKmh,
                )
            }
        }
    }

    /** Durasi dikosongkan supaya hitungannya benar-benar mengikuti jarak rute. */
    fun useDistance(km: Double) = edit { it.copy(duration = "", distance = formatNumber(km)) }

    /** Kecepatan hanya ikut diganti kalau berasal dari ride sungguhan. Kalau tidak, tiap ditekan rencananya makin lambat. */
    fun usePlan(time: RideTime) = edit {
        val speed = ceil(time.km / (time.targetMin / 60.0) * 100) / 100
        it.copy(
            duration = formatNumber(time.targetMin / 60.0),
            distance = formatNumber(time.km),
            speed = if (time.source == PaceSource.SETTINGS) it.speed else formatNumber(speed),
        )
    }

    fun useDuration(minutes: Int) = edit { it.copy(duration = formatNumber(minutes / 60.0), distance = "") }

    fun updateSettings(change: (Settings) -> Settings) {
        viewModelScope.launch { settings.update(change) }
    }

    fun changeQuantity(plan: PlanUi, food: Food, delta: Int) {
        val planned = plan.planned ?: return
        edited.update { current ->
            val list = current?.takeIf { it.forMinutes == planned }?.list ?: plan.shopping
            EditedList(planned, list + (food to (list.getValue(food) + delta).coerceIn(0, 20)))
        }
    }

    fun addToChecklist(plan: PlanUi, onDone: () -> Unit) {
        viewModelScope.launch {
            checklist.putShoppingList(plan.shopping)
            onDone()
        }
    }
}

@Composable
fun PlanFields(form: PlanForm, onEdit: ((PlanForm) -> PlanForm) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Jarak.s)) {
        NumberField(
            "Rencana durasi", form.duration, { text -> onEdit { it.copy(duration = text) } },
            unit = "jam", error = form.durationError, decimal = true,
        )
        NumberField(
            "Target jarak", form.distance, { text -> onEdit { it.copy(distance = text) } },
            unit = "km", error = form.distanceError, hint = "Boleh kosong", decimal = true,
        )
        NumberField(
            "Kecepatan rata-rata", form.speed, { text -> onEdit { it.copy(speed = text) } },
            unit = "km/jam", error = form.speedError, hint = "Dipakai untuk mengubah jarak jadi durasi", decimal = true,
        )
    }
}
