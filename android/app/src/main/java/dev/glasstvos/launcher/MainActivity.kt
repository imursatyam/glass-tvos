package dev.glasstvos.launcher

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private var nativeHandle: Long = 0L
    private val uiHandler = Handler(Looper.getMainLooper())
    private val iconCache = mutableMapOf<String, Drawable>()
    private val launchIntents = mutableMapOf<String, Intent>()

    private lateinit var rootLayout: FrameLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var ambientGlow: View
    private lateinit var drawerDimScrim: View
    private lateinit var nightOverlay: View

    private lateinit var topBarClock: TextView
    private lateinit var profilePill: TextView
    private lateinit var themeBadge: TextView
    private lateinit var glanceStrip: TextView
    private lateinit var perfHud: TextView

    private lateinit var heroClockContainer: LinearLayout
    private lateinit var heroDayView: TextView
    private lateinit var heroDateView: TextView
    private lateinit var heroTimeView: TextView

    private lateinit var topShelfCard: LinearLayout
    private lateinit var topShelfTitle: TextView
    private lateinit var topShelfSub: TextView
    private lateinit var topShelfIcon: ImageView

    private lateinit var dockContainer: LinearLayout
    private lateinit var navLineBar: View
    private lateinit var drawerOverlay: FrameLayout
    private lateinit var drawerGrid: GridLayout
    private lateinit var controlCenterScroll: ScrollView
    private lateinit var controlCenter: LinearLayout
    private lateinit var settingsScroll: ScrollView
    private lateinit var settingsContainer: LinearLayout

    private lateinit var displayMondFont: Typeface
    private lateinit var uiFont: Typeface
    private lateinit var uiFontBold: Typeface

    private var currentState: JSONObject = JSONObject()
    private val gridColumns = 4
    private val configFile: File by lazy { File(filesDir, "glass_tvos_config.json") }

    private val accentPalette = listOf(
        "#38BDF8", "#818CF8", "#2DD4BF", "#34D399", "#F472B6", "#FB923C", "#60A5FA"
    )

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateClockAndHud()
            if (nativeHandle != 0L) {
                // Poll embedded Rust QR Web Remote commands.
                val cmd = NativeBridge.nativePollRemoteCommand(nativeHandle)
                if (cmd.isNotEmpty()) {
                    handleRemoteCommand(cmd)
                }

                val expired = NativeBridge.nativeTick(nativeHandle, 1L)
                if (expired) {
                    Toast.makeText(
                        this@MainActivity,
                        "Sleep timer finished — dimming screen",
                        Toast.LENGTH_LONG
                    ).show()
                    NativeBridge.nativeSetNightDim(nativeHandle, 0.72f)
                    refreshStateFromRust()
                }
            }
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        displayMondFont = loadAssetFont("fonts/display_mond.ttf", Typeface.NORMAL, "sans-serif-thin")
        uiFont = loadAssetFont("fonts/custom.ttf", Typeface.NORMAL, "sans-serif")
        uiFontBold = loadAssetFont("fonts/custom.ttf", Typeface.BOLD, "sans-serif")

        if (NativeBridge.isLoaded) {
            nativeHandle = NativeBridge.nativeCreate()
        }

        buildUi()
        loadInstalledAppsIntoRust()
        restoreConfigFromDisk()
        refreshStateFromRust()
        renderDock()
        renderDrawerGrid()
        uiHandler.post(tickRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        saveConfigToDisk()
        uiHandler.removeCallbacks(tickRunnable)
        if (nativeHandle != 0L) {
            NativeBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
        }
    }

    private fun loadAssetFont(path: String, style: Int, fallback: String): Typeface {
        return try {
            Typeface.create(Typeface.createFromAsset(assets, path), style)
        } catch (_: Exception) {
            Typeface.create(fallback, style)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun glassDrawable(
        fillAlpha: Float,
        borderAlpha: Float,
        radiusDp: Float,
        tintHex: String = "#FFFFFF",
        strokeDp: Int = 1
    ): GradientDrawable {
        val base = try {
            Color.parseColor(tintHex)
        } catch (_: Exception) {
            Color.WHITE
        }
        val fill = Color.argb(
            (fillAlpha.coerceIn(0f, 1f) * 255).toInt(),
            Color.red(base),
            Color.green(base),
            Color.blue(base)
        )
        val border = Color.argb(
            (borderAlpha.coerceIn(0f, 1f) * 255).toInt(),
            255, 255, 255
        )
        return GradientDrawable().apply {
            cornerRadius = radiusDp * resources.displayMetrics.density
            setColor(fill)
            setStroke(dp(strokeDp), border)
        }
    }

    private fun playUiSound() {
        val settings = currentState.optJSONObject("settings") ?: return
        if (settings.optBoolean("ui_sounds_enabled", true)) {
            rootLayout.playSoundEffect(SoundEffectConstants.CLICK)
        }
    }

    private fun buildUi() {
        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#050811"))
        }

        wallpaperView = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        rootLayout.addView(wallpaperView, FrameLayout.LayoutParams(-1, -1))

        ambientGlow = View(this)
        rootLayout.addView(
            ambientGlow,
            FrameLayout.LayoutParams(dp(720), dp(720), Gravity.CENTER).apply {
                bottomMargin = dp(40)
            }
        )

        drawerDimScrim = View(this).apply {
            setBackgroundColor(Color.parseColor("#8C040710"))
            alpha = 0f
            visibility = View.GONE
        }
        rootLayout.addView(drawerDimScrim, FrameLayout.LayoutParams(-1, -1))

        // Main Home Layer
        val homeLayer = FrameLayout(this)

        // Minimal Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(36), dp(20), dp(36), dp(12))
        }
        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val brandText = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 17f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(dp(10), 0, dp(10), 0)
        }
        themeBadge = TextView(this).apply {
            text = "GLASS"
            textSize = 9f
            letterSpacing = 0.14f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#38BDF8"))
            background = glassDrawable(0.14f, 0.28f, 10f, "#38BDF8")
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        val brandGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(logo, LinearLayout.LayoutParams(dp(28), dp(28)))
            addView(brandText)
            addView(themeBadge)
        }
        topBar.addView(brandGroup, LinearLayout.LayoutParams(0, -2, 1f))

        profilePill = createTopPill("Family") { showProfileDialog() }
        val searchPill = createTopPill("Search") { showSearchDialog() }
        val appsPill = createTopPill("Apps") { toggleAppDrawer() }
        val ccPill = createTopPill("Control") {
            if (nativeHandle != 0L) {
                playUiSound()
                NativeBridge.nativeHandleKey(nativeHandle, "menu")
                refreshStateFromRust()
            }
        }
        val settingsPill = createTopPill("Settings") {
            if (nativeHandle != 0L) {
                playUiSound()
                val isOpen = currentState.optBoolean("settings_open", false)
                NativeBridge.nativeSetSettingsOpen(nativeHandle, !isOpen)
                refreshStateFromRust()
            }
        }
        topBarClock = TextView(this).apply {
            textSize = 15f
            typeface = uiFont
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(dp(12), 0, 0, 0)
        }

        topBar.addView(profilePill, pillParams())
        topBar.addView(searchPill, pillParams())
        topBar.addView(appsPill, pillParams())
        topBar.addView(ccPill, pillParams())
        topBar.addView(settingsPill, pillParams())
        topBar.addView(topBarClock)
        homeLayer.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        // Live Glance Strip & Perf HUD (bottom-left/top-left pills)
        glanceStrip = TextView(this).apply {
            textSize = 11f
            typeface = uiFont
            setTextColor(Color.parseColor("#C7D2E4"))
            background = glassDrawable(0.14f, 0.24f, 14f, "#0B1120")
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        homeLayer.addView(
            glanceStrip,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
                topMargin = dp(66)
                marginStart = dp(36)
            }
        )

        perfHud = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#34D399"))
            background = glassDrawable(0.40f, 0.25f, 12f, "#050A14")
            setPadding(dp(10), dp(5), dp(10), dp(5))
            visibility = View.GONE
        }
        homeLayer.addView(
            perfHud,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
                topMargin = dp(66)
                marginEnd = dp(36)
            }
        )

        // Centered Hero Clock / Date / Day Widget (Mond + Stacked Color presets)
        heroClockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(40), dp(24), dp(40), dp(24))
        }
        heroDayView = TextView(this).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        heroDateView = TextView(this).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        heroTimeView = TextView(this).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        heroClockContainer.addView(heroDayView)
        heroClockContainer.addView(heroDateView)
        heroClockContainer.addView(heroTimeView)
        homeLayer.addView(
            heroClockContainer,
            FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply {
                bottomMargin = dp(52)
            }
        )

        // Optional Top Shelf Card
        topShelfCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassDrawable(0.14f, 0.28f, 22f)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            visibility = View.GONE
        }
        topShelfIcon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val shelfText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, 0, 0)
        }
        topShelfTitle = TextView(this).apply {
            text = "Glass TvOs"
            textSize = 18f
            typeface = uiFontBold
            setTextColor(Color.WHITE)
        }
        topShelfSub = TextView(this).apply {
            text = "Press OK to launch • Hold OK for App Manager"
            textSize = 12f
            typeface = uiFont
            setTextColor(Color.parseColor("#B8C4D8"))
        }
        shelfText.addView(topShelfTitle)
        shelfText.addView(topShelfSub)
        topShelfCard.addView(topShelfIcon, LinearLayout.LayoutParams(dp(44), dp(44)))
        topShelfCard.addView(shelfText)
        homeLayer.addView(
            topShelfCard,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(112)
            }
        )

        rootLayout.addView(homeLayer, FrameLayout.LayoutParams(-1, -1))

        // KDE-style App Drawer Overlay (floating preview cards over blurred Mond clock)
        drawerOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setPadding(dp(48), dp(74), dp(48), dp(58))
        }
        val drawerScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        drawerGrid = GridLayout(this).apply {
            columnCount = gridColumns
            useDefaultMargins = false
        }
        drawerScroll.addView(drawerGrid, FrameLayout.LayoutParams(-1, -2))
        drawerOverlay.addView(drawerScroll, FrameLayout.LayoutParams(-1, -1))
        rootLayout.addView(drawerOverlay, FrameLayout.LayoutParams(-1, -1))

        // Floating Liquid Glass Dock (Bottom)
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = glassDrawable(0.20f, 0.34f, 26f, "#0F172A")
            setPadding(dp(14), dp(10), dp(14), dp(10))
            elevation = dp(12).toFloat()
        }
        rootLayout.addView(
            dockContainer,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(18)
            }
        )

        // iPhone-style Wide Line Nav Indicator (replaces Dock when App Drawer is open)
        navLineBar = View(this).apply {
            visibility = View.GONE
            alpha = 0f
            isFocusable = true
            isClickable = true
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor("#E6FFFFFF"))
            }
            setOnClickListener {
                playUiSound()
                setAppDrawerOpen(false)
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.18f else 1f).scaleY(if (hasFocus) 1.35f else 1f)
                    .setDuration(140).start()
                v.background = GradientDrawable().apply {
                    cornerRadius = dp(6).toFloat()
                    setColor(if (hasFocus) Color.parseColor("#38BDF8") else Color.parseColor("#E6FFFFFF"))
                }
            }
        }
        rootLayout.addView(
            navLineBar,
            FrameLayout.LayoutParams(dp(190), dp(6), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(20)
            }
        )

        // Control Center Drawer
        controlCenterScroll = ScrollView(this).apply {
            visibility = View.GONE
            background = glassDrawable(0.88f, 0.32f, 26f, "#080D1B")
            setPadding(dp(22), dp(22), dp(22), dp(22))
            elevation = dp(24).toFloat()
        }
        controlCenter = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        controlCenterScroll.addView(controlCenter)
        rootLayout.addView(
            controlCenterScroll,
            FrameLayout.LayoutParams(dp(340), -1, Gravity.END).apply {
                topMargin = dp(18)
                bottomMargin = dp(18)
                marginEnd = dp(18)
            }
        )

        // Full Optional Settings Drawer
        settingsScroll = ScrollView(this).apply {
            visibility = View.GONE
            background = glassDrawable(0.92f, 0.32f, 26f, "#070B17")
            setPadding(dp(22), dp(22), dp(22), dp(22))
            elevation = dp(26).toFloat()
        }
        settingsContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        settingsScroll.addView(settingsContainer)
        rootLayout.addView(
            settingsScroll,
            FrameLayout.LayoutParams(dp(420), -1, Gravity.END).apply {
                topMargin = dp(18)
                bottomMargin = dp(18)
                marginEnd = dp(18)
            }
        )

        // True Night Mode / Warm Amber Tint Overlay
        nightOverlay = View(this).apply {
            setBackgroundColor(Color.parseColor("#FF7A18"))
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        rootLayout.addView(nightOverlay, FrameLayout.LayoutParams(-1, -1))

        setContentView(rootLayout)
    }

    private fun createTopPill(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 12f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#F1F5F9"))
            background = glassDrawable(0.14f, 0.28f, 16f)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            isFocusable = true
            isClickable = true
            setOnClickListener {
                playUiSound()
                onClick()
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.07f else 1f).scaleY(if (hasFocus) 1.07f else 1f)
                    .setDuration(130).start()
                v.background = if (hasFocus) {
                    glassDrawable(0.32f, 0.85f, 16f, "#38BDF8")
                } else {
                    glassDrawable(0.14f, 0.28f, 16f)
                }
            }
        }
    }

    private fun pillParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) }
    }

    private fun loadInstalledAppsIntoRust() {
        val pm = packageManager
        val discovered = linkedMapOf<String, ResolveInfo>()

        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            0
        ).forEach { discovered[it.activityInfo.packageName] = it }

        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0
        ).forEach { discovered.putIfAbsent(it.activityInfo.packageName, it) }

        val arr = JSONArray()
        var idx = 0
        for ((pkg, info) in discovered) {
            if (pkg == packageName) continue
            val label = info.loadLabel(pm).toString()
            iconCache[pkg] = info.loadIcon(pm)
            (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))?.let {
                launchIntents[pkg] = it
            }
            arr.put(JSONObject().apply {
                put("package_name", pkg)
                put("label", label)
                put("category", if (pkg.contains("settings", true)) "system" else "app")
                put("accent_hex", accentPalette[idx % accentPalette.size])
                put("pinned", idx < 5)
                put("locked", false)
                put("hidden", false)
            })
            idx++
        }

        if (arr.length() == 0) {
            val samples = listOf("YouTube", "Jellyfin", "Netflix", "Spotify", "Kodi", "RetroArch", "VLC", "Settings")
            samples.forEachIndexed { i, name ->
                arr.put(JSONObject().apply {
                    put("package_name", "demo.${name.lowercase()}")
                    put("label", name)
                    put("category", if (name == "Settings") "system" else "media")
                    put("accent_hex", accentPalette[i % accentPalette.size])
                    put("pinned", i < 5)
                    put("locked", name == "Netflix")
                    put("hidden", false)
                })
            }
        }

        if (nativeHandle != 0L) {
            NativeBridge.nativeSetAppsJson(nativeHandle, arr.toString())
        }
    }

    private fun saveConfigToDisk() {
        if (nativeHandle == 0L) return
        try {
            configFile.writeText(NativeBridge.nativeExportConfigJson(nativeHandle))
        } catch (_: Exception) {
        }
    }

    private fun restoreConfigFromDisk() {
        if (nativeHandle == 0L || !configFile.exists()) return
        try {
            NativeBridge.nativeImportConfigJson(nativeHandle, configFile.readText())
        } catch (_: Exception) {
        }
    }

    private fun updateClockAndHud() {
        val now = Date()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val use24 = settings.optBoolean("use_24h_clock", false)
        val clockStyle = settings.optString("clock_style", "mond")
        val showClock = settings.optBoolean("show_clock_widget", true)
        val senior = settings.optBoolean("senior_high_contrast", false)

        val timeFmt = if (use24) "HH:mm" else "hh:mm a"
        val compactTime = SimpleDateFormat(if (use24) "HH:mm" else "h:mm", Locale.getDefault()).format(now)
        topBarClock.text = SimpleDateFormat(timeFmt, Locale.getDefault()).format(now)

        if (!showClock || clockStyle == "minimal") {
            heroClockContainer.visibility = View.GONE
            topBarClock.visibility = View.VISIBLE
        } else {
            heroClockContainer.visibility = View.VISIBLE
            topBarClock.visibility = View.GONE

            val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val fullDate = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val shortDate = SimpleDateFormat("d MMMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())

            if (clockStyle == "stacked_color") {
                // Image 2: Crisp dark glass card with huge white time, mint day, warm amber date
                heroClockContainer.background = glassDrawable(0.45f, 0.30f, 28f, "#0D1322")
                heroClockContainer.setPadding(dp(44), dp(26), dp(44), dp(26))

                heroDayView.text = compactTime
                heroDayView.textSize = if (senior) 74f else 62f
                heroDayView.letterSpacing = 0.02f
                heroDayView.typeface = uiFontBold
                heroDayView.setTextColor(Color.parseColor("#FFFFFF"))

                heroDateView.text = dayStr
                heroDateView.textSize = if (senior) 30f else 24f
                heroDateView.letterSpacing = 0.10f
                heroDateView.typeface = uiFontBold
                heroDateView.setTextColor(Color.parseColor("#2DD4BF"))
                heroDateView.setPadding(0, dp(2), 0, dp(4))

                heroTimeView.text = shortDate
                heroTimeView.textSize = if (senior) 22f else 18f
                heroTimeView.letterSpacing = 0.08f
                heroTimeView.typeface = uiFontBold
                heroTimeView.setTextColor(Color.parseColor("#FB923C"))
            } else {
                // Image 1: Mond futuristic wide-spaced uppercase DAY, clean date, dashed time
                heroClockContainer.background = null
                heroClockContainer.setPadding(dp(24), dp(12), dp(24), dp(12))

                heroDayView.text = dayStr
                heroDayView.textSize = if (senior) 58f else 48f
                heroDayView.letterSpacing = 0.34f
                heroDayView.typeface = displayMondFont
                heroDayView.setTextColor(Color.parseColor("#FFFFFF"))

                heroDateView.text = fullDate
                heroDateView.textSize = if (senior) 20f else 16f
                heroDateView.letterSpacing = 0.22f
                heroDateView.typeface = uiFont
                heroDateView.setTextColor(Color.parseColor("#E2E8F0"))
                heroDateView.setPadding(0, dp(10), 0, dp(8))

                heroTimeView.text = "- ${SimpleDateFormat(timeFmt, Locale.getDefault()).format(now)} -"
                heroTimeView.textSize = if (senior) 18f else 14f
                heroTimeView.letterSpacing = 0.16f
                heroTimeView.typeface = uiFont
                heroTimeView.setTextColor(Color.parseColor("#9FB2CE"))
            }
        }

        // Glance strip
        val showGlance = settings.optBoolean("show_glance_strip", true)
        glanceStrip.visibility = if (showGlance) View.VISIBLE else View.GONE
        if (showGlance) {
            val profile = currentState.optString("active_profile_name", "Family")
            val party = if (settings.optBoolean("party_guest_mode", false)) "  •  Guest Mode" else ""
            val remote = if (settings.optBoolean("qr_remote_enabled", false)) "  •  Remote :8787" else ""
            glanceStrip.text = "Profile: $profile$party$remote"
        }

        // Performance HUD
        val showPerf = settings.optBoolean("show_perf_hud", false)
        perfHud.visibility = if (showPerf) View.VISIBLE else View.GONE
        if (showPerf) {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val availMb = mi.availMem / (1024 * 1024)
            val totalMb = mi.totalMem / (1024 * 1024)
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024 * 1024 * 1024)
            perfHud.text = "RAM ${totalMb - availMb}/${totalMb}MB  •  Disk ${freeGb}GB free"
        }

        // Auto Day/Night warmth
        if (settings.optBoolean("auto_day_night", false)) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val isNight = hour >= 21 || hour < 6
            nightOverlay.alpha = if (isNight) 0.22f else 0f
        }
    }

    private fun refreshStateFromRust() {
        if (nativeHandle == 0L) return
        currentState = try {
            JSONObject(NativeBridge.nativeGetStateJson(nativeHandle))
        } catch (_: Exception) {
            JSONObject()
        }

        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val themeName = style.optString("name", "Glass")
        val accentHex = currentState.optString("ambient_accent_hex", "#38BDF8")
        val blurDp = style.optDouble("blur_radius_dp", 22.0).toFloat()
        val glowOn = settings.optBoolean("ambient_glow_enabled", true)
        val nightOn = settings.optBoolean("night_mode_enabled", false)
        val nightLevel = settings.optDouble("night_dim_level", 0.30).toFloat()
        val drawerOpen = currentState.optBoolean("app_drawer_open", false)
        val showDockSetting = settings.optBoolean("show_dock", true)
        val morphNavLine = settings.optBoolean("dock_morph_nav_line", true)
        val showShelf = settings.optBoolean("show_top_shelf", false)

        themeBadge.text = themeName.uppercase(Locale.getDefault())
        profilePill.text = currentState.optString("active_profile_name", "Family")
        topShelfCard.visibility = if (showShelf && !drawerOpen) View.VISIBLE else View.GONE

        ambientGlow.visibility = if (glowOn) View.VISIBLE else View.GONE
        if (glowOn) {
            val accent = try {
                Color.parseColor(accentHex)
            } catch (_: Exception) {
                Color.parseColor("#38BDF8")
            }
            ambientGlow.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(420).toFloat()
                colors = intArrayOf(
                    Color.argb(60, Color.red(accent), Color.green(accent), Color.blue(accent)),
                    Color.TRANSPARENT
                )
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val targetBlur = if (drawerOpen) maxOf(blurDp * 0.7f, 18f) else 0f
            wallpaperView.setRenderEffect(
                if (targetBlur > 0f) {
                    RenderEffect.createBlurEffect(targetBlur, targetBlur, Shader.TileMode.CLAMP)
                } else {
                    null
                }
            )
        }

        if (!settings.optBoolean("auto_day_night", false)) {
            nightOverlay.alpha = if (nightOn) (nightLevel * 0.44f).coerceIn(0f, 0.42f) else 0f
        }

        // Morph Dock <-> Wide iPhone-style Nav Line when App Drawer opens/closes!
        if (drawerOpen) {
            drawerOverlay.visibility = View.VISIBLE
            drawerOverlay.animate().alpha(1f).setDuration(220).start()
            drawerDimScrim.visibility = View.VISIBLE
            drawerDimScrim.animate().alpha(1f).setDuration(220).start()

            if (morphNavLine) {
                dockContainer.animate().alpha(0f).scaleX(0.65f).scaleY(0.45f).setDuration(190)
                    .withEndAction { dockContainer.visibility = View.GONE }.start()
                navLineBar.visibility = View.VISIBLE
                navLineBar.animate().alpha(1f).scaleX(1f).setDuration(220).start()
            } else {
                navLineBar.visibility = View.GONE
            }
        } else {
            drawerOverlay.animate().alpha(0f).setDuration(180)
                .withEndAction { drawerOverlay.visibility = View.GONE }.start()
            drawerDimScrim.animate().alpha(0f).setDuration(180)
                .withEndAction { drawerDimScrim.visibility = View.GONE }.start()

            navLineBar.animate().alpha(0f).setDuration(150)
                .withEndAction { navLineBar.visibility = View.GONE }.start()

            if (showDockSetting) {
                dockContainer.visibility = View.VISIBLE
                dockContainer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start()
            } else {
                dockContainer.visibility = View.GONE
            }
        }

        val ccOpen = currentState.optBoolean("control_center_open", false)
        controlCenterScroll.visibility = if (ccOpen) View.VISIBLE else View.GONE
        if (ccOpen) renderControlCenter()

        val stOpen = currentState.optBoolean("settings_open", false)
        settingsScroll.visibility = if (stOpen) View.VISIBLE else View.GONE
        if (stOpen) renderSettingsPanel()

        updateClockAndHud()
    }

    private fun toggleAppDrawer() {
        val open = currentState.optBoolean("app_drawer_open", false)
        setAppDrawerOpen(!open)
    }

    private fun setAppDrawerOpen(open: Boolean) {
        if (nativeHandle == 0L) return
        NativeBridge.nativeSetAppDrawerOpen(nativeHandle, open)
        refreshStateFromRust()
        if (open) {
            renderDrawerGrid()
        } else {
            renderDock()
        }
    }

    private fun renderDock() {
        dockContainer.removeAllViews()
        val dockApps = currentState.optJSONArray("dock_apps") ?: JSONArray()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val tiltOn = settings.optBoolean("card_tilt_sheen_enabled", true)
        val senior = settings.optBoolean("senior_high_contrast", false)
        val size = if (senior) dp(64) else dp(52)

        for (i in 0 until dockApps.length()) {
            val app = dockApps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val accentHex = app.optString("accent_hex", "#38BDF8")

            val item = FrameLayout(this).apply {
                background = glassDrawable(0.14f, 0.24f, 16f)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                isFocusable = true
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(size + dp(16), size + dp(16)).apply {
                    marginStart = dp(6)
                    marginEnd = dp(6)
                }
            }
            val icon = ImageView(this).apply {
                setImageDrawable(iconCache[pkg] ?: getDrawable(R.mipmap.ic_launcher))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            item.addView(icon, FrameLayout.LayoutParams(size, size, Gravity.CENTER))

            item.setOnFocusChangeListener { v, hasFocus ->
                v.animate()
                    .scaleX(if (hasFocus) 1.22f else 1f)
                    .scaleY(if (hasFocus) 1.22f else 1f)
                    .translationY(if (hasFocus) -dp(10).toFloat() else 0f)
                    .rotationY(if (hasFocus && tiltOn) 4f else 0f)
                    .setInterpolator(OvershootInterpolator(1.3f))
                    .setDuration(180)
                    .start()
                v.background = if (hasFocus) {
                    glassDrawable(0.32f, 0.90f, 16f, accentHex, 2)
                } else {
                    glassDrawable(0.14f, 0.24f, 16f)
                }
                if (hasFocus) {
                    topShelfTitle.text = label
                    topShelfSub.text = "OK to launch • Hold OK for App Manager"
                    topShelfIcon.setImageDrawable(iconCache[pkg] ?: getDrawable(R.mipmap.ic_launcher))
                }
            }
            item.setOnClickListener {
                playUiSound()
                launchAppWithChecks(pkg, label)
            }
            item.setOnLongClickListener {
                showAppManagerDialog(pkg, label)
                true
            }
            dockContainer.addView(item)
        }

        // Dock App Drawer Button
        val drawerBtn = TextView(this).apply {
            text = "⋮⋮⋮"
            textSize = 20f
            typeface = uiFontBold
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = glassDrawable(0.22f, 0.45f, 16f, "#38BDF8")
            isFocusable = true
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(size + dp(16), size + dp(16)).apply {
                marginStart = dp(10)
            }
            setOnClickListener {
                playUiSound()
                setAppDrawerOpen(true)
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.2f else 1f).scaleY(if (hasFocus) 1.2f else 1f)
                    .translationY(if (hasFocus) -dp(10).toFloat() else 0f).setDuration(160).start()
                v.background = if (hasFocus) {
                    glassDrawable(0.45f, 0.95f, 16f, "#38BDF8", 2)
                } else {
                    glassDrawable(0.22f, 0.45f, 16f, "#38BDF8")
                }
            }
        }
        dockContainer.addView(drawerBtn)
    }

    private fun renderDrawerGrid() {
        drawerGrid.removeAllViews()
        val apps = currentState.optJSONArray("apps") ?: return
        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val focusScale = style.optDouble("focus_scale", 1.09).toFloat()
        val tiltOn = settings.optBoolean("card_tilt_sheen_enabled", true)
        val senior = settings.optBoolean("senior_high_contrast", false)

        for (i in 0 until apps.length()) {
            val app = apps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val accentHex = app.optString("accent_hex", "#38BDF8")
            val locked = app.optBoolean("locked", false)

            // KDE-style floating preview card with app icon & glass frame
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = glassDrawable(0.28f, 0.34f, 18f, "#0F172A")
                setPadding(dp(16), dp(22), dp(16), dp(14))
                isFocusable = true
                isClickable = true
            }

            val icon = ImageView(this).apply {
                setImageDrawable(iconCache[pkg] ?: getDrawable(R.mipmap.ic_launcher))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val title = TextView(this).apply {
                text = if (locked) "$label 🔒" else label
                textSize = if (senior) 16f else 13f
                maxLines = 1
                typeface = uiFontBold
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, 0)
            }

            card.addView(icon, LinearLayout.LayoutParams(dp(58), dp(58)))
            card.addView(title, LinearLayout.LayoutParams(-1, -2))

            card.setOnFocusChangeListener { v, hasFocus ->
                v.animate()
                    .scaleX(if (hasFocus) focusScale else 1f)
                    .scaleY(if (hasFocus) focusScale else 1f)
                    .rotationY(if (hasFocus && tiltOn) 3.5f else 0f)
                    .setInterpolator(OvershootInterpolator(1.2f))
                    .setDuration(170)
                    .start()
                v.elevation = if (hasFocus) dp(14).toFloat() else 0f
                v.background = if (hasFocus) {
                    glassDrawable(0.42f, 0.90f, 18f, accentHex, 2)
                } else {
                    glassDrawable(0.28f, 0.34f, 18f, "#0F172A")
                }
            }
            card.setOnClickListener {
                playUiSound()
                launchAppWithChecks(pkg, label)
            }
            card.setOnLongClickListener {
                showAppManagerDialog(pkg, label)
                true
            }

            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = if (senior) dp(156) else dp(138)
                columnSpec = GridLayout.spec(i % gridColumns, 1f)
                rowSpec = GridLayout.spec(i / gridColumns)
                setMargins(dp(10), dp(10), dp(10), dp(10))
            }
            drawerGrid.addView(card, lp)
        }
    }

    private fun showAppManagerDialog(pkg: String, label: String) {
        val options = arrayOf(
            "Pin / Unpin to Dock",
            "Hide App",
            "Lock / Unlock with PIN",
            "Android App Info"
        )
        AlertDialog.Builder(this)
            .setTitle(label)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        NativeBridge.nativeTogglePinApp(nativeHandle, pkg)
                        Toast.makeText(this, "Dock pin updated for $label", Toast.LENGTH_SHORT).show()
                    }
                    1 -> {
                        NativeBridge.nativeToggleHideApp(nativeHandle, pkg)
                        Toast.makeText(this, "Hidden $label", Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        NativeBridge.nativeToggleLockApp(nativeHandle, pkg)
                        Toast.makeText(this, "Lock toggled for $label", Toast.LENGTH_SHORT).show()
                    }
                    3 -> {
                        try {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:$pkg")
                            })
                        } catch (_: Exception) {
                        }
                    }
                }
                saveConfigToDisk()
                refreshStateFromRust()
                renderDock()
                renderDrawerGrid()
            }
            .show()
    }

    private fun launchAppWithChecks(pkg: String, label: String) {
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val activeId = currentState.optString("active_profile_id", "family")
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (activeId == "kids" && settings.optBoolean("kids_curfew_enabled", false) && (hour >= 21 || hour < 6)) {
            promptPinAndRun("Bedtime Curfew — Enter PIN (0000)") { actuallyLaunchApp(pkg, label) }
            return
        }
        if (activeId == "kids") {
            promptPinAndRun("Kids Profile — Enter PIN (0000)") { actuallyLaunchApp(pkg, label) }
            return
        }
        actuallyLaunchApp(pkg, label)
    }

    private fun actuallyLaunchApp(pkg: String, label: String) {
        val intent = launchIntents[pkg]
        if (intent != null) {
            try {
                startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(this, "Could not launch $label", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Demo item: $label", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderControlCenter() {
        controlCenter.removeAllViews()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val theme = currentState.optString("theme", "glass").uppercase(Locale.getDefault())
        val clockStyle = settings.optString("clock_style", "mond").uppercase(Locale.getDefault())
        val sleepRem = currentState.optLong("sleep_timer_seconds_remaining", 0L)
        val sleepLabel = if (sleepRem > 0) "${(sleepRem + 59) / 60} min" else "Off"

        controlCenter.addView(drawerHeader("Control Center"))
        controlCenter.addView(panelBtn("Theme: $theme") {
            NativeBridge.nativeCycleTheme(nativeHandle)
            saveConfigToDisk()
            refreshStateFromRust()
        })
        controlCenter.addView(panelBtn("Clock Design: $clockStyle") {
            NativeBridge.nativeCycleClockStyle(nativeHandle)
            saveConfigToDisk()
            refreshStateFromRust()
        })
        controlCenter.addView(panelToggleBtn("Night Mode Tint", settings.optBoolean("night_mode_enabled", false)) {
            toggleSetting("night_mode_enabled")
        })
        controlCenter.addView(panelToggleBtn("Ambient Glow", settings.optBoolean("ambient_glow_enabled", true)) {
            toggleSetting("ambient_glow_enabled")
        })
        controlCenter.addView(panelToggleBtn("QR Phone Remote", settings.optBoolean("qr_remote_enabled", false)) {
            val enabled = NativeBridge.nativeToggleSetting(nativeHandle, "qr_remote_enabled")
            saveConfigToDisk()
            refreshStateFromRust()
            if (enabled) {
                Toast.makeText(
                    this,
                    "Open http://${getLocalIp()}:8787 on your phone",
                    Toast.LENGTH_LONG
                ).show()
            }
        })
        controlCenter.addView(panelBtn("Sleep Timer: $sleepLabel") {
            NativeBridge.nativeCycleSleepTimer(nativeHandle)
            refreshStateFromRust()
        })
        controlCenter.addView(panelBtn("Open Full Settings") {
            NativeBridge.nativeSetSettingsOpen(nativeHandle, true)
            refreshStateFromRust()
        })
        controlCenter.addView(panelBtn("Switch Profile") { showProfileDialog() })
        controlCenter.addView(panelBtn("Wi-Fi Settings") { openSystem(Settings.ACTION_WIFI_SETTINGS) })
        controlCenter.addView(panelBtn("Bluetooth Settings") { openSystem(Settings.ACTION_BLUETOOTH_SETTINGS) })
        controlCenter.addView(panelBtn("Display Settings") { openSystem(Settings.ACTION_DISPLAY_SETTINGS) })
        controlCenter.addView(panelBtn("Sound Settings") { openSystem(Settings.ACTION_SOUND_SETTINGS) })
        controlCenter.addView(panelBtn("Close") {
            NativeBridge.nativeHandleKey(nativeHandle, "back")
            refreshStateFromRust()
        })
    }

    private fun renderSettingsPanel() {
        settingsContainer.removeAllViews()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()

        settingsContainer.addView(drawerHeader("Optional Settings"))

        val toggles = listOf(
            "show_clock_widget" to "Hero Clock / Date / Day",
            "use_24h_clock" to "24-Hour Clock Format",
            "show_dock" to "Floating Glass Dock",
            "dock_morph_nav_line" to "Dock → Wide Nav Line in Drawer",
            "show_top_shelf" to "Top Shelf Preview Card",
            "ambient_glow_enabled" to "Adaptive Ambient Glow",
            "card_tilt_sheen_enabled" to "3D Card Tilt & Focus Sheen",
            "night_mode_enabled" to "Night Mode Warm Tint",
            "auto_day_night" to "Auto Day / Night Tint",
            "ui_sounds_enabled" to "UI Navigation Sounds",
            "show_glance_strip" to "Live Glance Strip",
            "show_perf_hud" to "Performance HUD (RAM/Disk)",
            "party_guest_mode" to "Party / Guest Mode",
            "senior_high_contrast" to "Senior / High-Contrast Mode",
            "kids_curfew_enabled" to "Kids Bedtime Curfew (9 PM)",
            "qr_remote_enabled" to "QR Phone Web Remote (:8787)",
            "watch_next_enabled" to "Watch Next Integration",
            "usb_prompt_enabled" to "USB / NAS Quick Prompt",
            "screensaver_ambient_sound" to "Screensaver Ambient Sound"
        )

        for ((key, label) in toggles) {
            settingsContainer.addView(
                panelToggleBtn(label, settings.optBoolean(key, false)) {
                    toggleSetting(key)
                    renderDock()
                    renderDrawerGrid()
                }
            )
        }

        settingsContainer.addView(panelBtn("Cycle Clock Design (Mond / Stacked / Minimal)") {
            NativeBridge.nativeCycleClockStyle(nativeHandle)
            saveConfigToDisk()
            refreshStateFromRust()
        })
        settingsContainer.addView(panelBtn("Cycle Theme Preset") {
            NativeBridge.nativeCycleTheme(nativeHandle)
            saveConfigToDisk()
            refreshStateFromRust()
        })
        settingsContainer.addView(panelBtn("Check GitHub Updates") { checkGitHubUpdates() })
        settingsContainer.addView(panelBtn("Safe Mode Reset") {
            NativeBridge.nativeResetSafeMode(nativeHandle)
            saveConfigToDisk()
            refreshStateFromRust()
            renderDock()
            renderDrawerGrid()
            Toast.makeText(this, "Reset to Minimal Safe Mode", Toast.LENGTH_SHORT).show()
        })
        settingsContainer.addView(panelBtn("Close Settings") {
            NativeBridge.nativeSetSettingsOpen(nativeHandle, false)
            refreshStateFromRust()
        })
    }

    private fun toggleSetting(key: String) {
        if (nativeHandle == 0L) return
        NativeBridge.nativeToggleSetting(nativeHandle, key)
        saveConfigToDisk()
        refreshStateFromRust()
    }

    private fun drawerHeader(title: String): TextView {
        return TextView(this).apply {
            text = title
            textSize = 22f
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(14))
        }
    }

    private fun panelToggleBtn(label: String, isOn: Boolean, onClick: () -> Unit): TextView {
        val stateText = if (isOn) "ON" else "OFF"
        return panelBtn("$label   [$stateText]", onClick).apply {
            setTextColor(if (isOn) Color.parseColor("#E0F2FE") else Color.parseColor("#94A3B8"))
        }
    }

    private fun panelBtn(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 13f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#F8FAFC"))
            background = glassDrawable(0.14f, 0.28f, 14f)
            setPadding(dp(14), dp(11), dp(14), dp(11))
            isFocusable = true
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
            setOnClickListener {
                playUiSound()
                onClick()
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) {
                    glassDrawable(0.32f, 0.85f, 14f, "#38BDF8")
                } else {
                    glassDrawable(0.14f, 0.28f, 14f)
                }
            }
        }
    }

    private fun handleRemoteCommand(cmd: String) {
        when (cmd) {
            "drawer" -> toggleAppDrawer()
            "menu" -> {
                NativeBridge.nativeHandleKey(nativeHandle, "menu")
                refreshStateFromRust()
            }
            "back" -> {
                NativeBridge.nativeHandleKey(nativeHandle, "back")
                refreshStateFromRust()
            }
            "up", "down", "left", "right", "select" -> {
                val res = NativeBridge.nativeHandleKey(nativeHandle, cmd)
                if (res.startsWith("launch:")) {
                    val pkg = res.removePrefix("launch:")
                    launchAppWithChecks(pkg, pkg)
                }
                refreshStateFromRust()
            }
        }
    }

    private fun getLocalIp(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    private fun checkGitHubUpdates() {
        Toast.makeText(this, "Checking GitHub Releases…", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val conn = URL("https://api.github.com/repos/imursatyam/glass-tvos/releases/latest").openConnection()
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                val body = conn.getInputStream().bufferedReader().use { it.readText() }
                val latest = JSONObject(body).optString("tag_name", "unknown")
                runOnUiThread {
                    Toast.makeText(this, "Latest release: $latest (installed: v0.2.0)", Toast.LENGTH_LONG).show()
                }
            } catch (_: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Could not reach GitHub", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openSystem(action: String) {
        try {
            startActivity(Intent(action))
        } catch (_: Exception) {
            Toast.makeText(this, "Settings screen unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showProfileDialog() {
        val ids = arrayOf("family", "cinema", "kids")
        val names = arrayOf("Family", "Cinema Night", "Kids (PIN: 0000)")
        AlertDialog.Builder(this)
            .setTitle("Switch Profile")
            .setItems(names) { _, which ->
                if (nativeHandle != 0L) {
                    NativeBridge.nativeSwitchProfile(nativeHandle, ids[which])
                    saveConfigToDisk()
                    refreshStateFromRust()
                }
            }
            .show()
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "Search apps (fuzzy Rust search)…"
            setSingleLine()
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
            addView(input)
            addView(ScrollView(this@MainActivity).apply { addView(listContainer) })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Search")
            .setView(wrapper)
            .setNegativeButton("Close", null)
            .create()

        fun updateResults(query: String) {
            listContainer.removeAllViews()
            if (nativeHandle == 0L) return
            val results = JSONArray(NativeBridge.nativeSearchJson(nativeHandle, query))
            for (i in 0 until minOf(results.length(), 10)) {
                val app = results.getJSONObject(i)
                val pkg = app.optString("package_name")
                val label = app.optString("label")
                val row = TextView(this).apply {
                    text = label
                    textSize = 16f
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    isFocusable = true
                    setOnClickListener {
                        dialog.dismiss()
                        launchAppWithChecks(pkg, label)
                    }
                }
                listContainer.addView(row)
            }
        }

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateResults(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        updateResults("")
        dialog.show()
    }

    private fun promptPinAndRun(title: String, onSuccess: () -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "PIN"
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Unlock") { _, _ ->
                if (nativeHandle != 0L && NativeBridge.nativeVerifyPin(nativeHandle, input.text.toString())) {
                    onSuccess()
                } else {
                    Toast.makeText(this, "Incorrect PIN", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (nativeHandle != 0L) {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU -> {
                    NativeBridge.nativeHandleKey(nativeHandle, "menu")
                    refreshStateFromRust()
                    return true
                }
                KeyEvent.KEYCODE_SEARCH -> {
                    showSearchDialog()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    if (currentState.optBoolean("settings_open", false)
                        || currentState.optBoolean("control_center_open", false)
                        || currentState.optBoolean("app_drawer_open", false)
                    ) {
                        NativeBridge.nativeHandleKey(nativeHandle, "back")
                        refreshStateFromRust()
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
