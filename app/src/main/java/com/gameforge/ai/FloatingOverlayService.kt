package com.gameforge.ai

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class FloatingOverlayService : Service() {

    companion object {
        const val EXTRA_PKG = "extra_pkg"
        const val EXTRA_APP_NAME = "extra_app_name"
        private const val CHANNEL_ID = "gameforge_overlay_ch"
        private const val NOTIF_ID = 771
    }

    private lateinit var windowManager: WindowManager
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var statsJob: Job? = null

    private var targetPkg: String = ""
    private var targetAppName: String = "Game"
    private lateinit var profile: GameProfile

    private var bubbleView: View? = null
    private var panelView: View? = null
    private var crosshairView: View? = null
    private var switchListContainer: LinearLayout? = null
    private var statsTextView: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        targetPkg = intent?.getStringExtra(EXTRA_PKG) ?: targetPkg
        targetAppName = intent?.getStringExtra(EXTRA_APP_NAME) ?: targetAppName
        if (targetPkg.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notif = buildNotification("GameForge Logo active: $targetAppName")
        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Overlay permission allow karo!", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }

        profile = ProfileStore.loadProfile(this, targetPkg, targetAppName)
        ShizukuManager.bind(this)

        removeAllViews()
        showFloatingLogoBubble()

        val crosshairOn = profile.switches.any { it.category == "OVERLAY" && it.isEnabled }
        if (crosshairOn) toggleCrosshair(true)

        return START_STICKY
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun showFloatingLogoBubble() {
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_gameforge_logo)
            elevation = dp(8).toFloat()
            alpha = 0.92f
        }

        val params = WindowManager.LayoutParams(
            dp(54),
            dp(54),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(180)
        }
        bubbleParams = params

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f

        logo.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    try {
                        windowManager.updateViewLayout(logo, params)
                    } catch (_: Throwable) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - touchX)
                    val dy = abs(event.rawY - touchY)
                    if (dx < dp(8) && dy < dp(8)) {
                        togglePopupPanel()
                    } else {
                        val screenW = resources.displayMetrics.widthPixels
                        params.x = if (params.x + dp(27) < screenW / 2) dp(8) else screenW - dp(62)
                        try {
                            windowManager.updateViewLayout(logo, params)
                        } catch (_: Throwable) {}
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = logo
        windowManager.addView(logo, params)
    }

    private fun togglePopupPanel() {
        if (panelView != null) {
            hidePopupPanel()
        } else {
            showPopupPanel()
        }
    }

    private fun showPopupPanel() {
        profile = ProfileStore.loadProfile(this, targetPkg, targetAppName)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F0101624"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), Color.parseColor("#00E5FF"))
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_gameforge_logo)
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30))
        }

        val titleBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        }

        val titleTv = TextView(this).apply {
            text = targetAppName
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
        }

        val statsTv = TextView(this).apply {
            text = "Temp: --°C | RAM: -- MB"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 11f
        }
        statsTextView = statsTv

        titleBox.addView(titleTv)
        titleBox.addView(statsTv)

        val minBtn = TextView(this).apply {
            text = " — "
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(dp(6), dp(2), dp(6), dp(2))
            setOnClickListener { hidePopupPanel() }
        }

        val closeBtn = TextView(this).apply {
            text = " ✕ "
            setTextColor(Color.parseColor("#FF5252"))
            textSize = 16f
            setPadding(dp(6), dp(2), dp(4), dp(2))
            setOnClickListener { stopSelf() }
        }

        header.addView(icon)
        header.addView(titleBox)
        header.addView(minBtn)
        header.addView(closeBtn)
        root.addView(header)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#2A354D"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        }
        root.addView(divider)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(250)
            )
        }

        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        switchListContainer = listLayout
        scroll.addView(listLayout)
        root.addView(scroll)

        rebuildSwitchRows()

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
            }
        }

        val relaunchBtn = Button(this).apply {
            text = "Relaunch"
            textSize = 11f
            setTextColor(Color.parseColor("#0A0E14"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E5FF"))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { relaunchTargetGame() }
        }

        val resetBtn = Button(this).apply {
            text = "Reset All OFF"
            textSize = 11f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D32F2F"))
                cornerRadius = dp(10).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
            setOnClickListener { resetAllSwitches() }
        }

        footer.addView(relaunchBtn)
        footer.addView(resetBtn)
        root.addView(footer)

        val params = WindowManager.LayoutParams(
            dp(295),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        panelView = root
        windowManager.addView(root, params)
        startStatsLoop()
    }

    private fun rebuildSwitchRows() {
        val container = switchListContainer ?: return
        container.removeAllViews()

        for (sw in profile.switches) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(8), dp(7), dp(8), dp(7))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#182235"))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(6)
                }
            }

            val textCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(8)
                }
            }

            val badge = if (sw.category == "AI") "[AI] " else if (sw.category == "OVERLAY") "[HUD] " else ""
            val nameTv = TextView(this).apply {
                text = "$badge${sw.name}"
                setTextColor(Color.WHITE)
                textSize = 12.5f
                setTypeface(null, Typeface.BOLD)
            }

            val descTv = TextView(this).apply {
                text = sw.description
                setTextColor(Color.parseColor("#9BA7C0"))
                textSize = 10.5f
            }

            textCol.addView(nameTv)
            textCol.addView(descTv)

            val toggle = Switch(this).apply {
                isChecked = sw.isEnabled
                setOnCheckedChangeListener { _, checked ->
                    onSwitchToggled(sw, checked)
                }
            }

            row.addView(textCol)
            row.addView(toggle)
            container.addView(row)
        }
    }

    private fun onSwitchToggled(sw: TweakSwitch, turnOn: Boolean) {
        sw.isEnabled = turnOn
        ProfileStore.saveProfile(this, profile)

        if (sw.category == "OVERLAY") {
            toggleCrosshair(turnOn)
            Toast.makeText(this, "${sw.name}: ${if (turnOn) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
            return
        }

        val cmds = if (turnOn) sw.onCommands else sw.offCommands
        serviceScope.launch {
            var lastRes = "OK"
            withContext(Dispatchers.IO) {
                for (raw in cmds) {
                    val finalCmd = raw.replace("{PKG}", targetPkg)
                    lastRes = ShizukuManager.exec(finalCmd)
                }
            }
            val msg = if (lastRes.startsWith("ERR:")) {
                "${sw.name}: $lastRes"
            } else {
                "${sw.name}: ${if (turnOn) "ON" else "OFF"}"
            }
            Toast.makeText(this@FloatingOverlayService, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetAllSwitches() {
        toggleCrosshair(false)
        serviceScope.launch {
            withContext(Dispatchers.IO) {
                for (sw in profile.switches) {
                    if (sw.isEnabled && sw.category != "OVERLAY") {
                        for (raw in sw.offCommands) {
                            ShizukuManager.exec(raw.replace("{PKG}", targetPkg))
                        }
                    }
                    sw.isEnabled = false
                }
            }
            ProfileStore.saveProfile(this@FloatingOverlayService, profile)
            rebuildSwitchRows()
            Toast.makeText(this@FloatingOverlayService, "Sab switches OFF aur reset ho gaye", Toast.LENGTH_SHORT).show()
        }
    }

    private fun relaunchTargetGame() {
        hidePopupPanel()
        serviceScope.launch {
            withContext(Dispatchers.IO) {
                ShizukuManager.exec("am force-stop $targetPkg")
                delay(400)
            }
            val launch = packageManager.getLaunchIntentForPackage(targetPkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
            }
        }
    }

    private fun toggleCrosshair(show: Boolean) {
        if (show) {
            if (crosshairView != null) return
            val view = object : View(this) {
                private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#00FF88")
                    strokeWidth = dp(2).toFloat()
                }

                override fun onDraw(canvas: Canvas) {
                    val cx = width / 2f
                    val cy = height / 2f
                    val gap = dp(3).toFloat()
                    val len = dp(8).toFloat()
                    canvas.drawLine(cx - gap - len, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + gap + len, cy, paint)
                    canvas.drawLine(cx, cy - gap - len, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + gap + len, paint)
                    canvas.drawCircle(cx, cy, dp(2).toFloat(), paint)
                }
            }
            val params = WindowManager.LayoutParams(
                dp(28),
                dp(28),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }
            crosshairView = view
            windowManager.addView(view, params)
        } else {
            crosshairView?.let {
                try {
                    windowManager.removeView(it)
                } catch (_: Throwable) {}
            }
            crosshairView = null
        }
    }

    private fun startStatsLoop() {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            while (isActive && panelView != null) {
                val batt = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val tempC = (batt?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0f
                am.getMemoryInfo(memInfo)
                val freeMb = memInfo.availMem / (1024 * 1024)
                val shizukuTag = if (ShizukuManager.isConnected()) "Shizuku OK" else "No Shizuku"
                statsTextView?.text = "${tempC}°C | RAM ${freeMb}MB | $shizukuTag"
                delay(2500)
            }
        }
    }

    private fun hidePopupPanel() {
        statsJob?.cancel()
        panelView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {}
        }
        panelView = null
        switchListContainer = null
        statsTextView = null
    }

    private fun removeAllViews() {
        hidePopupPanel()
        toggleCrosshair(false)
        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Throwable) {}
        }
        bubbleView = null
    }

    private fun createChannel() {
        val ch = NotificationChannel(
            CHANNEL_ID,
            "GameForge Floating Overlay",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun buildNotification(text: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("GameForge AI")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_gameforge_logo)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        removeAllViews()
        serviceScope.cancel()
        super.onDestroy()
    }
}
