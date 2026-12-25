package com.ululazq.gowescompanion.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.ululazq.gowescompanion.container
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Supaya putusan di widget sudah siap saat subuh, tanpa membuka app dulu. */
class ForecastJob : JobService() {
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = container.receiverScope.launch {
            val ok = container.autoConditions.refresh()
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return true
    }
}

class ForecastScheduler(private val context: Context) {
    private val scheduler = context.getSystemService(JobScheduler::class.java)

    fun schedule() {
        // Menjadwalkan ulang akan mengulang hitungan 3 jamnya dari nol
        if (scheduler.getPendingJob(JOB_ID) != null) return
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, ForecastJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build(),
        )
    }

    fun cancel() = scheduler.cancel(JOB_ID)

    private companion object {
        const val JOB_ID = 1
        const val PERIOD_MS = 3 * 3_600_000L
    }
}
