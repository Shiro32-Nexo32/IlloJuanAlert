package com.example.illojuanalert

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.firebase.messaging.FirebaseMessaging

class HomeActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        AlarmTriggerHelper.ensureNotificationChannels(this)

        val tvCloudBadge = findViewById<TextView>(R.id.tvCloudBadge)
        try {
            FirebaseMessaging.getInstance().subscribeToTopic("illojuan_live")
                .addOnCompleteListener { task ->
                    tvCloudBadge?.text = if (task.isSuccessful) {
                        "● 24/7 ACTIVO"
                    } else {
                        "● SOLO LOCAL"
                    }
                }
        } catch (e: Exception) {
            tvCloudBadge?.text = "● SOLO LOCAL"
        }

        findViewById<Button>(R.id.btnManual).setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnConfig).setOnClickListener {
            val intent = Intent(this, DashboardActivity::class.java)
            startActivity(intent)
        }
    }
}
