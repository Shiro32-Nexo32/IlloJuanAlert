package com.example.illojuanalert

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {
    
    private var vibrator: Vibrator? = null
    private var fallbackPlayer: MediaPlayer? = null
    private var masterAudioPlayer: MediaPlayer? = null 
    private var toneGenerator: ToneGenerator? = null 
    
    private var cameraManager: CameraManager? = null
    private var cameraId: String? = null
    private var isFlashOn = false
    
    private val mainHandler = Handler(Looper.getMainLooper())
    private var strobeRunnable: Runnable? = null
    private var volumeLockRunnable: Runnable? = null
    private var rouletteRunnable: Runnable? = null

    @Volatile
    private var isAlarmStopped = false

    private var targetVolumePercentage = 0.75
    private var isSoundEnabled = true
    private var isVibrationEnabled = true
    private var isFlashEnabled = true

    private val availableClips = mutableListOf<String>()
    private val playableClips = mutableListOf<Pair<String, Bitmap>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val prefs = getSharedPreferences("IlloJuanConfigs", Context.MODE_PRIVATE)
        val targetVolumeInt = prefs.getInt("target_volume", 75)
        targetVolumePercentage = targetVolumeInt / 100.0
        
        isSoundEnabled = prefs.getBoolean("enable_sound", true)
        isVibrationEnabled = prefs.getBoolean("enable_vibration", true)
        isFlashEnabled = prefs.getBoolean("enable_flash", true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } 
        
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
            WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        )

        setContentView(R.layout.activity_main)

        if (isVibrationEnabled) startVibration()
        if (isFlashEnabled) startStrobeLight()

        detectAvailableClips()
        prepareAndStartRoulette()

        val streamTitle = intent.getStringExtra("stream_title") ?: ""
        if (streamTitle.isNotEmpty()) {
            val tvStreamTitle = findViewById<TextView>(R.id.tvStreamTitle)
            tvStreamTitle.text = streamTitle
        }

        findViewById<Button>(R.id.btnSnooze)?.setOnClickListener {
            stopAllEffects()
            try {
                val alarmManager = getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
                val snoozeIntent = Intent(this, AlarmReceiver::class.java)
                val pendingIntent = android.app.PendingIntent.getBroadcast(
                    this,
                    999,
                    snoozeIntent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                val triggerTime = System.currentTimeMillis() + 10 * 60 * 1000L
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    alarmManager.set(android.app.AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    alarmManager.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }
                Toast.makeText(this, "Alarma pospuesta 10 minutos", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Alarma silenciada", Toast.LENGTH_SHORT).show()
            }
            finishAndRemoveTask()
        }

        findViewById<Button>(R.id.btnStop).setOnClickListener {
            stopAllEffects()
            try {
                val twitchUrl = prefs.getString("custom_twitch_url", "https://www.twitch.tv/illojuan")
                    ?.takeIf { it.isNotBlank() } ?: "https://www.twitch.tv/illojuan"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(twitchUrl))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (e: Exception) { }
            finishAndRemoveTask()
        }
    }

    private fun resolveClipUri(clipRef: String): Uri? {
        if (clipRef.startsWith("file:")) {
            val file = java.io.File(clipRef.removePrefix("file:"))
            return if (file.exists()) Uri.fromFile(file) else null
        }
        val resId = resources.getIdentifier(clipRef, "raw", packageName)
        return if (resId != 0) Uri.parse("android.resource://$packageName/$resId") else null
    }

    private fun detectAvailableClips() {
        val customDir = java.io.File(filesDir, "custom_clips")
        val customFiles = customDir.listFiles { f -> f.isFile && f.name.endsWith(".mp4", ignoreCase = true) }
        if (!customFiles.isNullOrEmpty()) {
            customFiles.forEach { availableClips.add("file:${it.absolutePath}") }
            return
        }
        if (resources.getIdentifier("karud", "raw", packageName) != 0) availableClips.add("karud")
        if (resources.getIdentifier("clip", "raw", packageName) != 0) availableClips.add("clip")
        for (i in 1..20) {
            val name = "clip$i"
            if (resources.getIdentifier(name, "raw", packageName) != 0) {
                availableClips.add(name)
            }
        }
        if (availableClips.isEmpty()) availableClips.add("karud")
    }

    private fun prepareAndStartRoulette() {
        val layoutRoulette = findViewById<LinearLayout>(R.id.layoutRoulette)
        val tvRouletteResult = findViewById<TextView>(R.id.tvRouletteResult)
        
        layoutRoulette.visibility = View.VISIBLE
        layoutRoulette.alpha = 0f
        layoutRoulette.scaleX = 0.85f
        layoutRoulette.scaleY = 0.85f
        layoutRoulette.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(320)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.1f))
            .start()
        tvRouletteResult.text = "CARGANDO MEMES..."

        Thread {
            try {
                val retriever = MediaMetadataRetriever()
                for (clipRef in availableClips) {
                    if (isAlarmStopped) break
                    val uri = resolveClipUri(clipRef)
                    if (uri != null) {
                        retriever.setDataSource(this, uri)
                        val bmp = retriever.frameAtTime
                        if (bmp != null) {
                            playableClips.add(Pair(clipRef, bmp))
                        }
                    }
                }
                retriever.release()
            } catch (e: Exception) {
                e.printStackTrace()
            }

            runOnUiThread {
                if (!isAlarmStopped) startSpinning()
            }
        }.start()
    }

    private fun startSpinning() {
        val imageRoulette = findViewById<ImageView>(R.id.imageRoulette)
        val tvRouletteResult = findViewById<TextView>(R.id.tvRouletteResult)
        
        if (playableClips.isEmpty()) {
            findViewById<LinearLayout>(R.id.layoutRoulette).visibility = View.GONE
            startRealAlarm(availableClips.random())
            return
        }

        playableClips.shuffle()

        if (isSoundEnabled) {
            val customAudio = java.io.File(filesDir, "custom_audio.mp3")
            val audioUri = if (customAudio.exists()) {
                Uri.fromFile(customAudio)
            } else {
                val audioResId = resources.getIdentifier("audio", "raw", packageName)
                if (audioResId != 0) Uri.parse("android.resource://$packageName/$audioResId") else null
            }
            if (audioUri != null) {
                try {
                    masterAudioPlayer = MediaPlayer().apply {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_ALARM)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                    .build()
                            )
                        }
                        setDataSource(this@MainActivity, audioUri)
                        prepare()
                        setVolume(0.4f, 0.4f)
                        isLooping = true
                        start()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            try {
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        tvRouletteResult.text = "GIRANDO..."
        
        var currentIndex = 0
        var currentDelay = 80L 
        var spinsLeft = (70..100).random() 

        rouletteRunnable = object : Runnable {
            override fun run() {
                if (isAlarmStopped) return
                if (spinsLeft > 0) {
                    imageRoulette.setImageBitmap(playableClips[currentIndex % playableClips.size].second)
                    imageRoulette.animate().cancel()
                    imageRoulette.translationY = -90f
                    imageRoulette.alpha = 0.75f
                    val animDur = (currentDelay * 0.8f).toLong().coerceIn(45L, 220L)
                    imageRoulette.animate()
                        .translationY(0f)
                        .alpha(1f)
                        .setDuration(animDur)
                        .setInterpolator(android.view.animation.DecelerateInterpolator())
                        .start()

                    if (isSoundEnabled) {
                        val tone = if (spinsLeft % 2 == 0) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_ACK
                        toneGenerator?.startTone(tone, 55)
                    }

                    currentIndex++
                    spinsLeft--

                    if (spinsLeft < 24) currentDelay += 7L
                    if (spinsLeft < 10) currentDelay += 28L

                    mainHandler.postDelayed(this, currentDelay)
                } else {
                    val winnerIndex = (currentIndex - 1 + playableClips.size) % playableClips.size
                    val winnerName = playableClips[winnerIndex].first
                    tvRouletteResult.text = "¡ELEGIDO!"
                    if (isSoundEnabled) {
                        toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
                    }

                    val layoutRoulette = findViewById<LinearLayout>(R.id.layoutRoulette)
                    imageRoulette.animate()
                        .scaleX(1.08f)
                        .scaleY(1.08f)
                        .setDuration(180)
                        .withEndAction {
                            layoutRoulette.animate()
                                .alpha(0f)
                                .scaleX(0.92f)
                                .scaleY(0.92f)
                                .setStartDelay(320)
                                .setDuration(260)
                                .withEndAction {
                                    if (isAlarmStopped) return@withEndAction
                                    layoutRoulette.visibility = View.GONE
                                    stopMasterAudio()
                                    toneGenerator?.release()
                                    toneGenerator = null
                                    startRealAlarm(winnerName)
                                }
                                .start()
                        }
                        .start()
                }
            }
        }
        mainHandler.post(rouletteRunnable!!)
    }

    private fun startRealAlarm(selectedClipName: String) {
        if (isAlarmStopped) return
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (isSoundEnabled) {
            setupAudioFocus(audioManager)
            try {
                val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                val exactTargetVolume = (maxVolume * targetVolumePercentage).roundToInt().coerceAtLeast(1)
                audioManager.setStreamVolume(AudioManager.STREAM_ALARM, exactTargetVolume, 0)
            } catch (e: Exception) {}
            startVolumeLock(audioManager)
        }

        val videoView = findViewById<VideoView>(R.id.videoView)
        videoView.visibility = View.VISIBLE
        
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        
        val uri = resolveClipUri(selectedClipName)
            ?: Uri.parse("android.resource://$packageName/${resources.getIdentifier("karud", "raw", packageName)}")
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            videoView.setAudioAttributes(audioAttributes)
        }
        
        videoView.setVideoURI(uri)

        videoView.setOnPreparedListener { mp ->
            mp.isLooping = true
            
            if (isSoundEnabled) {
                mp.setVolume(1.0f, 1.0f)
            } else {
                mp.setVolume(0.0f, 0.0f)
            }
            
            if (isSoundEnabled) {
                var hasAudio = false
                try {
                    val trackInfo = mp.trackInfo
                    if (trackInfo != null) {
                        for (track in trackInfo) {
                            if (track.trackType == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) {
                                hasAudio = true
                                break
                            }
                        }
                    }
                } catch (e: Exception) {}
                
                if (!hasAudio) playFallbackSound()
            }
            videoView.start()
        }
        
        videoView.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, "Error al cargar el vídeo", Toast.LENGTH_SHORT).show()
            true
        }

        if (isVibrationEnabled) startVibration()
        if (isFlashEnabled) startStrobeLight()
    }

    private fun setupAudioFocus(audioManager: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
             val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                 .setAudioAttributes(
                      AudioAttributes.Builder()
                          .setUsage(AudioAttributes.USAGE_ALARM)
                          .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                          .build()
                 )
                 .setOnAudioFocusChangeListener { }
                 .build()
             audioManager.requestAudioFocus(focusRequest)
        } else {
             @Suppress("DEPRECATION")
             audioManager.requestAudioFocus({ }, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        }
    }

    private fun startVolumeLock(audioManager: AudioManager) {
        volumeLockRunnable = object : Runnable {
            override fun run() {
                try {
                    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                    val targetVolume = (maxVolume * targetVolumePercentage).roundToInt().coerceAtLeast(1)
                    val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                    
                    if (currentVolume < targetVolume) {
                        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, targetVolume, 0)
                    }
                } catch (e: Exception) { }
                mainHandler.postDelayed(this, 500)
            }
        }
        mainHandler.post(volumeLockRunnable!!)
    }

    private fun startStrobeLight() {
        if (strobeRunnable != null) return
        try {
            cameraManager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            cameraId = cameraManager?.cameraIdList?.firstOrNull { id ->
                cameraManager?.getCameraCharacteristics(id)
                    ?.get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (cameraId != null) {
                strobeRunnable = object : Runnable {
                    override fun run() {
                        if (isAlarmStopped) return
                        try {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                isFlashOn = !isFlashOn
                                cameraManager?.setTorchMode(cameraId!!, isFlashOn)
                            }
                        } catch (e: Exception) {
                            android.util.Log.e("IlloJuanAlert", "Error flash: ${e.message}")
                        }
                        if (!isAlarmStopped) mainHandler.postDelayed(this, 180)
                    }
                }
                mainHandler.post(strobeRunnable!!)
            } else {
                android.util.Log.w("IlloJuanAlert", "No se encontró flash en el dispositivo")
            }
        } catch (e: Exception) {
            android.util.Log.e("IlloJuanAlert", "Error iniciando flash: ${e.message}")
        }
    }

    private fun playFallbackSound() {
        if (fallbackPlayer != null) return
        try {
            val alarmUri = Settings.System.DEFAULT_ALARM_ALERT_URI
            fallbackPlayer = MediaPlayer.create(this, alarmUri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                fallbackPlayer?.setAudioAttributes(audioAttributes)
            }
            fallbackPlayer?.isLooping = true
            fallbackPlayer?.start()
        } catch (e: Exception) { }
    }

    private fun stopFallbackSound() {
        try {
            if (fallbackPlayer?.isPlaying == true) {
                fallbackPlayer?.stop()
                fallbackPlayer?.release()
                fallbackPlayer = null
            }
        } catch (e: Exception) { }
    }

    private fun stopAllEffects() {
        isAlarmStopped = true
        mainHandler.removeCallbacksAndMessages(null)
        rouletteRunnable = null
        strobeRunnable = null
        volumeLockRunnable = null

        stopMasterAudio()
        stopFallbackSound()
        stopVibration()

        try {
            isFlashOn = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val cm = cameraManager ?: (getSystemService(Context.CAMERA_SERVICE) as? CameraManager)
                val cid = cameraId ?: cm?.cameraIdList?.firstOrNull { id ->
                    cm.getCameraCharacteristics(id)
                        .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
                if (cid != null) {
                    cm?.setTorchMode(cid, false)
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("IlloJuanAlert", "Error apagando flash: ${e.message}")
        }

        try {
            toneGenerator?.release()
            toneGenerator = null
        } catch (e: Exception) { }

        try {
            findViewById<VideoView>(R.id.videoView)?.stopPlayback()
        } catch (e: Exception) { }
    }

    private fun stopMasterAudio() {
        try {
            if (masterAudioPlayer?.isPlaying == true) {
                masterAudioPlayer?.stop()
            }
            masterAudioPlayer?.release()
            masterAudioPlayer = null
        } catch (e: Exception) { }
    }

    private fun startVibration() {
        if (vibrator != null) return
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        val timing = longArrayOf(0, 500, 200, 500, 200)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val effect = VibrationEffect.createWaveform(timing, 0)
                val attrs = android.os.VibrationAttributes.Builder()
                    .setUsage(android.os.VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator?.vibrate(effect, attrs)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(timing, 0)
                @Suppress("DEPRECATION")
                val audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                @Suppress("DEPRECATION")
                vibrator?.vibrate(effect, audioAttributes)
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(timing, 0)
            }
        } catch (e: Exception) {
            android.util.Log.e("IlloJuanAlert", "Error vibración: ${e.message}")
        }
    }

    private fun stopVibration() {
        try {
            vibrator?.cancel()
            val defaultVib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            defaultVib?.cancel()
        } catch (e: Exception) { }
        vibrator = null
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAllEffects()
    }
}