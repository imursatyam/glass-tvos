package dev.glasstvos.launcher

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Dedicated full-screen tvOS-style two-pane Settings screen (v1.3.0).
 * Adheres to tvOS HIG / Android TV guidelines: 42x28u safe area, 11.5sp+ TV legibility,
 * auto-preview sidebar focus, predictable left/right D-pad routing, unclipped focus zoom,
 * animated translationX pill switches, and direct Android TV OS Settings access.
 */
class SettingsActivity : Activity() {

    private var nativeHandle: Long = 0L
    private var state: JSONObject = JSONObject()
    private var selectedCategory = 0

    private lateinit var uiFont: Typeface
    private lateinit var uiFontBold: Typeface
    private lateinit var sidebarList: LinearLayout
    private lateinit var contentScroll: ScrollView
    private lateinit var contentList: LinearLayout
    private lateinit var contentTitle: TextView
    private lateinit var contentSubtitle: TextView
    private val sidebarRowViews = mutableListOf<LinearLayout>()
    private var firstContentRow: View? = null

    private val configFile: File by lazy { File(filesDir, "glass_tvos_config.json") }

    private data class Category(val id: String, val title: String, val subtitle: String, val iconRes: Int)

    private val categories = listOf(
        Category("appearance", "Appearance & Theme", "Liquid Glass presets, glow, 3D tilt, and seasonal looks", R.drawable.ic_palette),
        Category("home", "Home & Dock", "Floating dock, App Drawer nav line morph, and Top Shelf", R.drawable.ic_home),
        Category("clock", "Clock & Screensaver", "Mond / Stacked Color clocks, 4K aerials, and ambient sound", R.drawable.ic_clock),
        Category("media", "Media & Smart Home", "Watch Next, Gaming Hub, IPTV, USB prompts & Phone Remote", R.drawable.ic_tv),
        Category("profiles", "Profiles & Safety", "Kids curfew, Senior High-Contrast, Guest mode & Safe Mode", R.drawable.ic_shield),
        Category("system", "Android TV Settings", "Open main OS Settings, Wi-Fi, Bluetooth, Display & Sound", R.drawable.ic_settings),
        Category("about", "Backup & Updates", "Config backup, theme export, language & version info", R.drawable.ic_download),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        uiFont = loadFont(Typeface.NORMAL)
        uiFontBold = loadFont(Typeface.BOLD)

        if (NativeBridge.isLoaded) {
            nativeHandle = NativeBridge.nativeCreate()
            if (configFile.exists()) {
                try { NativeBridge.nativeImportConfigJson(nativeHandle, configFile.readText()) } catch (_: Exception) {}
            }
            refreshState()
        }

        intent?.getStringExtra("category")?.let { catId ->
            val idx = categories.indexOfFirst { it.id == catId }
            if (idx >= 0) selectedCategory = idx
        }

        buildLayout()
        renderSidebar()
        renderContent()
        sidebarList.post { sidebarList.getChildAt(selectedCategory)?.requestFocus() }
    }

    override fun onDestroy() {
        super.onDestroy()
        saveConfig()
        if (nativeHandle != 0L) {
            NativeBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
        }
    }

    @Suppress("DEPRECATION")
    private fun enableImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    private fun u(v: Int): Int = GlassUi.u(this, v)
    private fun sp(v: Float): Float = GlassUi.sp(this, v)

    private fun loadFont(style: Int): Typeface = try {
        Typeface.create(Typeface.createFromAsset(assets, "fonts/custom.ttf"), style)
    } catch (_: Exception) {
        Typeface.create("sans-serif", style)
    }

    private fun refreshState() {
        if (nativeHandle == 0L) return
        state = try { JSONObject(NativeBridge.nativeGetStateJson(nativeHandle)) } catch (_: Exception) { JSONObject() }
    }

