package com.example.portervoiceassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvServiceStatus)
        val btnEnable = findViewById<Button>(R.id.btnEnableService)
        val btnHindiVoice = findViewById<Button>(R.id.btnInstallHindiVoice)
        val btnTestDemo = findViewById<Button>(R.id.btnTestDemoOrder)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }

        btnEnable.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnHindiVoice.setOnClickListener {
            val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
            startActivity(installIntent)
        }

        btnTestDemo.setOnClickListener {
            val service = PorterVoiceAccessibilityService.instance
            if (service == null) {
                Toast.makeText(
                    this,
                    "Pehle Button 1 dabakar 'Porter Hindi Voice Sahayak' ON karein",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                service.showOrderOverlayAndSpeak(
                    fare = "₹450",
                    distance = "12 km",
                    pickup = "Okhla Phase 2",
                    drop = "Noida Sector 62"
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val isRunning = PorterVoiceAccessibilityService.instance != null
        if (isRunning) {
            tvStatus.text = "Status: Service Chalu Hai (ON)"
            tvStatus.setTextColor(0xFF16A34A.toInt())
        } else {
            tvStatus.text = "Status: Service Band Hai (OFF)"
            tvStatus.setTextColor(0xFFDC2626.toInt())
        }
    }
}
