package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.Food
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.RideGate
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Sumber AQI dan cuaca harian. Versi otomatis nanti cukup membuat implementasi baru dari interface ini. */
interface ConditionsSource {
    fun observe(date: LocalDate): Flow<DayConditions?>
    fun observeRecent(limit: Int): Flow<List<DayConditions>>
}

class ManualConditionsRepository(private val dao: ConditionsDao) : ConditionsSource {
    override fun observe(date: LocalDate) = dao.observe(date.toString())
    override fun observeRecent(limit: Int) = dao.observeRecent(limit)

    suspend fun save(date: LocalDate, iqAir: Int?, weatherCom: Int?, rain: Rain) {
        val aqi = requireNotNull(RideGate.effectiveAqi(iqAir, weatherCom)) { "Minimal satu angka AQI harus diisi" }
        dao.save(DayConditions(date.toString(), iqAir, weatherCom, aqi, rain, RideGate.decide(aqi, rain)))
    }
}

class ChecklistRepository(private val dao: ChecklistDao) {
    val items: Flow<List<ChecklistItem>> = dao.observeAll()

    suspend fun add(category: ChecklistGroup, name: String, required: Boolean) =
        dao.insert(listOf(ChecklistItem(category = category, name = name.trim(), required = required)))

    suspend fun update(item: ChecklistItem) = dao.update(item)
    suspend fun delete(item: ChecklistItem) = dao.delete(item)
    suspend fun reset() = dao.uncheckAll()

    /** Hasil hitungan lama diganti, jadi menekan tombolnya dua kali tidak menggandakan item. */
    suspend fun putShoppingList(list: Map<Food, Int>) {
        val items = list.filterValues { it > 0 }.map { (food, qty) ->
            val gram = CarbCalculator.totalGram(mapOf(food to qty))
            ChecklistItem(
                category = ChecklistGroup.BEKAL,
                name = "${food.label}, $qty buah",
                note = if (gram > 0) "Sekitar $gram g karbo" else null,
                fromCalculator = true,
            )
        }
        dao.replaceCalculatorItems(items)
    }
}
