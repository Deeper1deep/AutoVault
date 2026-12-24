package com.deeper.autovault.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.deeper.autovault.R
import com.deeper.autovault.data.MediaKind
import com.deeper.autovault.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One short silent notification per saved copy. */
object Notifier {
    private const val CHANNEL = "saved_copies"
    private const val TAG = "copy"
    private const val LIFETIME_MS = 5_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.channel_description)
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun notifySaved(context: Context, itemId: Long, kind: MediaKind, fileName: String) {
        if (!MediaAccess.canNotify(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (kind == MediaKind.IMAGE) R.string.notify_photo else R.string.notify_video
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_vault)
            .setContentTitle(context.getString(title))
            .setContentText(fileName)
            .setContentIntent(open)
            .setAutoCancel(true)
            // The system removes it even if our process is gone before the coroutine fires.
            .setTimeoutAfter(LIFETIME_MS)
            .build()
        val id = itemId.toInt()
        manager.notify(TAG, id, notification)
        scope.launch {
            delay(LIFETIME_MS)
            manager.cancel(TAG, id)
        }
    }
}
