package com.example.illojuanalert

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

class DashboardActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    
    // UI Elements
    private lateinit var etStartHour: EditText
    private lateinit var etEndHour: EditText
    private lateinit var layoutPermissions: LinearLayout
    private lateinit var layoutHorario: LinearLayout
    
    // Alarm Elements
    private lateinit var layoutAlarm: LinearLayout
    private lateinit var etAlarmHour: EditText
    private lateinit var etAlarmMinute: EditText
    private lateinit var tvAlarmStatus: TextView
    private lateinit var btnToggleAlarm: Button
    
    // Botones Permisos
    private lateinit var btnPermisoNotis: Button
    private lateinit var btnPermisoPostNotis: Button
    private lateinit var btnPermisoOverlay: Button
    private lateinit var btnPermisoBateria: Button
    private lateinit var btnPermisoUnused: Button
    private lateinit var btnPermisoLinks: Button
    
    // Links Instrucciones
    private lateinit var btnLinkIllojuan: Button
    private lateinit var btnLinkCine: Button
    
    // Switches y Seekbar
    private lateinit var switchSound: Switch
    private lateinit var switchVibration: Switch
    private lateinit var switchFlash: Switch
    private lateinit var seekBarVolume: SeekBar
    private lateinit var tvVolumeLabel: TextView
    private lateinit var btnToggleHorario: Button

    // Personalizar (MP3, Vídeos, Twitch)
    private lateinit var layoutCustom: LinearLayout
    private lateinit var btnToggleCustom: Button
    private lateinit var etTwitchUrl: EditText
    private lateinit var tvCustomAudioStatus: TextView
    private lateinit var tvCustomVideosStatus: TextView

    private val pickAudioLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val outFile = java.io.File(filesDir, "custom_audio.mp3")
                contentResolver.openInputStream(uri)?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                tvCustomAudioStatus.text = "Canción ruleta: Personalizada (MP3)"
                Toast.makeText(this, "Canción MP3 guardada", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Error al copiar MP3", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val pickVideosLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (!uris.isNullOrEmpty()) {
            try {
                val customDir = java.io.File(filesDir, "custom_clips")
                customDir.deleteRecursively()
                customDir.mkdirs()
                var count = 0
                uris.forEachIndexed { idx, uri ->
                    val outFile = java.io.File(customDir, "custom_${idx + 1}.mp4")
                    contentResolver.openInputStream(uri)?.use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    count++
                }
                tvCustomVideosStatus.text = "Vídeos ruleta: $count personalizados"
                Toast.makeText(this, "$count vídeos guardados en la ruleta", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Error al copiar vídeos", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        prefs = getSharedPreferences("IlloJuanConfigs", Context.MODE_PRIVATE)
        
        // Find Views
        etStartHour = findViewById(R.id.etStartHour)
        etEndHour = findViewById(R.id.etEndHour)
        layoutPermissions = findViewById(R.id.layoutPermissions)
        layoutHorario = findViewById(R.id.layoutHorario)
        
        // Alarm Views
        layoutAlarm = findViewById(R.id.layoutAlarm)
        etAlarmHour = findViewById(R.id.etAlarmHour)
        etAlarmMinute = findViewById(R.id.etAlarmMinute)
        tvAlarmStatus = findViewById(R.id.tvAlarmStatus)
        btnToggleAlarm = findViewById(R.id.btnToggleAlarm)
        
        btnPermisoNotis = findViewById(R.id.btnPermisoNotis)
        btnPermisoPostNotis = findViewById(R.id.btnPermisoPostNotis)
        btnPermisoOverlay = findViewById(R.id.btnPermisoOverlay)
        btnPermisoBateria = findViewById(R.id.btnPermisoBateria)
        btnPermisoUnused = findViewById(R.id.btnPermisoUnused)
        btnPermisoLinks = findViewById(R.id.btnPermisoLinks)
        
        btnLinkIllojuan = findViewById(R.id.btnLinkIllojuan)
        btnLinkCine = findViewById(R.id.btnLinkCine)
        
        switchSound = findViewById(R.id.switchSound)
        switchVibration = findViewById(R.id.switchVibration)
        switchFlash = findViewById(R.id.switchFlash)
        seekBarVolume = findViewById(R.id.seekBarVolume)
        tvVolumeLabel = findViewById(R.id.tvVolumeLabel)
        btnToggleHorario = findViewById(R.id.btnToggleHorario)

        layoutCustom = findViewById(R.id.layoutCustom)
        btnToggleCustom = findViewById(R.id.btnToggleCustom)
        etTwitchUrl = findViewById(R.id.etTwitchUrl)
        tvCustomAudioStatus = findViewById(R.id.tvCustomAudioStatus)
        tvCustomVideosStatus = findViewById(R.id.tvCustomVideosStatus)

        // Cargar datos
        loadSavedData()
        
        // Listeners UI
        setupPermissionButtons()
        setupSwitchesAndSeekBar()
        
        findViewById<Button>(R.id.btnSaveHorario).setOnClickListener {
            saveHorario()
            layoutHorario.visibility = View.GONE 
            Toast.makeText(this, "Horario guardado y ocultado", Toast.LENGTH_SHORT).show()
        }
        
        btnToggleHorario.setOnClickListener {
            if (layoutHorario.visibility == View.VISIBLE) {
                layoutHorario.visibility = View.GONE
            } else {
                layoutHorario.visibility = View.VISIBLE
            }
        }
        
        // Listener Despertador Plegable
        btnToggleAlarm.setOnClickListener {
            if (layoutAlarm.visibility == View.VISIBLE) {
                layoutAlarm.visibility = View.GONE
            } else {
                layoutAlarm.visibility = View.VISIBLE
            }
        }
        
        val btnTest = findViewById<Button>(R.id.btnTestAlarma)
        btnTest?.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }
        
        // Listeners Alarma Programada
        findViewById<Button>(R.id.btnSetAlarm).setOnClickListener {
            setDailyAlarm()
            layoutAlarm.visibility = View.GONE
        }
        
        findViewById<Button>(R.id.btnCancelAlarm).setOnClickListener {
            cancelDailyAlarm()
            layoutAlarm.visibility = View.GONE
        }
        
        // Listeners Links Twitch
        btnLinkIllojuan.setOnClickListener {
            val url = prefs.getString("custom_twitch_url", "https://www.twitch.tv/illojuan")
                ?.takeIf { it.isNotBlank() } ?: "https://www.twitch.tv/illojuan"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
        btnLinkCine.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.twitch.tv/cineillojuan")))
        }

        // Personalizar App (MP3, Vídeos, Twitch)
        btnToggleCustom.setOnClickListener {
            layoutCustom.visibility = if (layoutCustom.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        findViewById<Button>(R.id.btnSaveTwitchUrl).setOnClickListener {
            val url = etTwitchUrl.text.toString().trim()
            if (url.startsWith("http://") || url.startsWith("https://")) {
                prefs.edit().putString("custom_twitch_url", url).apply()
                Toast.makeText(this, "Enlace de Twitch guardado", Toast.LENGTH_SHORT).show()
            } else if (url.isEmpty()) {
                prefs.edit().remove("custom_twitch_url").apply()
                Toast.makeText(this, "Enlace restaurado a IlloJuan", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Usa un enlace válido (https://...)", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.btnPickAudio).setOnClickListener {
            pickAudioLauncher.launch(arrayOf("audio/*"))
        }
        findViewById<Button>(R.id.btnResetAudio).setOnClickListener {
            java.io.File(filesDir, "custom_audio.mp3").delete()
            tvCustomAudioStatus.text = "Canción ruleta: Original"
            Toast.makeText(this, "Canción restaurada", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnPickVideos).setOnClickListener {
            pickVideosLauncher.launch(arrayOf("video/mp4", "video/*"))
        }
        findViewById<Button>(R.id.btnResetVideos).setOnClickListener {
            java.io.File(filesDir, "custom_clips").deleteRecursively()
            tvCustomVideosStatus.text = "Vídeos ruleta: Originales"
            Toast.makeText(this, "Vídeos restaurados", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        checkPermissionsStatus()
    }

    private fun loadSavedData() {
        // YA NO CARGAMOS LA URI DEL VÍDEO
        
        val startHour = prefs.getInt("start_hour", -1)
        val endHour = prefs.getInt("end_hour", -1)
        if (startHour != -1) etStartHour.setText(startHour.toString())
        if (endHour != -1) etEndHour.setText(endHour.toString())
        
        // Cargar efectos
        switchSound.isChecked = prefs.getBoolean("enable_sound", true)
        switchVibration.isChecked = prefs.getBoolean("enable_vibration", true)
        switchFlash.isChecked = prefs.getBoolean("enable_flash", true)
        
        // Cargar volumen
        val savedVolume = prefs.getInt("target_volume", 75)
        seekBarVolume.progress = savedVolume
        tvVolumeLabel.text = "Nivel de Volumen: $savedVolume%"
        
        // Cargar Alarma Programada
        val alarmH = prefs.getInt("alarm_hour", -1)
        val alarmM = prefs.getInt("alarm_minute", -1)
        if (alarmH != -1) {
            tvAlarmStatus.text = String.format("Estado: ACTIVA a las %02d:%02d", alarmH, alarmM)
            etAlarmHour.setText(alarmH.toString())
            etAlarmMinute.setText(alarmM.toString())
        } else {
            tvAlarmStatus.text = "Estado: Desactivado"
        }

        // Cargar personalización
        etTwitchUrl.setText(prefs.getString("custom_twitch_url", "https://www.twitch.tv/illojuan"))
        val hasCustomAudio = java.io.File(filesDir, "custom_audio.mp3").exists()
        tvCustomAudioStatus.text = if (hasCustomAudio) "Canción ruleta: Personalizada (MP3)" else "Canción ruleta: Original"
        val customClipsCount = java.io.File(filesDir, "custom_clips").listFiles()?.size ?: 0
        tvCustomVideosStatus.text = if (customClipsCount > 0) "Vídeos ruleta: $customClipsCount personalizados" else "Vídeos ruleta: Originales"
    }

    private fun setDailyAlarm() {
        val hour = etAlarmHour.text.toString().toIntOrNull()
        val minute = etAlarmMinute.text.toString().toIntOrNull()
        
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            Toast.makeText(this, "Hora inválida", Toast.LENGTH_SHORT).show()
            return
        }
        
        // Permiso de alarmas exactas (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                startActivity(intent)
                Toast.makeText(this, "Permite 'Alarmas y recordatorios' y vuelve a intentarlo", Toast.LENGTH_LONG).show()
                return
            }
        }

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            
            // Si la hora ya pasó hoy, programar para mañana
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        
        val intent = Intent(this, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        
        try {
            val alarmInfo = AlarmManager.AlarmClockInfo(calendar.timeInMillis, pendingIntent)
            alarmManager.setAlarmClock(alarmInfo, pendingIntent)
            
            // Guardar preferencia
            prefs.edit().putInt("alarm_hour", hour).putInt("alarm_minute", minute).apply()
            tvAlarmStatus.text = String.format("Estado: ACTIVA a las %02d:%02d", hour, minute)
            Toast.makeText(this, "Despertador programado (Modo Prioridad)", Toast.LENGTH_SHORT).show()
            
        } catch (e: SecurityException) {
            Toast.makeText(this, "Error de permisos de alarma", Toast.LENGTH_SHORT).show()
        }
    }
    
    private fun cancelDailyAlarm() {
        val intent = Intent(this, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent, 
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(pendingIntent)
        
        prefs.edit().remove("alarm_hour").remove("alarm_minute").apply()
        tvAlarmStatus.text = "Estado: Desactivado"
        Toast.makeText(this, "Despertador cancelado", Toast.LENGTH_SHORT).show()
    }

    private fun setupSwitchesAndSeekBar() {
        switchSound.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("enable_sound", isChecked).apply()
        }
        switchVibration.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("enable_vibration", isChecked).apply()
        }
        switchFlash.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("enable_flash", isChecked).apply()
        }
        
        seekBarVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tvVolumeLabel.text = "Nivel de Volumen: $progress%"
                prefs.edit().putInt("target_volume", progress).apply()
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }
    
    private fun saveHorario() {
        try {
            val start = etStartHour.text.toString().toIntOrNull()
            val end = etEndHour.text.toString().toIntOrNull()
            
            if (start != null && end != null && start in 0..23 && end in 0..23) {
                prefs.edit().putInt("start_hour", start).putInt("end_hour", end).apply()
            } else {
                prefs.edit().remove("start_hour").remove("end_hour").apply()
            }
        } catch (e: Exception) { }
    }

    private fun setupPermissionButtons() {
        btnPermisoNotis.setOnClickListener { 
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")) 
        }
        
        btnPermisoPostNotis.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                startActivity(intent)
            }
        }

        btnPermisoOverlay.setOnClickListener { 
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) 
            }
        }
        
        btnPermisoBateria.setOnClickListener { 
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                intent.data = Uri.parse("package:$packageName")
                try { startActivity(intent) } catch (e: Exception) {}
            }
        }
        
        btnPermisoUnused.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
                Toast.makeText(this, "Busca 'Pausar actividad si no se usa' y DESACTÍVALO", Toast.LENGTH_LONG).show()
            }
        }

        btnPermisoLinks.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val intent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
                Toast.makeText(this, "Añade 'www.twitch.tv' en vínculos admitidos", Toast.LENGTH_LONG).show()
            } else {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.parse("package:$packageName")
                startActivity(intent)
            }
        }
    }

    private fun checkPermissionsStatus() {
        // 1. Notificaciones
        val isNotiListenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
        btnPermisoNotis.visibility = if (isNotiListenerEnabled) View.GONE else View.VISIBLE

        // 2. Post Notis
        var isPostNotisEnabled = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isPostNotisEnabled = ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        }
        btnPermisoPostNotis.visibility = if (isPostNotisEnabled) View.GONE else View.VISIBLE

        // 3. Overlay
        var isOverlayEnabled = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            isOverlayEnabled = Settings.canDrawOverlays(this)
        }
        btnPermisoOverlay.visibility = if (isOverlayEnabled) View.GONE else View.VISIBLE
        
        // 4. Batería
        var isBatteryOptimized = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            isBatteryOptimized = !powerManager.isIgnoringBatteryOptimizations(packageName)
        }
        btnPermisoBateria.visibility = if (isBatteryOptimized) View.VISIBLE else View.GONE
        
        // 5. Permisos no usados
        var isUnusedRevokeBad = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!packageManager.isAutoRevokeWhitelisted()) {
                isUnusedRevokeBad = true
            }
        }
        btnPermisoUnused.visibility = if (isUnusedRevokeBad) View.VISIBLE else View.GONE

        // 6. Vínculos (No bloquea el semáforo rojo)
        btnPermisoLinks.visibility = View.VISIBLE 
        
        if (isNotiListenerEnabled && isPostNotisEnabled && isOverlayEnabled && !isBatteryOptimized && !isUnusedRevokeBad) {
            layoutPermissions.visibility = View.GONE
        } else {
            layoutPermissions.visibility = View.VISIBLE
        }
    }
}