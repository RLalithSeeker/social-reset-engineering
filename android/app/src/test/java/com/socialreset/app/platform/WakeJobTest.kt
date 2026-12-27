package com.socialreset.app.platform

import android.app.job.JobScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class WakeJobTest {
    @Test
    fun `there is one job, it comes back and outlives a reboot`() {
        val context = RuntimeEnvironment.getApplication()
        repeat(3) { WakeJob.schedule(context) }
        val job = context.getSystemService(JobScheduler::class.java).allPendingJobs.single()
        assertTrue(job.isPeriodic && job.isPersisted)
        assertEquals(15 * 60_000L, job.intervalMillis)
    }
}
