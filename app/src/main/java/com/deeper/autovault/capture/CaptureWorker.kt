package com.deeper.autovault.capture

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.deeper.autovault.data.Settings

/** Safety net for anything the content trigger missed. */
class CaptureWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (Settings(applicationContext).isEnabled()) {
            Scheduler.ensureTrigger(applicationContext)
            // Brings the watcher back if the system stopped it (allowed when exempt).
            WatchController.sync(applicationContext)
            CaptureEngine.runPass(applicationContext)
        }
        return Result.success()
    }
}
