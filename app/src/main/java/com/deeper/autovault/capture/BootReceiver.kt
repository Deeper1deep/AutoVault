package com.deeper.autovault.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.deeper.autovault.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Re-arms watching after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (Settings(app).isEnabled()) Scheduler.arm(app)
                // Boot and update broadcasts are among the moments Android allows this.
                WatchController.sync(app)
            } finally {
                pending.finish()
            }
        }
    }
}
