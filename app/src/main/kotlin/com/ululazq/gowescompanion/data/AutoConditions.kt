package com.ululazq.gowescompanion.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ululazq.gowescompanion.domain.ForecastJson
import com.ululazq.gowescompanion.domain.HourForecast
import com.ululazq.gowescompanion.domain.Outlook
import com.ululazq.gowescompanion.domain.Place
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException

enum class FetchStatus { IDLE, LOADING, FAILED }

/** [outlook] null berarti belum ada prakiraan yang mencakup jam ride. */
data class AutoState(val enabled: Boolean, val status: FetchStatus, val outlook: Outlook?, val fetchedAt: Long?)

private val Context.forecastStore: DataStore<Preferences> by preferencesDataStore(
    name = "forecast",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

private class Forecast(val place: String, val fetchedAt: Long, val hours: List<HourForecast>) {
    fun usableFor(place: Place, now: Long) = this.place == place.key && now - fetchedAt in 0..MAX_AGE_MS

    private companion object {
        const val MAX_AGE_MS = 24 * 3_600_000L
    }
}

private val Place.key get() = "$latitude,$longitude"

/** Mengambil prakiraan, menyimpannya, lalu mengubahnya jadi putusan harian. Angka yang diisi user tidak ditimpa. */
class AutoConditions(
    context: Context,
    private val settings: SettingsRepository,
    private val conditions: ConditionsRepository,
    private val api: OpenMeteo,
    private val job: ForecastScheduler,
) {
    private val store = context.applicationContext.forecastStore
    private val mutex = Mutex()
    private val status = MutableStateFlow(FetchStatus.IDLE)

    private val forecast: Flow<Forecast?> = store.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map(::read)

    val state: Flow<AutoState> = combine(forecast, settings.settings, status) { forecast, s, status ->
        val now = System.currentTimeMillis()
        val usable = forecast?.takeIf { it.usableFor(s.place, now) }
        AutoState(s.autoConditions, status, usable?.outlook(s, now), usable?.fetchedAt)
    }.distinctUntilChanged()

    /** Semua jam yang tersimpan, untuk membandingkan jam start. Kosong kalau dimatikan, belum ada, atau sudah basi. */
    val hours: Flow<List<HourForecast>> = combine(forecast, settings.settings) { forecast, s ->
        forecast?.takeIf { s.autoConditions && it.usableFor(s.place, System.currentTimeMillis()) }?.hours.orEmpty()
    }.distinctUntilChanged()

    /** Putusan dihitung ulang kalau jam start, durasi, atau lokasinya berubah. */
    suspend fun keepUpdated() {
        settings.settings
            .map { listOf(it.autoConditions, it.startTime, it.plannedMinutes, it.place) }
            .distinctUntilChanged()
            .collect {
                val enabled = settings.settings.first().autoConditions
                if (enabled) job.schedule() else job.cancel()
                recompute()
            }
    }

    /** Mengembalikan false kalau gagal mengambil data yang memang perlu diambil. */
    suspend fun refresh(force: Boolean = false): Boolean = mutex.withLock {
        val s = settings.settings.first()
        if (!s.autoConditions) return true
        val now = System.currentTimeMillis()
        val saved = forecast.first()
        val fresh = saved != null && saved.usableFor(s.place, now) && now - saved.fetchedAt < FRESH_MS
        if (fresh && !force) {
            recompute()
            return true
        }
        status.value = FetchStatus.LOADING
        var next = FetchStatus.FAILED
        try {
            val raw = api.forecast(s.place)
            ForecastJson.hours(raw.air, raw.weather)
            store.edit {
                it[Keys.air] = raw.air
                it[Keys.weather] = raw.weather
                it[Keys.place] = s.place.key
                it[Keys.fetchedAt] = System.currentTimeMillis()
            }
            next = FetchStatus.IDLE
        } catch (_: IOException) {
            // Tanpa internet, prakiraan terakhir tetap dipakai selama umurnya belum lewat sehari
        } catch (_: JSONException) {
            // Jawaban rusak diperlakukan sama seperti gagal mengambil
        } finally {
            status.value = next
        }
        recompute()
        next == FetchStatus.IDLE
    }

    suspend fun recompute() {
        val s = settings.settings.first()
        if (!s.autoConditions) return
        val now = System.currentTimeMillis()
        val outlook = forecast.first()?.takeIf { it.usableFor(s.place, now) }?.outlook(s, now) ?: return
        conditions.saveAuto(LocalDate.now(), outlook)
    }

    suspend fun setEnabled(on: Boolean) {
        settings.update { it.copy(autoConditions = on) }
        if (on) refresh() else conditions.clearAuto(LocalDate.now())
    }

    suspend fun setPlace(place: Place) {
        settings.update { it.copy(place = place) }
        conditions.clearAuto(LocalDate.now())
        refresh()
    }

    /** Menghapus angka yang diisi user hari ini, lalu kembali ke prakiraan. */
    suspend fun useAuto() {
        conditions.clear(LocalDate.now())
        refresh()
    }

    private fun Forecast.outlook(s: Settings, now: Long): Outlook? {
        val zone = ZoneId.systemDefault()
        val planned = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atTime(s.startTime).atZone(zone).toInstant().toEpochMilli()
        val from = maxOf(now, planned)
        return Outlook.of(hours, from, from + (s.plannedMinutes ?: DEFAULT_RIDE_MIN) * 60_000L)
    }

    private fun read(p: Preferences): Forecast? {
        val place = p[Keys.place] ?: return null
        val fetchedAt = p[Keys.fetchedAt] ?: return null
        val hours = try {
            ForecastJson.hours(p[Keys.air] ?: return null, p[Keys.weather] ?: return null)
        } catch (_: JSONException) {
            return null
        }
        return Forecast(place, fetchedAt, hours)
    }

    private object Keys {
        val air = stringPreferencesKey("air")
        val weather = stringPreferencesKey("weather")
        val place = stringPreferencesKey("place")
        val fetchedAt = longPreferencesKey("fetched_at")
    }

    private companion object {
        const val FRESH_MS = 30 * 60_000L
        const val DEFAULT_RIDE_MIN = 180
    }
}
