package com.ululazq.gowescompanion

import android.app.Application
import android.content.Context
import com.ululazq.gowescompanion.data.AppDatabase
import com.ululazq.gowescompanion.data.ChecklistRepository
import com.ululazq.gowescompanion.data.ManualConditionsRepository
import com.ululazq.gowescompanion.data.SettingsRepository
import com.ululazq.gowescompanion.ride.RideAlarm
import com.ululazq.gowescompanion.ride.RideController
import com.ululazq.gowescompanion.ride.RideNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val database = AppDatabase.create(context)

    /** Dipakai receiver notifikasi dan alarm, yang harus selesai walau tidak ada layar terbuka. */
    val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings = SettingsRepository(context)
    val checklist = ChecklistRepository(database.checklistDao())
    val conditions = ManualConditionsRepository(database.conditionsDao())
    val rides = database.rideDao()
    val notifier = RideNotifier(context)
    val rideController = RideController(context, rides, settings, conditions, notifier, RideAlarm(context))
}

class GowesApp : Application() {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        container.receiverScope.launch {
            container.notifier.createChannels(container.settings.settings.first().sound)
        }
    }
}

val Context.container: AppContainer get() = (applicationContext as GowesApp).container
