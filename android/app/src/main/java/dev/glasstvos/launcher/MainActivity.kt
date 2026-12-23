package dev.glasstvos.launcher

import android.app.ActivityManager
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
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
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Glass TvOs v1.0.0 — tvOS-inspired Android TV launcher powered by Rust core (glass-tvos-core).
 * Uses real Android TV Leanback banners, dominant-color squircle icon cards, concentric
 * Liquid Glass dock + App Drawer morphing to a wide pill nav bar, crisp vector icons,
 * tvOS-style Control Center tile grid, and a dedicated two-pane SettingsActivity.
 */
class MainActivity : AppCompatActivity() {

    private var nativeHandle: Long = 0L
    private val uiHandler = Handler(Looper.getMainLooper())
    private val iconCache = mutableMapOf<String, Drawable>()
    private val bannerCache = mutableMapOf<String, Drawable>()
    private val colorCache = mutableMapOf<String, Int>()
    private val launchIntents = mutableMapOf<String, Intent>()

    private lateinit var rootLayout: FrameLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var ambientGlow: View
    private lateinit var drawerDimScrim: View
    private lateinit var nightOverlay: View

    private lateinit var topBarClock: TextView
    private lateinit var wifiIcon: ImageView
    private lateinit var themeBadge: TextView
    private lateinit var glanceStrip: TextView
    private lateinit var perfHud: TextView
    private lateinit var usbBanner: LinearLayout
    private lateinit var usbBannerText: TextView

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
    private lateinit var controlCenterBackdrop: FrameLayout
    private lateinit var controlCenterPanel: LinearLayout
    private lateinit var profileOverlay: FrameLayout

    private lateinit var displayMondFont: Typeface
    private lateinit var uiFont: Typeface
    private lateinit var uiFontBold: Typeface

    private var currentState: JSONObject = JSONObject()
    private val gridColumns = 4
    private val configFile: File by lazy { File(filesDir, "glass_tvos_config.json") }
    private var backPressDownAt: Long = 0L

    private val accentPalette = listOf(
        "#38BDF8", "#818CF8", "#2DD4BF", "#34D399", "#F472B6", "#FB923C", "#60A5FA"
    )

