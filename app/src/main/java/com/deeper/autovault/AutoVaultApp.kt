package com.deeper.autovault

import android.app.Application
import androidx.work.Configuration
import com.deeper.autovault.capture.Notifier
import com.deeper.autovault.capture.Scheduler
import com.deeper.autovault.capture.WatchService
import com.deeper.autovault.data.Settings
import com.deeper.autovault.data.VaultKeyGuard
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
            VaultKeyGuard.check(this@AutoVaultApp)
            if (Settings(this@AutoVaultApp).isEnabled()) Scheduler.arm(this@AutoVaultApp)
        }
    }
}
