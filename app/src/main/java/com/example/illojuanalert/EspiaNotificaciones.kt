package com.example.illojuanalert

import android.app.Notification
import android.graphics.BitmapFactory
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat

class EspiaNotificaciones : NotificationListenerService() {

    companion object {
        private const val TAG = "IlloJuanAlert"
    }

    override fun onListenerConnected() {
        Log.d(TAG, "Servicio de Notificaciones conectado. Lanzando modo Vigilante.")
        AlarmTriggerHelper.ensureNotificationChannels(this)

        val largeIcon = BitmapFactory.decodeResource(resources, R.drawable.logo)
        val notification = NotificationCompat.Builder(this, AlarmTriggerHelper.VIGILANTE_CHANNEL_ID)
            .setContentTitle("Vigilante de IlloJuan Activo")
            .setContentText("Escuchando alertas de Twitch y Nube 24/7...")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setLargeIcon(largeIcon)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()

        startForeground(1, notification)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn?.let { notification ->
            val packageName = notification.packageName
            val extras = notification.notification.extras
            val titleRaw = extras.getString(Notification.EXTRA_TITLE) ?: ""
            val textRaw = extras.getString(Notification.EXTRA_TEXT) ?: ""

            val title = titleRaw.lowercase()
            val text = textRaw.lowercase()

            if (packageName == "tv.twitch.android.app") {
                if (text.contains("mensaje") || text.contains("te ha enviado") || text.contains("whisper")) {
                    return
                }

                val esDirecto = text.contains("directo") || text.contains("live") ||
                    title.contains("directo") || title.contains("live")
                if (!esDirecto) return

                if (title.contains("cineillojuan") || text.contains("cineillojuan")) {
                    Log.d(TAG, "Detectado CINE ILLOJUAN -> Widget ROJO")
                    AlarmTriggerHelper.updateWidgetColor(this, false)
                    return
                }

                if (title.contains("illojuan") || text.contains("illojuan")) {
                    Log.d(TAG, "Detectado ILLOJUAN -> Widget VERDE y ALARMA")
                    AlarmTriggerHelper.updateWidgetColor(this, true)
                    if (AlarmTriggerHelper.isDentroDeHorarioGuardia(this)) {
                        AlarmTriggerHelper.triggerNuclearAlarm(this, titleRaw)
                    } else {
                        Log.d(TAG, "Alarma silenciada por Horario de Guardia.")
                    }
                }
            }
        }
    }

    override fun onListenerDisconnected() {}

    override fun onDestroy() {
        stopForeground(true)
    }
}
