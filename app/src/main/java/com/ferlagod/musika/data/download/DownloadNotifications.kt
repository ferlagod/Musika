package com.ferlagod.musika.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.ferlagod.musika.MainActivity
import com.ferlagod.musika.R

/** Notificación de progreso de cada descarga. */
object DownloadNotifications {
    const val CHANNEL = "downloads"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.downloads_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    fun notificationId(taskId: String): Int = 10_000 + (taskId.hashCode() and 0x7fff)

    fun progress(context: Context, title: String, text: String, percent: Int?, cancelIntent: PendingIntent?) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openApp(context))
            .setProgress(100, percent ?: 0, percent == null)
            .apply { if (cancelIntent != null) addAction(0, context.getString(R.string.action_cancel), cancelIntent) }
            .build()

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