    private fun saveConfig() {
        if (nativeHandle == 0L) return
        try { configFile.writeText(NativeBridge.nativeExportConfigJson(nativeHandle)) } catch (_: Exception) {}
    }

    private fun accentColor(): Int {
        val hex = state.optJSONObject("theme_style")?.optString("accent_hex", "#38BDF8") ?: "#38BDF8"
        return GlassUi.parseColorSafe(hex)
    }

    private fun accentHex(): String = state.optJSONObject("theme_style")?.optString("accent_hex", "#38BDF8") ?: "#38BDF8"

    private fun buildLayout() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#050811")) }

        val bg = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.72f
        }
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        thread {
            val blurred = GlassUi.loadBlurredResource(this, R.drawable.bg_glass_wallpaper, radius = 14)
            if (blurred != null) runOnUiThread {
                if (!isDestroyed && !isFinishing) bg.setImageBitmap(blurred)
            }
        }

        root.addView(View(this).apply { setBackgroundColor(Color.parseColor("#9A040710")) }, FrameLayout.LayoutParams(-1, -1))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // tvOS HIG (80/60pt -> 40/30u) & Android TV 5% overscan safe area
            setPadding(u(42), u(28), u(42), u(28))
            clipChildren = false
            clipToPadding = false
        }

        val sidebarPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.56f, 0.24f, 22f, "#0B1120")
            setPadding(u(14), u(16), u(14), u(14))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(u(6), 0, 0, u(12))
        }
        val backBtn = FrameLayout(this).apply {
            background = GlassUi.glassPanel(this@SettingsActivity, 0.20f, 0.24f, 11f, "#FFFFFF")
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(u(34), u(34))
            val bIcon = GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_back, Color.WHITE, 16).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            }
            addView(bIcon)
            setOnClickListener { finish() }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 11f)
                else GlassUi.glassPanel(this@SettingsActivity, 0.20f, 0.24f, 11f, "#FFFFFF")
                bIcon.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#0B1120") else Color.WHITE)
            }
        }
        header.addView(backBtn)
        header.addView(TextView(this).apply {
            text = "Settings"; textSize = sp(20f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(u(10), 0, 0, 0)
        })
        sidebarPanel.addView(header)

        val sidebarScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        sidebarList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sidebarScroll.addView(sidebarList)
        sidebarPanel.addView(sidebarScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val mainOsBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.24f, 0.36f, 12f, accentHex())
            setPadding(u(12), u(9), u(12), u(9))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = u(8) }
            val ic = GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_external, Color.WHITE, 14)
            val tx = TextView(this@SettingsActivity).apply {
                text = "Open Android Settings"; textSize = sp(12f); typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(u(8), 0, 0, 0)
            }
            addView(ic); addView(tx)
            setOnClickListener { GlassUi.openSystemAction(this@SettingsActivity, Settings.ACTION_SETTINGS) }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 12f)
                else GlassUi.glassPanel(this@SettingsActivity, 0.24f, 0.36f, 12f, accentHex())
                tx.setTextColor(if (hasFocus) Color.parseColor("#0B1120") else Color.WHITE)
                ic.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#0B1120") else Color.WHITE)
            }
        }
        sidebarPanel.addView(mainOsBtn)

        body.addView(sidebarPanel, LinearLayout.LayoutParams(u(252), -1))

        val rightPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.48f, 0.22f, 22f, "#080D1B")
            setPadding(u(20), u(18), u(20), u(14))
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = u(16) }
        }
        contentTitle = TextView(this).apply {
            textSize = sp(22f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(u(6), 0, u(6), 0)
        }
        contentSubtitle = TextView(this).apply {
            textSize = sp(12f); typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC"))
            setPadding(u(6), u(3), u(6), u(12))
        }
        rightPanel.addView(contentTitle)
        rightPanel.addView(contentSubtitle)

        contentScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
        }
        contentList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(6), u(4), u(6), u(10))
            clipChildren = false
            clipToPadding = false
        }
        contentScroll.addView(contentList)
        rightPanel.addView(contentScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        body.addView(rightPanel)
        root.addView(body, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    private fun renderSidebar() {
        sidebarList.removeAllViews()
        sidebarRowViews.clear()
        val accent = accentColor()
        categories.forEachIndexed { idx, cat ->
            val active = idx == selectedCategory
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (active) GlassUi.solidRounded(
                    this@SettingsActivity,
                    Color.argb(48, Color.red(accent), Color.green(accent), Color.blue(accent)),
                    12f,
                    Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent))
                ) else GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 12f)
                setPadding(u(10), u(9), u(10), u(9))
                isFocusable = true; isClickable = true
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(3) }
            }
            val icon = GlassUi.tintedIcon(this, cat.iconRes, if (active) accent else Color.parseColor("#CBD5E1"), 16)
            val label = TextView(this).apply {
                text = cat.title; textSize = sp(13f)
                typeface = if (active) uiFontBold else uiFont
                setTextColor(if (active) Color.WHITE else Color.parseColor("#CBD5E1"))
                setPadding(u(10), 0, 0, 0)
                maxLines = 1
            }
            row.addView(icon); row.addView(label)
            row.tag = Pair(icon, label)
            row.setOnClickListener {
                if (selectedCategory != idx) {
                    selectedCategory = idx
                    updateSidebarHighlights()
                    renderContent()
                }
                contentScroll.post { firstContentRow?.requestFocus() }
            }
            row.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    firstContentRow?.requestFocus()
                    true
                } else false
            }
            row.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    if (selectedCategory != idx) {
                        selectedCategory = idx
                        updateSidebarHighlights()
                        renderContent()
                    }
                    v.background = GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 12f)
                    label.setTextColor(Color.parseColor("#0B1120"))
                    icon.drawable?.mutate()?.setTint(Color.parseColor("#0B1120"))
                } else {
                    applySidebarRowIdle(idx, v, icon, label)
                }
            }
            sidebarRowViews.add(row)
            sidebarList.addView(row)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun updateSidebarHighlights() {
        sidebarRowViews.forEachIndexed { idx, row ->
            val pair = row.tag as? Pair<ImageView, TextView> ?: return@forEachIndexed
            if (!row.hasFocus()) applySidebarRowIdle(idx, row, pair.first, pair.second)
        }
    }

    private fun applySidebarRowIdle(idx: Int, v: View, icon: ImageView, label: TextView) {
        val isSel = idx == selectedCategory
        val ac = accentColor()
        v.background = if (isSel) GlassUi.solidRounded(
            this@SettingsActivity,
            Color.argb(48, Color.red(ac), Color.green(ac), Color.blue(ac)),
            12f,
            Color.argb(120, Color.red(ac), Color.green(ac), Color.blue(ac))
        ) else GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 12f)
        label.typeface = if (isSel) uiFontBold else uiFont
        label.setTextColor(if (isSel) Color.WHITE else Color.parseColor("#CBD5E1"))
        icon.drawable?.mutate()?.setTint(if (isSel) ac else Color.parseColor("#CBD5E1"))
    }

    private fun renderContent() {
        contentList.removeAllViews()
        firstContentRow = null
        contentScroll.scrollTo(0, 0)
        val cat = categories[selectedCategory]
        contentTitle.text = cat.title
        contentSubtitle.text = cat.subtitle
        val settings = state.optJSONObject("settings") ?: JSONObject()
        val themeName = state.optJSONObject("theme_style")?.optString("name", "Glass") ?: "Glass"
        val clockName = settings.optString("clock_style", "mond").replace("_", " ").uppercase(Locale.getDefault())
        val langName = when (settings.optString("language", "en")) {
            "hi" -> "हिन्दी (Hindi)"
            "es" -> "Español (Spanish)"
            "ta" -> "தமிழ் (Tamil)"
            else -> "English"
        }

        when (cat.id) {
            "appearance" -> {
                addActionRow(R.drawable.ic_palette, "Theme Preset", "Glass, Cinema, Minimal, Aurora, Rose, Emerald, Festival & Monsoon", themeName) {
                    NativeBridge.nativeCycleTheme(nativeHandle); saveConfig(); refreshState(); renderSidebar(); renderContent()
                }
                addToggleRow(R.drawable.ic_sparkles, "Adaptive Ambient Glow", "Tint background light to match your focused app", "ambient_glow_enabled", settings)
                addToggleRow(R.drawable.ic_display, "3D Card Tilt & Glass Sheen", "Perspective tilt and diagonal light sweep on focus", "card_tilt_sheen_enabled", settings)
                addToggleRow(R.drawable.ic_moon, "Night Mode Warm Tint", "Reduce eye strain in dark rooms with a warm amber overlay", "night_mode_enabled", settings)
                addToggleRow(R.drawable.ic_sun, "Auto Day / Night Tint", "Automatically warm the screen between 9 PM and 6 AM", "auto_day_night", settings)
                addToggleRow(R.drawable.ic_palette, "Auto Seasonal / Festival Theme", "Adapt accent colors for monsoon, festival, and winter months", "seasonal_theme_auto", settings)
            }
            "home" -> {
                addToggleRow(R.drawable.ic_apps_grid, "Floating Glass Dock", "Show pinned favorite apps inside a frosted bottom dock", "show_dock", settings)
                addToggleRow(R.drawable.ic_home, "Dock → Wide Nav Line in Drawer", "Collapse the dock into an iPhone-style pill bar when Apps is open", "dock_morph_nav_line", settings)
                addToggleRow(R.drawable.ic_play, "Top Shelf Preview Card", "Display Continue Watching preview strip above the dock", "show_top_shelf", settings)
                addToggleRow(R.drawable.ic_bell, "Live Glance Strip", "Subtle status pill for profile, remote, and active media", "show_glance_strip", settings)
                addToggleRow(R.drawable.ic_volume, "UI Navigation Sounds", "Play soft clicks when moving around the TV UI", "ui_sounds_enabled", settings)
                addToggleRow(R.drawable.ic_memory, "Performance HUD", "Show live RAM and free storage in the top-right corner", "show_perf_hud", settings)
            }
            "clock" -> {
                addActionRow(R.drawable.ic_clock, "Clock Design", "Cycle between Mond futuristic, Stacked Color card, and Minimal", clockName) {
                    NativeBridge.nativeCycleClockStyle(nativeHandle); saveConfig(); refreshState(); renderContent()
                }
                addToggleRow(R.drawable.ic_clock, "Hero Clock / Date / Day", "Display the centered time, day, and date widget on Home", "show_clock_widget", settings)
                addToggleRow(R.drawable.ic_timer, "24-Hour Clock Format", "Use 16:30 instead of 04:30 PM", "use_24h_clock", settings)
                addToggleRow(R.drawable.ic_play, "4K Aerial Video Screensaver", "Loop files/aerial.mp4 behind the clock in Ambient Screensaver", "screensaver_video_enabled", settings)
                addToggleRow(R.drawable.ic_volume, "Ambient Rain Soundscape", "Gentle offline rain audio layered behind the screensaver", "screensaver_ambient_sound", settings)
                addActionRow(R.drawable.ic_display, "Android Screensaver Settings", "Set Glass TvOs Ambient as your default TV screensaver", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_DREAM_SETTINGS)
                }
            }
            "media" -> {
                addToggleRow(R.drawable.ic_play, "Watch Next / Continue Watching", "Read Continue Watching rows from streaming apps on Android TV 8+", "watch_next_enabled", settings)
                addToggleRow(R.drawable.ic_gamepad, "Gaming Hub Shelf", "Auto-group emulators, RetroArch, Moonlight & cloud gaming apps", "gaming_hub_enabled", settings)
                addToggleRow(R.drawable.ic_usb, "USB / External Storage Prompt", "Show a glass banner when a USB drive is connected", "usb_prompt_enabled", settings)
                addToggleRow(R.drawable.ic_qr, "QR Phone Web Remote (:8787)", "Host D-pad, link sender, and wallpaper/font uploader on local Wi-Fi", "qr_remote_enabled", settings)
                addActionRow(R.drawable.ic_accessibility, "Home-Button Remap Service", "Enable Glass TvOs in Accessibility for Google TV / Fire OS sticks", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_ACCESSIBILITY_SETTINGS)
                }
                addActionRow(R.drawable.ic_bell, "Now Playing Access", "Allow Notification Access to display live playback controls", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                }
            }
            "profiles" -> {
                addToggleRow(R.drawable.ic_shield, "Kids Bedtime Curfew (9 PM)", "Require PIN to launch apps on the Kids profile after 9 PM", "kids_curfew_enabled", settings)
                addToggleRow(R.drawable.ic_user, "Party / Guest Mode", "Hide system apps and lock down Settings for guests", "party_guest_mode", settings)
                addToggleRow(R.drawable.ic_accessibility, "Senior / High-Contrast Mode", "Larger dock icons, bolder typography, and higher legibility", "senior_high_contrast", settings)
                addActionRow(R.drawable.ic_sync, "Safe Mode Reset", "Reset appearance to Minimal defaults without uninstalling", "Reset") {
                    NativeBridge.nativeResetSafeMode(nativeHandle); saveConfig(); refreshState(); renderSidebar(); renderContent()
                    Toast.makeText(this, "Reset to Safe Mode", Toast.LENGTH_SHORT).show()
                }
            }
            "system" -> {
                addActionRow(R.drawable.ic_settings, "Main Android TV Settings", "Open the full system Settings app directly", "Open ↗") {
                    GlassUi.openSystemAction(this, Settings.ACTION_SETTINGS)
                }
                addActionRow(R.drawable.ic_wifi, "Network & Wi-Fi", "Connect to Wi-Fi, Ethernet, or check IP address", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_WIFI_SETTINGS)
                }
                addActionRow(R.drawable.ic_bluetooth, "Remotes & Bluetooth", "Pair headphones, speakers, gamepads, and remotes", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_BLUETOOTH_SETTINGS)
                }
                addActionRow(R.drawable.ic_display, "Display & Refresh Rate", "HDMI resolution, HDR, brightness, and picture mode", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_DISPLAY_SETTINGS)
                }
                addActionRow(R.drawable.ic_volume, "Sound & Audio Output", "Dolby Atmos, dialogue clarity, and output routing", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_SOUND_SETTINGS)
                }
                addActionRow(R.drawable.ic_captions, "Captions & Subtitles", "Customize closed caption font, size, and contrast", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_CAPTIONING_SETTINGS)
                }
                addActionRow(R.drawable.ic_folder, "Storage & Drives", "Inspect internal storage, cache, and connected USB drives", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                }
                addActionRow(R.drawable.ic_apps_grid, "Installed Applications", "Manage permissions, force-stop, or uninstall apps", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
                }
                addActionRow(R.drawable.ic_home, "Default Home App", "Choose Glass TvOs as your default TV home launcher", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_HOME_SETTINGS)
                }
                addActionRow(R.drawable.ic_clock, "Date & Time", "Timezone, automatic network time, and clock format", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_DATE_SETTINGS)
                }
                addActionRow(R.drawable.ic_settings, "Device Info & About TV", "Android version, model, build number, and updates", "Open") {
                    GlassUi.openSystemAction(this, Settings.ACTION_DEVICE_INFO_SETTINGS)
                }
            }
            "about" -> {
                addActionRow(R.drawable.ic_globe, "Language", "Switch launcher UI language (EN / HI / ES / TA)", langName) {
                    NativeBridge.nativeCycleLanguage(nativeHandle); saveConfig(); refreshState(); renderContent()
                }
                addActionRow(R.drawable.ic_download, "Save Backup Config", "Write settings, dock order & rules to glass_tvos_config.json", "Save") {
                    saveConfig()
                    Toast.makeText(this, "Saved to ${configFile.absolutePath}", Toast.LENGTH_LONG).show()
                }
                addActionRow(R.drawable.ic_sync, "Version", "Glass TvOs v1.3.0 • Rust Core + Liquid Glass Android TV UI", "v1.3.0") {}
            }
        }
    }

    private fun addToggleRow(iconRes: Int, title: String, subtitle: String, key: String, settings: JSONObject) {
        val isOn = settings.optBoolean(key, false)
        val row = createBaseRow(iconRes, title, subtitle)
        val sw = GlassUi.createSwitch(this, isOn, accentColor())
        row.addView(sw)
        row.setOnClickListener { v ->
            if (nativeHandle == 0L) return@setOnClickListener
            animatePress(v)
            val nowOn = NativeBridge.nativeToggleSetting(nativeHandle, key)
            saveConfig()
            refreshState()
            GlassUi.updateSwitch(this, sw, nowOn, accentColor())
        }
        contentList.addView(row)
    }

    private fun addActionRow(iconRes: Int, title: String, subtitle: String, value: String, onClick: () -> Unit) {
        val row = createBaseRow(iconRes, title, subtitle)
        val valView = TextView(this).apply {
            text = value; textSize = sp(12f); typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(10), 0, u(5), 0)
        }
        val chev = GlassUi.tintedIcon(this, R.drawable.ic_chevron_right, Color.parseColor("#B8C7DC"), 14)
        row.addView(valView)
        row.addView(chev)
        row.setOnClickListener { v ->
            animatePress(v)
            onClick()
        }
        contentList.addView(row)
    }

    private fun animatePress(v: View) {
        v.animate().cancel()
        v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(65).withEndAction {
            v.animate().scaleX(if (v.hasFocus()) 1.015f else 1f).scaleY(if (v.hasFocus()) 1.015f else 1f).setDuration(85).start()
        }.start()
    }

    private fun createBaseRow(iconRes: Int, title: String, subtitle: String): LinearLayout {
        val accent = accentColor()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.18f, 14f, "#FFFFFF")
            setPadding(u(14), u(11), u(14), u(11))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(8) }
        }
        if (firstContentRow == null) firstContentRow = row
        val iconWrap = FrameLayout(this).apply {
            background = GlassUi.solidRounded(
                this@SettingsActivity,
                Color.argb(42, Color.red(accent), Color.green(accent), Color.blue(accent)),
                9f
            )
            layoutParams = LinearLayout.LayoutParams(u(34), u(34))
            addView(GlassUi.tintedIcon(this@SettingsActivity, iconRes, Color.WHITE, 16).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(12), 0, u(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        textCol.addView(TextView(this).apply { text = title; textSize = sp(14f); typeface = uiFontBold; setTextColor(Color.WHITE) })
        textCol.addView(TextView(this).apply { text = subtitle; textSize = sp(11.5f); typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC")) })
        row.addView(iconWrap)
        row.addView(textCol)

        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                sidebarRowViews.getOrNull(selectedCategory)?.requestFocus()
                true
            } else false
        }
        row.setOnFocusChangeListener { v, hasFocus ->
            v.animate().cancel()
            v.animate().scaleX(if (hasFocus) 1.015f else 1f).scaleY(if (hasFocus) 1.015f else 1f).setDuration(120).start()
            v.background = if (hasFocus) {
                GlassUi.glassPanel(this@SettingsActivity, 0.34f, 0.90f, 14f, accentHex(), "#FFFFFF", 1.8f)
            } else {
                GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.18f, 14f, "#FFFFFF")
            }
        }
        return row
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
