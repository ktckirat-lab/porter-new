package com.example.portervoiceassistant

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.TextView
import java.util.Locale

class PorterVoiceAccessibilityService : AccessibilityService(), TextToSpeech.OnInitListener {

    companion object {
        var instance: PorterVoiceAccessibilityService? = null
    }

    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private var lastAnnouncedSignature = ""
    private var lastAnnouncedTime = 0L
    private var currentHindiScript = ""
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val hindiLocale = Locale.forLanguageTag("hi-IN")
            val result = tts?.setLanguage(hindiLocale)
            isTtsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                    result != TextToSpeech.LANG_NOT_SUPPORTED

            tts?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            tts?.setSpeechRate(0.95f)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val rootNode = rootInActiveWindow ?: return
        val extractedTexts = mutableListOf<String>()
        collectVisibleTexts(rootNode, extractedTexts)

        if (extractedTexts.isEmpty()) return

        val fare = extractedTexts.firstOrNull {
            it.contains("₹") || it.matches(Regex("(?i).*rs\.?\s*\d+.*"))
        }
        val distance = extractedTexts.firstOrNull {
            it.matches(Regex("(?i).*\b\d+(\.\d+)?\s*km\b.*"))
        }

        if (fare != null && distance != null) {
            val addressCandidates = extractedTexts.filter {
                it != fare && it != distance && it.length > 5 &&
                        !it.equals("Accept", ignoreCase = true) &&
                        !it.equals("Reject", ignoreCase = true)
            }
            val pickup = addressCandidates.getOrElse(0) { "Pickup location" }
            val drop = addressCandidates.getOrElse(1) { "Drop location" }

            val signature = "$fare|$distance|$pickup|$drop"
            val now = System.currentTimeMillis()

            if (signature != lastAnnouncedSignature || (now - lastAnnouncedTime) > 20_000L) {
                lastAnnouncedSignature = signature
                lastAnnouncedTime = now
                showOrderOverlayAndSpeak(fare, distance, pickup, drop)
            }
        }
    }

    private fun collectVisibleTexts(node: AccessibilityNodeInfo?, list: MutableList<String>) {
        if (node == null) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            list.add(text)
        }
        for (i in 0 until node.childCount) {
            collectVisibleTexts(node.getChild(i), list)
        }
    }

    fun showOrderOverlayAndSpeak(fare: String, distance: String, pickup: String, drop: String) {
        mainHandler.post {
            removeOverlay()

            val themedContext = ContextThemeWrapper(
                this,
                com.google.android.material.R.style.Theme_MaterialComponents_DayNight_NoActionBar
            )
            val inflater = LayoutInflater.from(themedContext)
            val view = inflater.inflate(R.layout.overlay_order_card, null)

            val tvFare = view.findViewById<TextView>(R.id.tvFare)
            val tvDistance = view.findViewById<TextView>(R.id.tvDistance)
            val tvPickup = view.findViewById<TextView>(R.id.tvPickup)
            val tvDrop = view.findViewById<TextView>(R.id.tvDrop)
            val tvStatus = view.findViewById<TextView>(R.id.tvVoiceStatus)
            val btnReplay = view.findViewById<Button>(R.id.btnReplay)
            val btnMic = view.findViewById<Button>(R.id.btnMic)
            val btnClose = view.findViewById<Button>(R.id.btnClose)

            tvFare.text = fare
            tvDistance.text = distance
            tvPickup.text = "Pickup: $pickup"
            tvDrop.text = "Drop: $drop"

            val cleanFare = fare.replace("₹", "").replace("Rs.", "", true).trim()
            val cleanDist = distance.replace("km", "", true).trim()
            currentHindiScript =
                "Naya order aaya hai! $pickup se $drop tak. Duri $cleanDist kilometer. Kiraya $cleanFare rupaye."

            btnReplay.setOnClickListener {
                tvStatus.text = "Dubara bol raha hai..."
                speakHindi(currentHindiScript)
            }

            btnMic.setOnClickListener {
                startVoiceCommand(tvStatus)
            }

            btnClose.setOnClickListener {
                tts?.stop()
                removeOverlay()
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = 60
            }

            overlayView = view
            windowManager?.addView(view, params)
            speakHindi(currentHindiScript)
        }
    }

    private fun speakHindi(text: String) {
        if (isTtsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "PORTER_ORDER_UTTERANCE")
        }
    }

    private fun startVoiceCommand(tvStatus: TextView) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            tvStatus.text = "Is phone mein voice recognition available nahi hai"
            return
        }

        tts?.stop()
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                tvStatus.text = "Boliye: 'Haan', 'Nahi', ya 'Dubara'..."
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.joinToString(" ")?.lowercase(Locale.ROOT) ?: ""

                when {
                    spoken.contains("haan") || spoken.contains("ha") ||
                            spoken.contains("le lo") || spoken.contains("accept") -> {
                        speakHindi("Theek hai, ab Porter screen par hara button dabayein.")
                        removeOverlay()
                    }
                    spoken.contains("nahi") || spoken.contains("na") ||
                            spoken.contains("chhodo") || spoken.contains("reject") -> {
                        speakHindi("Order band kar diya gaya hai.")
                        removeOverlay()
                    }
                    spoken.contains("dubara") || spoken.contains("phir") -> {
                        tvStatus.text = "Dubara bol raha hai..."
                        speakHindi(currentHindiScript)
                    }
                    else -> {
                        tvStatus.text = "Samajh nahi aaya ($spoken). Phir se Bolo button dabayein."
                    }
                }
                speechRecognizer?.destroy()
            }

            override fun onError(error: Int) {
                tvStatus.text = "Awaaz saaf nahi aayi. Bolo button dubara dabayein."
                speechRecognizer?.destroy()
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        speechRecognizer?.startListening(intent)
    }

    private fun removeOverlay() {
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
            overlayView = null
        }
    }

    override fun onInterrupt() {
        tts?.stop()
        removeOverlay()
    }

    override fun onDestroy() {
        instance = null
        tts?.shutdown()
        speechRecognizer?.destroy()
        removeOverlay()
        super.onDestroy()
    }
}
