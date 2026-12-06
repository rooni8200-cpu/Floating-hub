java/com/example/floatinghub/MainActivity.kt

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val title = TextView(this).apply {
            text = "🪟 Floating Hub"
            textSize = 24f
        }
        val desc = TextView(this).apply {
            text = "Jendela mengambang berisi WhatsApp, ChatGPT, Claude, YouTube, Google, dan lainnya " +
                "yang tampil di atas aplikasi lain.\n\n" +
                "1. Izinkan \"Tampil di atas aplikasi lain\"\n" +
                "2. Tekan Mulai"
            textSize = 15f
            setPadding(0, pad / 2, 0, pad / 2)
        }
        status = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, pad / 2)
        }

        val btnPerm = Button(this).apply {
            text = "1. Izinkan tampil di atas aplikasi lain"
            setOnClickListener {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
        val btnStart = Button(this).apply {
            text = "2. Mulai jendela mengambang"
            setOnClickListener { startHub() }
        }
        val btnStop = Button(this).apply {
            text = "Hentikan"
            setOnClickListener {
                stopService(Intent(this@MainActivity, FloatingService::class.java))
                Toast.makeText(this@MainActivity, "Dihentikan", Toast.LENGTH_SHORT).show()
            }
        }

        root.addView(title)
        root.addView(desc)
        root.addView(status)
        root.addView(btnPerm)
        root.addView(btnStart)
        root.addView(btnStop)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        status.text = if (Settings.canDrawOverlays(this)) {
            "✅ Izin tampil di atas aplikasi lain: aktif"
        } else {
            "⚠️ Izin tampil di atas aplikasi lain: belum aktif"
        }
    }

    private fun startHub() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Berikan izin dulu (langkah 1)", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        val intent = Intent(this, FloatingService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        finish()
    }
}
