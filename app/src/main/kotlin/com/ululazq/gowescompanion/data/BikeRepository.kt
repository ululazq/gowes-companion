package com.ululazq.gowescompanion.data

import com.ululazq.gowescompanion.domain.Maintenance
import com.ululazq.gowescompanion.domain.RideKm
import com.ululazq.gowescompanion.domain.ServiceStatus
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class PartUse(val part: ServicePart, val usedKm: Double) {
    val roundedKm: Int = usedKm.roundToInt()
    val status: ServiceStatus = Maintenance.status(roundedKm.toDouble(), part.intervalKm)

    /** Dihitung dari angka yang sudah dibulatkan, supaya km terpakai ditambah sisanya pas dengan intervalnya. */
    val leftKm: Int = part.intervalKm - roundedKm
}

data class BikeState(val odometerKm: Double, val hasReading: Boolean, val parts: List<PartUse>, val ridesWithoutKm: Int) {
    val due: List<PartUse> = parts.filter { it.status == ServiceStatus.WAKTUNYA }
}

class BikeRepository(rides: RideDao, private val dao: ServiceDao, private val settings: SettingsRepository) {
    val state: Flow<BikeState> = combine(rides.observeFinished(), dao.observeAll(), settings.settings) { finished, parts, s ->
        val km = finished.mapNotNull { ride -> ride.distanceKm?.let { RideKm(ride.startedAt, it) } }
        BikeState(
            odometerKm = Maintenance.odometer(km, s.odometerKm, s.odometerAt),
            hasReading = s.odometerKm != null,
            parts = parts.map { PartUse(it, Maintenance.kmSince(km, it.lastDoneAt)) },
            ridesWithoutKm = finished.size - km.size,
        )
    }

    suspend fun save(part: ServicePart) = dao.save(part)
    suspend fun delete(part: ServicePart) = dao.delete(part)

    suspend fun setOdometer(km: Double) =
        settings.update { it.copy(odometerKm = km, odometerAt = System.currentTimeMillis()) }
}
