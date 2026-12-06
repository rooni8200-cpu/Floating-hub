package com.example.floatinghub

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    companion object {
        private const val OVERLAY_REQ_CODE = 1234
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0F1115"))
            isFillViewport = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(36), dp(24), dp(24))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(container, ViewGroup.LayoutParams(MATCH, WRAP))

        // Judul Aplikasi
        container.addView(TextView(this).apply {
            text = "⚡ NIL Hub"
            textSize = 24f
            setTextColor(Color.parseColor("#F1F3F5"))
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
        })

        container.addView(space(8))

        // Deskripsi
        container.addView(TextView(this).apply {
            text = "Panel melayang minimalis untuk WhatsApp, ChatGPT, Claude, dan lainnya di atas aplikasi lain."
            textSize = 14f
            setTextColor(Color.parseColor("#868E96"))
            gravity = Gravity.CENTER
            setLineSpacing(4f, 1.1f)
        })

        container.addView(space(32))

        // Tombol 1: Izin Overlay
        val btnPermission = Button(this).apply {
            text = "1. Izinkan Tampil di Atas Aplikasi Lain"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#21252B"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivityForResult(intent, OVERLAY_REQ_CODE)
                }
            }
        }
        container.addView(btnPermission, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })

        // Tombol 2: Mulai Floating Service
        val btnStart = Button(this).apply {
            text = "2. Mulai Jendela Mengambang"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#228BE6"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this@MainActivity)) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivityForResult(intent, OVERLAY_REQ_CODE)
                } else {
                    val serviceIntent = Intent(this@MainActivity, FloatingService::class.java).setAction(FloatingService.ACTION_SHOW)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(serviceIntent)
                    } else {
                        startService(serviceIntent)
                    }
                    finish()
                }
            }
        }
        container.addView(btnStart, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12) })

        // Tombol 3: Hentikan Service
        val btnStop = Button(this).apply {
            text = "Hentikan Layanan"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.parseColor("#FF6B6B"))
            setBackgroundColor(Color.parseColor("#1A1D24"))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingService::class.java))
            }
        }
        container.addView(btnStop, LinearLayout.LayoutParams(MATCH, WRAP))

        setContentView(root)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun space(h: Int) = android.widget.Space(this).apply {
        layoutParams = ViewGroup.LayoutParams(MATCH, dp(h))
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }
}
