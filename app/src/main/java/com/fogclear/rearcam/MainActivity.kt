package com.fogclear.rearcam

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * Launcher Icon 1: "FogClear"
 * Loads the FogClear Vision HUD and provides a quick button to launch the
 * standalone Rear Camera screen anytime without shifting into Reverse.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val prefs by lazy { getSharedPreferences("fogclear_prefs", MODE_PRIVATE) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        }
        webView.webViewClient = WebViewClient()
        webView.loadUrl(getServerUrl())

        findViewById<Button>(R.id.btnOpenRear).setOnClickListener {
            startActivity(Intent(this, RearCamActivity::class.java))
        }

        findViewById<Button>(R.id.btnSetUrl).setOnClickListener {
            promptServerUrl()
        }
    }

    private fun getServerUrl(): String {
        return prefs.getString("server_url", "http://192.168.1.100:8000") ?: "http://192.168.1.100:8000"
    }

    private fun promptServerUrl() {
        val input = EditText(this).apply {
            setText(getServerUrl())
            setSingleLine()
        }
        AlertDialog.Builder(this)
            .setTitle("FogClear Server URL")
            .setMessage("Enter your PC / Raspberry Pi FogClear URL:")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isNotEmpty()) {
                    prefs.edit().putString("server_url", url).apply()
                    webView.loadUrl(url)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