    private val usbEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val settings = currentState.optJSONObject("settings") ?: return
            if (!settings.optBoolean("usb_prompt_enabled", true)) return
            val path = intent?.getStringExtra("path") ?: "USB Drive"
            usbBannerText.text = "USB Connected ($path)  •  Open Storage"
            usbBanner.visibility = View.VISIBLE
        }
    }

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateClockAndHud()
            if (nativeHandle != 0L) {
                val cmd = NativeBridge.nativePollRemoteCommand(nativeHandle)
                if (cmd.isNotEmpty()) handleRemoteCommand(cmd)
                val expired = NativeBridge.nativeTick(nativeHandle, 1L)
                if (expired) {
                    Toast.makeText(this@MainActivity, "Sleep timer finished — dimming screen", Toast.LENGTH_LONG).show()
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
            NativeBridge.nativeSetUploadDir(nativeHandle, filesDir.absolutePath)
        }

        buildUi()
        applyUploadedAssetsIfPresent()
        loadInstalledAppsIntoRust()
        restoreConfigFromDisk()

        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        if (settings.optBoolean("seasonal_theme_auto", false) && nativeHandle != 0L) {
            NativeBridge.nativeApplySeasonalTheme(nativeHandle, Calendar.getInstance().get(Calendar.MONTH) + 1)
        }

        refreshStateFromRust()
        renderDock()
        renderDrawerGrid()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbEventReceiver, IntentFilter("dev.glasstvos.launcher.USB_EVENT"), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(usbEventReceiver, IntentFilter("dev.glasstvos.launcher.USB_EVENT"))
        }
        uiHandler.post(tickRunnable)
    }

    override fun onResume() {
        super.onResume()
        // Re-sync settings changed inside SettingsActivity
        restoreConfigFromDisk()
        applyUploadedAssetsIfPresent()
        refreshStateFromRust()
        renderDock()
        renderDrawerGrid()
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(usbEventReceiver) } catch (_: Exception) {}
        saveConfigToDisk()
        uiHandler.removeCallbacks(tickRunnable)
        if (nativeHandle != 0L) {
            NativeBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
        }
    }

    private fun loadAssetFont(path: String, style: Int, fallback: String): Typeface = try {
        Typeface.create(Typeface.createFromAsset(assets, path), style)
    } catch (_: Exception) {
        Typeface.create(fallback, style)
    }

    private fun dp(value: Int): Int = GlassUi.dp(this, value)

    private fun accentColor(): Int {
        val hex = currentState.optJSONObject("theme_style")?.optString("accent_hex", "#38BDF8") ?: "#38BDF8"
        return GlassUi.parseColorSafe(hex)
    }

    private fun playUiSound() {
        val settings = currentState.optJSONObject("settings") ?: return
        if (settings.optBoolean("ui_sounds_enabled", true)) {
            rootLayout.playSoundEffect(SoundEffectConstants.CLICK)
        }
    }

    private fun openSettingsScreen(category: String? = null) {
        val intent = Intent(this, SettingsActivity::class.java)
        if (category != null) intent.putExtra("category", category)
        startActivity(intent)
    }

    private fun buildUi() {
        rootLayout = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#050811")) }

        wallpaperView = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        rootLayout.addView(wallpaperView, FrameLayout.LayoutParams(-1, -1))

        ambientGlow = View(this)
        rootLayout.addView(ambientGlow, FrameLayout.LayoutParams(dp(740), dp(740), Gravity.CENTER).apply { bottomMargin = dp(40) })

        drawerDimScrim = View(this).apply {
            setBackgroundColor(Color.parseColor("#9403060E"))
            alpha = 0f
            visibility = View.GONE
        }
        rootLayout.addView(drawerDimScrim, FrameLayout.LayoutParams(-1, -1))

        val homeLayer = FrameLayout(this)

        // Minimal tvOS 26/27 Status Top Bar with crisp vector icons
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(36), dp(22), dp(36), dp(10))
        }

        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        GlassUi.roundedOutline(this, logo, 8f)

        val brandText = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 17f
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            setPadding(dp(11), 0, dp(10), 0)
        }
        themeBadge = TextView(this).apply {
            text = "GLASS"
            textSize = 9f
            letterSpacing = 0.14f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#38BDF8"))
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(42, 56, 189, 248), 10f, Color.argb(95, 56, 189, 248))
            setPadding(dp(9), dp(3), dp(9), dp(3))
        }
        val brandGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(logo, LinearLayout.LayoutParams(dp(30), dp(30)))
            addView(brandText)
            addView(themeBadge)
        }
        topBar.addView(brandGroup, LinearLayout.LayoutParams(0, -2, 1f))

        // Right Status Chip (Wi-Fi icon + time)
        val statusChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.36f, 0.22f, 18f, "#0A101E")
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        wifiIcon = GlassUi.tintedIcon(this, R.drawable.ic_wifi, Color.WHITE, 15)
        topBarClock = TextView(this).apply {
            textSize = 13f
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            setPadding(dp(8), 0, 0, 0)
        }
        statusChip.addView(wifiIcon)
        statusChip.addView(topBarClock)
        topBar.addView(statusChip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(10) })

        // Clean circular vector-icon action buttons (no cluttered text buttons!)
        topBar.addView(createCircleIconBtn(R.drawable.ic_search, "Search") { showSearchDialog() }, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_apps_grid, "Apps") { toggleAppDrawer() }, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_sliders, "Control Center") { toggleControlCenter() }, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_settings, "Settings") { openSettingsScreen() }, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_user, "Profiles") { showProfileOverlay() }, iconBtnParams())

        homeLayer.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        glanceStrip = TextView(this).apply {
            textSize = 11f
            typeface = uiFont
            setTextColor(Color.parseColor("#CBD5E1"))
            background = GlassUi.glassPanel(this@MainActivity, 0.32f, 0.18f, 12f, "#0A101E")
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        homeLayer.addView(glanceStrip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            topMargin = dp(66); marginStart = dp(36)
        })

        perfHud = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#34D399"))
            background = GlassUi.glassPanel(this@MainActivity, 0.56f, 0.22f, 12f, "#050A14")
            setPadding(dp(10), dp(5), dp(10), dp(5))
            visibility = View.GONE
        }
        homeLayer.addView(perfHud, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(66); marginEnd = dp(36)
        })

        usbBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.42f, 0.72f, 16f, "#0E2A47", "#38BDF8")
            setPadding(dp(14), dp(7), dp(14), dp(7))
            visibility = View.GONE
            isFocusable = true
            addView(GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_usb, Color.WHITE, 16))
            usbBannerText = TextView(this@MainActivity).apply {
                textSize = 12f; typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(dp(8), 0, 0, 0)
            }
            addView(usbBannerText)
            setOnClickListener {
                visibility = View.GONE
                GlassUi.openSystemAction(this@MainActivity, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            }
        }
        homeLayer.addView(usbBanner, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(66) })

        heroClockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(40), dp(24), dp(40), dp(24))
        }
        heroDayView = TextView(this).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        heroDateView = TextView(this).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        heroTimeView = TextView(this).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        heroClockContainer.addView(heroDayView)
        heroClockContainer.addView(heroDateView)
        heroClockContainer.addView(heroTimeView)
        homeLayer.addView(heroClockContainer, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { bottomMargin = dp(58) })

        // Optional Top Shelf Watch Next Card
        topShelfCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.36f, 0.24f, 20f, "#0B1222")
            setPadding(dp(18), dp(12), dp(20), dp(12))
            visibility = View.GONE
            isFocusable = true
            setOnClickListener { showWatchNextDialog() }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.05f else 1f).scaleY(if (hasFocus) 1.05f else 1f).setDuration(140).start()
                v.background = if (hasFocus) GlassUi.glassPanel(this@MainActivity, 0.52f, 0.85f, 20f, "#0E2238", "#38BDF8", 1.5f)
                else GlassUi.glassPanel(this@MainActivity, 0.36f, 0.24f, 20f, "#0B1222")
            }
        }
        topShelfIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val shelfText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        topShelfTitle = TextView(this).apply { text = "Continue Watching"; textSize = 15f; typeface = uiFontBold; setTextColor(Color.WHITE) }
        topShelfSub = TextView(this).apply { text = "Press OK to open Watch Next"; textSize = 11f; typeface = uiFont; setTextColor(Color.parseColor("#B8C4D8")) }
        shelfText.addView(topShelfTitle); shelfText.addView(topShelfSub)
        topShelfCard.addView(topShelfIcon, LinearLayout.LayoutParams(dp(26), dp(26)))
        topShelfCard.addView(shelfText)
        homeLayer.addView(topShelfCard, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(112) })

        rootLayout.addView(homeLayer, FrameLayout.LayoutParams(-1, -1))

        // App Drawer Overlay — 4-column 5:3 Banner Grid
        drawerOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setPadding(dp(50), dp(82), dp(50), dp(56))
        }
        val drawerScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        drawerGrid = GridLayout(this).apply { columnCount = gridColumns; useDefaultMargins = false }
        drawerScroll.addView(drawerGrid, FrameLayout.LayoutParams(-1, -2))
        drawerOverlay.addView(drawerScroll, FrameLayout.LayoutParams(-1, -1))
        rootLayout.addView(drawerOverlay, FrameLayout.LayoutParams(-1, -1))

        // Concentric Floating Liquid Glass Dock (card radius 14dp + padding 10dp = dock radius 24dp)
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GlassUi.glassPanel(this@MainActivity, 0.42f, 0.28f, 24f, "#0B1222")
            setPadding(dp(12), dp(10), dp(12), dp(10))
            elevation = dp(14).toFloat()
        }
        rootLayout.addView(dockContainer, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(18) })

        // iPhone-style Wide Pill Nav Bar (Dock morphs into this when App Drawer opens)
        navLineBar = View(this).apply {
            visibility = View.GONE
            alpha = 0f
            isFocusable = true
            isClickable = true
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(235, 255, 255, 255), 4f)
            setOnClickListener { playUiSound(); setAppDrawerOpen(false) }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.18f else 1f).scaleY(if (hasFocus) 1.35f else 1f).setDuration(140).start()
                v.background = GlassUi.solidRounded(
                    this@MainActivity,
                    if (hasFocus) accentColor() else Color.argb(235, 255, 255, 255),
                    4f
                )
            }
        }
        rootLayout.addView(navLineBar, FrameLayout.LayoutParams(dp(196), dp(6), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(20) })

        // tvOS-Style Frosted Control Center Tile Grid Overlay
        controlCenterBackdrop = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.parseColor("#7703060E"))
            isClickable = true
            setOnClickListener { toggleControlCenter() }
        }
        controlCenterPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.78f, 0.28f, 28f, "#0A1020")
            setPadding(dp(22), dp(22), dp(22), dp(20))
            elevation = dp(26).toFloat()
            isClickable = true
        }
        controlCenterBackdrop.addView(
            controlCenterPanel,
            FrameLayout.LayoutParams(dp(420), -2, Gravity.END or Gravity.TOP).apply {
                topMargin = dp(70); marginEnd = dp(32)
            }
        )
        rootLayout.addView(controlCenterBackdrop, FrameLayout.LayoutParams(-1, -1))

        // Full-Screen "Who's Watching?" Profile Overlay
        profileOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.parseColor("#CC050811"))
            isClickable = true
            setOnClickListener { hideProfileOverlay() }
        }
        rootLayout.addView(profileOverlay, FrameLayout.LayoutParams(-1, -1))

        nightOverlay = View(this).apply {
            setBackgroundColor(Color.parseColor("#FF7A18"))
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        rootLayout.addView(nightOverlay, FrameLayout.LayoutParams(-1, -1))

        setContentView(rootLayout)
    }

    private fun createCircleIconBtn(iconRes: Int, desc: String, onClick: () -> Unit): FrameLayout {
        val btn = FrameLayout(this).apply {
            contentDescription = desc
            background = GlassUi.glassPanel(this@MainActivity, 0.34f, 0.22f, 20f, "#0A101E")
            isFocusable = true
            isClickable = true
            val icon = GlassUi.tintedIcon(this@MainActivity, iconRes, Color.WHITE, 18).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            }
            addView(icon)
            setOnClickListener { playUiSound(); onClick() }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.12f else 1f).scaleY(if (hasFocus) 1.12f else 1f).setDuration(130).start()
                if (hasFocus) {
                    v.background = GlassUi.solidRounded(this@MainActivity, Color.WHITE, 20f)
                    icon.drawable?.mutate()?.setTint(Color.parseColor("#0B1120"))
                } else {
                    v.background = GlassUi.glassPanel(this@MainActivity, 0.34f, 0.22f, 20f, "#0A101E")
                    icon.drawable?.mutate()?.setTint(Color.WHITE)
                }
            }
        }
        return btn
    }

    private fun iconBtnParams() = LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginStart = dp(8) }

    private fun loadInstalledAppsIntoRust() {
        val pm = packageManager
        val discovered = linkedMapOf<String, ResolveInfo>()
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
            .forEach { discovered[it.activityInfo.packageName] = it }
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .forEach { discovered.putIfAbsent(it.activityInfo.packageName, it) }

        val arr = JSONArray()
        var idx = 0
        for ((pkg, info) in discovered) {
            if (pkg == packageName) continue
            val label = info.loadLabel(pm).toString()
            val appIcon = info.loadIcon(pm)
            iconCache[pkg] = appIcon
            GlassUi.loadBanner(pm, pkg, info.activityInfo.name)?.let { bannerCache[pkg] = it }
            val dominant = GlassUi.extractDominantColor(bannerCache[pkg] ?: appIcon, accentPalette[idx % accentPalette.size])
            colorCache[pkg] = dominant
            (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))?.let {
                launchIntents[pkg] = it
            }
            arr.put(JSONObject().apply {
                put("package_name", pkg)
                put("label", label)
                put("category", if (pkg.contains("settings", true)) "system" else "app")
                put("accent_hex", String.format("#%06X", 0xFFFFFF and dominant))
                put("pinned", idx < 5)
                put("locked", false)
                put("hidden", false)
            })
            idx++
        }

        if (arr.length() == 0) {
            listOf("YouTube", "Jellyfin", "Netflix", "Spotify", "Kodi", "RetroArch", "Moonlight", "Settings")
                .forEachIndexed { i, name ->
                    val hex = accentPalette[i % accentPalette.size]
                    colorCache["demo.${name.lowercase()}"] = Color.parseColor(hex)
                    arr.put(JSONObject().apply {
                        put("package_name", "demo.${name.lowercase()}")
                        put("label", name)
                        put("category", if (name == "Settings") "system" else "media")
                        put("accent_hex", hex)
                        put("pinned", i < 5)
                        put("locked", name == "Netflix")
                        put("hidden", false)
                    })
                }
        }
        if (nativeHandle != 0L) NativeBridge.nativeSetAppsJson(nativeHandle, arr.toString())
    }

    private fun saveConfigToDisk() {
        if (nativeHandle == 0L) return
        try { configFile.writeText(NativeBridge.nativeExportConfigJson(nativeHandle)) } catch (_: Exception) {}
    }

    private fun restoreConfigFromDisk() {
        if (nativeHandle == 0L || !configFile.exists()) return
        try { NativeBridge.nativeImportConfigJson(nativeHandle, configFile.readText()) } catch (_: Exception) {}
    }

    private fun isNetworkConnected(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) { true }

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
        wifiIcon.drawable?.mutate()?.setTint(if (isNetworkConnected()) Color.WHITE else Color.parseColor("#64748B"))

        if (!showClock || clockStyle == "minimal") {
            heroClockContainer.visibility = View.GONE
        } else {
            heroClockContainer.visibility = View.VISIBLE
            val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val fullDate = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val shortDate = SimpleDateFormat("d MMMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())

            if (clockStyle == "stacked_color") {
                heroClockContainer.background = GlassUi.glassPanel(this, 0.50f, 0.26f, 28f, "#0D1322")
                heroClockContainer.setPadding(dp(44), dp(26), dp(44), dp(26))
                heroDayView.text = compactTime; heroDayView.textSize = if (senior) 74f else 62f
                heroDayView.letterSpacing = 0.02f; heroDayView.typeface = uiFontBold; heroDayView.setTextColor(Color.WHITE)
                heroDateView.text = dayStr; heroDateView.textSize = if (senior) 30f else 24f
                heroDateView.letterSpacing = 0.10f; heroDateView.typeface = uiFontBold
                heroDateView.setTextColor(Color.parseColor("#2DD4BF")); heroDateView.setPadding(0, dp(2), 0, dp(4))
                heroTimeView.text = shortDate; heroTimeView.textSize = if (senior) 22f else 18f
                heroTimeView.letterSpacing = 0.08f; heroTimeView.typeface = uiFontBold; heroTimeView.setTextColor(Color.parseColor("#FB923C"))
            } else {
                heroClockContainer.background = null
                heroClockContainer.setPadding(dp(24), dp(12), dp(24), dp(12))
                heroDayView.text = dayStr; heroDayView.textSize = if (senior) 58f else 50f
                heroDayView.letterSpacing = 0.34f; heroDayView.typeface = displayMondFont; heroDayView.setTextColor(Color.WHITE)
                heroDateView.text = fullDate; heroDateView.textSize = if (senior) 20f else 16f
                heroDateView.letterSpacing = 0.22f; heroDateView.typeface = uiFont
                heroDateView.setTextColor(Color.parseColor("#E2E8F0")); heroDateView.setPadding(0, dp(10), 0, dp(8))
                heroTimeView.text = "- ${SimpleDateFormat(timeFmt, Locale.getDefault()).format(now)} -"
                heroTimeView.textSize = if (senior) 18f else 14f; heroTimeView.letterSpacing = 0.16f
                heroTimeView.typeface = uiFont; heroTimeView.setTextColor(Color.parseColor("#9FB2CE"))
            }
        }

        val showGlance = settings.optBoolean("show_glance_strip", true)
        glanceStrip.visibility = if (showGlance) View.VISIBLE else View.GONE
        if (showGlance) {
            val profile = currentState.optString("active_profile_name", "Family")
            val party = if (settings.optBoolean("party_guest_mode", false)) " • Guest" else ""
            val remote = if (settings.optBoolean("qr_remote_enabled", false)) " • Remote :8787" else ""
            val playing = if (NowPlayingState.title.isNotBlank()) " • ♪ ${NowPlayingState.title}" else ""
            glanceStrip.text = "$profile$party$remote$playing"
        }

        val showPerf = settings.optBoolean("show_perf_hud", false)
        perfHud.visibility = if (showPerf) View.VISIBLE else View.GONE
        if (showPerf) {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val usedMb = (mi.totalMem - mi.availMem) / (1024 * 1024)
            val totalMb = mi.totalMem / (1024 * 1024)
            val stat = StatFs(Environment.getDataDirectory().path)
            val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024 * 1024 * 1024)
            perfHud.text = "RAM $usedMb/${totalMb}MB • Disk ${freeGb}GB"
        }

        if (settings.optBoolean("auto_day_night", false)) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            nightOverlay.alpha = if (hour >= 21 || hour < 6) 0.22f else 0f
        }
    }

    private fun refreshStateFromRust() {
        if (nativeHandle == 0L) return
        currentState = try { JSONObject(NativeBridge.nativeGetStateJson(nativeHandle)) } catch (_: Exception) { JSONObject() }

        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val accent = accentColor()
        val accentHex = style.optString("accent_hex", "#38BDF8")
        themeBadge.text = style.optString("name", "Glass").uppercase(Locale.getDefault())
        themeBadge.setTextColor(accent)
        themeBadge.background = GlassUi.solidRounded(this, Color.argb(42, Color.red(accent), Color.green(accent), Color.blue(accent)), 10f, Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent)))

        val blurDp = style.optDouble("blur_radius_dp", 22.0).toFloat()
        val glowOn = settings.optBoolean("ambient_glow_enabled", true)
        val nightOn = settings.optBoolean("night_mode_enabled", false)
        val nightLevel = settings.optDouble("night_dim_level", 0.30).toFloat()
        val drawerOpen = currentState.optBoolean("app_drawer_open", false)
        val showDockSetting = settings.optBoolean("show_dock", true)
        val morphNavLine = settings.optBoolean("dock_morph_nav_line", true)
        val showShelf = settings.optBoolean("show_top_shelf", false)

        topShelfCard.visibility = if (showShelf && !drawerOpen) View.VISIBLE else View.GONE

        ambientGlow.visibility = if (glowOn) View.VISIBLE else View.GONE
        if (glowOn) {
            val glowColor = GlassUi.parseColorSafe(currentState.optString("ambient_accent_hex", accentHex), accent)
            ambientGlow.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(420).toFloat()
                colors = intArrayOf(Color.argb(60, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)), Color.TRANSPARENT)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val ccOpen = currentState.optBoolean("control_center_open", false)
            val targetBlur = if (drawerOpen || ccOpen) maxOf(blurDp * 0.72f, 20f) else 0f
            wallpaperView.setRenderEffect(
                if (targetBlur > 0f) RenderEffect.createBlurEffect(targetBlur, targetBlur, Shader.TileMode.CLAMP) else null
            )
        }

        if (!settings.optBoolean("auto_day_night", false)) {
            nightOverlay.alpha = if (nightOn) (nightLevel * 0.44f).coerceIn(0f, 0.42f) else 0f
        }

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
            drawerOverlay.animate().alpha(0f).setDuration(180).withEndAction { drawerOverlay.visibility = View.GONE }.start()
            drawerDimScrim.animate().alpha(0f).setDuration(180).withEndAction { drawerDimScrim.visibility = View.GONE }.start()
            navLineBar.animate().alpha(0f).setDuration(150).withEndAction { navLineBar.visibility = View.GONE }.start()
            if (showDockSetting) {
                dockContainer.visibility = View.VISIBLE
                dockContainer.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start()
            } else {
                dockContainer.visibility = View.GONE
            }
        }

        val ccOpen = currentState.optBoolean("control_center_open", false)
        if (ccOpen) {
            controlCenterBackdrop.visibility = View.VISIBLE
            controlCenterBackdrop.animate().alpha(1f).setDuration(180).start()
            renderControlCenter()
        } else {
            controlCenterBackdrop.animate().alpha(0f).setDuration(150).withEndAction { controlCenterBackdrop.visibility = View.GONE }.start()
        }

        updateClockAndHud()
    }

    private fun toggleAppDrawer() = setAppDrawerOpen(!currentState.optBoolean("app_drawer_open", false))
    private fun toggleControlCenter() {
        if (nativeHandle == 0L) return
        NativeBridge.nativeHandleKey(nativeHandle, "menu")
        refreshStateFromRust()
    }

    private fun setAppDrawerOpen(open: Boolean) {
        if (nativeHandle == 0L) return
        NativeBridge.nativeSetAppDrawerOpen(nativeHandle, open)
        refreshStateFromRust()
        if (open) renderDrawerGrid() else renderDock()
    }

    private fun renderDock() {
        dockContainer.removeAllViews()
        val dockApps = currentState.optJSONArray("dock_apps") ?: JSONArray()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val tiltOn = settings.optBoolean("card_tilt_sheen_enabled", true)
        val senior = settings.optBoolean("senior_high_contrast", false)
        val size = if (senior) dp(64) else dp(54)

        for (i in 0 until dockApps.length()) {
            val app = dockApps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val dom = colorCache[pkg] ?: GlassUi.parseColorSafe(app.optString("accent_hex", "#38BDF8"))
            val bgGrad = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(GlassUi.darken(dom, 0.92f), GlassUi.darken(dom, 0.48f))
            ).apply { cornerRadius = dp(14).toFloat() }

            val item = FrameLayout(this).apply {
                background = bgGrad
                isFocusable = true
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginStart = dp(5); marginEnd = dp(5) }
            }
            GlassUi.roundedOutline(this, item, 14f)

            val realIcon = iconCache[pkg]
            if (realIcon != null) {
                val iv = ImageView(this).apply {
                    setImageDrawable(realIcon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                item.addView(iv, FrameLayout.LayoutParams(size - dp(8), size - dp(8), Gravity.CENTER))
            } else {
                val glyphRes = if (label.contains("Setting", true)) R.drawable.ic_settings else R.drawable.ic_apps_grid
                item.addView(GlassUi.tintedIcon(this, glyphRes, Color.WHITE, 26).apply {
                    (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                })
            }

            val sheen = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#55FFFFFF"), Color.TRANSPARENT)
                )
                alpha = 0f
            }
            item.addView(sheen, FrameLayout.LayoutParams(-1, -1))

            item.setOnFocusChangeListener { v, hasFocus ->
                v.animate()
                    .scaleX(if (hasFocus) 1.22f else 1f)
                    .scaleY(if (hasFocus) 1.22f else 1f)
                    .translationY(if (hasFocus) -dp(10).toFloat() else 0f)
                    .rotationY(if (hasFocus && tiltOn) 5f else 0f)
                    .rotationX(if (hasFocus && tiltOn) -4f else 0f)
                    .setInterpolator(OvershootInterpolator(1.3f))
                    .setDuration(180).start()
                sheen.animate().alpha(if (hasFocus && tiltOn) 0.72f else 0f).setDuration(180).start()
                v.elevation = if (hasFocus) dp(12).toFloat() else 0f
            }
            item.setOnClickListener { playUiSound(); launchAppWithChecks(pkg, label) }
            item.setOnLongClickListener { showAppManagerDialog(pkg, label); true }
            dockContainer.addView(item)
        }

        // Subtle glass divider
        dockContainer.addView(View(this).apply {
            setBackgroundColor(Color.argb(55, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(32)).apply { marginStart = dp(8); marginEnd = dp(8) }
        })

        // Crisp vector Apps Grid drawer trigger (zero text hacks!)
        val drawerBtn = FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(55, 56, 189, 248), 14f, Color.argb(140, 56, 189, 248))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(4) }
            val gridIcon = GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_apps_grid, Color.WHITE, 24).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            }
            addView(gridIcon)
            setOnClickListener { playUiSound(); setAppDrawerOpen(true) }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.2f else 1f).scaleY(if (hasFocus) 1.2f else 1f)
                    .translationY(if (hasFocus) -dp(10).toFloat() else 0f).setDuration(160).start()
                v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, 14f)
                else GlassUi.solidRounded(this@MainActivity, Color.argb(55, 56, 189, 248), 14f, Color.argb(140, 56, 189, 248))
                gridIcon.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#0B1120") else Color.WHITE)
            }
        }
        dockContainer.addView(drawerBtn)
    }

    private fun renderDrawerGrid() {
        drawerGrid.removeAllViews()
        val apps = currentState.optJSONArray("apps") ?: return
        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val focusScale = style.optDouble("focus_scale", 1.12).toFloat()
        val tiltOn = settings.optBoolean("card_tilt_sheen_enabled", true)
        val senior = settings.optBoolean("senior_high_contrast", false)

        for (i in 0 until apps.length()) {
            val app = apps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val locked = app.optBoolean("locked", false)
            val dom = colorCache[pkg] ?: GlassUi.parseColorSafe(app.optString("accent_hex", "#38BDF8"))
            val banner = bannerCache[pkg]

            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }

            // 5:3 Apple TV proportioned card
            val card = FrameLayout(this).apply {
                isFocusable = true
                isClickable = true
                background = if (banner == null) {
                    GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(GlassUi.darken(dom, 0.85f), GlassUi.darken(dom, 0.36f))
                    ).apply { cornerRadius = dp(16).toFloat() }
                } else {
                    GlassUi.solidRounded(this@MainActivity, Color.parseColor("#0F172A"), 16f)
                }
            }
            GlassUi.roundedOutline(this, card, 16f)

            if (banner != null) {
                val bv = ImageView(this).apply {
                    setImageDrawable(banner)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                card.addView(bv, FrameLayout.LayoutParams(-1, -1))
            } else {
                val realIcon = iconCache[pkg]
                if (realIcon != null) {
                    val iv = ImageView(this).apply {
                        setImageDrawable(realIcon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    card.addView(iv, FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER))
                } else {
                    val glyph = if (label.contains("Setting", true)) R.drawable.ic_settings else R.drawable.ic_tv
                    card.addView(GlassUi.tintedIcon(this, glyph, Color.WHITE, 40).apply {
                        (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                    })
                }
            }

            if (locked) {
                val lockBadge = FrameLayout(this).apply {
                    background = GlassUi.solidRounded(this@MainActivity, Color.argb(175, 5, 8, 17), 10f)
                    addView(GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_lock, Color.WHITE, 13).apply {
                        (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                    })
                }
                card.addView(lockBadge, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.END).apply {
                    topMargin = dp(8); marginEnd = dp(8)
                })
            }

            val sheen = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#52FFFFFF"), Color.TRANSPARENT)
                )
                alpha = 0f
            }
            card.addView(sheen, FrameLayout.LayoutParams(-1, -1))

            val title = TextView(this).apply {
                text = label
                textSize = if (senior) 15f else 12f
                maxLines = 1
                typeface = uiFontBold
                setTextColor(Color.parseColor("#CBD5E1"))
                gravity = Gravity.CENTER
                alpha = 0.78f
                setPadding(0, dp(7), 0, 0)
            }

            card.setOnFocusChangeListener { v, hasFocus ->
                v.animate()
                    .scaleX(if (hasFocus) focusScale else 1f)
                    .scaleY(if (hasFocus) focusScale else 1f)
                    .rotationY(if (hasFocus && tiltOn) 4.5f else 0f)
                    .rotationX(if (hasFocus && tiltOn) -3f else 0f)
                    .setInterpolator(OvershootInterpolator(1.2f))
                    .setDuration(170).start()
                sheen.animate().alpha(if (hasFocus && tiltOn) 0.75f else 0f).setDuration(170).start()
                v.elevation = if (hasFocus) dp(18).toFloat() else 0f
                title.alpha = if (hasFocus) 1f else 0.75f
                title.setTextColor(if (hasFocus) Color.WHITE else Color.parseColor("#CBD5E1"))
            }
            card.setOnClickListener { playUiSound(); launchAppWithChecks(pkg, label) }
            card.setOnLongClickListener { showAppManagerDialog(pkg, label); true }

            wrap.addView(card, LinearLayout.LayoutParams(-1, if (senior) dp(128) else dp(112)))
            wrap.addView(title, LinearLayout.LayoutParams(-1, -2))

            val lp = GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(i % gridColumns, 1f)
                rowSpec = GridLayout.spec(i / gridColumns)
                setMargins(dp(12), dp(10), dp(12), dp(10))
            }
            drawerGrid.addView(wrap, lp)
        }
    }

    /** tvOS-style 2-column Liquid Glass Control Center Tile Grid + Round Bottom Shortcuts. */
    private fun renderControlCenter() {
        controlCenterPanel.removeAllViews()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val theme = currentState.optJSONObject("theme_style")?.optString("name", "Glass") ?: "Glass"
        val clockStyle = settings.optString("clock_style", "mond").replace("_", " ").uppercase(Locale.getDefault())
        val sleepRem = currentState.optLong("sleep_timer_seconds_remaining", 0L)
        val sleepLabel = if (sleepRem > 0) "${(sleepRem + 59) / 60} min" else "Off"
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val usedPct = if (mi.totalMem > 0) (((mi.totalMem - mi.availMem) * 100) / mi.totalMem).toInt() else 0

        // Header
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(14))
        }
        hdr.addView(TextView(this).apply {
            text = "Control Center"; textSize = 20f; typeface = uiFontBold; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        hdr.addView(createCircleIconBtn(R.drawable.ic_close, "Close") { toggleControlCenter() }, LinearLayout.LayoutParams(dp(34), dp(34)))
        controlCenterPanel.addView(hdr)

        if (NowPlayingState.title.isNotBlank()) {
            val np = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GlassUi.glassPanel(this@MainActivity, 0.28f, 0.22f, 16f, "#1E293B")
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            }
            np.addView(GlassUi.tintedIcon(this, R.drawable.ic_play, accentColor(), 20))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            col.addView(TextView(this).apply { text = NowPlayingState.title; textSize = 13f; typeface = uiFontBold; setTextColor(Color.WHITE) })
            col.addView(TextView(this).apply { text = NowPlayingState.artist.ifBlank { "Now Playing" }; textSize = 11f; typeface = uiFont; setTextColor(Color.parseColor("#94A3B8")) })
            np.addView(col)
            controlCenterPanel.addView(np)
        }

        // 2-Column Glass Tile Grid
        val tileGrid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        addCcTile(tileGrid, 0, R.drawable.ic_wifi, "Wi-Fi", if (isNetworkConnected()) "Connected" else "Offline", isNetworkConnected()) {
            GlassUi.openSystemAction(this, Settings.ACTION_WIFI_SETTINGS)
        }
        addCcTile(tileGrid, 1, R.drawable.ic_moon, "Night Tint", if (settings.optBoolean("night_mode_enabled", false)) "On" else "Off", settings.optBoolean("night_mode_enabled", false)) {
            toggleSetting("night_mode_enabled")
        }
        addCcTile(tileGrid, 2, R.drawable.ic_palette, "Theme", theme, true) {
            NativeBridge.nativeCycleTheme(nativeHandle); saveConfigToDisk(); refreshStateFromRust()
        }
        addCcTile(tileGrid, 3, R.drawable.ic_clock, "Clock", clockStyle, false) {
            NativeBridge.nativeCycleClockStyle(nativeHandle); saveConfigToDisk(); refreshStateFromRust()
        }
        addCcTile(tileGrid, 4, R.drawable.ic_timer, "Sleep Timer", sleepLabel, sleepRem > 0) {
            NativeBridge.nativeCycleSleepTimer(nativeHandle); refreshStateFromRust()
        }
        addCcTile(tileGrid, 5, R.drawable.ic_memory, "Memory", "$usedPct% used", false) {
            Toast.makeText(this, "RAM: $usedPct% used", Toast.LENGTH_SHORT).show()
        }
        addCcTile(tileGrid, 6, R.drawable.ic_qr, "Phone Remote", "Show QR", settings.optBoolean("qr_remote_enabled", false)) {
            toggleControlCenter(); showQrRemoteDialog()
        }
        addCcTile(tileGrid, 7, R.drawable.ic_sparkles, "Ambient Glow", if (settings.optBoolean("ambient_glow_enabled", true)) "On" else "Off", settings.optBoolean("ambient_glow_enabled", true)) {
            toggleSetting("ambient_glow_enabled")
        }
        addCcTile(tileGrid, 8, R.drawable.ic_tv, "Live IPTV", "M3U Hub", false) {
            toggleControlCenter(); showIptvDialog()
        }
        addCcTile(tileGrid, 9, R.drawable.ic_gamepad, "Gaming Hub", "Play", false) {
            toggleControlCenter(); showGamingHubDialog()
        }
        controlCenterPanel.addView(tileGrid)

        // Divider + Round Shortcut Row (Bluetooth, Audio, Search, Glass Settings, Android TV Settings)
        controlCenterPanel.addView(View(this).apply {
            setBackgroundColor(Color.argb(40, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(14); bottomMargin = dp(14) }
        })

        val shortcuts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        shortcuts.addView(createCcShortcut(R.drawable.ic_bluetooth, "Bluetooth") { GlassUi.openSystemAction(this, Settings.ACTION_BLUETOOTH_SETTINGS) })
        shortcuts.addView(createCcShortcut(R.drawable.ic_volume, "Sound") { GlassUi.openSystemAction(this, Settings.ACTION_SOUND_SETTINGS) })
        shortcuts.addView(createCcShortcut(R.drawable.ic_captions, "Captions") { GlassUi.openSystemAction(this, Settings.ACTION_CAPTIONING_SETTINGS) })
        shortcuts.addView(createCcShortcut(R.drawable.ic_sync, "P2P Sync") { toggleControlCenter(); showP2pSyncDialog() })
        shortcuts.addView(createCcShortcut(R.drawable.ic_settings, "Settings") { toggleControlCenter(); openSettingsScreen() })
        controlCenterPanel.addView(shortcuts)

        // Prominent main OS Settings button
        val osBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GlassUi.glassPanel(this@MainActivity, 0.24f, 0.34f, 14f, "#38BDF8")
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
            val ic = GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_external, Color.WHITE, 16)
            val tx = TextView(this@MainActivity).apply {
                text = "Open Android TV Settings"; textSize = 13f; typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(dp(8), 0, 0, 0)
            }
            addView(ic); addView(tx)
            setOnClickListener { playUiSound(); GlassUi.openSystemAction(this@MainActivity, Settings.ACTION_SETTINGS) }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, 14f)
                else GlassUi.glassPanel(this@MainActivity, 0.24f, 0.34f, 14f, "#38BDF8")
                tx.setTextColor(if (hasFocus) Color.parseColor("#0B1120") else Color.WHITE)
                ic.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#0B1120") else Color.WHITE)
            }
        }
        controlCenterPanel.addView(osBtn)
    }

    private fun addCcTile(grid: GridLayout, idx: Int, iconRes: Int, title: String, sub: String, active: Boolean, onClick: () -> Unit) {
        val accent = accentColor()
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.22f, 0.20f, 16f, "#FFFFFF")
            setPadding(dp(12), dp(11), dp(12), dp(11))
            isFocusable = true; isClickable = true
        }
        val iconCircle = FrameLayout(this).apply {
            background = GlassUi.solidRounded(
                this@MainActivity,
                if (active) accent else Color.argb(46, 255, 255, 255),
                18f
            )
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
        }
        val iv = GlassUi.tintedIcon(this, iconRes, if (active) Color.parseColor("#050811") else Color.WHITE, 17).apply {
            (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
        }
        iconCircle.addView(iv)

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        val tView = TextView(this).apply { text = title; textSize = 12f; typeface = uiFontBold; setTextColor(Color.WHITE); maxLines = 1 }
        val sView = TextView(this).apply { text = sub; textSize = 10f; typeface = uiFont; setTextColor(Color.parseColor("#94A3B8")); maxLines = 1 }
        col.addView(tView); col.addView(sView)
        tile.addView(iconCircle); tile.addView(col)

        tile.setOnClickListener { playUiSound(); onClick() }
        tile.setOnFocusChangeListener { v, hasFocus ->
            v.animate().scaleX(if (hasFocus) 1.04f else 1f).scaleY(if (hasFocus) 1.04f else 1f).setDuration(120).start()
            if (hasFocus) {
                v.background = GlassUi.solidRounded(this@MainActivity, Color.WHITE, 16f)
                tView.setTextColor(Color.parseColor("#0B1120"))
                sView.setTextColor(Color.parseColor("#334155"))
                iconCircle.background = GlassUi.solidRounded(this@MainActivity, accent, 18f)
                iv.drawable?.mutate()?.setTint(Color.parseColor("#050811"))
            } else {
                v.background = GlassUi.glassPanel(this@MainActivity, 0.22f, 0.20f, 16f, "#FFFFFF")
                tView.setTextColor(Color.WHITE)
                sView.setTextColor(Color.parseColor("#94A3B8"))
                iconCircle.background = GlassUi.solidRounded(this@MainActivity, if (active) accent else Color.argb(46, 255, 255, 255), 18f)
                iv.drawable?.mutate()?.setTint(if (active) Color.parseColor("#050811") else Color.WHITE)
            }
        }

        val lp = GridLayout.LayoutParams().apply {
            width = 0
            columnSpec = GridLayout.spec(idx % 2, 1f)
            rowSpec = GridLayout.spec(idx / 2)
            setMargins(dp(4), dp(4), dp(4), dp(4))
        }
        grid.addView(tile, lp)
    }

    private fun createCcShortcut(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val circle = createCircleIconBtn(iconRes, label, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        val tx = TextView(this).apply {
            text = label; textSize = 9f; typeface = uiFont; setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(4), 0, 0); maxLines = 1
        }
        wrap.addView(circle); wrap.addView(tx)
        return wrap
    }

    /** Full-screen Apple TV style "Who's Watching?" profile picker overlay. */
    private fun showProfileOverlay() {
        profileOverlay.removeAllViews()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        box.addView(TextView(this).apply {
            text = "Who's Watching?"; textSize = 32f; typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(32))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val activeId = currentState.optString("active_profile_id", "family")
        val items = listOf(
            Triple("family", "Family", "#38BDF8"),
            Triple("cinema", "Cinema Night", "#818CF8"),
            Triple("kids", "Kids (PIN)", "#34D399")
        )
        items.forEach { (id, name, colorHex) ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(20), dp(10), dp(20), dp(10))
                isFocusable = true; isClickable = true
            }
            val avatar = FrameLayout(this).apply {
                background = GlassUi.solidRounded(
                    this@MainActivity, GlassUi.parseColorSafe(colorHex), 52f,
                    if (id == activeId) Color.WHITE else Color.TRANSPARENT, 3f
                )
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(104))
                addView(GlassUi.tintedIcon(this@MainActivity, if (id == "kids") R.drawable.ic_shield else R.drawable.ic_user, Color.parseColor("#050811"), 44).apply {
                    (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                })
            }
            col.addView(avatar)
            col.addView(TextView(this).apply {
                text = name; textSize = 15f; typeface = uiFontBold; setTextColor(Color.WHITE); setPadding(0, dp(12), 0, 0)
            })
            col.setOnClickListener {
                playUiSound()
                if (nativeHandle != 0L) {
                    NativeBridge.nativeSwitchProfile(nativeHandle, id)
                    saveConfigToDisk(); refreshStateFromRust()
                }
                hideProfileOverlay()
            }
            col.setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.12f else 1f).scaleY(if (hasFocus) 1.12f else 1f).setDuration(150).start()
            }
            row.addView(col)
        }
        box.addView(row)
        profileOverlay.addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        profileOverlay.visibility = View.VISIBLE
        profileOverlay.animate().alpha(1f).setDuration(200).start()
    }

    private fun hideProfileOverlay() {
        profileOverlay.animate().alpha(0f).setDuration(160).withEndAction { profileOverlay.visibility = View.GONE }.start()
    }

    private fun showQrRemoteDialog() {
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        if (!settings.optBoolean("qr_remote_enabled", false)) {
            NativeBridge.nativeToggleSetting(nativeHandle, "qr_remote_enabled")
            saveConfigToDisk(); refreshStateFromRust()
        }
        val url = "http://${getLocalIp()}:8787"
        val qrBmp = QrCodeUtil.generate(url, 380)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(20), dp(20), dp(20), dp(12))
            if (qrBmp != null) addView(ImageView(this@MainActivity).apply { setImageBitmap(qrBmp) }, LinearLayout.LayoutParams(dp(220), dp(220)))
            addView(TextView(this@MainActivity).apply {
                text = "Scan to open Phone Remote\n$url\n\nD-pad • Send URL • Search • Upload Wallpaper & Font"
                gravity = Gravity.CENTER; setPadding(0, dp(12), 0, 0)
            })
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("QR Phone Web Remote").setView(box).setPositiveButton("Done", null).show()
    }

    private fun showWatchNextDialog() {
        val items = WatchNextHelper.queryItems(this)
        if (items.isEmpty()) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Watch Next / Continue Watching")
                .setMessage("No Watch Next programs published yet by installed streaming apps.")
                .setPositiveButton("OK", null).show()
            return
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Watch Next")
            .setItems(items.map { it.title }.toTypedArray()) { _, idx ->
                val uri = items[idx].intentUri
                if (uri.isNotBlank()) try { startActivity(Intent.parseUri(uri, Intent.URI_INTENT_SCHEME)) } catch (_: Exception) {}
            }.show()
    }

    private fun showGamingHubDialog() {
        val games = currentState.optJSONArray("gaming_apps") ?: JSONArray()
        if (games.length() == 0) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Gaming Hub")
                .setMessage("No emulators or cloud gaming apps detected yet.")
                .setPositiveButton("OK", null).show()
            return
        }
        val names = (0 until games.length()).map { games.getJSONObject(it).optString("label") }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Gaming Hub").setItems(names) { _, idx ->
                val app = games.getJSONObject(idx)
                launchAppWithChecks(app.optString("package_name"), app.optString("label"))
            }.show()
    }

    private fun showIptvDialog() {
        val input = EditText(this).apply { hint = "Paste M3U playlist URL or text"; setSingleLine() }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Live TV / IPTV (M3U)").setView(input)
            .setPositiveButton("Load") { _, _ ->
                val raw = input.text.toString().trim()
                if (raw.isEmpty()) return@setPositiveButton
                thread {
                    val m3u = try { if (raw.startsWith("http")) URL(raw).readText() else raw } catch (_: Exception) { "" }
                    val json = if (nativeHandle != 0L && m3u.isNotBlank()) NativeBridge.nativeParseM3uJson(nativeHandle, m3u) else "[]"
                    runOnUiThread {
                        val chans = try { JSONArray(json) } catch (_: Exception) { JSONArray() }
                        if (chans.length() == 0) Toast.makeText(this, "No channels found", Toast.LENGTH_SHORT).show()
                        else {
                            val names = (0 until chans.length()).map { chans.getJSONObject(it).optString("name") }.toTypedArray()
                            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("Channels (${chans.length()})").setItems(names) { _, i ->
                                    try {
                                        startActivity(Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(Uri.parse(chans.getJSONObject(i).optString("url")), "video/*")
                                        })
                                    } catch (_: Exception) {
                                        Toast.makeText(this, "Install VLC to play stream", Toast.LENGTH_LONG).show()
                                    }
                                }.show()
                        }
                    }
                }
            }.setNegativeButton("Close", null).show()
    }

    private fun showP2pSyncDialog() {
        val input = EditText(this).apply { hint = "Other TV IP (e.g. 192.168.1.50)"; setSingleLine() }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Local P2P Sync").setView(input)
            .setPositiveButton("Pull Layout") { _, _ ->
                val ip = input.text.toString().trim()
                if (ip.isEmpty()) return@setPositiveButton
                thread {
                    try {
                        val json = URL("http://$ip:8787/sync/export").readText()
                        runOnUiThread {
                            if (nativeHandle != 0L && NativeBridge.nativeImportConfigJson(nativeHandle, json)) {
                                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid()
                                Toast.makeText(this, "Synced from $ip", Toast.LENGTH_LONG).show()
                            }
                        }
                    } catch (_: Exception) {
                        runOnUiThread { Toast.makeText(this, "Could not reach $ip:8787", Toast.LENGTH_SHORT).show() }
                    }
                }
            }.setNegativeButton("Cancel", null).show()
    }

    private fun showAppManagerDialog(pkg: String, label: String) {
        val options = arrayOf("Pin / Unpin to Dock", "Hide App", "Lock / Unlock with PIN", "Android App Info")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(label).setItems(options) { _, which ->
                when (which) {
                    0 -> NativeBridge.nativeTogglePinApp(nativeHandle, pkg)
                    1 -> NativeBridge.nativeToggleHideApp(nativeHandle, pkg)
                    2 -> NativeBridge.nativeToggleLockApp(nativeHandle, pkg)
                    3 -> try {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$pkg") })
                    } catch (_: Exception) {}
                }
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid()
            }.show()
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
        if (pkg == "demo.settings") { openSettingsScreen("system"); return }
        val intent = launchIntents[pkg]
        if (intent != null) {
            try { startActivity(intent) } catch (_: Exception) {
                Toast.makeText(this, "Could not launch $label", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Demo item: $label", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleSetting(key: String) {
        if (nativeHandle == 0L) return
        NativeBridge.nativeToggleSetting(nativeHandle, key)
        saveConfigToDisk(); refreshStateFromRust()
    }

    private fun applyUploadedAssetsIfPresent() {
        val wp = File(filesDir, "custom_wallpaper.png")
        if (wp.exists()) try { BitmapFactory.decodeFile(wp.absolutePath)?.let { wallpaperView.setImageBitmap(it) } } catch (_: Exception) {}
        val fn = File(filesDir, "custom_uploaded.ttf")
        if (fn.exists()) try {
            val tf = Typeface.createFromFile(fn)
            uiFont = Typeface.create(tf, Typeface.NORMAL)
            uiFontBold = Typeface.create(tf, Typeface.BOLD)
        } catch (_: Exception) {}
    }

    private fun handleRemoteCommand(cmd: String) {
        when {
            cmd == "wallpaper_updated" -> { applyUploadedAssetsIfPresent(); Toast.makeText(this, "Wallpaper updated!", Toast.LENGTH_SHORT).show() }
            cmd == "font_updated" -> { applyUploadedAssetsIfPresent(); Toast.makeText(this, "Font uploaded!", Toast.LENGTH_SHORT).show() }
            cmd.startsWith("open_url:") -> try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(cmd.removePrefix("open_url:")))) } catch (_: Exception) {}
            cmd.startsWith("type:") -> showSearchDialog(cmd.removePrefix("type:"))
            cmd == "drawer" -> toggleAppDrawer()
            cmd == "menu" -> toggleControlCenter()
            cmd == "back" -> { NativeBridge.nativeHandleKey(nativeHandle, "back"); refreshStateFromRust() }
            else -> {
                val res = NativeBridge.nativeHandleKey(nativeHandle, cmd)
                if (res.startsWith("launch:")) launchAppWithChecks(res.removePrefix("launch:"), res)
                refreshStateFromRust()
            }
        }
    }

    private fun getLocalIp(): String = try {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress ?: "127.0.0.1"
    } catch (_: Exception) { "127.0.0.1" }

    private fun showSearchDialog(prefill: String = "") {
        val input = EditText(this).apply { hint = "Search apps…"; setSingleLine(); setText(prefill) }
        val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(10), 0, 0) }
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(12))
            addView(input); addView(ScrollView(this@MainActivity).apply { addView(listContainer) })
        }
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Search").setView(wrapper).setNegativeButton("Close", null).create()

        fun updateResults(query: String) {
            listContainer.removeAllViews()
            if (nativeHandle == 0L) return
            val results = JSONArray(NativeBridge.nativeSearchJson(nativeHandle, query))
            for (i in 0 until minOf(results.length(), 10)) {
                val app = results.getJSONObject(i)
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(8), dp(10), dp(8)); isFocusable = true
                    val pkg = app.optString("package_name")
                    val ic = iconCache[pkg]
                    if (ic != null) addView(ImageView(this@MainActivity).apply { setImageDrawable(ic) }, LinearLayout.LayoutParams(dp(28), dp(28)))
                    addView(TextView(this@MainActivity).apply {
                        text = app.optString("label"); textSize = 15f; setTextColor(Color.WHITE); setPadding(dp(12), 0, 0, 0)
                    })
                    setOnClickListener { dialog.dismiss(); launchAppWithChecks(pkg, app.optString("label")) }
                }
                listContainer.addView(row)
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updateResults(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) {}
        })
        updateResults(prefill); dialog.show()
    }

    private fun promptPinAndRun(title: String, onSuccess: () -> Unit) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = "PIN"
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title).setView(input)
            .setPositiveButton("Unlock") { _, _ ->
                if (nativeHandle != 0L && NativeBridge.nativeVerifyPin(nativeHandle, input.text.toString())) onSuccess()
                else Toast.makeText(this, "Incorrect PIN", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Cancel", null).show()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (nativeHandle != 0L) {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU -> { toggleControlCenter(); return true }
                KeyEvent.KEYCODE_SEARCH -> { showSearchDialog(); return true }
                KeyEvent.KEYCODE_SETTINGS -> { openSettingsScreen(); return true }
                KeyEvent.KEYCODE_BACK -> {
                    if (event?.repeatCount == 0) backPressDownAt = System.currentTimeMillis()
                    if (profileOverlay.visibility == View.VISIBLE) { hideProfileOverlay(); return true }
                    if (currentState.optBoolean("control_center_open", false) || currentState.optBoolean("app_drawer_open", false)) {
                        NativeBridge.nativeHandleKey(nativeHandle, "back"); refreshStateFromRust(); return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && backPressDownAt > 0L && nativeHandle != 0L) {
            val held = System.currentTimeMillis() - backPressDownAt
            backPressDownAt = 0L
            if (held > 2500L) {
                NativeBridge.nativeResetSafeMode(nativeHandle)
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid()
                Toast.makeText(this, "Safe Mode Activated", Toast.LENGTH_LONG).show()
                return true
            }
        }
        return super.onKeyUp(keyCode, event)
    }
}
