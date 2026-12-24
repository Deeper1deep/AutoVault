package com.deeper.autovault.capture

import android.content.Context
import android.content.Intent
import android.util.Log
import com.deeper.autovault.data.Settings

object WatchController {
    suspend fun shouldRun(context: Context, settings: Settings): Boolean {
        if (!settings.isEnabled() || !settings.isKeepWatching()) return false
        val access = MediaAccess.level(context)
        return access == AccessLevel.FULL || access == AccessLevel.ONE_TYPE
    }

    /**
     * Starts or stops the watcher to match the settings. Android only allows starting it
     * from the visible app, after boot or an update, or when battery optimization is off.
     * From anywhere else this is a harmless no-op and the periodic worker still copies.
     */
    suspend fun sync(context: Context) {
        val app = context.applicationContext
        val intent = Intent(app, WatchService::class.java)
        if (!shouldRun(app, Settings(app))) {
            app.stopService(intent)
            return
        }
        try {
            app.startForegroundService(intent)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException on Android 12+.
            Log.w("AutoVault", "Cannot start watching from the background", e)
        } catch (e: SecurityException) {
            Log.w("AutoVault", "Cannot start watching", e)
        }
    }
}
