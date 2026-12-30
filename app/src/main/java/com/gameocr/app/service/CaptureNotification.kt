package com.gameocr.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.gameocr.app.R
import com.gameocr.app.data.appString
import com.gameocr.app.ui.MainActivity

internal object CaptureNotification {
    const val CHANNEL_ID = "game_ocr_capture"
    const val NOTIF_ID = 0x0C42

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = nm.getNotificationChannel(CHANNEL_ID) ?: NotificationChannel(
            CHANNEL_ID,
            context.appString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
        }
        channel.name = context.appString(R.string.notif_channel_name)
        channel.description = context.appString(R.string.notif_channel_desc)
        nm.createNotificationChannel(channel)
    }

    fun build(context: Context): Notification {
        ensureChannel(context)
        val openMain = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle(context.appString(R.string.notif_title))
            .setContentText(context.appString(R.string.notif_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openMain)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
