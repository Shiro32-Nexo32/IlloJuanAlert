package com.example.illojuanalert

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

class StatusWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // Al añadir el widget, lo ponemos en estado OFF por defecto (Rojo)
        // ya que no sabemos el estado hasta que llegue una notificación.
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId, false)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        
        // Escuchar actualización desde EspiaNotificaciones
        if (intent.action == "com.example.illojuanalert.UPDATE_WIDGET") {
            val isLive = intent.getBooleanExtra("is_live", false)
            
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val thisWidget = ComponentName(context, StatusWidget::class.java)
            val allWidgetIds = appWidgetManager.getAppWidgetIds(thisWidget)
            
            for (widgetId in allWidgetIds) {
                updateAppWidget(context, appWidgetManager, widgetId, isLive)
            }
        }
    }

    companion object {
        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, isLive: Boolean) {
            val views = RemoteViews(context.packageName, R.layout.widget_layout)
            
            if (isLive) {
                // VERDE: IlloJuan en directo
                views.setInt(R.id.widget_container, "setBackgroundResource", R.drawable.widget_bg_green)
                views.setTextViewText(R.id.widget_text, "ON")
            } else {
                // ROJO: Offline o Cine
                views.setInt(R.id.widget_container, "setBackgroundResource", R.drawable.widget_bg_red)
                views.setTextViewText(R.id.widget_text, "OFF")
            }

            // Intent para abrir el canal
            val twitchUrl = "https://www.twitch.tv/illojuan"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(twitchUrl))
            // Flags importantes para abrir desde fuera
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            
            val pendingIntent = PendingIntent.getActivity(
                context, 
                0, 
                intent, 
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            
            // Asignar el click a todo el contenedor
            views.setOnClickPendingIntent(R.id.widget_container, pendingIntent)

            // Actualizar el widget
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}