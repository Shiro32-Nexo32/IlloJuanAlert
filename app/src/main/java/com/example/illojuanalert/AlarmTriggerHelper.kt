package com.example.illojuanalert

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

/**
 * Helper compartido para disparar la alarma nuclear, comprobar el horario de guardia
 * y actualizar el widget desde tanto FCM como el listener de notificaciones.
 */
object AlarmTriggerHelper {
    private const val TAG = "IlloJuanAlert"
    const val ALARM_CHANNEL_ID = "ILLOJUAN_ALARM_CHANNEL"
    const val WATCH_CHANNEL_ID = "ILLOJUAN_WATCH_CHANNEL"
    const val VIGILANTE_CHANNEL_ID = "VIGILANTE_CHANNEL"
    private const val ACTION_UPDATE_WIDGET = "com.example.illojuanalert.UPDATE_WIDGET"
    private const val PREFS_NAME = "IlloJuanConfigs"
    private const val KEY_LAST_TRIGGER = "last_alarm_trigger_ms"
    private const val COOLDOWN_MS = 10 * 60 * 1000L

    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val alarmChannel = NotificationChannel(
                ALARM_CHANNEL_ID,
                "Canal de Alarma IlloJuan",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Canal para mostrar la alarma a pantalla completa."
                setBypassDnd(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val watchChannel = NotificationChannel(
                WATCH_CHANNEL_ID,
                "Avisos de Directo (Reloj)",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notificación estándar para que suene y vibre en el smartwatch."
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val vigilanteChannel = NotificationChannel(
                VIGILANTE_CHANNEL_ID,
                "Servicio Vigilante",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Notificación permanente para mantener el servicio activo."
            }

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(alarmChannel)
            nm.createNotificationChannel(watchChannel)
            nm.createNotificationChannel(vigilanteChannel)
        }
    }

    fun sendWatchNotification(context: Context, streamTitle: String) {
        ensureNotificationChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            putExtra("stream_title", streamTitle)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            2,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val largeIcon = BitmapFactory.decodeResource(context.resources, R.drawable.logo)
        val watchNotification = NotificationCompat.Builder(context, WATCH_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setLargeIcon(largeIcon)
            .setContentTitle("🔴 ¡IlloJuan en Directo!")
            .setContentText(streamTitle.ifBlank { "Abrió directo en Twitch" })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(12346, watchNotification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Error enviando notificación de reloj: ${e.message}")
        }
    }

    fun updateWidgetColor(context: Context, isLive: Boolean) {
        val intent = Intent(ACTION_UPDATE_WIDGET)
        intent.setPackage(context.packageName)
        intent.putExtra("is_live", isLive)
        context.sendBroadcast(intent)
    }

    fun isDentroDeHorarioGuardia(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val startHour = prefs.getInt("start_hour", -1)
        val endHour = prefs.getInt("end_hour", -1)

        if (startHour == -1 || endHour == -1) return true

        val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (startHour <= endHour) {
            currentHour in startHour..endHour
        } else {
            currentHour >= startHour || currentHour <= endHour
        }
    }

    fun triggerNuclearAlarm(context: Context, streamTitle: String, bypassCooldown: Boolean = false) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val lastTrigger = prefs.getLong(KEY_LAST_TRIGGER, 0L)
        if (!bypassCooldown && (now - lastTrigger) < COOLDOWN_MS) {
            Log.d(TAG, "Alarma omitida por cooldown reciente (ya disparada hace ${(now - lastTrigger) / 1000}s)")
            return
        }
        prefs.edit().putLong(KEY_LAST_TRIGGER, now).apply()

        ensureNotificationChannels(context)

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "IlloJuanAlert:LaunchWakeLock"
        )
        wakeLock.acquire(4000)

        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            putExtra("stream_title", streamTitle)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            0,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val largeIcon = BitmapFactory.decodeResource(context.resources, R.drawable.logo)
        val notificationBuilder = NotificationCompat.Builder(context, ALARM_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setLargeIcon(largeIcon)
            .setContentTitle("¡IlloJuan en Directo!")
            .setContentText(streamTitle.ifBlank { "Abrió directo en Twitch" })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        try {
            NotificationManagerCompat.from(context).notify(12345, notificationBuilder.build())
            sendWatchNotification(context, streamTitle)
            context.startActivity(fullScreenIntent)
        } catch (e: SecurityException) {
            Log.e(TAG, "Error lanzando alarma: ${e.message}")
        } finally {
            if (wakeLock.isHeld) wakeLock.release()
        }
    }
}
