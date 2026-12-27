package com.socialreset.app.platform

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.TimeUnit

/**
 * Starts our process every quarter of an hour, and that is all it does. When the process fails to start in the crowd after a
 * reboot, or a phone maker's battery saver ends it, Android leaves the accessibility service unconnected. It connects it as
 * soon as the process is there again.
 */
class WakeJob : JobService() {
    override fun onStartJob(params: JobParameters) = false
    override fun onStopJob(params: JobParameters) = false

    companion object {
        const val ID = 1

        /** Kept over a reboot. Scheduled once only: doing it again would start the quarter anew. */
        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(ID) != null) return
            jobs.schedule(
                JobInfo.Builder(ID, ComponentName(context, WakeJob::class.java))
                    .setPeriodic(TimeUnit.MINUTES.toMillis(15))
                    .setPersisted(true)
                    .build()
            )
        }
    }
}
