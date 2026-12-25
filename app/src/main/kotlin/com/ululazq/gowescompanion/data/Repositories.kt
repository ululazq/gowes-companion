package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.domain.CarbCalculator
import com.ululazq.gowescompanion.domain.Food
import com.ululazq.gowescompanion.domain.Outlook
import com.ululazq.gowescompanion.domain.Rain
import com.ululazq.gowescompanion.domain.RideGate
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Putusan harian, dari prakiraan otomatis atau dari angka yang diisi user. */
class ConditionsRepository(private val dao: ConditionsDao) {
    fun observe(date: LocalDate): Flow<DayConditions?> = dao.observe(date.toString())
    fun observeRecent(limit: Int): Flow<List<DayConditions>> = dao.observeRecent(limit)

    suspend fun save(date: LocalDate, iqAir: Int?, weatherCom: Int?, rain: Rain) {
        val aqi = requireNotNull(RideGate.effectiveAqi(iqAir, weatherCom)) { "Minimal satu angka AQI harus diisi" }
        dao.save(DayConditions(date.toString(), iqAir, weatherCom, aqi, rain, RideGate.decide(aqi, rain)))
    }

    suspend fun saveAuto(date: LocalDate, outlook: Outlook) = dao.saveAuto(
        DayConditions(date.toString(), null, null, outlook.aqi, outlook.rain, RideGate.decide(outlook.aqi, outlook.rain)),
    )

    suspend fun clear(date: LocalDate) = dao.delete(date.toString())
    suspend fun clearAuto(date: LocalDate) = dao.deleteAuto(date.toString())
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
