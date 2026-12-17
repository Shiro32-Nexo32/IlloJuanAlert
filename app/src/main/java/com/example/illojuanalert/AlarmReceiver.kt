package com.example.illojuanalert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Log.d("IlloJuanAlert", "Alarma programada recibida. Lanzando nuclear...")
        
        val i = Intent(context, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        i.putExtra("stream_title", "⏰ ALARMA PROGRAMADA") // Título especial
        context.startActivity(i)
    }
}