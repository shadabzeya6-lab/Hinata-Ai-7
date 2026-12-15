package com.hinata.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.abs

class BubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private var bubbleView: TextView? = null
    private var popupView: LinearLayout? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        showFloatingBubble()
    }

    private fun startForegroundNotification() {
        val channelId = "hinata_bubble_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Hinata Bubble", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setContentTitle("Hinata AI")
            .setContentText("Floating bubble active — tap H to read any screen")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        startForeground(1001, notif)
    }

    private fun overlayType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showFloatingBubble() {
        val params = WindowManager.LayoutParams(
            dp(54), dp(54),
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(220)
        }

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#6D28D9"))
            setStroke(dp(2), Color.parseColor("#C4B5FD"))
        }

        val bubble = TextView(this).apply {
            text = "H"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = bg
            elevation = 12f
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f

        bubble.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).toInt()
                    params.y = initY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(bubble, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(event.rawX - touchX) < 12 && abs(event.rawY - touchY) < 12) {
                        onBubbleTapped()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = bubble
        windowManager.addView(bubble, params)
    }

    private fun onBubbleTapped() {
        if (HinataAccessibilityService.instance == null) {
            showPopup("Hinata AI", "Pehle Hinata app me jaakar Accessibility ON karein, tab main screen padh paungi.")
            return
        }
        val screenTxt = HinataAccessibilityService.readCurrentScreenNow().trim()
        if (screenTxt.isEmpty()) {
            showPopup("Hinata AI", "Is screen par koi text nahi mila.")
            return
        }

        val prefs = getSharedPreferences("hinata_prefs", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("gemini_api_key", "")?.trim() ?: ""
        if (apiKey.isEmpty()) {
            showPopup("Screen Text (API Key Missing)", screenTxt.take(600))
            return
        }

        showPopup("Hinata AI", "Screen padh rahi hoon... ⏳")
        thread {
            val summary = callGeminiSummary(apiKey, screenTxt)
            mainHandler.post {
                showPopup("Hinata • Screen Summary", summary)
            }
        }
    }

    private fun callGeminiSummary(apiKey: String, screenTxt: String): String {
        val models = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-3.8-flash")
        val prompt = "You are Hinata, LD Sir's caring best friend & assistant. Always start with 'Ji LD Sir!'. Is mobile screen par jo news, paper ya text likha hai use simple Hindi/Hinglish me 4-5 bullet points me samjhao:\n\n$screenTxt"
        for (model in models) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 10000
                    readTimeout = 12000
                    doOutput = true
                }
                val body = JSONObject().apply {
                    put("contents", JSONArray().put(JSONObject().apply {
                        put("parts", JSONArray().put(JSONObject().apply {
                            put("text", prompt)
                        }))
                    }))
                }
                OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
                if (conn.responseCode in 200..299) {
                    val resp = conn.inputStream.bufferedReader().readText()
                    val json = JSONObject(resp)
                    val text = json.getJSONArray("candidates")
                        .getJSONObject(0)
                        .getJSONObject("content")
                        .getJSONArray("parts")
                        .getJSONObject(0)
                        .optString("text", "")
                    if (text.isNotBlank()) return text
                }
            } catch (_: Exception) {}
        }
        return "Screen Text:\n${screenTxt.take(500)}"
    }

    private fun showPopup(title: String, bodyText: String) {
        removePopup()
        val params = WindowManager.LayoutParams(
            dp(300),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        val cardBg = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#130D26"))
            setStroke(dp(1), Color.parseColor("#7C3AED"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleView = TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(Color.parseColor("#C4B5FD"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(10), dp(2), dp(6), dp(2))
            setOnClickListener { removePopup() }
        }

        header.addView(titleView)
        header.addView(closeBtn)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(220)
            ).apply { topMargin = dp(8) }
        }

        val bodyView = TextView(this).apply {
            text = bodyText
            textSize = 13f
            setTextColor(Color.parseColor("#F1F5F9"))
        }
        scroll.addView(bodyView)

        container.addView(header)
        container.addView(scroll)

        popupView = container
        windowManager.addView(container, params)
    }

    private fun removePopup() {
        popupView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            popupView = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        removePopup()
        bubbleView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
            bubbleView = null
        }
    }
}
