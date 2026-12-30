package com.example.cachewidget

import android.app.NotificationChannel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Точка на иконке приложения через уведомление.
 * Показывается, когда суммарный кэш установленных приложений превышает порог,
 * снимается после очистки.
 */
object BadgeHelper {

    private const val CHANNEL_ID = "cache_badge"
    private const val NOTIFICATION_ID = 1001
    private const val THRESHOLD_BYTES = 100L * 1024 * 1024 // 100 МБ

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // Точка на иконке рисуется лаунчером, баннер и звук не нужны
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Заполнен кэш",
            NotificationManagerCompat.IMPORTANCE_MIN
        ).apply {
            description = "Показывает точку на иконке, когда кэш превысил порог"
            setShowBadge(true)
            enableLights(false)
            enableVibration(false)
        }
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    /** Вызывается после каждого сканирования с суммарным кэшем в байтах */
    fun update(context: Context, totalCacheBytes: Long) {
        val nm = NotificationManagerCompat.from(context)
        ensureChannel(context)

        if (totalCacheBytes >= THRESHOLD_BYTES) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Кэш заполнен")
                .setContentText("Кэш превышает 100 МБ — пора почистить")
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setSilent(true)
                .setAutoCancel(true) // тапнул пользователь — точка исчезла
                .setContentIntent(pi)
                .build()
            nm.notify(NOTIFICATION_ID, notification)
        } else {
            nm.cancel(NOTIFICATION_ID) // почистили — точка снята
        }
    }
}
