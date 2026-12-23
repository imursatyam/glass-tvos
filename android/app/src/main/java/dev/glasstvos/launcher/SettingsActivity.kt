package dev.glasstvos.launcher

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Dedicated full-screen tvOS-style two-pane Settings screen.
 * Left sidebar = categories with crisp vector icons.
 * Right pane = detailed rows with animated pill switches, live values,
 * and direct access to every main Android TV System Settings screen.
 */
class SettingsActivity : Activity() {

    private var nativeHandle: Long = 0L
    private var state: JSONObject = JSONObject()
    private var selectedCategory = 0

    private lateinit var uiFont: Typeface
    private lateinit var uiFontBold: Typeface
    private lateinit var sidebarList: LinearLayout
    private lateinit var contentList: LinearLayout
    private lateinit var contentTitle: TextView
    private lateinit var contentSubtitle: TextView

    private val configFile: File by lazy { File(filesDir, "glass_tvos_config.json") }

    private data class Category(val id: String, val title: String, val subtitle: String, val iconRes: Int)

    private val categories = listOf(
        Category("appearance", "Appearance & Theme", "Liquid Glass presets, glow, 3D tilt, and seasonal looks", R.drawable.ic_palette),
        Category("home", "Home & Dock", "Floating dock, App Drawer nav line morph, and Top Shelf", R.drawable.ic_home),
        Category("clock", "Clock & Screensaver", "Mond / Stacked Color clocks, 4K aerials, and ambient sound", R.drawable.ic_clock),
        Category("media", "Media & Smart Home", "Watch Next, Gaming Hub, IPTV, USB prompts & Phone Remote", R.drawable.ic_tv),
        Category("profiles", "Profiles & Safety", "Kids curfew, Senior High-Contrast, Guest mode & Safe Mode", R.drawable.ic_shield),
        Category("system", "Android TV Settings", "Open main OS Settings, Wi-Fi, Bluetooth, Display & Sound", R.drawable.ic_settings),
        Category("about", "Backup & Updates", "Config backup, theme export, language & GitHub releases", R.drawable.ic_download),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uiFont = loadFont(Typeface.NORMAL)
        uiFontBold = loadFont(Typeface.BOLD)

        if (NativeBridge.isLoaded) {
            nativeHandle = NativeBridge.nativeCreate()
            if (configFile.exists()) {
                try { NativeBridge.nativeImportConfigJson(nativeHandle, configFile.readText()) } catch (_: Exception) {}
            }
            refreshState()
        }

        val initialCat = intent?.getStringExtra("category")
        if (initialCat != null) {
            val idx = categories.indexOfFirst { it.id == initialCat }
            if (idx >= 0) selectedCategory = idx
        }

        buildLayout()
        renderSidebar()
        renderContent()
    }

    override fun onDestroy() {
        super.onDestroy()
        saveConfig()
        if (nativeHandle != 0L) {
            NativeBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
        }
    }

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

