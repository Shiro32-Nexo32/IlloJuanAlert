package com.example.illojuanalert

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receptor de mensajes Push (FCM) de alta prioridad.
 * Despierta el dispositivo incluso con la app cerrada y lanza la alarma nuclear.
 */
class IlloJuanMessagingService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "IlloJuanFCM"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Nuevo token FCM recibido")
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val event = data["event"] ?: ""
        val streamTitle = data["stream_title"] ?: "¡IlloJuan abrió directo!"

        Log.d(TAG, "FCM recibido: event=$event, title=$streamTitle")

        when (event) {
            "stream_offline" -> {
                AlarmTriggerHelper.updateWidgetColor(this, false)
            }
            "stream_online", "" -> {
                AlarmTriggerHelper.updateWidgetColor(this, true)
                if (AlarmTriggerHelper.isDentroDeHorarioGuardia(this)) {
                    AlarmTriggerHelper.triggerNuclearAlarm(this, streamTitle)
                } else {
                    Log.d(TAG, "Alarma FCM silenciada por Horario de Guardia.")
                }
            }
        }
    }
}
