package com.gameforge.ai

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private val uiScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var selectedPkg: String = ""
    private var selectedName: String = ""
    private var currentProfile: GameProfile? = null

    private lateinit var shizukuStatusTv: TextView
    private lateinit var overlayStatusTv: TextView
    private lateinit var selectedGameTv: TextView
    private lateinit var promptInput: EditText
    private lateinit var switchesPreviewBox: LinearLayout

    private val permListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            ShizukuManager.bind(this)
        }
        refreshStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permListener)
        ShizukuManager.onStatusChanged = { runOnUiThread { refreshStatus() } }

        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        setContentView(buildUi())
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        if (ShizukuManager.hasPermission() && !ShizukuManager.isConnected()) {
            ShizukuManager.bind(this)
        }
        refreshStatus()
        if (selectedPkg.isNotBlank()) {
            currentProfile = ProfileStore.loadProfile(this, selectedPkg, selectedName)
            renderSwitchesPreview()
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun cardBg(strokeHex: String = "#23304A"): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor("#131B2C"))
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun pillBtn(label: String, bgHex: String, textHex: String = "#FFFFFF", onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor(textHex))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = dp(12).toFloat()
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { onClick() }
        }
    }

    private fun buildUi(): ScrollView {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0A0E17"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(28))
        }

        val title = TextView(this).apply {
            text = "GameForge AI"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
        }
        val subtitle = TextView(this).apply {
            text = "Floating Logo Popup + Custom Game Switches (Android 13)"
            setTextColor(Color.parseColor("#9BA7C0"))
            textSize = 12.5f
            setPadding(0, dp(2), 0, dp(14))
        }
        root.addView(title)
        root.addView(subtitle)

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }

        shizukuStatusTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
        }
        overlayStatusTv = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, dp(10))
        }

        val statusBtnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        statusBtnRow.addView(
            pillBtn("Connect Shizuku", "#7C4DFF") { connectShizuku() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
            }
        )
        statusBtnRow.addView(
            pillBtn("Allow Popup", "#1E88E5") { requestOverlayPermission() }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(6) }
            }
        )
        statusBtnRow.addView(
            pillBtn("AI Key", "#263554") { showApiKeyDialog() }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(80), dp(40))
            }
        )

        statusCard.addView(shizukuStatusTv)
        statusCard.addView(overlayStatusTv)
        statusCard.addView(statusBtnRow)
        root.addView(statusCard)

        val gameCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val step1 = TextView(this).apply {
            text = "1. Game Select Karo"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }
        selectedGameTv = TextView(this).apply {
            text = "Abhi koi game select nahi hai"
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setPadding(0, dp(6), 0, dp(10))
        }
        val pickBtn = pillBtn("Installed Games List Kholo", "#00E5FF", "#0A0E17") {
            showGamePickerDialog()
        }
        gameCard.addView(step1)
        gameCard.addView(selectedGameTv)
        gameCard.addView(pickBtn)
        root.addView(gameCard)

        val customCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val step2 = TextView(this).apply {
            text = "2. Apni Customization Bolo (Switches Banenge)"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }

        promptInput = EditText(this).apply {
            hint = "Jaise: Graphic enhance karo, 90 FPS boost, phone cool rakho..."
            setHintTextColor(Color.parseColor("#6E7B96"))
            setTextColor(Color.WHITE)
            textSize = 13.5f
            minLines = 2
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0C121F"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#2A3B5C"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(10)
            }
        }

        val genBtn = pillBtn("Custom Switches Banao", "#7C4DFF") {
            generateCustomSwitches()
        }

        switchesPreviewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, 0)
        }

        customCard.addView(step2)
        customCard.addView(promptInput)
        customCard.addView(genBtn)
        customCard.addView(switchesPreviewBox)
        root.addView(customCard)

        val launchCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#00E5FF")
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        }

        val launchBtn = pillBtn("START GAME + SHOW FLOATING LOGO", "#00E5FF", "#0A0E17") {
            launchWithOverlay(openGame = true)
        }
        val testOverlayBtn = pillBtn("Sirf Floating Logo Test Karo", "#22304C", "#FFFFFF") {
            launchWithOverlay(openGame = false)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        launchCard.addView(launchBtn)
        launchCard.addView(testOverlayBtn)
        root.addView(launchCard)

        scroll.addView(root)
        return scroll
    }

    private fun refreshStatus() {
        val shizukuState = when {
            ShizukuManager.isConnected() -> "Shizuku: CONNECTED (Full Power Ready)"
            ShizukuManager.hasPermission() -> "Shizuku: Permission OK (Connecting...)"
            ShizukuManager.isBinderAlive() -> "Shizuku: Running (Permission chahiye)"
            else -> "Shizuku: OFF (Shizuku app start karo)"
        }
        shizukuStatusTv.text = shizukuState
        shizukuStatusTv.setTextColor(
            if (ShizukuManager.isConnected()) Color.parseColor("#00E676") else Color.parseColor("#FFAB40")
        )

        val overlayOk = Settings.canDrawOverlays(this)
        overlayStatusTv.text = if (overlayOk) "Floating Popup: ALLOWED" else "Floating Popup: Allow karna baaki hai"
        overlayStatusTv.setTextColor(
            if (overlayOk) Color.parseColor("#00E676") else Color.parseColor("#FF5252")
        )
    }

    private fun connectShizuku() {
        if (!ShizukuManager.isBinderAlive()) {
            Toast.makeText(this, "Pehle Shizuku app khol kar Wireless Debugging se start karo!", Toast.LENGTH_LONG).show()
            return
        }
        if (ShizukuManager.hasPermission()) {
            ShizukuManager.bind(this)
            Toast.makeText(this, "Shizuku connect ho raha hai...", Toast.LENGTH_SHORT).show()
        } else {
            Shizuku.requestPermission(202)
        }
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun showApiKeyDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }
        val group = RadioGroup(this)
        val rbGemini = RadioButton(this).apply { text = "Google Gemini (Free Key)"; id = 1 }
        val rbOpenRouter = RadioButton(this).apply { text = "OpenRouter API"; id = 2 }
        group.addView(rbGemini)
        group.addView(rbOpenRouter)
        if (ProfileStore.getApiProvider(this) == "OPENROUTER") rbOpenRouter.isChecked = true else rbGemini.isChecked = true

        val keyInput = EditText(this).apply {
            hint = "API Key paste karo (optional)"
            setText(ProfileStore.getApiKey(this@MainActivity))
        }

        layout.addView(group)
        layout.addView(keyInput)

        AlertDialog.Builder(this)
            .setTitle("AI Engine Settings")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val prov = if (rbOpenRouter.isChecked) "OPENROUTER" else "GEMINI"
                ProfileStore.saveApiConfig(this, prov, keyInput.text.toString())
                Toast.makeText(this, "AI Settings saved!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showGamePickerDialog() {
        val pm = packageManager
        val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null && it.packageName != packageName }
            .sortedWith(
                compareByDescending<ApplicationInfo> { it.category == ApplicationInfo.CATEGORY_GAME }
                    .thenBy { pm.getApplicationLabel(it).toString().lowercase() }
            )

        val names = apps.map {
            val tag = if (it.category == ApplicationInfo.CATEGORY_GAME) "[GAME] " else ""
            "$tag${pm.getApplicationLabel(it)}"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Game / App Chuno")
            .setItems(names) { _, which ->
                val chosen = apps[which]
                selectedPkg = chosen.packageName
                selectedName = pm.getApplicationLabel(chosen).toString()
                selectedGameTv.text = "Selected: $selectedName\n($selectedPkg)"
                currentProfile = ProfileStore.loadProfile(this, selectedPkg, selectedName)
                renderSwitchesPreview()
            }
            .show()
    }

    private fun generateCustomSwitches() {
        if (selectedPkg.isBlank()) {
            Toast.makeText(this, "Pehle upar se koi game select karo!", Toast.LENGTH_SHORT).show()
            return
        }
        val prompt = promptInput.text.toString().trim()
        if (prompt.isBlank()) {
            Toast.makeText(this, "Customization likho (jaise: FPS boost 90, graphic enhance)", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Custom switches ban rahe hain...", Toast.LENGTH_SHORT).show()
        uiScope.launch {
            val (newSwitches, statusMsg) = AiCustomEngine.generateSwitches(
                this@MainActivity,
                selectedPkg,
                selectedName,
                prompt
            )
            val prof = currentProfile ?: ProfileStore.loadProfile(this@MainActivity, selectedPkg, selectedName)
            prof.switches.addAll(0, newSwitches)
            ProfileStore.saveProfile(this@MainActivity, prof)
            currentProfile = prof
            promptInput.setText("")
            renderSwitchesPreview()
            Toast.makeText(this@MainActivity, statusMsg, Toast.LENGTH_LONG).show()
        }
    }

    private fun renderSwitchesPreview() {
        switchesPreviewBox.removeAllViews()
        val prof = currentProfile ?: return

        val header = TextView(this).apply {
            text = "Popup Switches (${prof.switches.size}):"
            setTextColor(Color.parseColor("#9BA7C0"))
            textSize = 12f
            setPadding(0, 0, 0, dp(6))
        }
        switchesPreviewBox.addView(header)

        for (sw in prof.switches) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#0D1422"))
                    cornerRadius = dp(8).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
            }

            val tv = TextView(this).apply {
                text = "[${sw.category}] ${sw.name}"
                setTextColor(Color.WHITE)
                textSize = 12.5f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(tv)

            if (sw.category == "AI") {
                val del = TextView(this).apply {
                    text = " ✕ "
                    setTextColor(Color.parseColor("#FF5252"))
                    textSize = 14f
                    setOnClickListener {
                        prof.switches.removeAll { it.id == sw.id }
                        ProfileStore.saveProfile(this@MainActivity, prof)
                        renderSwitchesPreview()
                    }
                }
                row.addView(del)
            }
            switchesPreviewBox.addView(row)
        }
    }

    private fun launchWithOverlay(openGame: Boolean) {
        if (selectedPkg.isBlank()) {
            Toast.makeText(this, "Pehle game select karo!", Toast.LENGTH_SHORT).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Pehle 'Allow Popup' permission ON karo!", Toast.LENGTH_LONG).show()
            requestOverlayPermission()
            return
        }

        val svcIntent = Intent(this, FloatingOverlayService::class.java).apply {
            putExtra(FloatingOverlayService.EXTRA_PKG, selectedPkg)
            putExtra(FloatingOverlayService.EXTRA_APP_NAME, selectedName)
        }
        ContextCompat.startForegroundService(this, svcIntent)

        if (openGame) {
            val launch = packageManager.getLaunchIntentForPackage(selectedPkg)
            if (launch != null) {
                startActivity(launch)
            }
        } else {
            Toast.makeText(this, "Floating Logo screen par aa gaya! Tap karke switches dekho.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permListener)
        ShizukuManager.onStatusChanged = null
        uiScope.cancel()
        super.onDestroy()
    }
}
