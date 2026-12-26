package dev.glasstvos.launcher

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.TextUtils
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Glass TvOs v2.4.0 — Full-screen tvOS 26–style two-pane Settings app.
 * True neutral frosted glass over active wallpaper (zero purple tint), exact focus/scroll preservation
 * on every click & reorder, corner brand/badge toggles, Home Assistant webhook, Dashboard Widgets,
 * Kids Curfew hour picker, Wallpaper Gallery, Dock Shape, Uniform Tiles, and Dock App Picker.
 */
class SettingsActivity : Activity() {

    private var nativeHandle: Long = 0L
    private var state: JSONObject = JSONObject()
    private var selectedCategory = 0
    private val uiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val saveExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val saveConfigRunnable = Runnable { saveConfigNow(async = true) }

    private lateinit var uiFont: Typeface
    private lateinit var uiFontBold: Typeface
    private lateinit var displayMondFont: Typeface
    private var backdropView: ImageView? = null
    private lateinit var sidebarList: LinearLayout
    private lateinit var contentScroll: ScrollView
    private lateinit var contentList: LinearLayout
    private lateinit var contentTitle: TextView
    private lateinit var contentSubtitle: TextView
    private lateinit var headerBadge: TextView
    private val sidebarRowViews = mutableListOf<LinearLayout>()
    private val focusableByKey = mutableMapOf<String, View>()
    private var firstContentRow: View? = null
    private var lastContentFocusKey: String? = null
    private var settingsModalBackdrop: FrameLayout? = null
    private var settingsModalPanel: LinearLayout? = null

    private val configFile: File by lazy { File(filesDir, "glass_tvos_config.json") }
    private val appsCacheFile: File by lazy { File(filesDir, "installed_apps.json") }
    private val wpThumbCache = mutableMapOf<String, android.graphics.Bitmap>()

    private data class Category(
        val id: String,
        val title: String,
        val subtitle: String,
        val iconRes: Int,
        val badgeHex: String
    )

    private val categories = listOf(
        Category("appearance", "Appearance", "Wallpapers, themes, glass opacity & motion", R.drawable.ic_palette, "#6366F1"),
        Category("home", "Home & Dock", "Dock size/shape, drawer tiles & app picker", R.drawable.ic_home, "#0EA5E9"),
        Category("clock", "Clock & Screensaver", "Mond, Stacked Color, 4K aerials & rain audio", R.drawable.ic_clock, "#F59E0B"),
        Category("media", "Media & Smart", "Watch Next, Gaming Hub, IPTV & Phone Remote", R.drawable.ic_tv, "#14B8A6"),
        Category("profiles", "Profiles & Safety", "Kids curfew, Senior Mode, Guest & Safe Mode", R.drawable.ic_shield, "#EC4899"),
        Category("system", "System Settings", "Android TV OS, Wi-Fi, Bluetooth, Display & Sound", R.drawable.ic_settings, "#64748B"),
        Category("about", "Backup & About", "Export config/theme, language & version", R.drawable.ic_download, "#10B981"),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uiFont = loadFont("fonts/custom.ttf", Typeface.NORMAL)
        uiFontBold = loadFont("fonts/custom.ttf", Typeface.BOLD)
        displayMondFont = try {
            Typeface.createFromAsset(assets, "fonts/display_mond.ttf")
        } catch (_: Exception) {
            Typeface.create("sans-serif-thin", Typeface.NORMAL)
        }

        if (NativeBridge.isLoaded) {
            nativeHandle = NativeBridge.nativeCreate()
            if (configFile.exists()) {
                try { NativeBridge.nativeImportConfigJson(nativeHandle, configFile.readText()) } catch (_: Exception) {}
            }
            if (appsCacheFile.exists()) {
                try { NativeBridge.nativeSetAppsJson(nativeHandle, appsCacheFile.readText()) } catch (_: Exception) {}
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
        sidebarList.post { sidebarRowViews.getOrNull(selectedCategory)?.requestFocus() }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
    }

    override fun onPause() {
        super.onPause()
        uiHandler.removeCallbacks(saveConfigRunnable)
        saveConfigNow(async = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacksAndMessages(null)
        saveConfigNow(async = false)
        saveExecutor.shutdownNow()
        if (nativeHandle != 0L) {
            NativeBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
        }
    }

    @Suppress("DEPRECATION")
    private fun enableImmersiveFullscreen() {
        val decor = window.peekDecorView() ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                decor.post {
                    try {
                        window.insetsController?.let {
                            it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        }
                    } catch (_: Exception) {}
                }
            } else {
                decor.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    )
            }
        } catch (_: Exception) {}
    }

    private fun u(v: Int) = GlassUi.u(this, v)
    private fun sp(v: Float) = GlassUi.sp(this, v)

    private fun loadFont(assetPath: String, style: Int): Typeface {
        val uploaded = File(filesDir, "custom_uploaded.ttf")
        if (uploaded.exists()) try { return Typeface.create(Typeface.createFromFile(uploaded), style) } catch (_: Exception) {}
        return try { Typeface.create(Typeface.createFromAsset(assets, assetPath), style) } catch (_: Exception) {
            Typeface.create("sans-serif", style)
        }
    }

    private fun refreshState() {
        if (nativeHandle == 0L) return
        state = try { JSONObject(NativeBridge.nativeGetStateJson(nativeHandle)) } catch (_: Exception) { JSONObject() }
    }

    private fun saveConfig() {
        if (nativeHandle == 0L) return
        uiHandler.removeCallbacks(saveConfigRunnable)
        uiHandler.postDelayed(saveConfigRunnable, 220L)
    }

    private fun saveConfigNow(async: Boolean) {
        if (nativeHandle == 0L) return
        val json = try { NativeBridge.nativeExportConfigJson(nativeHandle) } catch (_: Exception) { return }
        val writeOp = { try { configFile.writeText(json) } catch (_: Exception) {} }
        if (async && !saveExecutor.isShutdown) {
            try { saveExecutor.execute(writeOp) } catch (_: Exception) { writeOp() }
        } else {
            writeOp()
        }
    }

    private fun settingsObj(): JSONObject = state.optJSONObject("settings") ?: JSONObject()
    private fun reducedMotion(): Boolean = settingsObj().optBoolean("reduced_motion", false)
    private fun accentHex(): String = state.optJSONObject("theme_style")?.optString("accent_hex", "#38BDF8") ?: "#38BDF8"
    private fun accentColor(): Int = GlassUi.parseColorSafe(accentHex())

    private fun isNetworkConnected(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) { true }

