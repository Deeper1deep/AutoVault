package com.deeper.autovault

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import com.deeper.autovault.capture.Notifier
import com.deeper.autovault.capture.Scheduler
import com.deeper.autovault.capture.WatchService
import com.deeper.autovault.data.Settings
import com.deeper.autovault.capture.CaptureEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AutoVaultApp : Application(), Configuration.Provider {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setJobSchedulerJobIdRange(0, 100_000)
            .build()

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannel(this)
        WatchService.createChannel(this)
        scope.launch {
            // Checks the key, then finishes or clears anything a crash left behind.
            runCatching { CaptureEngine.reconcile(this@AutoVaultApp) }
                .onFailure { Log.w("AutoVault", "Reconcile failed", it) }
            if (Settings(this@AutoVaultApp).isEnabled()) Scheduler.arm(this@AutoVaultApp)
        }
    }
}