    private fun buildLayout() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#050811"))
        }

        val bg = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.55f
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            bg.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(26f, 26f, android.graphics.Shader.TileMode.CLAMP))
        }
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))

        val scrim = View(this).apply { setBackgroundColor(Color.parseColor("#B8040710")) }
        root.addView(scrim, FrameLayout.LayoutParams(-1, -1))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(GlassUi.dp(this@SettingsActivity, 32), GlassUi.dp(this@SettingsActivity, 26), GlassUi.dp(this@SettingsActivity, 32), GlassUi.dp(this@SettingsActivity, 26))
        }

        // Left Sidebar Panel
        val sidebarPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.52f, 0.24f, 24f, "#0B1120")
            setPadding(GlassUi.dp(this@SettingsActivity, 16), GlassUi.dp(this@SettingsActivity, 20), GlassUi.dp(this@SettingsActivity, 16), GlassUi.dp(this@SettingsActivity, 16))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(GlassUi.dp(this@SettingsActivity, 8), 0, 0, GlassUi.dp(this@SettingsActivity, 16))
        }
        val backBtn = FrameLayout(this).apply {
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.24f, 12f, "#FFFFFF")
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(GlassUi.dp(this@SettingsActivity, 36), GlassUi.dp(this@SettingsActivity, 36))
            addView(GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_back, Color.WHITE, 18).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
            setOnClickListener { finish() }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@SettingsActivity, accentColor(), 12f)
                else GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.24f, 12f, "#FFFFFF")
            }
        }
        val brand = TextView(this).apply {
            text = "Settings"
            textSize = 22f
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            setPadding(GlassUi.dp(this@SettingsActivity, 12), 0, 0, 0)
        }
        header.addView(backBtn)
        header.addView(brand)
        sidebarPanel.addView(header)

        val sidebarScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        sidebarList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sidebarScroll.addView(sidebarList)
        sidebarPanel.addView(sidebarScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Always-accessible footer button straight to main Android TV Settings
        val mainOsBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.22f, 0.35f, 14f, "#38BDF8")
            setPadding(GlassUi.dp(this@SettingsActivity, 14), GlassUi.dp(this@SettingsActivity, 11), GlassUi.dp(this@SettingsActivity, 14), GlassUi.dp(this@SettingsActivity, 11))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = GlassUi.dp(this@SettingsActivity, 10) }
            addView(GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_external, Color.WHITE, 16))
            addView(TextView(this@SettingsActivity).apply {
                text = "Open Android Settings"
                textSize = 12f; typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(GlassUi.dp(this@SettingsActivity, 10), 0, 0, 0)
            })
            setOnClickListener { GlassUi.openSystemAction(this@SettingsActivity, Settings.ACTION_SETTINGS) }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@SettingsActivity, accentColor(), 14f)
                else GlassUi.glassPanel(this@SettingsActivity, 0.22f, 0.35f, 14f, "#38BDF8")
            }
        }
        sidebarPanel.addView(mainOsBtn)

        body.addView(sidebarPanel, LinearLayout.LayoutParams(GlassUi.dp(this, 290), -1))

        // Right Content Pane
        val rightPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.44f, 0.20f, 24f, "#080D1B")
            setPadding(GlassUi.dp(this@SettingsActivity, 28), GlassUi.dp(this@SettingsActivity, 24), GlassUi.dp(this@SettingsActivity, 28), GlassUi.dp(this@SettingsActivity, 20))
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = GlassUi.dp(this@SettingsActivity, 18) }
        }
        contentTitle = TextView(this).apply {
            textSize = 24f; typeface = uiFontBold; setTextColor(Color.WHITE)
        }
        contentSubtitle = TextView(this).apply {
            textSize = 13f; typeface = uiFont; setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, GlassUi.dp(this@SettingsActivity, 4), 0, GlassUi.dp(this@SettingsActivity, 18))
        }
        rightPanel.addView(contentTitle)
        rightPanel.addView(contentSubtitle)

        val contentScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        contentList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        contentScroll.addView(contentList)
        rightPanel.addView(contentScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        body.addView(rightPanel)
        root.addView(body, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
    }

    private fun renderSidebar() {
        sidebarList.removeAllViews()
        categories.forEachIndexed { idx, cat ->
            val active = idx == selectedCategory
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (active) GlassUi.solidRounded(this@SettingsActivity, Color.argb(48, 56, 189, 248), 14f, Color.argb(120, 56, 189, 248))
                else GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 14f)
                setPadding(GlassUi.dp(this@SettingsActivity, 12), GlassUi.dp(this@SettingsActivity, 11), GlassUi.dp(this@SettingsActivity, 12), GlassUi.dp(this@SettingsActivity, 11))
                isFocusable = true; isClickable = true
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = GlassUi.dp(this@SettingsActivity, 4) }
            }
            val icon = GlassUi.tintedIcon(this, cat.iconRes, if (active) accentColor() else Color.parseColor("#CBD5E1"), 18)
            val label = TextView(this).apply {
                text = cat.title
                textSize = 14f
                typeface = if (active) uiFontBold else uiFont
                setTextColor(if (active) Color.WHITE else Color.parseColor("#CBD5E1"))
                setPadding(GlassUi.dp(this@SettingsActivity, 12), 0, 0, 0)
            }
            row.addView(icon)
            row.addView(label)
            row.setOnClickListener {
                selectedCategory = idx
                renderSidebar()
                renderContent()
            }
            row.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    v.background = GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 14f)
                    label.setTextColor(Color.parseColor("#0B1120"))
                    icon.drawable?.mutate()?.setTint(Color.parseColor("#0B1120"))
                } else {
                    val isSel = idx == selectedCategory
                    v.background = if (isSel) GlassUi.solidRounded(this@SettingsActivity, Color.argb(48, 56, 189, 248), 14f, Color.argb(120, 56, 189, 248))
                    else GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 14f)
                    label.setTextColor(if (isSel) Color.WHITE else Color.parseColor("#CBD5E1"))
                    icon.drawable?.mutate()?.setTint(if (isSel) accentColor() else Color.parseColor("#CBD5E1"))
                }
            }
            sidebarList.addView(row)
        }
    }

    private fun renderContent() {
        contentList.removeAllViews()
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
                addActionRow(R.drawable.ic_palette, "Theme Preset", "Switch Glass, Cinema, Minimal, Aurora, Rose, Emerald, Festival & Monsoon", themeName) {
                    NativeBridge.nativeCycleTheme(nativeHandle); saveConfig(); refreshState(); renderContent()
                }
                addToggleRow(R.drawable.ic_sparkles, "Adaptive Ambient Glow", "Tint the background light to match your focused app", "ambient_glow_enabled", settings)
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
                    NativeBridge.nativeResetSafeMode(nativeHandle); saveConfig(); refreshState(); renderContent()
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
                addActionRow(R.drawable.ic_sync, "Version", "Glass TvOs v0.5.0 • Rust Core + Liquid Glass Android TV UI", "v0.5.0") {}
            }
        }
    }

    private fun addToggleRow(iconRes: Int, title: String, subtitle: String, key: String, settings: JSONObject) {
        val isOn = settings.optBoolean(key, false)
        val row = createBaseRow(iconRes, title, subtitle)
        val sw = GlassUi.createSwitch(this, isOn, accentColor())
        row.addView(sw)
        row.setOnClickListener {
            if (nativeHandle == 0L) return@setOnClickListener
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
            text = value
            textSize = 13f
            typeface = uiFontBold
            setTextColor(accentColor())
            setPadding(GlassUi.dp(this@SettingsActivity, 10), 0, GlassUi.dp(this@SettingsActivity, 6), 0)
        }
        val chev = GlassUi.tintedIcon(this, R.drawable.ic_chevron_right, Color.parseColor("#94A3B8"), 16)
        row.addView(valView)
        row.addView(chev)
        row.setOnClickListener { onClick() }
        contentList.addView(row)
    }

    private fun createBaseRow(iconRes: Int, title: String, subtitle: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.14f, 0.18f, 16f, "#FFFFFF")
            setPadding(GlassUi.dp(this@SettingsActivity, 16), GlassUi.dp(this@SettingsActivity, 13), GlassUi.dp(this@SettingsActivity, 16), GlassUi.dp(this@SettingsActivity, 13))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = GlassUi.dp(this@SettingsActivity, 9) }
        }
        val iconWrap = FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@SettingsActivity, Color.argb(38, 56, 189, 248), 10f)
            layoutParams = LinearLayout.LayoutParams(GlassUi.dp(this@SettingsActivity, 36), GlassUi.dp(this@SettingsActivity, 36))
            addView(GlassUi.tintedIcon(this@SettingsActivity, iconRes, Color.WHITE, 18).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(GlassUi.dp(this@SettingsActivity, 14), 0, GlassUi.dp(this@SettingsActivity, 12), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val tView = TextView(this).apply {
            text = title; textSize = 15f; typeface = uiFontBold; setTextColor(Color.WHITE)
        }
        val sView = TextView(this).apply {
            text = subtitle; textSize = 12f; typeface = uiFont; setTextColor(Color.parseColor("#94A3B8"))
        }
        textCol.addView(tView)
        textCol.addView(sView)
        row.addView(iconWrap)
        row.addView(textCol)

        row.setOnFocusChangeListener { v, hasFocus ->
            v.animate().scaleX(if (hasFocus) 1.015f else 1f).scaleY(if (hasFocus) 1.015f else 1f).setDuration(120).start()
            v.background = if (hasFocus) {
                GlassUi.glassPanel(this@SettingsActivity, 0.30f, 0.85f, 16f, "#38BDF8", "#38BDF8", 1.5f)
            } else {
                GlassUi.glassPanel(this@SettingsActivity, 0.14f, 0.18f, 16f, "#FFFFFF")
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
