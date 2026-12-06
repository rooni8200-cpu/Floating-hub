package com.example.floatinghub

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class FloatingService : Service() {

    data class AppItem(
        val id: String,
        val name: String,
        val icon: String,
        val url: String,
        val custom: Boolean = false,
        val desktop: Boolean = false
    )

    companion object {
        const val ACTION_STOP = "com.example.floatinghub.STOP"
        const val ACTION_SHOW = "com.example.floatinghub.SHOW"
        private const val CHANNEL_ID = "floating_hub"
        private const val NOTIF_ID = 42

        // WhatsApp Web menolak tampilan seluler, jadi pakai User-Agent desktop
        private const val DESKTOP_UA =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/124.0.0.0 Safari/537.36"

        private val DEFAULTS = listOf(
            AppItem("wa", "WhatsApp", "💬", "https://web.whatsapp.com", desktop = true),
            AppItem("chatgpt", "ChatGPT", "🤖", "https://chatgpt.com"),
            AppItem("claude", "Claude", "🧠", "https://claude.ai"),
            AppItem("gemini", "Gemini", "✨", "https://gemini.google.com"),
            AppItem("youtube", "YouTube", "▶️", "https://m.youtube.com"),
            AppItem("google", "Google", "🔍", "https://www.google.com"),
            AppItem("gmail", "Gmail", "✉️", "https://mail.google.com"),
            AppItem("tele", "Telegram", "📨", "https://web.telegram.org/a/")
        )
    }

    private lateinit var wm: WindowManager
    private lateinit var ui: Context
    private var panel: PanelLayout? = null
    private var bubble: TextView? = null
    private lateinit var panelLp: WindowManager.LayoutParams
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private lateinit var webHolder: FrameLayout
    private lateinit var tabRow: LinearLayout
    private lateinit var urlBar: EditText

    private val views = HashMap<String, WebView>()
    private var activeId: String? = null
    private var custom = mutableListOf<AppItem>()
    private val opacities = floatArrayOf(1f, 0.8f, 0.6f, 0.4f)
    private var opacityIdx = 0
    private val prefs by lazy { getSharedPreferences("hub", MODE_PRIVATE) }

    // Panel yang menangani tombol Back: mundur di halaman web, atau kecilkan jadi gelembung
    private inner class PanelLayout(ctx: Context) : FrameLayout(ctx) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    val wv = activeView()
                    if (wv != null && wv.canGoBack()) wv.goBack() else minimize()
                }
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        ui = ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (panel == null) setupUi()
        if (intent?.action == ACTION_SHOW) showPanel()
        return START_STICKY
    }

    override fun onDestroy() {
        try { panel?.let { wm.removeView(it) } } catch (_: Exception) {}
        try { bubble?.let { wm.removeView(it) } } catch (_: Exception) {}
        views.values.forEach { it.destroy() }
        views.clear()
        panel = null
        bubble = null
        super.onDestroy()
    }

    // ---------- Notifikasi / foreground ----------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL_ID, "Floating Hub", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val show = PendingIntent.getService(
            this, 1, Intent(this, FloatingService::class.java).setAction(ACTION_SHOW), flags
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, FloatingService::class.java).setAction(ACTION_STOP), flags
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Floating Hub aktif")
            .setContentText("Ketuk untuk membuka jendela")
            .setContentIntent(show)
            .addAction(0, "Buka", show)
            .addAction(0, "Hentikan", stop)
            .setOngoing(true)
            .build()
    }

    private fun startAsForeground() {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification(), type)
    }

    // ---------- UI ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun label(text: String, sp: Float) = TextView(ui).apply {
        this.text = text
        textSize = sp
        setTextColor(Color.parseColor("#E8EAED"))
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun btn(text: String, onClick: () -> Unit) = TextView(ui).apply {
        this.text = text
        textSize = 16f
        setTextColor(Color.parseColor("#E8EAED"))
        gravity = Gravity.CENTER
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { onClick() }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Suppress("DEPRECATION")
    private fun setupUi() {
        loadCustom()
        val m = resources.displayMetrics
        val sw = m.widthPixels
        val sh = m.heightPixels
        val overlayType = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        val p = PanelLayout(ui)
        p.background = GradientDrawable().apply {
            setColor(Color.parseColor("#14161A"))
            cornerRadius = dp(14).toFloat()
        }
        p.clipToOutline = true

        val col = LinearLayout(ui).apply { orientation = LinearLayout.VERTICAL }
        p.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

        // Title bar
        val titleBar = LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#1C1F26"))
            setPadding(dp(10), 0, dp(4), 0)
        }
        val title = label("🪟 Floating Hub", 13f).apply { alpha = 0.85f }
        titleBar.addView(title, LinearLayout.LayoutParams(0, MATCH, 1f))
        titleBar.addView(btn("◐") { cycleOpacity() }, LinearLayout.LayoutParams(WRAP, MATCH))
        titleBar.addView(btn("▾") { minimize() }, LinearLayout.LayoutParams(WRAP, MATCH))
        titleBar.addView(btn("✕") { stopSelf() }, LinearLayout.LayoutParams(WRAP, MATCH))
        col.addView(titleBar, LinearLayout.LayoutParams(MATCH, dp(38)))

        // Tabs
        val tabScroll = HorizontalScrollView(ui).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#181B21"))
        }
        tabRow = LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        tabScroll.addView(tabRow)
        col.addView(tabScroll, LinearLayout.LayoutParams(MATCH, dp(42)))

        // Navigation + URL bar
        val nav = LinearLayout(ui).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#181B21"))
            setPadding(dp(4), 0, dp(4), 0)
        }
        nav.addView(btn("◀") { activeView()?.let { if (it.canGoBack()) it.goBack() } },
            LinearLayout.LayoutParams(WRAP, MATCH))
        nav.addView(btn("⟳") { activeView()?.reload() }, LinearLayout.LayoutParams(WRAP, MATCH))
        urlBar = EditText(ui).apply {
            setSingleLine()
            textSize = 12f
            hint = "Cari atau ketik alamat"
            setTextColor(Color.parseColor("#E8EAED"))
            setHintTextColor(Color.parseColor("#80E8EAED"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#262A33"))
                cornerRadius = dp(8).toFloat()
            }
            setPadding(dp(10), 0, dp(10), 0)
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    go(text.toString())
                    true
                } else false
            }
        }
        nav.addView(urlBar, LinearLayout.LayoutParams(0, dp(34), 1f))
        nav.addView(btn("＋") { addCurrentAsTab() }, LinearLayout.LayoutParams(WRAP, MATCH))
        col.addView(nav, LinearLayout.LayoutParams(MATCH, dp(40)))

        // Area web
        webHolder = FrameLayout(ui)
        col.addView(webHolder, LinearLayout.LayoutParams(MATCH, 0, 1f))

        // Pegangan ubah ukuran (pojok kanan bawah)
        val handle = TextView(ui).apply {
            text = "◢"
            textSize = 16f
            setTextColor(Color.parseColor("#99FFFFFF"))
            gravity = Gravity.CENTER
        }
        p.addView(handle, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.BOTTOM or Gravity.END))

        val w = minOf(sw - dp(24), dp(360))
        val h = minOf((sh * 0.7f).toInt(), dp(560))
        panelLp = WindowManager.LayoutParams(
            w, h, overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (sw - w) / 2
            y = dp(60)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        // Gelembung kecil saat diminimalkan
        val b = TextView(ui).apply {
            text = "🪟"
            textSize = 22f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3B5BDB"))
            }
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        bubbleLp = WindowManager.LayoutParams(
            dp(52), dp(52), overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = sw - dp(60)
            y = sh / 3
        }

        wm.addView(p, panelLp)
        wm.addView(b, bubbleLp)
        panel = p
        bubble = b

        makeDraggable(title, panelLp, { p }, null)
        makeDraggable(b, bubbleLp, { b }) { showPanel() }

        // Ubah ukuran
        handle.setOnTouchListener(object : View.OnTouchListener {
            var w0 = 0
            var h0 = 0
            var tx = 0f
            var ty = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        w0 = panelLp.width; h0 = panelLp.height
                        tx = e.rawX; ty = e.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dm = resources.displayMetrics
                        panelLp.width = (w0 + (e.rawX - tx).toInt()).coerceIn(dp(240), dm.widthPixels)
                        panelLp.height = (h0 + (e.rawY - ty).toInt()).coerceIn(dp(300), dm.heightPixels)
                        wm.updateViewLayout(p, panelLp)
                        return true
                    }
                }
                return false
            }
        })

        renderTabs()
        val last = prefs.getString("last", "wa") ?: "wa"
        openApp(if (allApps().any { it.id == last }) last else "wa")
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeDraggable(
        handle: View,
        lp: WindowManager.LayoutParams,
        target: () -> View?,
        onClick: (() -> Unit)?
    ) {
        handle.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0
            var sy = 0
            var tx = 0f
            var ty = 0f
            var moved = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        sx = lp.x; sy = lp.y
                        tx = e.rawX; ty = e.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - tx).toInt()
                        val dy = (e.rawY - ty).toInt()
                        if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                        lp.x = sx + dx
                        lp.y = sy + dy
                        clamp(lp)
                        target()?.let { wm.updateViewLayout(it, lp) }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) onClick?.invoke()
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun clamp(lp: WindowManager.LayoutParams) {
        val m = resources.displayMetrics
        val keep = dp(80)
        lp.x = lp.x.coerceIn(-(lp.width - keep).coerceAtLeast(0), m.widthPixels - keep)
        lp.y = lp.y.coerceIn(0, m.heightPixels - keep)
    }

    private fun showPanel() {
        panel?.visibility = View.VISIBLE
        bubble?.visibility = View.GONE
    }

    private fun minimize() {
        hideKeyboard()
        panel?.visibility = View.GONE
        bubble?.visibility = View.VISIBLE
    }

    private fun hideKeyboard() {
        val imm = ui.getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlBar.windowToken, 0)
        urlBar.clearFocus()
    }

    private fun cycleOpacity() {
        opacityIdx = (opacityIdx + 1) % opacities.size
        panelLp.alpha = opacities[opacityIdx]
        panel?.let { wm.updateViewLayout(it, panelLp) }
    }

    // ---------- Aplikasi & tab ----------

    private fun allApps(): List<AppItem> = DEFAULTS + custom

    private fun activeView(): WebView? = activeId?.let { views[it] }

    private fun renderTabs() {
        tabRow.removeAllViews()
        allApps().forEach { a ->
            val t = TextView(ui).apply {
                text = "${a.icon} ${a.name}"
                textSize = 12f
                setTextColor(Color.parseColor("#E8EAED"))
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (a.id == activeId) Color.parseColor("#2D323D") else Color.TRANSPARENT)
                }
                setOnClickListener { openApp(a.id) }
                if (a.custom) {
                    setOnLongClickListener {
                        removeCustom(a)
                        true
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(WRAP, MATCH)
            lp.rightMargin = dp(3)
            tabRow.addView(t, lp)
        }
    }

    private fun openApp(id: String) {
        val app = allApps().firstOrNull { it.id == id } ?: return
        var wv = views[id]
        if (wv == null) {
            wv = createWebView(app)
            views[id] = wv
            webHolder.addView(wv, FrameLayout.LayoutParams(MATCH, MATCH))
        }
        views.forEach { (k, v) -> v.visibility = if (k == id) View.VISIBLE else View.GONE }
        activeId = id
        urlBar.setText(wv.url ?: app.url)
        prefs.edit().putString("last", id).apply()
        renderTabs()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(app: AppItem): WebView {
        val wv = WebView(ui)
        val s = wv.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.javaScriptCanOpenWindowsAutomatically = true
        s.setSupportMultipleWindows(false)
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.setSupportZoom(true)
        s.builtInZoomControls = true
        s.displayZoomControls = false
        // Hapus penanda "wv" supaya login Google tidak langsung menolak WebView
        s.userAgentString = if (app.desktop) DESKTOP_UA else s.userAgentString.replace("; wv", "")

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)

        wv.setBackgroundColor(Color.parseColor("#14161A"))
        wv.webChromeClient = WebChromeClient()
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url.toString()
                // Biarkan http/https dimuat di dalam jendela, abaikan skema lain (intent:, market:, dll)
                return !(u.startsWith("http://") || u.startsWith("https://"))
            }

            override fun onPageFinished(view: WebView, url: String?) {
                CookieManager.getInstance().flush()
                if (views[activeId] === view && !urlBar.hasFocus()) urlBar.setText(url ?: "")
            }
        }
        wv.loadUrl(app.url)
        return wv
    }

    private fun go(text: String) {
        val v = text.trim()
        if (v.isEmpty()) return
        val url = when {
            v.startsWith("http://") || v.startsWith("https://") -> v
            v.contains('.') && !v.contains(' ') -> "https://$v"
            else -> "https://www.google.com/search?q=" + Uri.encode(v)
        }
        activeView()?.loadUrl(url)
        hideKeyboard()
    }

    // ---------- Tab kustom ----------

    private fun addCurrentAsTab() {
        val url = activeView()?.url ?: return
        val host = Uri.parse(url).host?.removePrefix("www.") ?: "Situs"
        custom.add(AppItem("c${System.currentTimeMillis()}", host, "🌐", url, custom = true))
        saveCustom()
        renderTabs()
        Toast.makeText(this, "Ditambahkan: $host", Toast.LENGTH_SHORT).show()
    }

    private fun removeCustom(a: AppItem) {
        custom.removeAll { it.id == a.id }
        saveCustom()
        views.remove(a.id)?.let {
            webHolder.removeView(it)
            it.destroy()
        }
        if (activeId == a.id) openApp("wa") else renderTabs()
        Toast.makeText(this, "Dihapus: ${a.name}", Toast.LENGTH_SHORT).show()
    }

    private fun saveCustom() {
        val arr = JSONArray()
        custom.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url))
        }
        prefs.edit().putString("custom", arr.toString()).apply()
    }

    private fun loadCustom() {
        custom = mutableListOf()
        try {
            val arr = JSONArray(prefs.getString("custom", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                custom.add(AppItem(o.getString("id"), o.getString("name"), "🌐", o.getString("url"), custom = true))
            }
        } catch (_: Exception) {
        }
    }
}
