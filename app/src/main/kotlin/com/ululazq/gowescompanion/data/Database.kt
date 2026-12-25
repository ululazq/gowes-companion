package com.ululazq.gowescompanion.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ChecklistDao {
    @Query("SELECT * FROM checklist_items ORDER BY id")
    fun observeAll(): Flow<List<ChecklistItem>>

    @Insert
    suspend fun insert(items: List<ChecklistItem>)

    @Update
    suspend fun update(item: ChecklistItem)

    @Delete
    suspend fun delete(item: ChecklistItem)

    @Query("UPDATE checklist_items SET checked = 0")
    suspend fun uncheckAll()

    @Query("DELETE FROM checklist_items WHERE fromCalculator = 1")
    suspend fun deleteCalculatorItems()

    @Transaction
    suspend fun replaceCalculatorItems(items: List<ChecklistItem>) {
        deleteCalculatorItems()
        insert(items)
    }
}

@Dao
interface ConditionsDao {
    @Query("SELECT * FROM conditions WHERE date = :date")
    fun observe(date: String): Flow<DayConditions?>

    @Query("SELECT * FROM conditions ORDER BY date DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<DayConditions>>

    @Upsert
    suspend fun save(conditions: DayConditions)
}

@Dao
interface RideDao {
    @Query("SELECT * FROM rides WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    fun observeActive(): Flow<Ride?>

    @Query("SELECT * FROM rides WHERE endedAt IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun getActive(): Ride?

    @Query("SELECT * FROM rides WHERE id = :id")
    fun observe(id: Long): Flow<Ride?>

    @Query("SELECT * FROM rides WHERE id = :id")
    suspend fun get(id: Long): Ride?

    @Query("SELECT * FROM rides WHERE endedAt IS NOT NULL ORDER BY startedAt DESC")
    fun observeFinished(): Flow<List<Ride>>

    @Insert
    suspend fun insert(ride: Ride): Long

    @Update
    suspend fun update(ride: Ride)

    @Query("DELETE FROM rides WHERE id = :id AND endedAt IS NOT NULL")
    suspend fun deleteFinished(id: Long)
}

@Database(entities = [ChecklistItem::class, DayConditions::class, Ride::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checklistDao(): ChecklistDao
    abstract fun conditionsDao(): ConditionsDao
    abstract fun rideDao(): RideDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "gowes.db")
                .addCallback(SeedChecklist)
                .build()
    }

    /** Hanya jalan sekali saat database dibuat, jadi item bawaan yang dihapus user tidak muncul lagi. */
    private object SeedChecklist : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            DefaultChecklist.items.forEach { item ->
                db.execSQL(
                    "INSERT INTO checklist_items (category, name, note, required, checked, notOwned, fromCalculator) " +
                        "VALUES (?, ?, ?, ?, 0, ?, 0)",
                    arrayOf<Any?>(item.category.name, item.name, item.note, item.required.toInt(), item.notOwned.toInt()),
                )
            }
        }

        private fun Boolean.toInt() = if (this) 1 else 0
    }
}
