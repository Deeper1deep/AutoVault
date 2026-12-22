package com.deeper.autovault.capture

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.deeper.autovault.data.MediaKind
import java.util.concurrent.TimeUnit

object Scheduler {
    /** WorkManager is limited to the range below this, see AutoVaultApp. */
    private const val TRIGGER_JOB_ID = 1_000_001
    private const val PERIODIC_WORK = "autovault_periodic"

    /** Arms both background paths. Safe to call repeatedly. */
    fun arm(context: Context) {
        ensureTrigger(context)
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CaptureWorker>(15, TimeUnit.MINUTES).build(),
        )
    }

    fun disarm(context: Context) {
        context.getSystemService(JobScheduler::class.java).cancel(TRIGGER_JOB_ID)
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK)
    }

    /** Leaves an existing job alone, so changes it has already collected are not dropped. */
    fun ensureTrigger(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(TRIGGER_JOB_ID) == null) scheduleTrigger(context)
    }

    /**
     * Content-URI jobs fire once and cannot use setPersisted (Android throws), so the job
     * re-schedules itself after every run and BootReceiver restores it after a reboot.
     */
    fun scheduleTrigger(context: Context) {
        val builder = JobInfo.Builder(TRIGGER_JOB_ID, ComponentName(context, MediaTriggerJobService::class.java))
        MediaKind.entries.forEach {
            builder.addTriggerContentUri(
                JobInfo.TriggerContentUri(
                    MediaStoreSource.collection(it),
                    JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS,
                ),
            )
        }
        builder.setTriggerContentUpdateDelay(1_000)
        builder.setTriggerContentMaxDelay(5_000)
        val result = context.getSystemService(JobScheduler::class.java).schedule(builder.build())
        if (result != JobScheduler.RESULT_SUCCESS) Log.w("AutoVault", "Could not schedule the media trigger")
    }
}