    private fun reloadBackdrop(preset: String) {
        val bg = backdropView ?: return
        thread(isDaemon = true) {
            val resId = GlassUi.wallpaperResForPreset(preset)
            val customWp = File(filesDir, "custom_wallpaper.png")
            val blurred = if (preset == "custom" && customWp.exists()) {
                GlassUi.loadBlurredFile(customWp, radius = 8)
                    ?: GlassUi.loadBlurredResource(this, resId, radius = 8)
            } else {
                GlassUi.loadBlurredResource(this, resId, radius = 8)
            }
            if (blurred != null) runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    bg.setImageBitmap(blurred)
                    bg.animate().alpha(0.94f).setDuration(220).start()
                }
            }
        }
    }

    private fun buildLayout() {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#060709")) }

        val bg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
        }
        backdropView = bg
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        reloadBackdrop(settingsObj().optString("wallpaper_preset", "obsidian_wave"))

        // Light neutral smoked veil so the actual wallpaper colors & curves shine through Settings
        root.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#4206080B"), Color.parseColor("#58040507"))
            )
        }, FrameLayout.LayoutParams(-1, -1))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(u(42), u(28), u(42), u(28))
            clipChildren = false
            clipToPadding = false
        }

        // ---- Left Pane: Neutral Smoked Frosted Glass Sidebar ----
        val sidebarPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.46f, 0.24f, 24f, "#121418")
            setPadding(u(14), u(16), u(14), u(14))
            elevation = u(10).toFloat()
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(u(4), 0, u(4), u(12))
        }
        val backBtn = FrameLayout(this).apply {
            contentDescription = "Back to Home"
            background = GlassUi.glassPanel(this@SettingsActivity, 0.22f, 0.24f, 17f, "#FFFFFF")
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(u(34), u(34))
            val bIcon = GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_back, Color.WHITE, 16).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            }
            addView(bIcon)
            setOnClickListener { finish() }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 17f)
                else GlassUi.glassPanel(this@SettingsActivity, 0.22f, 0.24f, 17f, "#FFFFFF")
                bIcon.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
            }
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Settings"; textSize = sp(19f); typeface = uiFontBold; setTextColor(Color.WHITE)
        })
        titleCol.addView(TextView(this).apply {
            text = "Glass TvOs v${installedVersionName()}"; textSize = sp(10.5f); typeface = uiFont; setTextColor(Color.parseColor("#C7CBD1"))
        })
        header.addView(backBtn)
        header.addView(titleCol)
        sidebarPanel.addView(header)

        val sidebarScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        sidebarList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sidebarScroll.addView(sidebarList)
        sidebarPanel.addView(sidebarScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Subtle divider above OS button
        sidebarPanel.addView(View(this).apply {
            setBackgroundColor(Color.argb(38, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(-1, u(1).coerceAtLeast(1)).apply { topMargin = u(8); bottomMargin = u(8) }
        })

        val mainOsBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.28f, 0.42f, 13f, accentHex())
            setPadding(u(12), u(10), u(12), u(10))
            isFocusable = true; isClickable = true
            val ic = GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_external, Color.WHITE, 14)
            val tx = TextView(this@SettingsActivity).apply {
                text = "Open Android Settings"; textSize = sp(12f); typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(u(9), 0, 0, 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            addView(ic); addView(tx)
            setOnClickListener { GlassUi.openSystemAction(this@SettingsActivity, Settings.ACTION_SETTINGS) }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 13f)
                else GlassUi.glassPanel(this@SettingsActivity, 0.28f, 0.42f, 13f, accentHex())
                tx.setTextColor(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
                ic.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
            }
        }
        sidebarPanel.addView(mainOsBtn)

        body.addView(sidebarPanel, LinearLayout.LayoutParams(u(264), -1))

        // ---- Right Pane: Neutral Frosted Grouped Inset tvOS Settings Sheet ----
        val rightPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.36f, 0.22f, 24f, "#101216")
            setPadding(u(22), u(18), u(22), u(14))
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = u(16) }
        }

        val rightHdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(u(6), 0, u(6), u(12))
        }
        val rightTitleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        contentTitle = TextView(this).apply {
            textSize = sp(22f); typeface = uiFontBold; setTextColor(Color.WHITE)
        }
        contentSubtitle = TextView(this).apply {
            textSize = sp(12f); typeface = uiFont; setTextColor(Color.parseColor("#C7CBD1"))
            setPadding(0, u(2), 0, 0)
        }
        rightTitleCol.addView(contentTitle)
        rightTitleCol.addView(contentSubtitle)

        headerBadge = TextView(this).apply {
            textSize = sp(10.5f); typeface = uiFontBold; letterSpacing = 0.08f
            setTextColor(Color.WHITE)
            setPadding(u(10), u(4), u(10), u(4))
        }
        rightHdr.addView(rightTitleCol)
        rightHdr.addView(headerBadge)
        rightPanel.addView(rightHdr)

        contentScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipChildren = false
            clipToPadding = false
        }
        contentList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(6), u(2), u(6), u(14))
            clipChildren = false
            clipToPadding = false
        }
        contentScroll.addView(contentList)
        rightPanel.addView(contentScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        body.addView(rightPanel)
        root.addView(body, FrameLayout.LayoutParams(-1, -1))

        // Reusable inline Glass Modal inside Settings (Webhook & Dashboard Widget inputs)
        val mBackdrop = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.parseColor("#6605070B"))
            isClickable = true
            setOnClickListener { hideSettingsModal() }
        }
        val mPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.72f, 0.28f, 22f, "#14171D")
            setPadding(u(22), u(20), u(22), u(20))
            isClickable = true
            elevation = u(24).toFloat()
        }
        mBackdrop.addView(mPanel, FrameLayout.LayoutParams(u(420), -2, Gravity.CENTER))
        settingsModalBackdrop = mBackdrop
        settingsModalPanel = mPanel
        root.addView(mBackdrop, FrameLayout.LayoutParams(-1, -1))

        setContentView(root)
        enableImmersiveFullscreen()
    }

    private fun showSettingsModal(title: String, buildContent: (LinearLayout) -> Unit, initialFocus: View? = null) {
        val bd = settingsModalBackdrop ?: return
        val panel = settingsModalPanel ?: return
        panel.removeAllViews()
        panel.addView(TextView(this).apply {
            text = title; textSize = sp(17f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(0, 0, 0, u(12))
        })
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        buildContent(inner)
        panel.addView(inner)
        bd.visibility = View.VISIBLE
        bd.animate().alpha(1f).setDuration(140).start()
        panel.post { (initialFocus ?: inner.getChildAt(0))?.requestFocus() }
    }

    private fun hideSettingsModal() {
        val bd = settingsModalBackdrop ?: return
        bd.animate().alpha(0f).setDuration(110).withEndAction {
            bd.visibility = View.GONE
            val target = lastContentFocusKey?.let { focusableByKey[it] } ?: firstContentRow
            target?.requestFocus()
        }.start()
    }

    private fun renderSidebar() {
        sidebarList.removeAllViews()
        sidebarRowViews.clear()
        val accent = accentColor()
        categories.forEachIndexed { idx, cat ->
            val active = idx == selectedCategory
            val badgeCol = GlassUi.parseColorSafe(cat.badgeHex, accent)
            val idleActiveBg = GlassUi.solidRounded(
                this@SettingsActivity,
                Color.argb(52, Color.red(accent), Color.green(accent), Color.blue(accent)),
                13f,
                Color.argb(128, Color.red(accent), Color.green(accent), Color.blue(accent))
            )
            val idleInactiveBg = GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 13f)
            val focusBg = GlassUi.solidRounded(this@SettingsActivity, Color.WHITE, 13f)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (active) idleActiveBg else idleInactiveBg
                setPadding(u(10), u(8), u(10), u(8))
                isFocusable = true; isClickable = true
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(4) }
            }
            val iconBadge = FrameLayout(this).apply {
                background = GlassUi.solidRounded(this@SettingsActivity, badgeCol, 8f)
                layoutParams = LinearLayout.LayoutParams(u(28), u(28))
                addView(GlassUi.tintedIcon(this@SettingsActivity, cat.iconRes, Color.WHITE, 15).apply {
                    (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                })
            }
            val label = TextView(this).apply {
                text = cat.title; textSize = sp(13f)
                typeface = if (active) uiFontBold else uiFont
                setTextColor(if (active) Color.WHITE else Color.parseColor("#DCE6F5"))
                setPadding(u(10), 0, 0, 0)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            val chev = GlassUi.tintedIcon(
                this, R.drawable.ic_chevron_right,
                if (active) Color.WHITE else Color.argb(90, 255, 255, 255),
                12
            )
            row.addView(iconBadge); row.addView(label); row.addView(chev)
            row.tag = Triple(iconBadge, label, chev)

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
                    v.background = focusBg
                    label.typeface = uiFontBold
                    label.setTextColor(Color.parseColor("#111318"))
                    chev.drawable?.mutate()?.setTint(Color.parseColor("#111318"))
                } else {
                    applySidebarRowIdle(idx, v, label, chev)
                }
            }
            sidebarRowViews.add(row)
            sidebarList.addView(row)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun updateSidebarHighlights() {
        sidebarRowViews.forEachIndexed { idx, row ->
            val triple = row.tag as? Triple<FrameLayout, TextView, ImageView> ?: return@forEachIndexed
            if (!row.hasFocus()) applySidebarRowIdle(idx, row, triple.second, triple.third)
        }
    }

    private fun applySidebarRowIdle(idx: Int, v: View, label: TextView, chev: ImageView) {
        val isSel = idx == selectedCategory
        val ac = accentColor()
        v.background = if (isSel) GlassUi.solidRounded(
            this@SettingsActivity,
            Color.argb(52, Color.red(ac), Color.green(ac), Color.blue(ac)),
            13f,
            Color.argb(128, Color.red(ac), Color.green(ac), Color.blue(ac))
        ) else GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 13f)
        label.typeface = if (isSel) uiFontBold else uiFont
        label.setTextColor(if (isSel) Color.WHITE else Color.parseColor("#DCE6F5"))
        chev.drawable?.mutate()?.setTint(if (isSel) Color.WHITE else Color.argb(90, 255, 255, 255))
    }

    private fun rerenderPreservingFocus(targetKey: String? = lastContentFocusKey) {
        val prevY = contentScroll.scrollY
        renderContent(preserveFocusKey = targetKey, preserveScrollY = prevY)
    }

    private fun renderContent(preserveFocusKey: String? = null, preserveScrollY: Int = 0) {
        contentList.removeAllViews()
        focusableByKey.clear()
        firstContentRow = null
        if (preserveFocusKey == null) {
            contentScroll.scrollTo(0, 0)
        }
        val cat = categories[selectedCategory]
        val accent = accentColor()
        val settings = settingsObj()
        val themeName = state.optJSONObject("theme_style")?.optString("name", "Glass") ?: "Glass"
        val clockStyle = settings.optString("clock_style", "mond")
        val clockName = clockStyle.replace("_", " ").uppercase(Locale.getDefault())
        val langName = when (settings.optString("language", "en")) {
            "hi" -> "हिन्दी (Hindi)"
            "es" -> "Español (Spanish)"
            "ta" -> "தமிழ் (Tamil)"
            else -> "English"
        }

        contentTitle.text = cat.title
        contentSubtitle.text = cat.subtitle
        headerBadge.text = themeName.uppercase(Locale.getDefault())
        headerBadge.setTextColor(accent)
        headerBadge.background = GlassUi.solidRounded(
            this,
            Color.argb(40, Color.red(accent), Color.green(accent), Color.blue(accent)),
            10f,
            Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent))
        )

        when (cat.id) {
            "appearance" -> {
                addThemeHeroPreview(themeName)
                addWallpaperGallerySection(settings)
                addSection("GLASS & LIGHTING") { group ->
                    addActionRow(group, R.drawable.ic_palette, "#6366F1", "Cycle Theme Preset", "Liquid Glass, Cinema, Minimal, Aurora, Rose, Emerald & more", themeName) {
                        NativeBridge.nativeCycleTheme(nativeHandle); saveConfig(); refreshState(); renderSidebar(); rerenderPreservingFocus("action:Cycle Theme Preset")
                    }
                    addGlassOpacityRow(group, settings)
                    addCornerRadiusRow(group, settings)
                    addNightDimRow(group, settings)
                    addToggleRow(group, R.drawable.ic_moon, "#818CF8", "Night Warm Tint", "Warm amber overlay for late-night viewing", "night_mode_enabled", settings)
                    addToggleRow(group, R.drawable.ic_sun, "#F59E0B", "Auto Day / Night", "Enable warm tint automatically from 9 PM – 6 AM", "auto_day_night", settings)
                    addToggleRow(group, R.drawable.ic_sparkles, "#0EA5E9", "Ambient Glow Halo", "Soft accent radial halo behind the clock", "ambient_glow_enabled", settings)
                    val customFont = File(filesDir, "custom_uploaded.ttf")
                    if (customFont.exists()) {
                        addActionRow(group, R.drawable.ic_edit, "#F43F5E", "Reset Custom Font", "Revert back to built-in Glass TvOs typography", "Reset") {
                            try { customFont.delete() } catch (_: Exception) {}
                            Toast.makeText(this, "Font reset — restart or return Home to apply", Toast.LENGTH_SHORT).show()
                            rerenderPreservingFocus("action:Cycle Theme Preset")
                        }
                    }
                }
                addSection("MOTION & INTERACTION") { group ->
                    addToggleRow(group, R.drawable.ic_sparkles, "#A855F7", "Dynamic Focus Glow", "Crossfade ambient color to match focused app icon", "dynamic_focus_glow", settings)
                    addToggleRow(group, R.drawable.ic_display, "#38BDF8", "3D Parallax Tilt & Sheen", "Subtle perspective tilt and light reflection on D-pad focus", "card_tilt_sheen_enabled", settings)
                    addToggleRow(group, R.drawable.ic_accessibility, "#10B981", "Reduced Motion", "Replace slides, tilts & staggers with quick crossfades", "reduced_motion", settings)
                    addToggleRow(group, R.drawable.ic_volume, "#EC4899", "UI Navigation Sounds", "Soft ticks on D-pad focus and clicks", "ui_sounds_enabled", settings)
                }
                addSection("SEASONAL") { group ->
                    addToggleRow(group, R.drawable.ic_palette, "#F97316", "Auto Seasonal Themes", "Apply subtle Festival / Monsoon / Winter looks by date", "seasonal_theme_auto", settings)
                }
            }
            "home" -> {
                val previewContainer = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = GlassUi.glassPanel(this@SettingsActivity, 0.34f, 0.24f, 20f, "#121418")
                    setPadding(u(16), u(14), u(16), u(14))
                    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
                }
                contentList.addView(previewContainer)
                renderMiniDockPreview(previewContainer, settings.optDouble("dock_scale", 0.82).toFloat(), settings.optString("dock_icon_shape", "squircle"))

                addSection("DOCK STYLE & BEHAVIOR") { group ->
                    addDockSizeRow(group, settings, previewContainer)
                    val curShape = settings.optString("dock_icon_shape", "squircle")
                    addActionRow(group, R.drawable.ic_display, "#8B5CF6", "Dock Icon Shape", "Switch between Squircle, Circle & Rounded Square icons", curShape.replaceFirstChar { it.uppercase(Locale.getDefault()) }) {
                        val next = when (curShape) { "squircle" -> "circle"; "circle" -> "square"; else -> "squircle" }
                        NativeBridge.nativeSetDockIconShape(nativeHandle, next)
                        saveConfig(); refreshState(); rerenderPreservingFocus("action:Dock Icon Shape")
                    }
                    addToggleRow(group, R.drawable.ic_home, "#0EA5E9", "Floating Glass Dock", "Show the bottom pinned favorite apps dock on Home", "show_dock", settings)
                    addToggleRow(group, R.drawable.ic_sparkles, "#F59E0B", "Show Dock App Tooltip", "Display app name pill above the focused dock icon", "show_dock_tooltip", settings)
                    addToggleRow(group, R.drawable.ic_sliders, "#6366F1", "Morph Dock into Nav Line", "Collapse dock into an iPhone-style wide white pill in App Drawer", "dock_morph_nav_line", settings)
                    addToggleRow(group, R.drawable.ic_play, "#F43F5E", "Top Shelf (Continue Watching)", "Show Watch Next / Now Playing resume card above Dock", "show_top_shelf", settings)
                }
                addSection("APP DRAWER & CARD SIZES") { group ->
                    val cardStyle = settings.optString("drawer_card_style", "banner")
                    addActionRow(
                        group, R.drawable.ic_apps_grid, "#14B8A6",
                        "Drawer Card Style",
                        "Uniform Tiles fix mismatched white/grey Android TV banners",
                        if (cardStyle == "uniform_tile") "Uniform Tiles" else "TV Banners"
                    ) {
                        val next = if (cardStyle == "uniform_tile") "banner" else "uniform_tile"
                        NativeBridge.nativeSetDrawerCardStyle(nativeHandle, next)
                        saveConfig(); refreshState(); rerenderPreservingFocus("action:Drawer Card Style")
                    }
                    val curCols = settings.optInt("drawer_columns", 4).coerceIn(3, 6)
                    addActionRow(group, R.drawable.ic_sliders, "#0EA5E9", "Drawer Grid Columns", "Number of apps per row in App Drawer (3–6)", "$curCols cols") {
                        val next = if (curCols >= 6) 3 else curCols + 1
                        NativeBridge.nativeSetDrawerColumns(nativeHandle, next)
                        saveConfig(); refreshState(); rerenderPreservingFocus("action:Drawer Grid Columns")
                    }
                    addDrawerCardSizeRow(group, settings)
                    addToggleRow(group, R.drawable.ic_edit, "#A855F7", "Show App Labels", "Display app titles underneath cards in App Drawer", "show_app_labels", settings)
                }
                addDockAppsManagerSection()
                addSection("STATUS & OVERLAYS") { group ->
                    addToggleRow(group, R.drawable.ic_tv, "#6366F1", "Show Brand Logo & Name", "Show or hide the 'Glass TvOs' logo in the top-left corner", "show_brand_header", settings)
                    addToggleRow(group, R.drawable.ic_palette, "#A855F7", "Show Theme Badge", "Display the small theme pill next to the brand name", "show_theme_badge", settings)
                    addToggleRow(group, R.drawable.ic_user, "#14B8A6", "Live Glance Strip", "Show active profile, weather, alerts, and Now Playing pill", "show_glance_strip", settings)
                    addToggleRow(group, R.drawable.ic_cloud, "#38BDF8", "Live Weather Pill", "Keyless hourly weather temperature inside Glance Strip", "show_weather_pill", settings)
                    addToggleRow(group, R.drawable.ic_memory, "#10B981", "Performance HUD", "Show live RAM and free storage overlay in top-right", "show_perf_hud", settings)
                }
                addHiddenAppsVaultSection()
            }
            "clock" -> {
                addClockHeroPreview(clockStyle, settings.optBoolean("use_24h_clock", false))
                addSection("CLOCK STYLE") { group ->
                    addActionRow(group, R.drawable.ic_clock, "#F59E0B", "Clock Face", "Switch between Mond, Stacked Color, and Minimal", clockName) {
                        NativeBridge.nativeCycleClockStyle(nativeHandle); saveConfig(); refreshState(); rerenderPreservingFocus("action:Clock Face")
                    }
                    addToggleRow(group, R.drawable.ic_clock, "#0EA5E9", "Show Hero Clock", "Display large centerpiece clock on Home screen", "show_clock_widget", settings)
                    addToggleRow(group, R.drawable.ic_clock, "#6366F1", "24-Hour Format", "Display 14:30 instead of 2:30 PM", "use_24h_clock", settings)
                }
                addSection("AERIAL SCREENSAVER") { group ->
                    addToggleRow(group, R.drawable.ic_tv, "#14B8A6", "4K Aerial Video Mode", "Play looping aerial.mp4 behind OLED-safe screensaver clock", "screensaver_video_enabled", settings)
                    addToggleRow(group, R.drawable.ic_volume, "#EC4899", "Ambient Rain Soundscape", "Gentle filtered rain audio during screensaver", "screensaver_ambient_sound", settings)
                    addActionRow(group, R.drawable.ic_display, "#64748B", "System Screensaver Settings", "Select Glass TvOs Aerial as default Daydream", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_DREAM_SETTINGS)
                    }
                }
            }
            "media" -> {
                addSection("MEDIA & INTEGRATIONS") { group ->
                    addToggleRow(group, R.drawable.ic_play, "#F43F5E", "Watch Next Integration", "Pull Continue Watching metadata from Android TV apps", "watch_next_enabled", settings)
                    addToggleRow(group, R.drawable.ic_bell, "#6366F1", "Notifications in Control Center", "Capture non-media TV alerts into Alerts inbox", "notifications_in_cc", settings)
                    addToggleRow(group, R.drawable.ic_gamepad, "#8B5CF6", "Retro & Cloud Gaming Hub", "Group emulators, RetroArch, Moonlight & Steam Link", "gaming_hub_enabled", settings)
                    addToggleRow(group, R.drawable.ic_usb, "#F59E0B", "USB / Storage Auto-Prompt", "Show glass toast pill when USB drives attach", "usb_prompt_enabled", settings)
                    addToggleRow(group, R.drawable.ic_qr, "#0EA5E9", "Phone Companion Web Remote", "Token-paired Wi-Fi D-pad, media, search & upload server (:8787)", "qr_remote_enabled", settings)
                    val webhook = settings.optString("home_assistant_webhook", "")
                    addActionRow(
                        group, R.drawable.ic_sparkles, "#38BDF8",
                        "Home Assistant Webhook",
                        if (webhook.isBlank()) "POST scene trigger when turning on Night Tint" else webhook,
                        if (webhook.isBlank()) "Set URL" else "Edit"
                    ) {
                        showWebhookModal(webhook)
                    }
                }
                addWidgetsManagerSection()
                addSection("PERMISSIONS") { group ->
                    addActionRow(group, R.drawable.ic_accessibility, "#10B981", "Home Button Remap Service", "Override Google TV / Fire OS Home button without stock flash", "Enable") {
                        GlassUi.openSystemAction(this, Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_bell, "#6366F1", "Media Notification Access", "Enable live Now Playing track, controls & Alerts inbox", "Enable") {
                        GlassUi.openSystemAction(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    }
                }
            }
            "profiles" -> {
                addSection("FAMILY & ACCESSIBILITY") { group ->
                    addToggleRow(group, R.drawable.ic_shield, "#EC4899", "Kids Bedtime Curfew", "Limit media apps after curfew hour", "kids_curfew_enabled", settings)
                    val curfewHr = settings.optInt("kids_curfew_hour", 21).coerceIn(17, 23)
                    addActionRow(group, R.drawable.ic_clock, "#F43F5E", "Curfew Start Hour", "Daily bedtime lock hour for Kids profile (17:00–23:00)", "$curfewHr:00") {
                        val next = if (curfewHr >= 23) 17 else curfewHr + 1
                        NativeBridge.nativeSetKidsCurfewHour(nativeHandle, next)
                        saveConfig(); refreshState(); rerenderPreservingFocus("action:Curfew Start Hour")
                    }
                    addActionRow(group, R.drawable.ic_lock, "#A855F7", "Change Kids / Lock PIN", "Protect locked apps & Kids profile (default: 0000)", "Change") {
                        showChangePinModal()
                    }
                    addToggleRow(group, R.drawable.ic_accessibility, "#0EA5E9", "Senior High-Contrast Mode", "Larger dock icons, bold banner titles & stronger spacing", "senior_high_contrast", settings)
                    addToggleRow(group, R.drawable.ic_wifi, "#F59E0B", "Party / Guest Mode", "Lock personal apps and settings for visitors", "party_guest_mode", settings)
                }
                addSection("RECOVERY") { group ->
                    addActionRow(group, R.drawable.ic_shield, "#10B981", "Reset Safe Mode", "Tip: hold BACK for 2.5s on Home if a custom theme/font breaks", "Reset") {
                        if (nativeHandle != 0L) {
                            NativeBridge.nativeResetSafeMode(nativeHandle)
                            saveConfig(); refreshState(); renderSidebar(); rerenderPreservingFocus("action:Reset Safe Mode")
                            Toast.makeText(this, "Reset to Minimal Safe Mode", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            "system" -> {
                addSystemStatusHero()
                addSection("PRIMARY ANDROID TV SETTINGS") { group ->
                    addActionRow(group, R.drawable.ic_settings, "#0EA5E9", "Main Android TV Settings", "Open the full system Settings app", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_wifi, "#3B82F6", "Network & Internet", "Configure Wi-Fi, Ethernet & proxy", if (isNetworkConnected()) "Online" else "Offline") {
                        GlassUi.openSystemAction(this, Settings.ACTION_WIFI_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_bluetooth, "#6366F1", "Remotes & Bluetooth", "Pair remotes, controllers & headphones", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_BLUETOOTH_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_display, "#8B5CF6", "Display & Resolution", "Picture mode, HDMI, HDR & brightness", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_DISPLAY_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_volume, "#EC4899", "Sound & Audio Output", "Volume, Dialogue Boost, HDMI ARC / optical", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_SOUND_SETTINGS)
                    }
                }
                addSection("SYSTEM, APPS & ACCESSIBILITY") { group ->
                    addActionRow(group, R.drawable.ic_captions, "#14B8A6", "Accessibility Captions", "Subtitle size, background & styles", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_CAPTIONING_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_folder, "#F59E0B", "Storage & USB Drives", "Check free space and browse attached drives", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_apps_grid, "#10B981", "Installed Applications", "Uninstall, clear cache & inspect app info", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_home, "#0EA5E9", "Default Home App", "Set Glass TvOs as your TV's default launcher", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_HOME_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_clock, "#64748B", "Date, Time & Timezone", "Automatic network time & timezone", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_DATE_SETTINGS)
                    }
                    addActionRow(group, R.drawable.ic_tv, "#475569", "About Device", "Android version, model, IP & build number", "Open") {
                        GlassUi.openSystemAction(this, Settings.ACTION_DEVICE_INFO_SETTINGS)
                    }
                }
            }
            "about" -> {
                addSection("LANGUAGE & BACKUP") { group ->
                    addActionRow(group, R.drawable.ic_globe, "#0EA5E9", "UI Language", "Cycle English, Hindi, Spanish & Tamil", langName) {
                        if (nativeHandle != 0L) {
                            NativeBridge.nativeCycleLanguage(nativeHandle)
                            saveConfig(); refreshState(); rerenderPreservingFocus("action:UI Language")
                        }
                    }
                    addActionRow(group, R.drawable.ic_download, "#10B981", "Backup Config to Downloads", "Export settings, dock order, pins & labels to shared storage", "Backup") {
                        exportBackupToDownloads()
                    }
                    addActionRow(group, R.drawable.ic_palette, "#6366F1", "Export Shareable Theme", "Write current Glass theme JSON next to config", "Export") {
                        if (nativeHandle != 0L) {
                            try {
                                val f = File(filesDir, "glass_tvos_theme.json")
                                f.writeText(NativeBridge.nativeExportThemeJson(nativeHandle))
                                Toast.makeText(this, "Theme saved to ${f.name}", Toast.LENGTH_LONG).show()
                            } catch (_: Exception) {}
                        }
                    }
                }
                addSection("UPDATES & ABOUT GLASS TVOS") { group ->
                    addActionRow(group, R.drawable.ic_sync, "#0EA5E9", "Check for Updates", "Query GitHub Releases for newer signed APK builds", "Check") {
                        checkForUpdates()
                    }
                    addActionRow(group, R.drawable.ic_check, "#14B8A6", "Version", "Rust Core + Liquid Glass Android TV Launcher", "v${installedVersionName()}") {}
                    addActionRow(group, R.drawable.ic_shield, "#64748B", "Architecture", "Pure Rust core (.so) + Native Kotlin TV UI", "Release") {}
                }
            }
        }

        if (preserveFocusKey != null) {
            contentScroll.post {
                contentScroll.scrollTo(0, preserveScrollY)
                focusableByKey[preserveFocusKey]?.requestFocus()
            }
        }
    }

    private fun showWebhookModal(currentUrl: String) {
        val input = android.widget.EditText(this).apply {
            hint = "http://homeassistant.local:8123/api/webhook/..."
            setText(currentUrl)
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
            textSize = sp(12.5f)
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.28f, 12f, "#FFFFFF")
            setPadding(u(12), u(10), u(12), u(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
        }
        showSettingsModal("Home Assistant Webhook", { inner ->
            inner.addView(input)
            addActionRow(inner, R.drawable.ic_check, "#10B981", "Save Webhook URL", "Blank disables smart home trigger", "Save") {
                if (nativeHandle != 0L) {
                    val raw = input.text.toString().trim()
                    val lower = raw.lowercase()
                    if (raw.isNotEmpty() && !lower.startsWith("http://") && !lower.startsWith("https://")) {
                        Toast.makeText(this, "Webhook URL must start with http:// or https://", Toast.LENGTH_SHORT).show()
                        return@addActionRow
                    }
                    NativeBridge.nativeSetHomeAssistantWebhook(nativeHandle, raw)
                    saveConfig(); refreshState(); hideSettingsModal(); rerenderPreservingFocus("action:Home Assistant Webhook")
                }
            }
            addActionRow(inner, R.drawable.ic_close, "#64748B", "Cancel", "", "Close") { hideSettingsModal() }
        }, input)
    }

    private fun addWidgetsManagerSection() {
        val widgets = state.optJSONArray("widgets") ?: JSONArray()
        addSection("CUSTOM DASHBOARD WIDGETS") { group ->
            addActionRow(group, R.drawable.ic_sparkles, "#38BDF8", "Add Dashboard Widget", "Add here or create/upload .json via Phone QR Remote (:8787)", "Add") {
                showAddWidgetModal()
            }
            for (i in 0 until widgets.length()) {
                val w = widgets.optJSONObject(i) ?: continue
                val id = w.optString("id")
                val title = w.optString("title")
                val value = w.optString("value")
                addActionRow(group, R.drawable.ic_check, w.optString("accent_hex", "#38BDF8"), "$title: $value", "Press OK to remove widget from Home", "Remove") {
                    if (nativeHandle != 0L) {
                        NativeBridge.nativeRemoveWidget(nativeHandle, id)
                        saveConfig(); refreshState(); rerenderPreservingFocus("action:Add Dashboard Widget")
                    }
                }
            }
        }
    }

    private fun showAddWidgetModal() {
        val titleIn = android.widget.EditText(this).apply {
            hint = "Title (e.g. NAS or Server)"
            setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#9CA3AF"))
            textSize = sp(12.5f)
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.28f, 12f, "#FFFFFF")
            setPadding(u(12), u(10), u(12), u(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(8) }
        }
        val valIn = android.widget.EditText(this).apply {
            hint = "Value (e.g. Online or 84% Free)"
            setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#9CA3AF"))
            textSize = sp(12.5f)
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.28f, 12f, "#FFFFFF")
            setPadding(u(12), u(10), u(12), u(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
        }
        showSettingsModal("Add Dashboard Widget", { inner ->
            inner.addView(titleIn)
            inner.addView(valIn)
            addActionRow(inner, R.drawable.ic_check, "#10B981", "Save Widget", "Appears cleanly below Top Bar on Home", "Add") {
                val t = titleIn.text.toString().trim()
                val v = valIn.text.toString().trim()
                if (t.isNotEmpty() && nativeHandle != 0L) {
                    val id = t.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").take(24)
                    NativeBridge.nativeAddWidget(nativeHandle, id, t, v, accentHex())
                    saveConfig(); refreshState(); hideSettingsModal(); rerenderPreservingFocus("action:Add Dashboard Widget")
                }
            }
            addActionRow(inner, R.drawable.ic_close, "#64748B", "Cancel", "", "Close") { hideSettingsModal() }
        }, titleIn)
    }

    /** Creates an authentic tvOS grouped rounded glass card container with section header above. */
    private fun addSection(label: String, populate: (LinearLayout) -> Unit) {
        contentList.addView(TextView(this).apply {
            text = label
            textSize = sp(10.5f)
            letterSpacing = 0.10f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#B8C7DC"))
            setPadding(u(10), u(8), u(10), u(6))
        })
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.20f, 0.20f, 18f, "#FFFFFF")
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
            clipChildren = false
            clipToPadding = false
        }
        populate(card)
        contentList.addView(card)
    }

    private fun addDividerIfNeeded(group: LinearLayout) {
        if (group.childCount > 0) {
            group.addView(View(this).apply {
                setBackgroundColor(Color.argb(34, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(-1, u(1).coerceAtLeast(1)).apply {
                    marginStart = u(54)
                    marginEnd = u(14)
                }
            })
        }
    }

    /** Live interactive theme accent swatch bar (click any swatch to switch theme immediately). */
    private fun addThemeHeroPreview(activeThemeName: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.34f, 0.26f, 20f, accentHex())
            setPadding(u(16), u(14), u(16), u(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
            clipChildren = false
            clipToPadding = false
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(this).apply {
            text = "Active Theme: $activeThemeName"
            textSize = sp(14f); typeface = uiFontBold; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        topRow.addView(TextView(this).apply {
            text = accentHex().uppercase(Locale.getDefault())
            textSize = sp(11.5f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(Color.WHITE)
        })
        card.addView(topRow)

        val swatchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, u(10), 0, 0)
            clipChildren = false
            clipToPadding = false
        }
        val presets = listOf(
            Triple("glass", "#38BDF8", "Glass"),
            Triple("cinema", "#60A5FA", "Cinema"),
            Triple("minimal", "#E2E8F0", "Minimal"),
            Triple("aurora", "#2DD4BF", "Aurora"),
            Triple("midnight_rose", "#F472B6", "Midnight Rose"),
            Triple("emerald", "#34D399", "Emerald"),
            Triple("festival_warm", "#F59E0B", "Festival Lantern"),
            Triple("monsoon_blue", "#0EA5E9", "Monsoon Rain")
        )
        val activeKey = state.optString("theme", "glass")
        presets.forEach { (key, hex, label) ->
            val col = GlassUi.parseColorSafe(hex)
            val isMatch = key == activeKey
            val swatch = FrameLayout(this).apply {
                contentDescription = label
                background = GlassUi.solidRounded(
                    this@SettingsActivity,
                    col,
                    14f,
                    if (isMatch) Color.WHITE else Color.argb(72, 255, 255, 255),
                    if (isMatch) 2.4f else 1f
                )
                isFocusable = true
                isClickable = true
                if (isMatch) {
                    addView(GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_check, Color.parseColor("#111318"), 14).apply {
                        (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                    })
                }
                setOnClickListener {
                    if (nativeHandle != 0L) {
                        NativeBridge.nativeSetThemeByName(nativeHandle, key)
                        saveConfig(); refreshState(); renderSidebar(); rerenderPreservingFocus("theme:$key")
                    }
                }
                setOnFocusChangeListener { v, hasFocus ->
                    if (hasFocus) lastContentFocusKey = "theme:$key"
                    v.animate().cancel()
                    v.animate().scaleX(if (hasFocus) 1.18f else 1f).scaleY(if (hasFocus) 1.18f else 1f).setDuration(120).start()
                    v.background = GlassUi.solidRounded(
                        this@SettingsActivity,
                        col,
                        14f,
                        if (hasFocus || isMatch) Color.WHITE else Color.argb(72, 255, 255, 255),
                        if (hasFocus) 3.0f else if (isMatch) 2.4f else 1f
                    )
                }
                layoutParams = LinearLayout.LayoutParams(u(28), u(28)).apply { marginEnd = u(8) }
            }
            focusableByKey["theme:$key"] = swatch
            swatchRow.addView(swatch)
        }
        card.addView(swatchRow)
        contentList.addView(card)
    }

    /** Visual 5-wallpaper Gallery Picker (+ Custom Uploaded slot) with live Settings backdrop crossfade. */
    private fun addWallpaperGallerySection(settings: JSONObject) {
        val activePreset = settings.optString("wallpaper_preset", "obsidian_wave")
        val accent = accentColor()
        val hasCustom = File(filesDir, "custom_wallpaper.png").exists()

        addSection("WALLPAPER GALLERY") { group ->
            val holder = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(u(12), u(12), u(12), u(12))
                clipChildren = false
                clipToPadding = false
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
            }
            val presets = mutableListOf(
                Triple("obsidian_wave", R.drawable.bg_glass_wallpaper, "Obsidian"),
                Triple("aurora_silk", R.drawable.wp_aurora, "Aurora"),
                Triple("crimson_dusk", R.drawable.wp_sunset, "Crimson"),
                Triple("violet_nebula", R.drawable.wp_nebula, "Nebula"),
                Triple("slate_minimal", R.drawable.wp_minimal, "Minimal")
            )
            presets.forEach { (key, resId, label) ->
                val isSelected = key == activePreset
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    isFocusable = true
                    isClickable = true
                    setPadding(u(3), u(3), u(3), u(5))
                    background = GlassUi.solidRounded(
                        this@SettingsActivity,
                        if (isSelected) Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.TRANSPARENT,
                        11f,
                        if (isSelected) accent else Color.TRANSPARENT,
                        1.8f
                    )
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = u(5) }
                }
                val thumbFrame = FrameLayout(this).apply {
                    layoutParams = LinearLayout.LayoutParams(-1, u(48))
                }
                GlassUi.roundedOutline(this, thumbFrame, 8f)
                val iv = ImageView(this).apply {
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setBackgroundColor(Color.parseColor("#121418"))
                }
                val cached = wpThumbCache[key]
                if (cached != null) {
                    iv.setImageBitmap(cached)
                } else {
                    thread(isDaemon = true) {
                        val bmp = try {
                            BitmapFactory.decodeResource(resources, resId, BitmapFactory.Options().apply {
                                inSampleSize = 8
                                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                            })
                        } catch (_: Exception) { null }
                        if (bmp != null) {
                            wpThumbCache[key] = bmp
                            runOnUiThread { if (!isDestroyed && !isFinishing) iv.setImageBitmap(bmp) }
                        }
                    }
                }
                thumbFrame.addView(iv, FrameLayout.LayoutParams(-1, -1))
                if (isSelected) {
                    val checkBadge = FrameLayout(this).apply {
                        background = GlassUi.solidRounded(this@SettingsActivity, accent, 8f)
                        addView(GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_check, Color.parseColor("#111318"), 10).apply {
                            (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                        })
                    }
                    thumbFrame.addView(checkBadge, FrameLayout.LayoutParams(u(16), u(16), Gravity.TOP or Gravity.END).apply {
                        topMargin = u(3); marginEnd = u(3)
                    })
                }
                val lbl = TextView(this).apply {
                    text = label; textSize = sp(10f)
                    typeface = if (isSelected) uiFontBold else uiFont
                    setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#C7CBD1"))
                    gravity = Gravity.CENTER
                    setPadding(0, u(4), 0, 0)
                    maxLines = 1
                }
                tile.addView(thumbFrame)
                tile.addView(lbl)
                tile.setOnClickListener {
                    if (nativeHandle != 0L) {
                        NativeBridge.nativeSetWallpaperPreset(nativeHandle, key)
                        saveConfig(); refreshState(); reloadBackdrop(key); rerenderPreservingFocus("wp:$key")
                        Toast.makeText(this, "Wallpaper set to $label", Toast.LENGTH_SHORT).show()
                    }
                }
                tile.setOnFocusChangeListener { v, hasFocus ->
                    if (hasFocus) lastContentFocusKey = "wp:$key"
                    v.animate().cancel()
                    v.animate().scaleX(if (hasFocus) 1.07f else 1f).scaleY(if (hasFocus) 1.07f else 1f).setDuration(110).start()
                    v.background = GlassUi.solidRounded(
                        this@SettingsActivity,
                        if (hasFocus) Color.argb(60, 255, 255, 255) else if (isSelected) Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.TRANSPARENT,
                        11f,
                        if (hasFocus) Color.WHITE else if (isSelected) accent else Color.TRANSPARENT,
                        if (hasFocus) 2.2f else 1.8f
                    )
                }
                focusableByKey["wp:$key"] = tile
                row.addView(tile)
            }
            holder.addView(row)
            if (hasCustom) {
                addActionRow(group, R.drawable.ic_upload, "#34D399", "Use Custom Uploaded Wallpaper", "Uploaded from Phone QR Remote (:8787)", if (activePreset == "custom") "Active" else "Apply") {
                    NativeBridge.nativeSetWallpaperPreset(nativeHandle, "custom")
                    saveConfig(); refreshState(); reloadBackdrop("custom"); rerenderPreservingFocus("action:Use Custom Uploaded Wallpaper")
                }
            }
            holder.addView(TextView(this).apply {
                text = "Tip: Open Phone QR Remote to upload any 4K photo from your phone over Wi-Fi."
                textSize = sp(10.5f); typeface = uiFont; setTextColor(Color.parseColor("#94A3B8"))
                setPadding(u(2), u(8), u(2), 0)
            })
            group.addView(holder, 0)
        }
    }

    /** Interactive slider for Liquid Glass surface opacity (20%–85%). */
    private fun addGlassOpacityRow(group: LinearLayout, settings: JSONObject) {
        addDividerIfNeeded(group)
        var level = settings.optDouble("glass_opacity", 0.44).toFloat().coerceIn(0.20f, 0.85f)
        val row = createBaseRow(R.drawable.ic_sparkles, "#38BDF8", "Glass Opacity", "Adjust frosted translucency on Dock & Control Center (20%–85%)")
        val valueText = TextView(this).apply {
            text = "${(level * 100).toInt()}%"
            textSize = sp(12.5f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(8), 0, u(4), 0)
        }
        row.addView(valueText)
        fun apply(delta: Float) {
            level = (level + delta).coerceIn(0.20f, 0.85f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetGlassOpacity(nativeHandle, level)
                saveConfig(); refreshState()
            }
            valueText.text = "${(level * 100).toInt()}%"
        }
        row.setOnClickListener { apply(if (level >= 0.80f) -0.55f else 0.10f) }
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { apply(0.05f); true }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (level > 0.21f) { apply(-0.05f); true } else { sidebarRowViews.getOrNull(selectedCategory)?.requestFocus(); true }
                else -> false
            } else false
        }
        group.addView(row)
    }

    /** Interactive slider for Corner Radius scale (60%–140%). */
    private fun addCornerRadiusRow(group: LinearLayout, settings: JSONObject) {
        addDividerIfNeeded(group)
        var scale = settings.optDouble("corner_radius_scale", 1.0).toFloat().coerceIn(0.60f, 1.40f)
        val row = createBaseRow(R.drawable.ic_display, "#A855F7", "Corner Roundness", "Scale corner curvature across Dock, Drawer & Control Center")
        val valueText = TextView(this).apply {
            text = "${(scale * 100).toInt()}%"
            textSize = sp(12.5f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(8), 0, u(4), 0)
        }
        row.addView(valueText)
        fun apply(delta: Float) {
            scale = (scale + delta).coerceIn(0.60f, 1.40f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetCornerRadiusScale(nativeHandle, scale)
                saveConfig(); refreshState()
            }
            valueText.text = "${(scale * 100).toInt()}%"
        }
        row.setOnClickListener { apply(if (scale >= 1.35f) -0.70f else 0.10f) }
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { apply(0.10f); true }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (scale > 0.62f) { apply(-0.10f); true } else { sidebarRowViews.getOrNull(selectedCategory)?.requestFocus(); true }
                else -> false
            } else false
        }
        group.addView(row)
    }

    /** Interactive slider for App Drawer card height & uniform icon scale (75%–125%). */
    private fun addDrawerCardSizeRow(group: LinearLayout, settings: JSONObject) {
        addDividerIfNeeded(group)
        var scale = settings.optDouble("drawer_card_scale", 1.0).toFloat().coerceIn(0.75f, 1.25f)
        val row = createBaseRow(R.drawable.ic_display, "#EC4899", "Drawer Card Size", "Scale height & icon size of App Drawer tiles (75%–125%)")
        val valueText = TextView(this).apply {
            text = "${(scale * 100).toInt()}%"
            textSize = sp(12.5f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(8), 0, u(4), 0)
        }
        row.addView(valueText)
        fun apply(delta: Float) {
            scale = (scale + delta).coerceIn(0.75f, 1.25f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetDrawerCardScale(nativeHandle, scale)
                saveConfig(); refreshState()
            }
            valueText.text = "${(scale * 100).toInt()}%"
        }
        row.setOnClickListener { apply(if (scale >= 1.20f) -0.45f else 0.10f) }
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) when (keyCode) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> { apply(0.05f); true }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (scale > 0.76f) { apply(-0.05f); true } else { sidebarRowViews.getOrNull(selectedCategory)?.requestFocus(); true }
                else -> false
            } else false
        }
        group.addView(row)
    }

    /** Lets users pin, unpin, and reorder Dock apps directly inside Settings -> Home & Dock! */
    private fun addDockAppsManagerSection() {
        val dockApps = state.optJSONArray("dock_apps") ?: JSONArray()
        val allApps = state.optJSONArray("apps") ?: JSONArray()
        val pinnedSet = mutableSetOf<String>()
        for (i in 0 until dockApps.length()) pinnedSet.add(dockApps.getJSONObject(i).optString("package_name"))

        addSection("MANAGE DOCK APPS (PIN & REORDER)") { group ->
            if (allApps.length() == 0) {
                addActionRow(group, R.drawable.ic_home, "#64748B", "Open Home First", "Launcher populates installed apps list automatically", "Empty") {}
                return@addSection
            }
            for (i in 0 until dockApps.length()) {
                val app = dockApps.getJSONObject(i)
                val pkg = app.optString("package_name")
                val label = app.optString("label")
                addActionRow(group, R.drawable.ic_home, "#0EA5E9", "#${i + 1}  $label", "Press OK to unpin · Left/Right D-pad moves order on Dock", "Pinned") {
                    if (nativeHandle != 0L) {
                        NativeBridge.nativeTogglePinApp(nativeHandle, pkg)
                        saveConfig(); refreshState(); rerenderPreservingFocus("dock_pin:$pkg")
                    }
                }
                val addedRow = group.getChildAt(group.childCount - 1)
                if (addedRow != null) focusableByKey["dock_pin:$pkg"] = addedRow
                addedRow?.setOnKeyListener { _, keyCode, event ->
                    if (event.action == KeyEvent.ACTION_DOWN) when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (nativeHandle != 0L && NativeBridge.nativeMoveDockApp(nativeHandle, pkg, 1)) {
                                saveConfig(); refreshState(); rerenderPreservingFocus("dock_pin:$pkg"); true
                            } else false
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (i > 0 && nativeHandle != 0L && NativeBridge.nativeMoveDockApp(nativeHandle, pkg, -1)) {
                                saveConfig(); refreshState(); rerenderPreservingFocus("dock_pin:$pkg"); true
                            } else {
                                sidebarRowViews.getOrNull(selectedCategory)?.requestFocus(); true
                            }
                        }
                        else -> false
                    } else false
                }
            }
            var shownUnpinned = 0
            for (i in 0 until allApps.length()) {
                if (shownUnpinned >= 12) break
                val app = allApps.getJSONObject(i)
                val pkg = app.optString("package_name")
                if (pkg in pinnedSet) continue
                val label = app.optString("label")
                shownUnpinned++
                addActionRow(group, R.drawable.ic_apps_grid, "#64748B", label, pkg, "Pin") {
                    if (nativeHandle != 0L) {
                        if (dockApps.length() >= 6) {
                            Toast.makeText(this, "Dock holds up to 6 pinned apps — unpin one first", Toast.LENGTH_SHORT).show()
                        } else {
                            NativeBridge.nativeTogglePinApp(nativeHandle, pkg)
                            saveConfig(); refreshState(); rerenderPreservingFocus("dock_pin:$pkg")
                        }
                    }
                }
            }
        }
    }

    /** Lists hidden apps from config and lets users unhide them directly in Settings. */
    private fun addHiddenAppsVaultSection() {
        val hiddenPkgs = try {
            val cfg = if (configFile.exists()) JSONObject(configFile.readText()) else JSONObject()
            val arr = cfg.optJSONArray("hidden_packages") ?: JSONArray()
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            emptyList()
        }
        addSection("HIDDEN APPS VAULT") { group ->
            if (hiddenPkgs.isEmpty()) {
                addActionRow(group, R.drawable.ic_shield, "#64748B", "No Hidden Apps", "Long-press OK on any app tile to hide it from the drawer", "Empty") {}
            } else {
                hiddenPkgs.forEach { pkg ->
                    val label = try {
                        val ai = packageManager.getApplicationInfo(pkg, 0)
                        packageManager.getApplicationLabel(ai).toString()
                    } catch (_: Exception) {
                        pkg.substringAfterLast('.')
                    }
                    addActionRow(group, R.drawable.ic_lock, "#F43F5E", label, pkg, "Unhide") {
                        if (nativeHandle != 0L) {
                            NativeBridge.nativeToggleHideApp(nativeHandle, pkg)
                            saveConfig(); refreshState(); rerenderPreservingFocus("action:No Hidden Apps")
                            Toast.makeText(this, "Restored $label to App Drawer", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun installedVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "2.4.0"
    } catch (_: Exception) {
        "2.4.0"
    }

    /** Frosted glass modal to change the Kids / Locked Apps PIN safely. */
    private fun showChangePinModal() {
        val curIn = android.widget.EditText(this).apply {
            hint = "Current PIN (default: 0000)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#9CA3AF"))
            textSize = sp(12.5f)
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.28f, 12f, "#FFFFFF")
            setPadding(u(12), u(10), u(12), u(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(8) }
        }
        val newIn = android.widget.EditText(this).apply {
            hint = "New PIN (4–8 digits)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#9CA3AF"))
            textSize = sp(12.5f)
            background = GlassUi.glassPanel(this@SettingsActivity, 0.16f, 0.28f, 12f, "#FFFFFF")
            setPadding(u(12), u(10), u(12), u(10))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
        }
        showSettingsModal("Change Kids / Lock PIN", { inner ->
            inner.addView(curIn)
            inner.addView(newIn)
            addActionRow(inner, R.drawable.ic_lock, "#A855F7", "Save New PIN", "Applies to locked apps & Kids profile", "Save") {
                if (nativeHandle == 0L) return@addActionRow
                val cur = curIn.text.toString().trim()
                val next = newIn.text.toString().trim()
                if (!NativeBridge.nativeVerifyPin(nativeHandle, cur)) {
                    Toast.makeText(this, "Current PIN is incorrect", Toast.LENGTH_SHORT).show()
                    return@addActionRow
                }
                if (next.length !in 4..8 || !next.all { it in '0'..'9' }) {
                    Toast.makeText(this, "New PIN must be 4 to 8 digits", Toast.LENGTH_SHORT).show()
                    return@addActionRow
                }
                if (NativeBridge.nativeSetProfilePin(nativeHandle, "kids", next)) {
                    saveConfig(); refreshState(); hideSettingsModal()
                    Toast.makeText(this, "PIN updated!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Could not update PIN", Toast.LENGTH_SHORT).show()
                }
            }
            addActionRow(inner, R.drawable.ic_close, "#64748B", "Cancel", "", "Close") { hideSettingsModal() }
        }, curIn)
    }

    /** Exports config JSON to Download/GlassTvOsBackup with scoped-storage fallback (secrets & PIN redacted). */
    private fun exportBackupToDownloads() {
        saveConfigNow(async = false)
        val rawPayload = try { configFile.readText() } catch (_: Exception) { "{}" }
        val payload = try {
            val root = JSONObject(rawPayload)
            root.optJSONObject("settings")?.put("home_assistant_webhook", "")
            root.remove("kids_pin_hash")
            root.toString(2)
        } catch (_: Exception) {
            rawPayload
        }
        val targetDirs = listOfNotNull(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "GlassTvOsBackup"),
            getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { File(it, "GlassTvOsBackup") },
            filesDir
        )
        for (dir in targetDirs) {
            try {
                if (!dir.exists()) dir.mkdirs()
                val outFile = File(dir, "glass_tvos_config.json")
                outFile.writeText(payload)
                Toast.makeText(this, "Backup saved (secrets redacted): ${outFile.absolutePath}", Toast.LENGTH_LONG).show()
                return
            } catch (_: Exception) {}
        }
        Toast.makeText(this, "Saved internally to ${configFile.absolutePath}", Toast.LENGTH_LONG).show()
    }

    /** Queries GitHub Releases API and offers verified in-app APK download + install. */
    private fun checkForUpdates() {
        val currentVer = installedVersionName()
        Toast.makeText(this, "Checking GitHub Releases…", Toast.LENGTH_SHORT).show()
        thread(isDaemon = true) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://api.github.com/repos/imursatyam/glass-tvos/releases/latest").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "GlassTvOs/$currentVer")
                }
                if (conn.responseCode == 200) {
                    val buf = CharArray(8192)
                    val sb = StringBuilder()
                    conn.inputStream.bufferedReader().use { r ->
                        while (sb.length < 256 * 1024) {
                            val n = r.read(buf)
                            if (n <= 0) break
                            sb.append(buf, 0, n)
                        }
                    }
                    val obj = JSONObject(sb.toString())
                    val tag = obj.optString("tag_name", "v$currentVer").removePrefix("v")
                    val notes = obj.optString("body", "").trim().take(280)
                    val allowedPrefix = "https://github.com/imursatyam/glass-tvos/releases/"
                    val rawHtmlUrl = obj.optString("html_url", "${allowedPrefix}latest")
                    val safeHtmlUrl = if (rawHtmlUrl.startsWith(allowedPrefix)) rawHtmlUrl else "${allowedPrefix}latest"
                    val apkAsset = obj.optJSONArray("assets")?.let { arr ->
                        (0 until arr.length())
                            .mapNotNull { arr.optJSONObject(it) }
                            .firstOrNull { it.optString("name").endsWith(".apk") }
                    }
                    val safeApkUrl = apkAsset?.optString("browser_download_url")?.takeIf { it.startsWith(allowedPrefix) }
                    val apkSizeMb = apkAsset?.optLong("size", 0L)?.let { if (it > 0L) String.format(Locale.US, "%.1f MB", it / (1024.0 * 1024.0)) else "" }.orEmpty()
                    val expectedSha256 = apkAsset?.optString("digest")?.removePrefix("sha256:")?.lowercase(Locale.ROOT)?.takeIf { it.length == 64 }
                    val newer = isNewerSemver(tag, currentVer)
                    runOnUiThread {
                        if (isDestroyed || isFinishing) return@runOnUiThread
                        if (newer) {
                            showUpdateAvailableModal(tag, apkSizeMb, notes, safeApkUrl, expectedSha256, safeHtmlUrl)
                        } else {
                            Toast.makeText(this, "You're up to date (v$currentVer)", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    runOnUiThread { Toast.makeText(this, "GitHub check failed (HTTP ${conn.responseCode})", Toast.LENGTH_SHORT).show() }
                }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, "No internet connection for update check", Toast.LENGTH_SHORT).show() }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }

    private fun showUpdateAvailableModal(
        tag: String,
        sizeMb: String,
        notes: String,
        apkUrl: String?,
        expectedSha256: String?,
        htmlUrl: String
    ) {
        val statusView = TextView(this).apply {
            text = if (sizeMb.isNotEmpty()) "Release v$tag ($sizeMb) is ready to install." else "Release v$tag is ready to install."
            textSize = sp(12f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(u(2), 0, u(2), u(6))
        }
        val notesView = TextView(this).apply {
            text = if (notes.isNotBlank()) notes else "Signed release build from GitHub Releases."
            textSize = sp(10.5f); typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC"))
            maxLines = 5
            setPadding(u(2), 0, u(2), u(10))
        }
        showSettingsModal("Update Available — v$tag", { inner ->
            inner.addView(statusView)
            inner.addView(notesView)
            if (apkUrl != null) {
                addActionRow(inner, R.drawable.ic_download, "#10B981", "Download & Install", "Verifies SHA-256 checksum before installing", "Install") {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
                        Toast.makeText(this, "Allow 'Install unknown apps' for Glass TvOs, then retry", Toast.LENGTH_LONG).show()
                        try {
                            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        } catch (_: Exception) {}
                        return@addActionRow
                    }
                    statusView.text = "Downloading v$tag… 0%"
                    downloadAndInstallUpdate(apkUrl, expectedSha256, tag, statusView)
                }
            }
            addActionRow(inner, R.drawable.ic_external, "#38BDF8", "Open Release Page", "View full changelog in browser", "Open") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(htmlUrl)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                } catch (_: Exception) {}
            }
            addActionRow(inner, R.drawable.ic_close, "#64748B", "Later", "", "Close") { hideSettingsModal() }
        })
    }

    private fun downloadAndInstallUpdate(apkUrl: String, expectedSha256: String?, tag: String, statusView: TextView) {
        thread(isDaemon = true) {
            var conn: HttpURLConnection? = null
            val otaDir = File(cacheDir, "ota").apply { mkdirs() }
            val tmpFile = File(otaDir, "update.apk.tmp")
            val apkFile = File(otaDir, "update.apk")
            try {
                // GitHub Releases serves a 302 redirect to release-assets.githubusercontent.com (HTTPS).
                var target = apkUrl
                var hops = 0
                while (hops < 4) {
                    if (!target.startsWith("https://")) throw SecurityException("HTTPS required")
                    conn = (URL(target).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 15000
                        instanceFollowRedirects = false
                        setRequestProperty("User-Agent", "GlassTvOs/${installedVersionName()}")
                    }
                    val code = conn.responseCode
                    if (code in 301..308) {
                        val next = conn.getHeaderField("Location").orEmpty()
                        conn.disconnect()
                        target = next
                        hops++
                        continue
                    }
                    break
                }
                val activeConn = conn ?: throw Exception("Connection failed")
                if (activeConn.responseCode != 200) throw Exception("HTTP ${activeConn.responseCode}")
                val total = activeConn.contentLengthLong
                val maxBytes = 40L * 1024L * 1024L
                if (total > maxBytes) throw Exception("APK exceeds 40 MB limit")

                val digest = java.security.MessageDigest.getInstance("SHA-256")
                var readTotal = 0L
                var lastPct = -1
                activeConn.inputStream.use { input ->
                    tmpFile.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            readTotal += n
                            if (readTotal > maxBytes) throw Exception("APK exceeds 40 MB limit")
                            out.write(buf, 0, n)
                            digest.update(buf, 0, n)
                            if (total > 0L) {
                                val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct >= lastPct + 5 || pct == 100) {
                                    lastPct = pct
                                    runOnUiThread {
                                        if (!isDestroyed && !isFinishing) statusView.text = "Downloading v$tag… $pct%"
                                    }
                                }
                            }
                        }
                    }
                }
                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (expectedSha256 != null && actualSha != expectedSha256) {
                    tmpFile.delete()
                    throw SecurityException("SHA-256 checksum mismatch")
                }
                if (apkFile.exists()) apkFile.delete()
                if (!tmpFile.renameTo(apkFile)) {
                    tmpFile.copyTo(apkFile, overwrite = true)
                    tmpFile.delete()
                }
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    statusView.text = if (expectedSha256 != null) "Verified SHA-256! Launching installer…" else "Launching installer…"
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } catch (_: Exception) {
                        Toast.makeText(this, "Could not open package installer", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                try { tmpFile.delete() } catch (_: Exception) {}
                runOnUiThread {
                    if (!isDestroyed && !isFinishing) {
                        statusView.text = "Update failed: ${e.message ?: "network error"}"
                        Toast.makeText(this, "OTA failed — try Open Release Page", Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }

    private fun isNewerSemver(remote: String, current: String): Boolean {
        val r = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val c = current.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    /** Live mini preview of the selected Home Clock face with tabular numerals. */
    private fun addClockHeroPreview(clockStyle: String, use24: Boolean) {
        val now = Date()
        val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val fullDate = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val timeFmt = if (use24) "HH:mm" else "hh:mm a"
        val compact = SimpleDateFormat(if (use24) "HH:mm" else "h:mm", Locale.getDefault()).format(now)
        val shortDate = SimpleDateFormat("d MMMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.42f, 0.24f, 20f, "#121418")
            setPadding(u(20), u(16), u(20), u(16))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
        }
        if (clockStyle == "stacked_color") {
            card.addView(TextView(this).apply { text = compact; textSize = sp(34f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(Color.WHITE) })
            card.addView(TextView(this).apply { text = dayStr; textSize = sp(14f); letterSpacing = 0.08f; typeface = uiFontBold; setTextColor(Color.parseColor("#2DD4BF")) })
            card.addView(TextView(this).apply { text = shortDate; textSize = sp(12f); letterSpacing = 0.06f; typeface = uiFontBold; setTextColor(Color.parseColor("#FB923C")) })
        } else if (clockStyle == "minimal") {
            card.addView(TextView(this).apply { text = "Minimal Top-Bar Only"; textSize = sp(14f); typeface = uiFontBold; setTextColor(Color.parseColor("#DCE6F5")) })
            card.addView(TextView(this).apply { text = SimpleDateFormat(timeFmt, Locale.getDefault()).format(now); textSize = sp(12f); fontFeatureSettings = "tnum"; setTextColor(Color.parseColor("#B8C7DC")) })
        } else {
            card.addView(TextView(this).apply { text = dayStr; textSize = sp(24f); letterSpacing = 0.28f; typeface = displayMondFont; setTextColor(Color.WHITE) })
            card.addView(TextView(this).apply { text = fullDate; textSize = sp(11.5f); letterSpacing = 0.18f; typeface = uiFont; setTextColor(Color.parseColor("#E2E8F0")); setPadding(0, u(4), 0, u(3)) })
            card.addView(TextView(this).apply { text = "- ${SimpleDateFormat(timeFmt, Locale.getDefault()).format(now)} -"; textSize = sp(11.5f); fontFeatureSettings = "tnum"; letterSpacing = 0.12f; typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC")) })
        }
        contentList.addView(card)
    }

    /** Live device health summary banner at the top of Android TV System Settings. */
    private fun addSystemStatusHero() {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val usedPct = if (mi.totalMem > 0) (((mi.totalMem - mi.availMem) * 100) / mi.totalMem).toInt() else 0
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024 * 1024 * 1024)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GlassUi.glassPanel(this@SettingsActivity, 0.28f, 0.24f, 18f, "#121418")
            setPadding(u(14), u(12), u(14), u(12))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
        }
        fun addStat(title: String, value: String, colorHex: String) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            col.addView(TextView(this).apply {
                text = value; textSize = sp(15f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(GlassUi.parseColorSafe(colorHex))
            })
            col.addView(TextView(this).apply {
                text = title; textSize = sp(10.5f); typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC"))
            })
            row.addView(col)
        }
        addStat("Network", if (isNetworkConnected()) "Connected" else "Offline", if (isNetworkConnected()) "#34D399" else "#FB7185")
        addStat("RAM Used", "$usedPct%", if (usedPct > 80) "#FBBF24" else "#38BDF8")
        addStat("Free Storage", "${freeGb} GB", "#A78BFA")
        contentList.addView(row)
    }

    private fun dockScaleLabel(scale: Float): String {
        val pct = (scale * 100).toInt()
        val tag = when {
            scale <= 0.72f -> "Mini"
            scale <= 0.88f -> "Sleek"
            scale <= 1.05f -> "Standard"
            else -> "Large"
        }
        return "$pct% · $tag"
    }

    /** Live mini Dock preview inside Settings -> Home & Dock that resizes and reshapes in real time. */
    private fun renderMiniDockPreview(container: LinearLayout, scale: Float, dockShape: String = "squircle") {
        container.removeAllViews()
        val s = scale.coerceIn(0.65f, 1.25f)
        val iconU = (36f * s).coerceIn(22f, 48f)
        val padHU = (10f * s).coerceIn(7f, 13f)
        val padVU = (7f * s).coerceIn(5f, 10f)
        val innerRadU = when (dockShape) {
            "circle" -> iconU * 0.50f
            "square" -> (iconU * 0.13f).coerceIn(4f, 9f)
            else -> (iconU * 0.27f).coerceIn(7f, 13f)
        }

        container.addView(TextView(this).apply {
            text = "LIVE DOCK PREVIEW  •  ${dockScaleLabel(s)}  •  ${dockShape.uppercase(Locale.getDefault())}"
            textSize = sp(10f); letterSpacing = 0.09f; typeface = uiFontBold
            setTextColor(Color.parseColor("#B8C7DC"))
            setPadding(0, 0, 0, u(10))
        })

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GlassUi.glassPanel(this@SettingsActivity, 0.44f, 0.30f, innerRadU + padVU, "#121418")
            setPadding(GlassUi.u(this@SettingsActivity, padHU), GlassUi.u(this@SettingsActivity, padVU), GlassUi.u(this@SettingsActivity, padHU), GlassUi.u(this@SettingsActivity, padVU))
        }
        val colors = listOf("#EF4444", "#B91C1C", "#818CF8", "#10B981", "#38BDF8")
        colors.forEachIndexed { idx, hex ->
            pill.addView(View(this).apply {
                background = GlassUi.solidRounded(
                    this@SettingsActivity,
                    GlassUi.parseColorSafe(hex),
                    innerRadU,
                    if (idx == 0) Color.WHITE else null,
                    if (idx == 0) 2f else 0f
                )
                layoutParams = LinearLayout.LayoutParams(GlassUi.u(this@SettingsActivity, iconU), GlassUi.u(this@SettingsActivity, iconU)).apply {
                    marginStart = GlassUi.u(this@SettingsActivity, 3.5f * s)
                    marginEnd = GlassUi.u(this@SettingsActivity, 3.5f * s)
                }
            })
        }
        pill.addView(View(this).apply {
            setBackgroundColor(Color.argb(60, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(u(1).coerceAtLeast(1), GlassUi.u(this@SettingsActivity, iconU * 0.58f)).apply {
                marginStart = u(6); marginEnd = u(6)
            }
        })
        pill.addView(FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@SettingsActivity, Color.argb(68, 56, 189, 248), innerRadU, Color.argb(145, 56, 189, 248))
            layoutParams = LinearLayout.LayoutParams(GlassUi.u(this@SettingsActivity, iconU), GlassUi.u(this@SettingsActivity, iconU))
            addView(GlassUi.tintedIcon(this@SettingsActivity, R.drawable.ic_apps_grid, Color.WHITE, (iconU * 0.46f).toInt().coerceIn(11, 20)).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
        })
        container.addView(pill)
    }

    /** Interactive D-pad Left/Right Dock Size slider backed directly by Rust core. */
    private fun addDockSizeRow(group: LinearLayout, settings: JSONObject, previewContainer: LinearLayout) {
        addDividerIfNeeded(group)
        var scale = settings.optDouble("dock_scale", 0.82).toFloat().coerceIn(0.65f, 1.25f)
        val row = createBaseRow(R.drawable.ic_sliders, "#0EA5E9", "Dock Size", "Press Left/Right D-pad or OK to resize icons & bar (65%–125%)")
        val valueText = TextView(this).apply {
            text = dockScaleLabel(scale)
            textSize = sp(12f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(8), 0, u(4), 0)
        }
        row.addView(valueText)

        fun applyScale(delta: Float) {
            scale = (scale + delta).coerceIn(0.65f, 1.25f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetDockScale(nativeHandle, scale)
                saveConfig()
                refreshState()
            }
            valueText.text = dockScaleLabel(scale)
            renderMiniDockPreview(previewContainer, scale, settingsObj().optString("dock_icon_shape", "squircle"))
        }

        row.setOnClickListener { applyScale(if (scale >= 1.20f) -0.55f else 0.10f) }
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { applyScale(0.05f); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (scale > 0.66f) { applyScale(-0.05f); true }
                        else { sidebarRowViews.getOrNull(selectedCategory)?.requestFocus(); true }
                    }
                    else -> false
                }
            } else false
        }
        group.addView(row)
    }

    /** Interactive D-pad Left/Right Night Dim slider row backed directly by Rust core. */
    private fun addNightDimRow(group: LinearLayout, settings: JSONObject) {
        addDividerIfNeeded(group)
        var level = settings.optDouble("night_dim_level", 0.30).toFloat().coerceIn(0f, 0.75f)
        val row = createBaseRow(R.drawable.ic_sun, "#F97316", "Night Dim Intensity", "Use Left/Right D-pad or OK to step dimmer level")
        val valueText = TextView(this).apply {
            text = "${(level * 100).toInt()}%"
            textSize = sp(12.5f); fontFeatureSettings = "tnum"; typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(8), 0, u(4), 0)
        }
        row.addView(valueText)

        fun applyStep(delta: Float) {
            level = (level + delta).coerceIn(0f, 0.75f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetNightDim(nativeHandle, level)
                saveConfig()
                refreshState()
            }
            valueText.text = "${(level * 100).toInt()}%"
        }

        row.setOnClickListener { applyStep(if (level >= 0.70f) -0.75f else 0.15f) }
        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { applyStep(0.05f); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (level > 0.01f) { applyStep(-0.05f); true }
                        else { sidebarRowViews.getOrNull(selectedCategory)?.requestFocus(); true }
                    }
                    else -> false
                }
            } else false
        }
        group.addView(row)
    }

    private fun addToggleRow(group: LinearLayout, iconRes: Int, badgeHex: String, title: String, subtitle: String, key: String, settings: JSONObject) {
        addDividerIfNeeded(group)
        val isOn = settings.optBoolean(key, false)
        val row = createBaseRow(iconRes, badgeHex, title, subtitle)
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
        group.addView(row)
    }

    private fun addActionRow(group: LinearLayout, iconRes: Int, badgeHex: String, title: String, subtitle: String, value: String, onClick: () -> Unit) {
        addDividerIfNeeded(group)
        val row = createBaseRow(iconRes, badgeHex, title, subtitle)
        val valView = TextView(this).apply {
            text = value; textSize = sp(12f); typeface = uiFontBold; setTextColor(accentColor())
            setPadding(u(10), 0, u(5), 0); maxLines = 1
        }
        val chev = GlassUi.tintedIcon(this, R.drawable.ic_chevron_right, Color.parseColor("#B8C7DC"), 14)
        row.addView(valView)
        row.addView(chev)
        row.setOnClickListener { v ->
            animatePress(v)
            onClick()
        }
        group.addView(row)
    }

    private fun animatePress(v: View) {
        if (reducedMotion()) return
        v.animate().cancel()
        v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(60).withEndAction {
            v.animate().scaleX(if (v.hasFocus()) 1.012f else 1f).scaleY(if (v.hasFocus()) 1.012f else 1f).setDuration(80).start()
        }.start()
    }

    private fun createBaseRow(iconRes: Int, badgeHex: String, title: String, subtitle: String): LinearLayout {
        val badgeColor = GlassUi.parseColorSafe(badgeHex, accentColor())
        val idleBg = GlassUi.solidRounded(this@SettingsActivity, Color.TRANSPARENT, 14f)
        val focusBg = GlassUi.glassPanel(this@SettingsActivity, 0.36f, 0.92f, 14f, accentHex(), "#FFFFFF", 1.8f)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = idleBg
            setPadding(u(12), u(10), u(14), u(10))
            isFocusable = true; isClickable = true
        }
        if (firstContentRow == null) firstContentRow = row
        val iconWrap = FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@SettingsActivity, badgeColor, 8f)
            layoutParams = LinearLayout.LayoutParams(u(30), u(30))
            addView(GlassUi.tintedIcon(this@SettingsActivity, iconRes, Color.WHITE, 16).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(12), 0, u(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        textCol.addView(TextView(this).apply {
            text = title; textSize = sp(13.5f); typeface = uiFontBold; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        textCol.addView(TextView(this).apply {
            text = subtitle; textSize = sp(11.5f); typeface = uiFont; setTextColor(Color.parseColor("#C7CBD1"))
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        row.addView(iconWrap)
        row.addView(textCol)
        focusableByKey["action:$title"] = row

        row.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                sidebarRowViews.getOrNull(selectedCategory)?.requestFocus()
                true
            } else false
        }
        row.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) lastContentFocusKey = "action:$title"
            if (!reducedMotion()) {
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.012f else 1f).scaleY(if (hasFocus) 1.012f else 1f).setDuration(105).start()
            }
            v.background = if (hasFocus) focusBg else idleBg
        }
        return row
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (settingsModalBackdrop?.visibility == View.VISIBLE) {
                hideSettingsModal()
                return true
            }
            finish()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
