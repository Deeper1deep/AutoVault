package com.deeper.autovault.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.deeper.autovault.R
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.data.Settings
import com.deeper.autovault.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Keeps the process alive so new photos and videos are copied as they appear. It runs as
 * `specialUse` on Android 14+, because `dataSync` is cut off after six hours a day and may
 * not start at boot from Android 15, and as `dataSync` on older versions.
 */
class WatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private var worker: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            changes.trySend(Unit)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (worker == null) {
            registerObservers()
            worker = scope.launch { watch() }
        }
        changes.trySend(Unit)
        return START_STICKY
    }

    private suspend fun watch() {
        var retryAfter: Long? = null
        while (true) {
            // Sleeps until something changes, or until a file that was not ready is due.
            val wait = retryAfter
            if (wait == null) changes.receive() else withTimeoutOrNull(wait) { changes.receive() }
            delay(1_000)
            val settings = Settings(applicationContext)
            if (!WatchController.shouldRun(applicationContext, settings)) {
                stopSelf()
                return
            }
            retryAfter = if (copyWithWakeLock()) {
                minOf((retryAfter ?: 5_000) * 2, 60_000)
            } else {
                null
            }
        }
    }

    /** Returns true if some file was not ready yet. */
    private suspend fun copyWithWakeLock(): Boolean {
        val lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "autovault:copy")
        lock.acquire(10 * 60 * 1000L)
        return try {
            CaptureEngine.runPass(applicationContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Includes access being revoked in the middle of a pass.
            Log.w(TAG, "Watch pass failed", e)
            false
        } finally {
            if (lock.isHeld) lock.release()
        }
    }

    private fun registerObservers() {
        MediaKind.entries.forEach {
            try {
                contentResolver.registerContentObserver(MediaStoreSource.collection(it), true, observer)
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot watch ${it.name}", e)
            }
        }
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        }
        startForeground(NOTIFICATION_ID, notification(), type)
        true
    } catch (e: IllegalStateException) {
        // ForegroundServiceStartNotAllowedException on Android 12+.
        Log.w(TAG, "Foreground start not allowed now", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "Foreground start refused", e)
        false
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(getString(R.string.service_running))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    /** Only relevant if a future Android version puts a time limit on this type. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(observer)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AutoVault"
        private const val CHANNEL = "watch_service"
        private const val NOTIFICATION_ID = 1

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL,
                context.getString(R.string.service_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
