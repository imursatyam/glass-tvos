package dev.glasstvos.launcher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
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
import android.speech.RecognizerIntent
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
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

/**
 * Glass TvOs v2.3.0 — Polished tvOS 26–inspired Android TV launcher backed by Rust core.
 * True neutral frosted glass matching the active wallpaper on Home, Drawer, Control Center & Settings,
 * corner brand header/badge toggles, focus-preserving modals/CC/Settings, live package updates,
 * Home Assistant Movie Night webhook, custom dashboard widgets, and per-app launch rules.
 */
class MainActivity : AppCompatActivity() {

    private val VOICE_SEARCH_REQ = 4021
    private var nativeHandle: Long = 0L
    private val uiHandler = Handler(Looper.getMainLooper())
    private val bgExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val iconCache = mutableMapOf<String, Drawable>()
    private val bannerCache = mutableMapOf<String, Drawable>()
    private val colorCache = mutableMapOf<String, Int>()
    private val launchIntents = mutableMapOf<String, Intent>()
    @Volatile private var cachedWatchNext: List<WatchNextItem> = emptyList()
    private var lastWatchNextQueryMs: Long = 0L
    private var lastAmbientColor: Int = Color.parseColor("#38BDF8")
    private var lastHeroMinuteKey: String = ""
    private var lastClockStyleApplied: String = ""
    private var lastGlanceKey: String = ""
    private var lastWidgetsKey: String = ""
    private var lastTopBarClockText: String = ""
    private var lastHudCheckMs: Long = 0L
    private var lastKnownWifi: Boolean? = null
    private var configLastModMs: Long = 0L
    private var wpLastModMs: Long = 0L
    private var fontLastModMs: Long = 0L
    private var lastWallpaperPreset: String = ""
    private var drawerDirty: Boolean = true
    private var dockDirty: Boolean = true
    private var isResumedFlag: Boolean = false
    private var appsLoaded: Boolean = false
    private var preModalFocusView: View? = null
    private var preCcFocusView: View? = null
    private var preProfileFocusView: View? = null
    private var lastDockFocusIdx: Int = 0

    private val fmt24 = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val fmt12 = SimpleDateFormat("hh:mm a", Locale.getDefault())
    private val fmt12Compact = SimpleDateFormat("h:mm", Locale.getDefault())
    private val fmtDay = SimpleDateFormat("EEEE", Locale.getDefault())
    private val fmtFullDate = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault())
    private val fmtShortDate = SimpleDateFormat("d MMMM", Locale.getDefault())

    private val saveConfigRunnable = Runnable { saveConfigToDiskNow(async = true) }
    private val dockRebuildRunnable = Runnable { renderDock() }

    private lateinit var rootLayout: FrameLayout
    private lateinit var homeLayer: FrameLayout
    private lateinit var wallpaperView: ImageView
    private lateinit var blurredWallpaperView: ImageView
    private lateinit var ambientGlow: View
    private lateinit var drawerDimScrim: View
    private lateinit var nightOverlay: View

    private lateinit var topBar: LinearLayout
    private lateinit var brandGroup: LinearLayout
    private lateinit var topBarClock: TextView
    private lateinit var wifiIcon: ImageView
    private lateinit var themeBadge: TextView
    private lateinit var glanceStrip: TextView
    private lateinit var widgetsRow: LinearLayout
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

    private lateinit var dockTooltip: TextView
    private val hideDockTooltipRunnable = Runnable {
        dockTooltip.animate().cancel()
        dockTooltip.animate().alpha(0f).setDuration(110).withEndAction {
            dockTooltip.visibility = View.GONE
        }.start()
    }
    private lateinit var dockContainer: LinearLayout
    private var dockDrawerButton: View? = null
    private var topBarAppsButton: View? = null
    private var openedDrawerFromTopBar: Boolean = false
    private lateinit var navLineBar: View
    private lateinit var drawerOverlay: FrameLayout
    private lateinit var drawerScroll: ScrollView
    private lateinit var drawerGrid: GridLayout
    private var firstDrawerCard: View? = null
    private var lastDrawerFocusIdx: Int = 0
    private val drawerCardViews = mutableMapOf<Int, View>()

    private lateinit var controlCenterBackdrop: FrameLayout
    private lateinit var controlCenterPanel: LinearLayout
    private var firstCcFocusView: View? = null
    private var lastFocusedCcIdx: Int = 0
    private var ccWasRenderedOpen: Boolean = false
    private val ccTileViews = mutableMapOf<Int, View>()

    private lateinit var profileOverlay: FrameLayout
    private lateinit var modalBackdrop: FrameLayout
    private lateinit var modalPanel: LinearLayout

    private lateinit var displayMondFont: Typeface
    private lateinit var uiFont: Typeface
    private lateinit var uiFontBold: Typeface

    private var currentState: JSONObject = JSONObject()
    private var gridColumns = 4
    private val configFile: File by lazy { File(filesDir, "glass_tvos_config.json") }
    private val appsCacheFile: File by lazy { File(filesDir, "installed_apps.json") }
    private var backPressDownAt: Long = 0L
    private var pinFailedAttempts: Int = 0
    private var pinLockedUntilMs: Long = 0L

    private val accentPalette = listOf(
        "#38BDF8", "#818CF8", "#2DD4BF", "#34D399", "#F472B6", "#FB923C", "#60A5FA"
    )

    private val priorityKeywords = listOf(
        "youtube", "smarttube", "netflix", "amazonvideo", "prime", "hotstar", "jiocinema",
        "disney", "jellyfin", "plex", "kodi", "stremio", "spotify", "vlc", "vending", "settings"
    )

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            thread(isDaemon = true) {
                val appsJson = scanInstalledAppsJson()
                runOnUiThread {
                    if (isDestroyed || isFinishing || nativeHandle == 0L) return@runOnUiThread
                    NativeBridge.nativeSetAppsJson(nativeHandle, appsJson)
                    drawerDirty = true
                    dockDirty = true
                    refreshStateFromRust()
                    renderDock()
                    if (currentState.optBoolean("app_drawer_open", false)) renderDrawerGrid()
                }
            }
        }
    }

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
            if (!isResumedFlag) return
            updateClockAndHud()
            if (nativeHandle != 0L) {
                val expired = NativeBridge.nativeTick(nativeHandle, 1L)
                if (expired) {
                    Toast.makeText(this@MainActivity, "Sleep timer finished — dimming screen", Toast.LENGTH_LONG).show()
                    NativeBridge.nativeSetNightDim(nativeHandle, 0.72f)
                    saveConfigToDisk()
                    refreshStateFromRust()
                }
            }
            uiHandler.postDelayed(this, 1000L)
        }
    }

    private val remotePollRunnable = object : Runnable {
        override fun run() {
            if (!isResumedFlag || nativeHandle == 0L) return
            val remoteOn = (currentState.optJSONObject("settings") ?: JSONObject()).optBoolean("qr_remote_enabled", false)
            if (remoteOn) {
                var drained = 0
                while (drained < 8) {
                    val cmd = NativeBridge.nativePollRemoteCommand(nativeHandle)
                    if (cmd.isEmpty()) break
                    handleRemoteCommand(cmd)
                    drained++
                }
                uiHandler.postDelayed(this, 180L)
            } else {
                uiHandler.postDelayed(this, 1200L)
            }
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
            NativeBridge.nativeSetRemoteHostEnabled(nativeHandle, true)
        } else {
            android.util.Log.e("GlassTvOs", "FATAL: libglass_tvos_core.so failed to load for this CPU ABI (${Build.SUPPORTED_ABIS.joinToString()})")
            Toast.makeText(this, "Native engine missing for ${Build.SUPPORTED_ABIS.firstOrNull() ?: "CPU"}", Toast.LENGTH_LONG).show()
        }

        buildUi()
        restoreConfigFromDisk(force = true)

        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        if (settings.optBoolean("seasonal_theme_auto", false) && nativeHandle != 0L) {
            NativeBridge.nativeApplySeasonalTheme(nativeHandle, Calendar.getInstance().get(Calendar.MONTH) + 1)
        }

        refreshStateFromRust()
        applyUploadedAssetsIfPresent(force = false)

        // Load installed apps, banners, and dominant icon colors OFF the main thread so cold start is instant!
        thread(isDaemon = true) {
            val appsJson = scanInstalledAppsJson()
            runOnUiThread {
                if (isDestroyed || isFinishing || nativeHandle == 0L) return@runOnUiThread
                NativeBridge.nativeSetAppsJson(nativeHandle, appsJson)
                appsLoaded = true
                drawerDirty = true
                dockDirty = true
                refreshStateFromRust()
                renderDock()
                if (currentState.optBoolean("app_drawer_open", false)) {
                    renderDrawerGrid()
                }
                dockContainer.post {
                    if (dockContainer.childCount > 0 && !currentState.optBoolean("control_center_open", false) && !currentState.optBoolean("app_drawer_open", false)) {
                        dockContainer.getChildAt(0).requestFocus()
                    }
                }
            }
        }

        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packageChangeReceiver, pkgFilter)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbEventReceiver, IntentFilter("dev.glasstvos.launcher.USB_EVENT"), Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(usbEventReceiver, IntentFilter("dev.glasstvos.launcher.USB_EVENT"))
        }
    }

    override fun onResume() {
        super.onResume()
        isResumedFlag = true
        enableImmersiveFullscreen()
        val cfgChanged = restoreConfigFromDisk(force = false)
        if (cfgChanged) {
            drawerDirty = true
            dockDirty = true
            refreshStateFromRust()
            applyUploadedAssetsIfPresent(force = false)
            if (appsLoaded) {
                renderDock()
                dockContainer.post {
                    if (!currentState.optBoolean("app_drawer_open", false) && !currentState.optBoolean("control_center_open", false)) {
                        val idx = lastDockFocusIdx.coerceIn(0, (dockContainer.childCount - 1).coerceAtLeast(0))
                        dockContainer.getChildAt(idx)?.requestFocus()
                    }
                }
            }
            if (currentState.optBoolean("app_drawer_open", false)) {
                renderDrawerGrid()
                drawerGrid.post { (drawerCardViews[lastDrawerFocusIdx] ?: firstDrawerCard)?.requestFocus() }
            }
        } else {
            applyUploadedAssetsIfPresent(force = false)
            updateClockAndHud(force = true)
        }
        uiHandler.removeCallbacks(tickRunnable)
        uiHandler.removeCallbacks(remotePollRunnable)
        uiHandler.post(tickRunnable)
        uiHandler.post(remotePollRunnable)
    }

    override fun onPause() {
        super.onPause()
        isResumedFlag = false
        uiHandler.removeCallbacks(tickRunnable)
        uiHandler.removeCallbacks(remotePollRunnable)
        uiHandler.removeCallbacks(saveConfigRunnable)
        uiHandler.removeCallbacks(dockRebuildRunnable)
        saveConfigToDiskNow(async = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        isResumedFlag = false
        try { unregisterReceiver(usbEventReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(packageChangeReceiver) } catch (_: Exception) {}
        uiHandler.removeCallbacksAndMessages(null)
        saveConfigToDiskNow(async = false)
        bgExecutor.shutdownNow()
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
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        or View.SYSTEM_UI_FLAG_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    )
            }
        } catch (_: Exception) {}
    }

    private fun loadAssetFont(path: String, style: Int, fallback: String): Typeface = try {
        Typeface.create(Typeface.createFromAsset(assets, path), style)
    } catch (_: Exception) {
        Typeface.create(fallback, style)
    }

    private fun u(value: Int): Int = GlassUi.u(this, value)
    private fun u(value: Float): Int = GlassUi.u(this, value)
    private fun sp(value: Float): Float = GlassUi.sp(this, value)

    private fun accentColor(): Int {
        val hex = currentState.optJSONObject("theme_style")?.optString("accent_hex", "#38BDF8") ?: "#38BDF8"
        return GlassUi.parseColorSafe(hex)
    }

    private fun glassOpacity(): Float =
        (currentState.optJSONObject("settings") ?: JSONObject()).optDouble("glass_opacity", 0.44).toFloat().coerceIn(0.20f, 0.85f)

    private fun radiusScale(): Float =
        (currentState.optJSONObject("settings") ?: JSONObject()).optDouble("corner_radius_scale", 1.0).toFloat().coerceIn(0.60f, 1.40f)

    private fun scaledRadius(baseDp: Float): Float = (baseDp * radiusScale()).coerceIn(6f, 36f)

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

    private fun disableClipping(vararg views: ViewGroup) {
        views.forEach {
            it.clipChildren = false
            it.clipToPadding = false
        }
    }

    private fun buildUi() {
        rootLayout = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#050811")) }
        disableClipping(rootLayout)

        wallpaperView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        rootLayout.addView(wallpaperView, FrameLayout.LayoutParams(-1, -1))

        // Pre-blurred copy of the wallpaper for smooth frosted glass on ALL Android versions (7–14+)
        blurredWallpaperView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0f
        }
        rootLayout.addView(blurredWallpaperView, FrameLayout.LayoutParams(-1, -1))

        ambientGlow = View(this)
        rootLayout.addView(
            ambientGlow,
            FrameLayout.LayoutParams(u(760), u(760), Gravity.CENTER).apply { bottomMargin = u(36) }
        )

        drawerDimScrim = View(this).apply {
            setBackgroundColor(Color.parseColor("#4D05070B"))
            alpha = 0f
            visibility = View.GONE
        }
        rootLayout.addView(drawerDimScrim, FrameLayout.LayoutParams(-1, -1))

        homeLayer = FrameLayout(this)
        disableClipping(homeLayer)

        // Minimal tvOS 26/27 Status Top Bar — aligned to tvOS HIG (80/60pt -> 40/30u) & Android TV 5% overscan safe area
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(u(44), u(28), u(44), u(8))
        }
        disableClipping(topBar)

        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        GlassUi.roundedOutline(this, logo, 7f)

        val brandText = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = sp(15.5f)
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            setPadding(u(10), 0, u(9), 0)
        }
        themeBadge = TextView(this).apply {
            text = "GLASS"
            textSize = sp(10f)
            letterSpacing = 0.12f
            typeface = uiFontBold
            setTextColor(Color.parseColor("#38BDF8"))
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(42, 56, 189, 248), 9f, Color.argb(95, 56, 189, 248))
            setPadding(u(8), u(3), u(8), u(3))
        }
        brandGroup = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(logo, LinearLayout.LayoutParams(u(28), u(28)))
            addView(brandText)
            addView(themeBadge)
        }
        topBar.addView(brandGroup, LinearLayout.LayoutParams(-2, -2))
        // Flexible spacer keeps right-side status chip & buttons pinned right even if brand header is hidden!
        topBar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))

        // Right Status Chip (Wi-Fi icon + tabular clock)
        val statusChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.36f, 0.24f, 18f, "#121418")
            setPadding(u(12), u(6), u(12), u(6))
        }
        wifiIcon = GlassUi.tintedIcon(this, R.drawable.ic_wifi, Color.WHITE, 14)
        topBarClock = TextView(this).apply {
            textSize = sp(12.5f)
            fontFeatureSettings = "tnum"
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            setPadding(u(7), 0, 0, 0)
        }
        statusChip.addView(wifiIcon)
        statusChip.addView(topBarClock)
        topBar.addView(statusChip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = u(8) })

        topBar.addView(createCircleIconBtn(R.drawable.ic_search, "Search") { showSearchModal() }, iconBtnParams())
        val appsBtn = createCircleIconBtn(R.drawable.ic_apps_grid, "Apps") {
            openedDrawerFromTopBar = true
            toggleAppDrawer()
        }
        topBarAppsButton = appsBtn
        topBar.addView(appsBtn, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_sliders, "Control Center") { toggleControlCenter() }, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_settings, "Settings") { openSettingsScreen() }, iconBtnParams())
        topBar.addView(createCircleIconBtn(R.drawable.ic_user, "Profiles") { showProfileOverlay() }, iconBtnParams())

        homeLayer.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        glanceStrip = TextView(this).apply {
            textSize = sp(11.5f)
            typeface = uiFont
            setTextColor(Color.parseColor("#E5E7EB"))
            background = GlassUi.glassPanel(this@MainActivity, 0.34f, 0.20f, 11f, "#121418")
            setPadding(u(12), u(4), u(12), u(4))
        }
        homeLayer.addView(glanceStrip, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply {
            topMargin = u(68); marginStart = u(44)
        })

        // Custom user dashboard widgets strip (hidden cleanly when empty)
        widgetsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        homeLayer.addView(widgetsRow, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = u(96); marginEnd = u(44)
        })

        perfHud = TextView(this).apply {
            textSize = sp(11f)
            fontFeatureSettings = "tnum"
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#34D399"))
            background = GlassUi.glassPanel(this@MainActivity, 0.44f, 0.22f, 11f, "#121418")
            setPadding(u(11), u(4), u(11), u(4))
            visibility = View.GONE
        }
        homeLayer.addView(perfHud, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = u(68); marginEnd = u(44)
        })

        usbBanner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.44f, 0.72f, 15f, "#0E2A47", "#38BDF8")
            setPadding(u(14), u(6), u(14), u(6))
            visibility = View.GONE
            isFocusable = true
            addView(GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_usb, Color.WHITE, 14))
            usbBannerText = TextView(this@MainActivity).apply {
                textSize = sp(12f); typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(u(8), 0, 0, 0)
            }
            addView(usbBannerText)
            setOnClickListener {
                visibility = View.GONE
                GlassUi.openSystemAction(this@MainActivity, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            }
        }
        homeLayer.addView(usbBanner, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = u(68) })

        heroClockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(u(36), u(22), u(36), u(22))
        }
        heroDayView = TextView(this).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        heroDateView = TextView(this).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        heroTimeView = TextView(this).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        heroClockContainer.addView(heroDayView)
        heroClockContainer.addView(heroDateView)
        heroClockContainer.addView(heroTimeView)
        homeLayer.addView(heroClockContainer, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { bottomMargin = u(54) })

        // Optional Top Shelf Watch Next Card (falls back to Now Playing on non-system launchers)
        topShelfCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.40f, 0.28f, 18f, "#121418")
            setPadding(u(16), u(10), u(18), u(10))
            visibility = View.GONE
            isFocusable = true
            setOnClickListener {
                playUiSound()
                if (cachedWatchNext.isEmpty() && NowPlayingState.title.isNotBlank()) {
                    openNowPlayingApp()
                } else {
                    showWatchNextModal()
                }
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.05f else 1f).scaleY(if (hasFocus) 1.05f else 1f).setDuration(140).start()
                v.background = if (hasFocus) GlassUi.glassPanel(this@MainActivity, 0.56f, 0.90f, 18f, "#0E2238", "#FFFFFF", 2f)
                else GlassUi.glassPanel(this@MainActivity, 0.40f, 0.28f, 18f, "#121418")
            }
        }
        topShelfIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_play)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val shelfText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(11), 0, 0, 0)
        }
        topShelfTitle = TextView(this).apply {
            text = "Continue Watching"; textSize = sp(14f); typeface = uiFontBold; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        topShelfSub = TextView(this).apply {
            text = "Press OK to open Watch Next"; textSize = sp(11.5f); typeface = uiFont; setTextColor(Color.parseColor("#CBD5E1"))
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        shelfText.addView(topShelfTitle); shelfText.addView(topShelfSub)
        topShelfCard.addView(topShelfIcon, LinearLayout.LayoutParams(u(22), u(22)))
        topShelfCard.addView(shelfText)
        homeLayer.addView(topShelfCard, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = u(122) })

        rootLayout.addView(homeLayer, FrameLayout.LayoutParams(-1, -1))

        // App Drawer Overlay — 4-column exact 16:9 Banner Grid (unclipped outer gutters!)
        drawerOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setPadding(u(44), u(76), u(44), u(48))
        }
        drawerScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        drawerGrid = GridLayout(this).apply {
            columnCount = gridColumns
            useDefaultMargins = false
            setPadding(u(10), u(8), u(10), u(12))
        }
        disableClipping(drawerOverlay, drawerScroll, drawerGrid)
        drawerScroll.addView(drawerGrid, FrameLayout.LayoutParams(-1, -2))
        drawerOverlay.addView(drawerScroll, FrameLayout.LayoutParams(-1, -1))
        rootLayout.addView(drawerOverlay, FrameLayout.LayoutParams(-1, -1))

        // Concentric Floating Liquid Glass Dock (unclipped, raised to safe-area 28u!)
        dockContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GlassUi.glassPanel(this@MainActivity, 0.38f, 0.28f, 24f, "#121418")
            setPadding(u(12), u(10), u(12), u(10))
            elevation = u(14).toFloat()
        }
        disableClipping(dockContainer)
        rootLayout.addView(dockContainer, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = u(28) })

        // Floating Dock App Name Tooltip Pill (clears zoomed halo ring in both normal & Senior modes)
        dockTooltip = TextView(this).apply {
            textSize = sp(12f)
            typeface = uiFontBold
            setTextColor(Color.WHITE)
            background = GlassUi.glassPanel(this@MainActivity, 0.56f, 0.28f, 12f, "#121418")
            setPadding(u(14), u(5), u(14), u(5))
            alpha = 0f
            visibility = View.GONE
            elevation = u(16).toFloat()
        }
        rootLayout.addView(dockTooltip, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = u(128) })

        // iPhone-style Wide Pill Nav Bar (Dock morphs into this when App Drawer opens)
        navLineBar = View(this).apply {
            visibility = View.GONE
            alpha = 0f
            isFocusable = true
            isClickable = true
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(238, 255, 255, 255), 3.5f)
            setOnClickListener { playUiSound(); setAppDrawerOpen(false) }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.18f else 1f).scaleY(if (hasFocus) 1.35f else 1f).setDuration(140).start()
                v.background = GlassUi.solidRounded(
                    this@MainActivity,
                    if (hasFocus) accentColor() else Color.argb(238, 255, 255, 255),
                    3.5f
                )
            }
        }
        rootLayout.addView(navLineBar, FrameLayout.LayoutParams(u(184), u(6), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = u(28) })

        // tvOS 26 Compact Liquid Glass Control Center Sheet — neutral smoked glass matching active wallpaper!
        controlCenterBackdrop = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.parseColor("#3805070B"))
            isClickable = true
            setOnClickListener { toggleControlCenter() }
        }
        val ccScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            background = GlassUi.glassPanel(this@MainActivity, 0.52f, 0.28f, 24f, "#121418")
            elevation = u(28).toFloat()
        }
        controlCenterPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(14), u(12), u(14), u(12))
            isClickable = true
        }
        disableClipping(controlCenterPanel)
        ccScroll.addView(controlCenterPanel, FrameLayout.LayoutParams(-1, -2))
        controlCenterBackdrop.addView(
            ccScroll,
            FrameLayout.LayoutParams(u(420), -2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                topMargin = u(20)
                bottomMargin = u(20)
                marginEnd = u(32)
            }
        )
        rootLayout.addView(controlCenterBackdrop, FrameLayout.LayoutParams(-1, -1))

        // Full-Screen "Who's Watching?" Profile Overlay
        profileOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.parseColor("#6605070B"))
            isClickable = true
            setOnClickListener { hideProfileOverlay() }
        }
        disableClipping(profileOverlay)
        rootLayout.addView(profileOverlay, FrameLayout.LayoutParams(-1, -1))

        // Reusable Scrollable Frosted Liquid Glass Modal Overlay (never clips on 720p/1080p!)
        modalBackdrop = FrameLayout(this).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.parseColor("#4D05070B"))
            isClickable = true
            setOnClickListener { hideModal() }
        }
        val modalScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            background = GlassUi.glassPanel(this@MainActivity, 0.62f, 0.28f, 24f, "#14171D")
            elevation = u(28).toFloat()
        }
        modalPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(22), u(20), u(22), u(20))
            isClickable = true
        }
        modalScroll.addView(modalPanel, FrameLayout.LayoutParams(-1, -2))
        modalBackdrop.addView(
            modalScroll,
            FrameLayout.LayoutParams(u(440), -2, Gravity.CENTER).apply {
                topMargin = u(30)
                bottomMargin = u(30)
            }
        )
        rootLayout.addView(modalBackdrop, FrameLayout.LayoutParams(-1, -1))

        nightOverlay = View(this).apply {
            setBackgroundColor(Color.parseColor("#FF7A18"))
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        rootLayout.addView(nightOverlay, FrameLayout.LayoutParams(-1, -1))

        setContentView(rootLayout)
        enableImmersiveFullscreen()
    }

    private fun createCircleIconBtn(iconRes: Int, desc: String, sizeU: Int = 34, onClick: () -> Unit): FrameLayout {
        val r = sizeU / 2f
        val idleBg = GlassUi.glassPanel(this@MainActivity, 0.34f, 0.24f, r, "#121418")
        val focusBg = GlassUi.solidRounded(this@MainActivity, Color.WHITE, r)
        val darkTint = Color.parseColor("#111318")
        return FrameLayout(this).apply {
            contentDescription = desc
            background = idleBg
            isFocusable = true
            isClickable = true
            val icon = GlassUi.tintedIcon(this@MainActivity, iconRes, Color.WHITE, (sizeU * 0.46f).toInt()).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            }
            addView(icon)
            setOnClickListener { playUiSound(); onClick() }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().cancel()
                if (reducedMotion()) {
                    v.scaleX = if (hasFocus) 1.08f else 1f
                    v.scaleY = if (hasFocus) 1.08f else 1f
                } else {
                    v.animate().scaleX(if (hasFocus) 1.14f else 1f).scaleY(if (hasFocus) 1.14f else 1f).setDuration(120).start()
                }
                v.translationZ = if (hasFocus) u(8).toFloat() else 0f
                v.background = if (hasFocus) focusBg else idleBg
                icon.drawable?.mutate()?.setTint(if (hasFocus) darkTint else Color.WHITE)
            }
        }
    }

    private fun iconBtnParams() = LinearLayout.LayoutParams(u(34), u(34)).apply { marginStart = u(7) }

    private fun priorityScore(pkg: String, label: String, hasBanner: Boolean): Int {
        val haystack = "$pkg $label".lowercase(Locale.ROOT)
        val idx = priorityKeywords.indexOfFirst { haystack.contains(it) }
        val base = if (idx >= 0) 200 - idx * 8 else 0
        return base + if (hasBanner) 25 else 0
    }

    /** Scans installed apps, TV banners, and dominant colors on a worker thread (never blocks UI!). */
    private fun scanInstalledAppsJson(): String {
        val pm = packageManager
        val discovered = linkedMapOf<String, ResolveInfo>()
        try {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)
                .forEach { discovered[it.activityInfo.packageName] = it }
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .forEach { discovered.putIfAbsent(it.activityInfo.packageName, it) }
        } catch (_: Exception) {}

        val prepared = mutableListOf<Triple<Int, String, ResolveInfo>>()
        for ((pkg, info) in discovered) {
            if (pkg == packageName) continue
            val label = try { info.loadLabel(pm).toString() } catch (_: Exception) { pkg }
            val banner = GlassUi.loadBanner(pm, pkg, info.activityInfo.name)
            if (banner != null) synchronized(bannerCache) { bannerCache[pkg] = banner }
            val score = priorityScore(pkg, label, banner != null)
            prepared.add(Triple(score, pkg, info))
        }
        prepared.sortByDescending { it.first }

        val arr = JSONArray()
        prepared.forEachIndexed { idx, (_, pkg, info) ->
            val label = try { info.loadLabel(pm).toString() } catch (_: Exception) { pkg }
            val appIcon = try { info.loadIcon(pm) } catch (_: Exception) { null }
            if (appIcon != null) synchronized(iconCache) { iconCache[pkg] = appIcon }
            val srcForColor = synchronized(bannerCache) { bannerCache[pkg] } ?: appIcon
            val dominant = GlassUi.extractDominantColor(srcForColor, accentPalette[idx % accentPalette.size])
            synchronized(colorCache) { colorCache[pkg] = dominant }
            (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))?.let {
                synchronized(launchIntents) { launchIntents[pkg] = it }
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
        }

        if (arr.length() == 0) {
            listOf("YouTube", "Jellyfin", "Netflix", "Spotify", "Kodi", "RetroArch", "Moonlight", "Settings")
                .forEachIndexed { i, name ->
                    val hex = accentPalette[i % accentPalette.size]
                    synchronized(colorCache) { colorCache["demo.${name.lowercase()}"] = Color.parseColor(hex) }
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
        val resultJson = arr.toString()
        try { appsCacheFile.writeText(resultJson) } catch (_: Exception) {}
        return resultJson
    }

    /** Debounced config save so slider drags never block the TV UI thread with flash I/O. */
    private fun saveConfigToDisk() {
        if (nativeHandle == 0L) return
        uiHandler.removeCallbacks(saveConfigRunnable)
        uiHandler.postDelayed(saveConfigRunnable, 220L)
    }

    private fun saveConfigToDiskNow(async: Boolean) {
        if (nativeHandle == 0L) return
        val json = try { NativeBridge.nativeExportConfigJson(nativeHandle) } catch (_: Exception) { return }
        val writeOp = {
            try {
                configFile.writeText(json)
                configLastModMs = configFile.lastModified()
            } catch (_: Exception) {}
        }
        if (async && !bgExecutor.isShutdown) {
            try { bgExecutor.execute(writeOp) } catch (_: Exception) { writeOp() }
        } else {
            writeOp()
        }
    }

    /** Returns true if config was newly imported from disk (avoids pointless full rebuild on resume). */
    private fun restoreConfigFromDisk(force: Boolean = false): Boolean {
        if (nativeHandle == 0L || !configFile.exists()) return false
        val mod = configFile.lastModified()
        if (!force && mod > 0L && mod == configLastModMs) return false
        return try {
            val ok = NativeBridge.nativeImportConfigJson(nativeHandle, configFile.readText())
            configLastModMs = mod
            ok
        } catch (_: Exception) {
            false
        }
    }

    private fun isNetworkConnected(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) { true }

    private fun updateClockAndHud(force: Boolean = false) {
        val now = Date()
        val nowMs = System.currentTimeMillis()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val use24 = settings.optBoolean("use_24h_clock", false)
        val clockStyle = settings.optString("clock_style", "mond")
        val showClock = settings.optBoolean("show_clock_widget", true)
        val senior = settings.optBoolean("senior_high_contrast", false)

        val formattedTime = if (use24) fmt24.format(now) else fmt12.format(now)
        val compactTime = if (use24) fmt24.format(now) else fmt12Compact.format(now)
        if (force || formattedTime != lastTopBarClockText) {
            lastTopBarClockText = formattedTime
            topBarClock.text = formattedTime
        }

        val checkSysStats = force || (nowMs - lastHudCheckMs >= 5000L)
        if (checkSysStats) {
            lastHudCheckMs = nowMs
            val wifiNow = isNetworkConnected()
            if (lastKnownWifi != wifiNow) {
                lastKnownWifi = wifiNow
                wifiIcon.drawable?.mutate()?.setTint(if (wifiNow) Color.WHITE else Color.parseColor("#64748B"))
            }
        }

        if (!showClock || clockStyle == "minimal") {
            if (heroClockContainer.visibility != View.GONE) heroClockContainer.visibility = View.GONE
        } else {
            if (heroClockContainer.visibility != View.VISIBLE) heroClockContainer.visibility = View.VISIBLE
            val dayStr = fmtDay.format(now).uppercase(Locale.getDefault())
            val minuteKey = "$clockStyle:$compactTime:$dayStr:$senior:$use24"

            if (force || minuteKey != lastHeroMinuteKey) {
                val styleChanged = lastClockStyleApplied != "$clockStyle:$senior"
                lastClockStyleApplied = "$clockStyle:$senior"
                val fullDate = fmtFullDate.format(now).uppercase(Locale.getDefault())
                val shortDate = fmtShortDate.format(now).uppercase(Locale.getDefault())

                if (clockStyle == "stacked_color") {
                    if (styleChanged) {
                        heroClockContainer.background = GlassUi.glassPanel(this, 0.54f, 0.28f, 26f, "#121418")
                        heroClockContainer.setPadding(u(42), u(22), u(42), u(22))
                        heroDayView.textSize = sp(if (senior) 66f else 56f)
                        heroDayView.fontFeatureSettings = "tnum"
                        heroDayView.letterSpacing = 0.02f; heroDayView.typeface = uiFontBold; heroDayView.setTextColor(Color.WHITE)
                        heroDateView.textSize = sp(if (senior) 26f else 22f)
                        heroDateView.letterSpacing = 0.10f; heroDateView.typeface = uiFontBold
                        heroDateView.setTextColor(Color.parseColor("#2DD4BF")); heroDateView.setPadding(0, u(2), 0, u(4))
                        heroTimeView.textSize = sp(if (senior) 19f else 16f)
                        heroTimeView.fontFeatureSettings = null
                        heroTimeView.letterSpacing = 0.08f; heroTimeView.typeface = uiFontBold; heroTimeView.setTextColor(Color.parseColor("#FB923C"))
                    }
                    heroDayView.text = compactTime
                    heroDateView.text = dayStr
                    heroTimeView.text = shortDate
                } else {
                    if (styleChanged) {
                        heroClockContainer.background = null
                        heroClockContainer.setPadding(u(20), u(10), u(20), u(10))
                        heroDayView.textSize = sp(if (senior) 52f else 44f)
                        heroDayView.fontFeatureSettings = null
                        heroDayView.letterSpacing = 0.30f; heroDayView.typeface = displayMondFont; heroDayView.setTextColor(Color.WHITE)
                        heroDateView.textSize = sp(if (senior) 17f else 14f)
                        heroDateView.letterSpacing = 0.22f; heroDateView.typeface = uiFont
                        heroDateView.setTextColor(Color.parseColor("#E2E8F0")); heroDateView.setPadding(0, u(10), 0, u(7))
                        heroTimeView.textSize = sp(if (senior) 15f else 13f); heroTimeView.letterSpacing = 0.16f
                        heroTimeView.fontFeatureSettings = "tnum"
                        heroTimeView.typeface = uiFont; heroTimeView.setTextColor(Color.parseColor("#B8C7DC"))
                    }
                    heroDayView.text = dayStr
                    heroDateView.text = fullDate
                    heroTimeView.text = "- $formattedTime -"
                }

                // Smooth rolling crossfade only when minute actually flips
                if (lastHeroMinuteKey.isNotEmpty() && !styleChanged && !reducedMotion()) {
                    val rollTarget = if (clockStyle == "stacked_color") heroDayView else heroTimeView
                    rollTarget.animate().cancel()
                    rollTarget.alpha = 0f
                    rollTarget.translationY = u(6).toFloat()
                    rollTarget.animate().alpha(1f).translationY(0f).setDuration(260).start()
                }
                lastHeroMinuteKey = minuteKey
            }
        }

        val showGlance = settings.optBoolean("show_glance_strip", true)
        val showWeather = settings.optBoolean("show_weather_pill", true)
        if (showWeather && checkSysStats) {
            WeatherHelper.fetchIfStale {
                runOnUiThread {
                    if (!isDestroyed && !isFinishing) updateClockAndHud(force = true)
                }
            }
        }
        if (glanceStrip.visibility != (if (showGlance) View.VISIBLE else View.GONE)) {
            glanceStrip.visibility = if (showGlance) View.VISIBLE else View.GONE
        }
        if (showGlance) {
            val profile = currentState.optString("active_profile_name", "Family")
            val weather = if (showWeather && WeatherHelper.summary.isNotEmpty()) " • ${WeatherHelper.summary}" else ""
            val party = if (settings.optBoolean("party_guest_mode", false)) " • Guest" else ""
            val remote = if (settings.optBoolean("qr_remote_enabled", false)) " • Remote :8787" else ""
            val alerts = if (settings.optBoolean("notifications_in_cc", true) && NotificationInboxState.items.isNotEmpty())
                " • ${NotificationInboxState.items.size} Alerts" else ""
            val playing = if (NowPlayingState.title.isNotBlank()) " • ♪ ${NowPlayingState.title}" else ""
            val newGlance = "$profile$weather$party$remote$alerts$playing"
            if (force || newGlance != lastGlanceKey) {
                lastGlanceKey = newGlance
                glanceStrip.text = newGlance
            }
        }

        val showPerf = settings.optBoolean("show_perf_hud", false)
        if (perfHud.visibility != (if (showPerf) View.VISIBLE else View.GONE)) {
            perfHud.visibility = if (showPerf) View.VISIBLE else View.GONE
        }
        if (showPerf && checkSysStats) {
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
            val targetAlpha = if (hour >= 21 || hour < 6) 0.22f else 0f
            if (nightOverlay.alpha != targetAlpha) nightOverlay.alpha = targetAlpha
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
        themeBadge.background = GlassUi.solidRounded(
            this,
            Color.argb(42, Color.red(accent), Color.green(accent), Color.blue(accent)),
            9f,
            Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent))
        )
        brandGroup.visibility = if (settings.optBoolean("show_brand_header", true)) View.VISIBLE else View.GONE
        themeBadge.visibility = if (settings.optBoolean("show_theme_badge", true)) View.VISIBLE else View.GONE

        val glowOn = settings.optBoolean("ambient_glow_enabled", true)
        val nightOn = settings.optBoolean("night_mode_enabled", false)
        val nightLevel = settings.optDouble("night_dim_level", 0.30).toFloat()
        val drawerOpen = currentState.optBoolean("app_drawer_open", false)
        val ccOpen = currentState.optBoolean("control_center_open", false)
        val modalOpen = modalBackdrop.visibility == View.VISIBLE || profileOverlay.visibility == View.VISIBLE
        val showDockSetting = settings.optBoolean("show_dock", true)
        val morphNavLine = settings.optBoolean("dock_morph_nav_line", true)
        val showShelf = settings.optBoolean("show_top_shelf", false)

        topShelfCard.visibility = if (showShelf && !drawerOpen) View.VISIBLE else View.GONE
        if (showShelf && !drawerOpen && !ccOpen && !modalOpen) {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastWatchNextQueryMs > 15_000L) {
                lastWatchNextQueryMs = nowMs
                thread {
                    val items = WatchNextHelper.queryItems(this, 6)
                    runOnUiThread {
                        if (isDestroyed || isFinishing) return@runOnUiThread
                        cachedWatchNext = items
                        updateTopShelfText()
                    }
                }
            } else {
                updateTopShelfText()
            }
        }

        // Strict D-pad focus trapping so focus never leaks behind open overlays!
        val overlayBlocksHome = drawerOpen || ccOpen || modalOpen
        homeLayer.descendantFocusability = if (overlayBlocksHome) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        dockContainer.descendantFocusability = if (overlayBlocksHome) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        drawerOverlay.descendantFocusability = if (ccOpen || modalOpen) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (overlayBlocksHome) {
            hideDockTooltipNow()
        }

        ambientGlow.visibility = if (glowOn) View.VISIBLE else View.GONE
        if (glowOn) {
            val glowColor = GlassUi.parseColorSafe(currentState.optString("ambient_accent_hex", accentHex), accent)
            ambientGlow.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = u(300).toFloat()
                colors = intArrayOf(
                    Color.argb(56, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                    Color.argb(18, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)),
                    Color.TRANSPARENT
                )
            }
        }

        // Cross-version smooth blurred wallpaper crossfade (Android 7 to 14+)
        val needBlur = drawerOpen || ccOpen || modalOpen
        gridColumns = settings.optInt("drawer_columns", 4).coerceIn(3, 6)
        val ccFillAlpha = (glassOpacity() + 0.14f).coerceIn(0.34f, 0.88f)
        (controlCenterBackdrop.getChildAt(0) as? View)?.background =
            GlassUi.glassPanel(this@MainActivity, ccFillAlpha, 0.28f, scaledRadius(24f), "#121418")

        blurredWallpaperView.animate().cancel()
        blurredWallpaperView.animate().alpha(if (needBlur) 1f else 0f).setDuration(240).start()
        heroClockContainer.animate().cancel()
        heroClockContainer.animate().alpha(if (needBlur) 0f else 1f).setDuration(180).start()
        glanceStrip.animate().cancel()
        glanceStrip.animate().alpha(if (needBlur) 0f else 1f).setDuration(160).start()
        widgetsRow.animate().cancel()
        widgetsRow.animate().alpha(if (needBlur) 0f else 1f).setDuration(160).start()
        topShelfCard.animate().cancel()
        topShelfCard.animate().alpha(if (ccOpen || modalOpen) 0f else 1f).setDuration(160).start()
        topBar.animate().cancel()
        topBar.animate().alpha(if (ccOpen || modalOpen) 0f else 1f).setDuration(150).start()
        renderWidgetsStrip()

        if (!settings.optBoolean("auto_day_night", false)) {
            nightOverlay.alpha = if (nightOn) (nightLevel * 0.44f).coerceIn(0f, 0.42f) else 0f
        }

        drawerOverlay.animate().cancel()
        drawerDimScrim.animate().cancel()
        navLineBar.animate().cancel()
        dockContainer.animate().cancel()

        val morphDur = if (reducedMotion()) 100L else 260L
        if (drawerOpen) {
            drawerOverlay.visibility = View.VISIBLE
            drawerOverlay.animate().alpha(1f).setDuration(morphDur).start()
            drawerDimScrim.visibility = View.VISIBLE
            drawerDimScrim.animate().alpha(1f).setDuration(morphDur).start()
            if (morphNavLine) {
                dockContainer.animate().alpha(0f).scaleX(0.42f).scaleY(0.16f).translationY(u(22).toFloat()).setDuration(morphDur)
                    .withEndAction { dockContainer.visibility = View.GONE }.start()
                navLineBar.visibility = View.VISIBLE
                navLineBar.translationY = u(-12).toFloat()
                navLineBar.scaleX = 1.65f
                navLineBar.animate().alpha(1f).scaleX(1f).translationY(0f).setDuration(morphDur)
                    .setInterpolator(OvershootInterpolator(1.1f)).start()
            } else {
                navLineBar.visibility = View.GONE
            }
        } else {
            drawerOverlay.animate().alpha(0f).setDuration(if (reducedMotion()) 90 else 190).withEndAction { drawerOverlay.visibility = View.GONE }.start()
            drawerDimScrim.animate().alpha(0f).setDuration(if (reducedMotion()) 90 else 190).withEndAction { drawerDimScrim.visibility = View.GONE }.start()
            navLineBar.animate().alpha(0f).scaleX(1.55f).translationY(u(-10).toFloat()).setDuration(if (reducedMotion()) 80 else 180)
                .withEndAction { navLineBar.visibility = View.GONE }.start()
            if (showDockSetting && !ccOpen) {
                dockContainer.visibility = View.VISIBLE
                dockContainer.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(morphDur)
                    .setInterpolator(OvershootInterpolator(0.9f)).start()
            } else if (showDockSetting && ccOpen) {
                dockContainer.animate().alpha(0f).setDuration(150).start()
            } else {
                dockContainer.visibility = View.GONE
            }
        }

        controlCenterBackdrop.animate().cancel()
        if (ccOpen) {
            controlCenterBackdrop.visibility = View.VISIBLE
            controlCenterBackdrop.animate().alpha(1f).setDuration(if (reducedMotion()) 90 else 180).start()
            renderControlCenter(preserveFocus = ccWasRenderedOpen)
            ccWasRenderedOpen = true
        } else {
            ccWasRenderedOpen = false
            controlCenterBackdrop.animate().alpha(0f).setDuration(if (reducedMotion()) 80 else 150).withEndAction { controlCenterBackdrop.visibility = View.GONE }.start()
        }

        updateClockAndHud()
    }

    private fun showDockTooltip(label: String) {
        val show = (currentState.optJSONObject("settings") ?: JSONObject()).optBoolean("show_dock_tooltip", true)
        if (!show) {
            hideDockTooltipNow()
            return
        }
        uiHandler.removeCallbacks(hideDockTooltipRunnable)
        dockTooltip.animate().cancel()
        dockTooltip.text = label
        dockTooltip.visibility = View.VISIBLE
        dockTooltip.animate().alpha(1f).setDuration(130).start()
    }

    private fun scheduleHideDockTooltip() {
        uiHandler.removeCallbacks(hideDockTooltipRunnable)
        uiHandler.postDelayed(hideDockTooltipRunnable, 70)
    }

    private fun hideDockTooltipNow() {
        uiHandler.removeCallbacks(hideDockTooltipRunnable)
        dockTooltip.animate().cancel()
        dockTooltip.alpha = 0f
        dockTooltip.visibility = View.GONE
    }

    /** Renders user-defined compact dashboard widget pills below the top-right status bar. */
    private fun renderWidgetsStrip() {
        val widgets = currentState.optJSONArray("widgets") ?: JSONArray()
        val key = widgets.toString()
        if (key == lastWidgetsKey) return
        lastWidgetsKey = key
        widgetsRow.removeAllViews()
        if (widgets.length() == 0) {
            widgetsRow.visibility = View.GONE
            return
        }
        widgetsRow.visibility = View.VISIBLE
        for (i in 0 until minOf(widgets.length(), 4)) {
            val w = widgets.optJSONObject(i) ?: continue
            val title = w.optString("title")
            val value = w.optString("value")
            val accent = GlassUi.parseColorSafe(w.optString("accent_hex", "#38BDF8"))
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GlassUi.glassPanel(this@MainActivity, 0.34f, 0.22f, 11f, "#121418")
                setPadding(u(10), u(4), u(10), u(4))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { if (i > 0) marginStart = u(6) }
            }
            pill.addView(View(this).apply {
                background = GlassUi.solidRounded(this@MainActivity, accent, 3f)
                layoutParams = LinearLayout.LayoutParams(u(6), u(6)).apply { marginEnd = u(6) }
            })
            pill.addView(TextView(this).apply {
                text = if (value.isNotBlank()) "$title: $value" else title
                textSize = sp(10.5f); typeface = uiFontBold; setTextColor(Color.WHITE)
            })
            widgetsRow.addView(pill)
        }
    }

    /** Fires the configured Home Assistant webhook URL asynchronously (e.g. Movie Night lights scene). */
    private fun fireHomeAssistantWebhook(scene: String = "movie_night") {
        val urlStr = (currentState.optJSONObject("settings") ?: JSONObject())
            .optString("home_assistant_webhook", "").trim()
        if (urlStr.isEmpty()) return
        val parsedUri = try { Uri.parse(urlStr) } catch (_: Exception) { return }
        val scheme = parsedUri.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || parsedUri.host.isNullOrBlank()) return
        val safeScene = scene.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.ifEmpty { "movie_night" }
        thread(isDaemon = true) {
            var conn: java.net.HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    instanceFollowRedirects = false
                    connectTimeout = 4000
                    readTimeout = 4000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                val payload = JSONObject().put("scene", safeScene).put("source", "glass-tvos").toString()
                conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                runOnUiThread {
                    if (code in 200..299) Toast.makeText(this, "Smart Home scene triggered", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(this, "Could not reach Home Assistant webhook", Toast.LENGTH_SHORT).show() }
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }
    }

    private fun updateTopShelfText() {
        val first = cachedWatchNext.firstOrNull()
        when {
            first != null -> {
                topShelfTitle.text = first.title
                val parts = mutableListOf<String>()
                if (first.episodeBadge.isNotEmpty()) parts.add(first.episodeBadge)
                if (first.progressPercent > 0) parts.add("${first.progressPercent}% watched")
                topShelfSub.text = if (parts.isNotEmpty()) parts.joinToString("  •  ") else "Press OK to resume"
            }
            NowPlayingState.title.isNotBlank() -> {
                topShelfTitle.text = NowPlayingState.title
                topShelfSub.text = NowPlayingState.artist.ifBlank { "Now Playing" } + "  •  Press OK to resume"
            }
            else -> {
                topShelfTitle.text = "Continue Watching"
                topShelfSub.text = "Press OK to open Watch Next"
            }
        }
    }

    private fun reducedMotion(): Boolean =
        (currentState.optJSONObject("settings") ?: JSONObject()).optBoolean("reduced_motion", false)

    private fun dynamicFocusGlowEnabled(): Boolean =
        (currentState.optJSONObject("settings") ?: JSONObject()).optBoolean("dynamic_focus_glow", true)

    private fun updateAmbientGlowColor(targetColor: Int) {
        if (!dynamicFocusGlowEnabled()) return
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        if (!settings.optBoolean("ambient_glow_enabled", true)) return
        if (targetColor == lastAmbientColor) return
        lastAmbientColor = targetColor
        ambientGlow.animate().cancel()
        val drawGlow = {
            ambientGlow.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = u(300).toFloat()
                colors = intArrayOf(
                    Color.argb(72, Color.red(targetColor), Color.green(targetColor), Color.blue(targetColor)),
                    Color.argb(24, Color.red(targetColor), Color.green(targetColor), Color.blue(targetColor)),
                    Color.TRANSPARENT
                )
            }
        }
        if (reducedMotion()) {
            drawGlow()
            ambientGlow.alpha = 1f
        } else {
            ambientGlow.animate().alpha(0.55f).setDuration(90).withEndAction {
                drawGlow()
                ambientGlow.animate().alpha(1f).setDuration(240).start()
            }.start()
        }
    }

    private fun openNowPlayingApp() {
        val pi = NowPlayingState.contentIntent
        if (pi != null) {
            try { pi.send() } catch (_: Exception) {}
        } else if (NowPlayingState.packageName.isNotEmpty()) {
            packageManager.getLaunchIntentForPackage(NowPlayingState.packageName)?.let {
                try { startActivity(it) } catch (_: Exception) {}
            }
        }
    }

    private fun toggleAppDrawer() = setAppDrawerOpen(!currentState.optBoolean("app_drawer_open", false))

    private fun toggleControlCenter() {
        if (nativeHandle == 0L) return
        val wasOpen = currentState.optBoolean("control_center_open", false)
        if (!wasOpen) {
            preCcFocusView = currentFocus
            lastFocusedCcIdx = 0
        }
        NativeBridge.nativeHandleKey(nativeHandle, "menu")
        refreshStateFromRust()
        if (currentState.optBoolean("control_center_open", false)) {
            controlCenterPanel.post { firstCcFocusView?.requestFocus() }
        } else {
            val restore = preCcFocusView
            preCcFocusView = null
            dockContainer.post { (restore ?: dockDrawerButton)?.requestFocus() }
        }
    }

    private fun setAppDrawerOpen(open: Boolean) {
        if (nativeHandle == 0L) return
        NativeBridge.nativeSetAppDrawerOpen(nativeHandle, open)
        refreshStateFromRust()
        if (open) {
            if (drawerDirty || drawerGrid.childCount == 0) renderDrawerGrid()
            val target = drawerCardViews[lastDrawerFocusIdx] ?: firstDrawerCard
            drawerGrid.post { target?.requestFocus() }
        } else {
            if (dockDirty || dockContainer.childCount == 0) renderDock()
            val returnTarget = if (openedDrawerFromTopBar) topBarAppsButton else dockDrawerButton
            openedDrawerFromTopBar = false
            dockContainer.post { (returnTarget ?: dockDrawerButton)?.requestFocus() }
        }
    }

    private fun renderDock() {
        dockDirty = false
        dockContainer.removeAllViews()
        val dockApps = currentState.optJSONArray("dock_apps") ?: JSONArray()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val tiltOn = settings.optBoolean("card_tilt_sheen_enabled", true)
        val senior = settings.optBoolean("senior_high_contrast", false)
        val dockScale = settings.optDouble("dock_scale", 0.82).toFloat().coerceIn(0.65f, 1.25f)
        val dockShape = settings.optString("dock_icon_shape", "squircle")
        val dockGlassAlpha = glassOpacity()
        val rScale = radiusScale()

        // Sleek proportional dock geometry (default 0.82 => crisp 39u icon instead of bulky 50u!)
        val baseIconU = if (senior) 54f else 48f
        val iconU = (baseIconU * dockScale).coerceIn(30f, 68f)
        val size = GlassUi.u(this, iconU)
        val padHU = (11f * dockScale).coerceIn(8f, 14f)
        val padVU = (8f * dockScale).coerceIn(6f, 11f)
        val gapU = (4.5f * dockScale).coerceIn(3f, 6f)
        val innerRadU = when (dockShape) {
            "circle" -> iconU * 0.50f
            "square" -> (iconU * 0.13f * rScale).coerceIn(5f, 14f)
            else -> (iconU * 0.27f * rScale).coerceIn(7f, iconU * 0.45f)
        }
        val outerRadU = if (dockShape == "circle") (iconU * 0.50f + padVU) else (innerRadU + padVU)
        val liftU = (8.5f * dockScale).coerceIn(5.5f, 12f)
        val glyphU = (iconU * 0.50f).toInt().coerceIn(16, 30)

        dockContainer.setPadding(GlassUi.u(this, padHU), GlassUi.u(this, padVU), GlassUi.u(this, padHU), GlassUi.u(this, padVU))
        dockContainer.background = GlassUi.glassPanel(this, dockGlassAlpha, 0.28f, outerRadU, "#121418")

        // Dynamically keep tooltip & Top Shelf tightly aligned above the resized Dock halo
        val focusedTopU = 28f + padVU * 2f + iconU + liftU + (iconU * 0.12f)
        (dockTooltip.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.bottomMargin = GlassUi.u(this, focusedTopU + 10f)
            dockTooltip.layoutParams = lp
        }
        (topShelfCard.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            lp.bottomMargin = GlassUi.u(this, 28f + padVU * 2f + iconU + 18f)
            topShelfCard.layoutParams = lp
        }

        val liftPx = -GlassUi.u(this@MainActivity, liftU).toFloat()
        val zFocused = u(16).toFloat()
        val overshoot = OvershootInterpolator(1.2f)

        for (i in 0 until dockApps.length()) {
            val app = dockApps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val dom = synchronized(colorCache) { colorCache[pkg] } ?: GlassUi.parseColorSafe(app.optString("accent_hex", "#38BDF8"))
            val realIcon = synchronized(iconCache) { iconCache[pkg] }

            // Wrap holds both the rounded clipped icon AND the unclipped white focus halo ring
            val wrap = FrameLayout(this).apply {
                isFocusable = true
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginStart = GlassUi.u(this@MainActivity, gapU)
                    marginEnd = GlassUi.u(this@MainActivity, gapU)
                }
                contentDescription = label
            }
            disableClipping(wrap)

            val iconBody = FrameLayout(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(GlassUi.lighten(dom, 0.08f), GlassUi.darken(dom, 0.56f))
                ).apply { cornerRadius = GlassUi.u(this@MainActivity, innerRadU).toFloat() }
            }
            GlassUi.roundedOutline(this, iconBody, innerRadU)

            if (realIcon != null) {
                val iv = ImageView(this).apply {
                    setImageDrawable(realIcon)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    val ip = (size * 0.03f).toInt()
                    setPadding(ip, ip, ip, ip)
                }
                iconBody.addView(iv, FrameLayout.LayoutParams(-1, -1))
            } else {
                val glyphRes = if (label.contains("Setting", true)) R.drawable.ic_settings else R.drawable.ic_tv
                iconBody.addView(GlassUi.tintedIcon(this, glyphRes, Color.WHITE, glyphU).apply {
                    (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                })
            }

            val sheen = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#66FFFFFF"), Color.TRANSPARENT)
                )
                alpha = 0f
            }
            iconBody.addView(sheen, FrameLayout.LayoutParams(-1, -1))

            val halo = View(this).apply {
                background = GlassUi.focusHalo(this@MainActivity, innerRadU, Color.WHITE, 2.3f)
                alpha = 0f
            }

            wrap.addView(iconBody, FrameLayout.LayoutParams(-1, -1))
            wrap.addView(halo, FrameLayout.LayoutParams(-1, -1))

            wrap.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    lastDockFocusIdx = i
                    showDockTooltip(label)
                    updateAmbientGlowColor(dom)
                } else {
                    scheduleHideDockTooltip()
                }
                // Use translationZ instead of bringToFront() so LinearLayout order NEVER scrambles!
                v.translationZ = if (hasFocus) zFocused else 0f
                val rm = reducedMotion()
                v.animate().cancel()
                sheen.animate().cancel()
                halo.animate().cancel()
                if (rm) {
                    v.scaleX = if (hasFocus) 1.12f else 1f
                    v.scaleY = if (hasFocus) 1.12f else 1f
                    v.translationY = 0f; v.rotationX = 0f; v.rotationY = 0f
                    sheen.alpha = 0f
                    halo.alpha = if (hasFocus) 1f else 0f
                } else {
                    v.animate()
                        .scaleX(if (hasFocus) 1.24f else 1f)
                        .scaleY(if (hasFocus) 1.24f else 1f)
                        .translationY(if (hasFocus) liftPx else 0f)
                        .rotationY(if (hasFocus && tiltOn) 4f else 0f)
                        .rotationX(if (hasFocus && tiltOn) -3f else 0f)
                        .setInterpolator(overshoot)
                        .setDuration(155).start()
                    sheen.animate().alpha(if (hasFocus && tiltOn) 0.72f else 0f).setDuration(140).start()
                    halo.animate().alpha(if (hasFocus) 1f else 0f).setDuration(120).start()
                }
            }
            wrap.setOnClickListener { v ->
                playUiSound()
                v.animate().cancel()
                if (reducedMotion()) {
                    launchAppWithChecks(pkg, label)
                } else {
                    v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(65).withEndAction {
                        v.animate().scaleX(1.24f).scaleY(1.24f).setDuration(80).start()
                        launchAppWithChecks(pkg, label)
                    }.start()
                }
            }
            wrap.setOnLongClickListener { showAppManagerModal(pkg, label); true }
            dockContainer.addView(wrap)
        }

        // Subtle glass divider
        dockContainer.addView(View(this).apply {
            setBackgroundColor(Color.argb(60, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(u(1).coerceAtLeast(1), (size * 0.60f).toInt()).apply {
                marginStart = GlassUi.u(this@MainActivity, gapU + 3f)
                marginEnd = GlassUi.u(this@MainActivity, gapU + 3f)
            }
        })

        // Crisp vector Apps Grid drawer trigger (pre-allocated focus drawables, zero GC churn!)
        val drawerIdleBg = GlassUi.solidRounded(this@MainActivity, Color.argb(58, 56, 189, 248), innerRadU, Color.argb(145, 56, 189, 248))
        val drawerFocusBg = GlassUi.solidRounded(this@MainActivity, Color.WHITE, innerRadU)
        val darkTint = Color.parseColor("#111318")
        val drawerBtn = FrameLayout(this).apply {
            contentDescription = "Open App Drawer"
            background = drawerIdleBg
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = GlassUi.u(this@MainActivity, gapU * 0.6f)
            }
            val gridIcon = GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_apps_grid, Color.WHITE, (iconU * 0.44f).toInt().coerceIn(15, 26)).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            }
            addView(gridIcon)
            setOnClickListener {
                playUiSound()
                openedDrawerFromTopBar = false
                setAppDrawerOpen(true)
            }
            setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) showDockTooltip("All Apps") else scheduleHideDockTooltip()
                v.translationZ = if (hasFocus) zFocused else 0f
                v.animate().cancel()
                if (reducedMotion()) {
                    v.scaleX = if (hasFocus) 1.10f else 1f
                    v.scaleY = if (hasFocus) 1.10f else 1f
                    v.translationY = 0f
                } else {
                    v.animate().scaleX(if (hasFocus) 1.22f else 1f).scaleY(if (hasFocus) 1.22f else 1f)
                        .translationY(if (hasFocus) liftPx else 0f).setDuration(145).start()
                }
                v.background = if (hasFocus) drawerFocusBg else drawerIdleBg
                gridIcon.drawable?.mutate()?.setTint(if (hasFocus) darkTint else Color.WHITE)
            }
        }
        dockDrawerButton = drawerBtn
        dockContainer.addView(drawerBtn)
    }

    private fun renderDrawerGrid() {
        drawerDirty = false
        drawerGrid.removeAllViews()
        firstDrawerCard = null
        drawerCardViews.clear()
        val apps = currentState.optJSONArray("apps") ?: return
        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val focusScale = style.optDouble("focus_scale", 1.12).toFloat().coerceIn(1.06f, 1.15f)
        val tiltOn = settings.optBoolean("card_tilt_sheen_enabled", true)
        val senior = settings.optBoolean("senior_high_contrast", false)
        gridColumns = settings.optInt("drawer_columns", 4).coerceIn(3, 6)
        drawerGrid.columnCount = gridColumns
        val cardScale = settings.optDouble("drawer_card_scale", 1.0).toFloat().coerceIn(0.75f, 1.25f)
        val uniformMode = settings.optString("drawer_card_style", "banner") == "uniform_tile"
        val showLabels = settings.optBoolean("show_app_labels", true)
        val cardRadius = scaledRadius(if (uniformMode) 18f else 15f)
        val cardBannerBg = GlassUi.solidRounded(this@MainActivity, Color.parseColor("#0F172A"), cardRadius)
        // Compute balanced height automatically across 3..6 columns & card scale
        val baseH = when (gridColumns) {
            3 -> 124f
            4 -> 109f
            5 -> 92f
            else -> 80f
        }
        val cardHeight = u((if (senior) baseH * 1.12f else baseH) * cardScale)
        val uniformIconSize = u((if (gridColumns >= 5) 42f else 52f) * cardScale).coerceIn(u(30), u(68))
        val cellMarginH = u(if (gridColumns >= 5) 9 else 12)
        val cellMarginV = u(if (gridColumns >= 5) 11 else 14)
        val titleIdleColor = Color.parseColor("#DCE6F5")
        val zFocused = u(20).toFloat()
        val overshoot = OvershootInterpolator(1.12f)
        val tileGlassAlpha = (glassOpacity() * 0.85f).coerceIn(0.24f, 0.72f)

        for (i in 0 until apps.length()) {
            val app = apps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val locked = app.optBoolean("locked", false)
            val dom = synchronized(colorCache) { colorCache[pkg] } ?: GlassUi.parseColorSafe(app.optString("accent_hex", "#38BDF8"))
            val banner = if (uniformMode) null else synchronized(bannerCache) { bannerCache[pkg] }

            val wrap = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            disableClipping(wrap)

            val card = FrameLayout(this).apply {
                isFocusable = true
                isClickable = true
                contentDescription = label
            }
            if (i == 0) firstDrawerCard = card

            val innerBody = FrameLayout(this).apply {
                background = if (uniformMode) {
                    GlassUi.glassPanel(
                        this@MainActivity,
                        tileGlassAlpha,
                        0.22f,
                        cardRadius,
                        String.format("#%06X", 0xFFFFFF and GlassUi.darken(dom, 0.28f))
                    )
                } else if (banner == null) {
                    GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(GlassUi.darken(dom, 0.96f), GlassUi.darken(dom, 0.34f))
                    ).apply { cornerRadius = u(cardRadius).toFloat() }
                } else {
                    cardBannerBg
                }
            }
            GlassUi.roundedOutline(this, innerBody, cardRadius)

            if (banner != null) {
                val bv = ImageView(this).apply {
                    setImageDrawable(banner)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                innerBody.addView(bv, FrameLayout.LayoutParams(-1, -1))
            } else {
                val realIcon = synchronized(iconCache) { iconCache[pkg] }
                if (realIcon != null) {
                    val iconHolder = FrameLayout(this)
                    GlassUi.roundedOutline(this, iconHolder, if (uniformMode) 13f else 12f)
                    val iv = ImageView(this).apply {
                        setImageDrawable(realIcon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                    }
                    iconHolder.addView(iv, FrameLayout.LayoutParams(-1, -1))
                    val sz = if (uniformMode) uniformIconSize else u(54)
                    innerBody.addView(iconHolder, FrameLayout.LayoutParams(sz, sz, Gravity.CENTER))
                } else {
                    val glyph = if (label.contains("Setting", true)) R.drawable.ic_settings else R.drawable.ic_tv
                    innerBody.addView(GlassUi.tintedIcon(this, glyph, Color.WHITE, 36).apply {
                        (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                    })
                }
            }

            if (locked) {
                val lockBadge = FrameLayout(this).apply {
                    background = GlassUi.solidRounded(this@MainActivity, Color.argb(185, 5, 8, 17), 9f)
                    addView(GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_lock, Color.WHITE, 12).apply {
                        (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                    })
                }
                innerBody.addView(lockBadge, FrameLayout.LayoutParams(u(22), u(22), Gravity.TOP or Gravity.END).apply {
                    topMargin = u(7); marginEnd = u(7)
                })
            }

            val sheen = View(this).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(Color.parseColor("#55FFFFFF"), Color.TRANSPARENT)
                )
                alpha = 0f
            }
            innerBody.addView(sheen, FrameLayout.LayoutParams(-1, -1))

            val halo = View(this).apply {
                background = GlassUi.focusHalo(this@MainActivity, cardRadius, Color.WHITE, 2.8f)
                alpha = 0f
            }

            card.addView(innerBody, FrameLayout.LayoutParams(-1, -1))
            card.addView(halo, FrameLayout.LayoutParams(-1, -1))

            val title = TextView(this).apply {
                text = label
                textSize = sp(if (senior) 14f else if (gridColumns >= 5) 11f else 12.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                typeface = uiFontBold
                setTextColor(titleIdleColor)
                gravity = Gravity.CENTER
                alpha = 0.80f
                visibility = if (showLabels) View.VISIBLE else View.GONE
                setPadding(0, u(7), 0, 0)
            }

            card.setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) {
                    lastDrawerFocusIdx = i
                    updateAmbientGlowColor(dom)
                }
                wrap.translationZ = if (hasFocus) zFocused else 0f
                v.translationZ = if (hasFocus) zFocused else 0f
                val rm = reducedMotion()
                v.animate().cancel()
                sheen.animate().cancel()
                halo.animate().cancel()
                if (rm) {
                    v.scaleX = if (hasFocus) 1.05f else 1f
                    v.scaleY = if (hasFocus) 1.05f else 1f
                    v.rotationX = 0f; v.rotationY = 0f
                    sheen.alpha = 0f
                    halo.alpha = if (hasFocus) 1f else 0f
                } else {
                    v.animate()
                        .scaleX(if (hasFocus) focusScale else 1f)
                        .scaleY(if (hasFocus) focusScale else 1f)
                        .rotationY(if (hasFocus && tiltOn) 4f else 0f)
                        .rotationX(if (hasFocus && tiltOn) -2.5f else 0f)
                        .setInterpolator(overshoot)
                        .setDuration(150).start()
                    sheen.animate().alpha(if (hasFocus && tiltOn) 0.72f else 0f).setDuration(140).start()
                    halo.animate().alpha(if (hasFocus) 1f else 0f).setDuration(115).start()
                }
                title.alpha = if (hasFocus) 1f else 0.80f
                title.setTextColor(if (hasFocus) Color.WHITE else titleIdleColor)
            }
            card.setOnClickListener { v ->
                lastDrawerFocusIdx = i
                playUiSound()
                v.animate().cancel()
                if (reducedMotion()) {
                    launchAppWithChecks(pkg, label)
                } else {
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(65).withEndAction {
                        v.animate().scaleX(focusScale).scaleY(focusScale).setDuration(80).start()
                        launchAppWithChecks(pkg, label)
                    }.start()
                }
            }
            card.setOnLongClickListener { showAppManagerModal(pkg, label); true }

            wrap.addView(card, LinearLayout.LayoutParams(-1, cardHeight))
            wrap.addView(title, LinearLayout.LayoutParams(-1, -2))

            if (currentState.optBoolean("app_drawer_open", false) && !reducedMotion() && i < 12) {
                wrap.alpha = 0f
                wrap.translationY = u(8).toFloat()
                wrap.animate().alpha(1f).translationY(0f)
                    .setStartDelay((i * 14L).coerceAtMost(160L))
                    .setDuration(170).start()
            }

            val lp = GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(i % gridColumns, 1f)
                rowSpec = GridLayout.spec(i / gridColumns)
                setMargins(cellMarginH, cellMarginV, cellMarginH, cellMarginV)
            }
            drawerCardViews[i] = card
            drawerGrid.addView(wrap, lp)
        }
    }

    /** Compact tvOS 26 Liquid Glass Control Center sheet — 3-column grid, inline media & dual sliders fit 1080p with zero scroll. */
    private fun renderControlCenter(preserveFocus: Boolean = false) {
        controlCenterPanel.removeAllViews()
        firstCcFocusView = null
        ccTileViews.clear()
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val accent = accentColor()
        val theme = currentState.optJSONObject("theme_style")?.optString("name", "Glass") ?: "Glass"
        val profileName = currentState.optString("active_profile_name", "Family")
        val use24 = settings.optBoolean("use_24h_clock", false)
        val clockStr = SimpleDateFormat(if (use24) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date())
        val clockStyle = settings.optString("clock_style", "mond").replace("_", " ").replaceFirstChar { it.uppercase(Locale.getDefault()) }
        val sleepRem = currentState.optLong("sleep_timer_seconds_remaining", 0L)
        val sleepLabel = if (sleepRem > 0) "${(sleepRem + 59) / 60}m" else "Off"
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val usedPct = if (mi.totalMem > 0) (((mi.totalMem - mi.availMem) * 100) / mi.totalMem).toInt() else 0
        val cardRadius = scaledRadius(16f)

        // 1. Compact Header (Profile + Clock left, Switch + Close right)
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(u(2), 0, u(2), u(5))
        }
        val avatar = FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(64, Color.red(accent), Color.green(accent), Color.blue(accent)), 13f, accent, 1.2f)
            layoutParams = LinearLayout.LayoutParams(u(26), u(26))
            addView(GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_user, Color.WHITE, 13).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
        }
        val hdrText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(8), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        hdrText.addView(TextView(this).apply {
            text = profileName; textSize = sp(13f); typeface = uiFontBold; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        hdrText.addView(TextView(this).apply {
            text = clockStr; textSize = sp(9.5f); fontFeatureSettings = "tnum"; typeface = uiFont; setTextColor(Color.parseColor("#94A3B8"))
        })
        val switchProfBtn = createCircleIconBtn(R.drawable.ic_sync, "Switch Profile", sizeU = 25) {
            toggleControlCenter(); showProfileOverlay()
        }
        val closeBtn = createCircleIconBtn(R.drawable.ic_close, "Close", sizeU = 25) { toggleControlCenter() }
        hdr.addView(avatar)
        hdr.addView(hdrText)
        hdr.addView(switchProfBtn, LinearLayout.LayoutParams(u(25), u(25)).apply { marginEnd = u(5) })
        hdr.addView(closeBtn, LinearLayout.LayoutParams(u(25), u(25)))
        controlCenterPanel.addView(hdr)

        // 2. Single-row Inline Now Playing Bar (Art + Title left, Transport right)
        val hasMedia = NowPlayingState.title.isNotBlank()
        val mediaCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.22f, 0.20f, cardRadius, "#181A20")
            setPadding(u(8), u(5), u(8), u(5))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(6) }
        }
        val mediaInfo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true; isClickable = true
            background = GlassUi.solidRounded(this@MainActivity, Color.TRANSPARENT, 10f)
            setPadding(u(3), u(2), u(6), u(2))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener {
                playUiSound()
                if (hasMedia) openNowPlayingApp()
                else GlassUi.openSystemAction(this@MainActivity, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.argb(48, 255, 255, 255), 10f, Color.WHITE, 1.4f)
                else GlassUi.solidRounded(this@MainActivity, Color.TRANSPARENT, 10f)
            }
        }
        val artBox = FrameLayout(this).apply {
            background = GlassUi.solidRounded(
                this@MainActivity,
                if (hasMedia) Color.argb(72, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.argb(36, 255, 255, 255),
                9f
            )
            layoutParams = LinearLayout.LayoutParams(u(28), u(28))
            addView(GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_play, Color.WHITE, 13).apply {
                (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
            })
        }
        val mediaMeta = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(8), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        mediaMeta.addView(TextView(this).apply {
            text = if (hasMedia) NowPlayingState.title else "Not Playing"
            textSize = sp(11.5f); typeface = uiFontBold; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        mediaMeta.addView(TextView(this).apply {
            text = if (hasMedia) NowPlayingState.artist.ifBlank { "Now Playing" } else "Tap for media access"
            textSize = sp(9.5f); typeface = uiFont; setTextColor(Color.parseColor("#94A3B8"))
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        mediaInfo.addView(artBox)
        mediaInfo.addView(mediaMeta)
        mediaCard.addView(mediaInfo)

        val playPauseRes = if (NowPlayingState.isPlaying) R.drawable.ic_pause else R.drawable.ic_play
        mediaCard.addView(createCircleIconBtn(R.drawable.ic_prev, "Previous", sizeU = 25) {
            NowPlayingState.dispatchControl(this, NowPlayingState.prevIntent, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }, LinearLayout.LayoutParams(u(25), u(25)).apply { marginEnd = u(4) })
        mediaCard.addView(createCircleIconBtn(playPauseRes, "Play or Pause", sizeU = 27) {
            NowPlayingState.dispatchControl(this, NowPlayingState.playPauseIntent, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            renderControlCenter(preserveFocus = true)
        }, LinearLayout.LayoutParams(u(27), u(27)).apply { marginEnd = u(4) })
        mediaCard.addView(createCircleIconBtn(R.drawable.ic_next, "Next", sizeU = 25) {
            NowPlayingState.dispatchControl(this, NowPlayingState.nextIntent, KeyEvent.KEYCODE_MEDIA_NEXT)
        }, LinearLayout.LayoutParams(u(25), u(25)))
        controlCenterPanel.addView(mediaCard)

        // 3. 3-Column x 3-Row Compact Quick Control Tile Grid (9 tiles fit effortlessly!)
        val tileGrid = GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
        val firstTile = addCcTile(tileGrid, 0, R.drawable.ic_wifi, "Wi-Fi", if (isNetworkConnected()) "Online" else "Offline", isNetworkConnected()) {
            GlassUi.openSystemAction(this, Settings.ACTION_WIFI_SETTINGS)
        }
        firstCcFocusView = firstTile
        val nightOn = settings.optBoolean("night_mode_enabled", false)
        addCcTile(tileGrid, 1, R.drawable.ic_moon, "Night Tint", if (nightOn) "On" else "Off", nightOn) {
            toggleSetting("night_mode_enabled")
            if (!nightOn) fireHomeAssistantWebhook("movie_night")
        }
        addCcTile(tileGrid, 2, R.drawable.ic_palette, "Theme", theme, true) {
            NativeBridge.nativeCycleTheme(nativeHandle); saveConfigToDisk(); refreshStateFromRust()
        }
        addCcTile(tileGrid, 3, R.drawable.ic_clock, "Clock", clockStyle, false) {
            NativeBridge.nativeCycleClockStyle(nativeHandle); saveConfigToDisk(); refreshStateFromRust()
        }
        addCcTile(tileGrid, 4, R.drawable.ic_timer, "Sleep", sleepLabel, sleepRem > 0) {
            NativeBridge.nativeCycleSleepTimer(nativeHandle); refreshStateFromRust()
        }
        addCcMemoryTile(tileGrid, 5, usedPct) {
            val before = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
            try {
                packageManager.getInstalledApplications(0).forEach { appInfo ->
                    if (appInfo.packageName != packageName && appInfo.packageName != NowPlayingState.packageName) {
                        am.killBackgroundProcesses(appInfo.packageName)
                    }
                }
            } catch (_: Exception) {}
            System.gc()
            val after = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.availMem
            val freedMb = ((after - before) / (1024 * 1024)).coerceAtLeast(0L)
            Toast.makeText(this, if (freedMb > 0) "Freed ~${freedMb} MB RAM" else "Memory optimized", Toast.LENGTH_SHORT).show()
            renderControlCenter(preserveFocus = true)
        }
        addCcTile(tileGrid, 6, R.drawable.ic_hdmi, "Inputs", "HDMI", false) {
            toggleControlCenter(); showHdmiInputsModal()
        }
        val notifOn = settings.optBoolean("notifications_in_cc", true)
        val alertCount = NotificationInboxState.items.size
        addCcTile(
            tileGrid, 7, R.drawable.ic_bell, "Alerts",
            if (!notifOn) "Off" else if (alertCount == 0) "Clear" else "$alertCount New",
            notifOn && alertCount > 0
        ) {
            toggleControlCenter(); showNotificationInboxModal()
        }
        addCcTile(tileGrid, 8, R.drawable.ic_qr, "Remote", if (settings.optBoolean("qr_remote_enabled", false)) "On" else "QR", settings.optBoolean("qr_remote_enabled", false)) {
            toggleControlCenter(); showQrRemoteModal()
        }
        controlCenterPanel.addView(tileGrid)

        // 4. Side-by-Side Dual Sliders Row (Night Dimmer | Dock Size — BOTH always visible!)
        val sliderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = u(6) }
        }

        var dimLevel = settings.optDouble("night_dim_level", 0.30).toFloat().coerceIn(0f, 0.75f)
        val sliderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.16f, 0.22f, cardRadius, "#FFFFFF")
            setPadding(u(10), u(6), u(10), u(7))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = u(4) }
        }
        val sliderHdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val sunIcon = GlassUi.tintedIcon(this, R.drawable.ic_sun, Color.WHITE, 12)
        val sliderLbl = TextView(this).apply {
            text = "Night"; textSize = sp(10.5f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(u(5), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val sliderPct = TextView(this).apply {
            text = "${(dimLevel * 100).toInt()}%"; textSize = sp(10.5f); fontFeatureSettings = "tnum"
            typeface = uiFontBold; setTextColor(accent)
        }
        sliderHdr.addView(sunIcon); sliderHdr.addView(sliderLbl); sliderHdr.addView(sliderPct)
        val trackFrame = FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(56, 255, 255, 255), 4f)
            layoutParams = LinearLayout.LayoutParams(-1, u(5)).apply { topMargin = u(5) }
        }
        val fillBar = View(this).apply {
            background = GlassUi.solidRounded(this@MainActivity, accent, 4f)
        }
        trackFrame.addView(fillBar, FrameLayout.LayoutParams(0, -1))
        sliderCard.addView(sliderHdr)
        sliderCard.addView(trackFrame)

        fun updateSliderVisual(applyToScreen: Boolean = false) {
            val pct = (dimLevel / 0.75f).coerceIn(0f, 1f)
            sliderPct.text = "${(dimLevel * 100).toInt()}%"
            trackFrame.post {
                val lp = fillBar.layoutParams
                lp.width = (trackFrame.width * pct).toInt()
                fillBar.layoutParams = lp
            }
            if (applyToScreen) nightOverlay.alpha = (dimLevel * 0.44f).coerceIn(0f, 0.42f)
        }
        updateSliderVisual(applyToScreen = false)

        fun stepDim(delta: Float) {
            dimLevel = (dimLevel + delta).coerceIn(0f, 0.75f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetNightDim(nativeHandle, dimLevel)
                saveConfigToDisk()
            }
            updateSliderVisual(applyToScreen = true)
        }
        sliderCard.setOnClickListener { stepDim(if (dimLevel >= 0.70f) -0.75f else 0.15f) }
        sliderCard.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { stepDim(0.05f); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { stepDim(-0.05f); true }
                    else -> false
                }
            } else false
        }
        sliderCard.setOnFocusChangeListener { v, hasFocus ->
            v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, cardRadius)
            else GlassUi.glassPanel(this@MainActivity, 0.16f, 0.22f, cardRadius, "#FFFFFF")
            val fg = if (hasFocus) Color.parseColor("#111318") else Color.WHITE
            sliderLbl.setTextColor(fg)
            sliderPct.setTextColor(if (hasFocus) Color.parseColor("#111318") else accent)
            sunIcon.drawable?.mutate()?.setTint(fg)
        }
        sliderRow.addView(sliderCard)

        var dockScale = settings.optDouble("dock_scale", 0.82).toFloat().coerceIn(0.65f, 1.25f)
        val dockSliderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GlassUi.glassPanel(this@MainActivity, 0.16f, 0.22f, cardRadius, "#FFFFFF")
            setPadding(u(10), u(6), u(10), u(7))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = u(4) }
        }
        val dockSliderHdr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val dockIcon = GlassUi.tintedIcon(this, R.drawable.ic_home, Color.WHITE, 12)
        val dockLbl = TextView(this).apply {
            text = "Dock"; textSize = sp(10.5f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(u(5), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val dockPct = TextView(this).apply {
            text = "${(dockScale * 100).toInt()}%"; textSize = sp(10.5f); fontFeatureSettings = "tnum"
            typeface = uiFontBold; setTextColor(accent)
        }
        dockSliderHdr.addView(dockIcon); dockSliderHdr.addView(dockLbl); dockSliderHdr.addView(dockPct)
        val dockTrack = FrameLayout(this).apply {
            background = GlassUi.solidRounded(this@MainActivity, Color.argb(56, 255, 255, 255), 4f)
            layoutParams = LinearLayout.LayoutParams(-1, u(5)).apply { topMargin = u(5) }
        }
        val dockFill = View(this).apply {
            background = GlassUi.solidRounded(this@MainActivity, accent, 4f)
        }
        dockTrack.addView(dockFill, FrameLayout.LayoutParams(0, -1))
        dockSliderCard.addView(dockSliderHdr)
        dockSliderCard.addView(dockTrack)

        fun updateDockSliderVisual() {
            val pct = ((dockScale - 0.65f) / 0.60f).coerceIn(0f, 1f)
            dockPct.text = "${(dockScale * 100).toInt()}%"
            dockTrack.post {
                val lp = dockFill.layoutParams
                lp.width = (dockTrack.width * pct).toInt()
                dockFill.layoutParams = lp
            }
        }
        updateDockSliderVisual()

        fun stepDockScale(delta: Float) {
            dockScale = (dockScale + delta).coerceIn(0.65f, 1.25f)
            if (nativeHandle != 0L) {
                NativeBridge.nativeSetDockScale(nativeHandle, dockScale)
                currentState.optJSONObject("settings")?.put("dock_scale", dockScale.toDouble())
                saveConfigToDisk()
            }
            dockDirty = true
            updateDockSliderVisual()
            uiHandler.removeCallbacks(dockRebuildRunnable)
            uiHandler.postDelayed(dockRebuildRunnable, 90L)
        }
        dockSliderCard.setOnClickListener { stepDockScale(if (dockScale >= 1.20f) -0.55f else 0.10f) }
        dockSliderCard.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN) {
                when (keyCode) {
                    KeyEvent.KEYCODE_DPAD_RIGHT -> { stepDockScale(0.05f); true }
                    KeyEvent.KEYCODE_DPAD_LEFT -> { stepDockScale(-0.05f); true }
                    else -> false
                }
            } else false
        }
        dockSliderCard.setOnFocusChangeListener { v, hasFocus ->
            v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, cardRadius)
            else GlassUi.glassPanel(this@MainActivity, 0.16f, 0.22f, cardRadius, "#FFFFFF")
            val fg = if (hasFocus) Color.parseColor("#111318") else Color.WHITE
            dockLbl.setTextColor(fg)
            dockPct.setTextColor(if (hasFocus) Color.parseColor("#111318") else accent)
            dockIcon.drawable?.mutate()?.setTint(fg)
        }
        sliderRow.addView(dockSliderCard)
        controlCenterPanel.addView(sliderRow)

        controlCenterPanel.addView(View(this).apply {
            setBackgroundColor(Color.argb(38, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(-1, u(1).coerceAtLeast(1)).apply { topMargin = u(6); bottomMargin = u(5) }
        })

        // 5. 6-Icon Circular Quick Shortcuts Row (Bluetooth, Sound, IPTV, Gaming, Sync, Settings)
        val shortcuts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        shortcuts.addView(createCcShortcut(R.drawable.ic_bluetooth, "BT") { GlassUi.openSystemAction(this, Settings.ACTION_BLUETOOTH_SETTINGS) })
        shortcuts.addView(createCcShortcut(R.drawable.ic_volume, "Sound") { GlassUi.openSystemAction(this, Settings.ACTION_SOUND_SETTINGS) })
        shortcuts.addView(createCcShortcut(R.drawable.ic_tv, "IPTV") { toggleControlCenter(); showIptvModal() })
        shortcuts.addView(createCcShortcut(R.drawable.ic_gamepad, "Play") { toggleControlCenter(); showGamingHubModal() })
        shortcuts.addView(createCcShortcut(R.drawable.ic_sync, "Sync") { toggleControlCenter(); showP2pSyncModal() })
        shortcuts.addView(createCcShortcut(R.drawable.ic_settings, "Prefs") { toggleControlCenter(); openSettingsScreen() })
        controlCenterPanel.addView(shortcuts)

        val osBtn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = GlassUi.glassPanel(this@MainActivity, 0.26f, 0.36f, 12f, accentHexFromState())
            setPadding(u(10), u(6), u(10), u(6))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = u(6) }
            val ic = GlassUi.tintedIcon(this@MainActivity, R.drawable.ic_external, Color.WHITE, 13)
            val tx = TextView(this@MainActivity).apply {
                text = "Open Android TV Settings"; textSize = sp(11f); typeface = uiFontBold; setTextColor(Color.WHITE)
                setPadding(u(6), 0, 0, 0)
            }
            addView(ic); addView(tx)
            setOnClickListener { playUiSound(); GlassUi.openSystemAction(this@MainActivity, Settings.ACTION_SETTINGS) }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, 12f)
                else GlassUi.glassPanel(this@MainActivity, 0.26f, 0.36f, 12f, accentHexFromState())
                tx.setTextColor(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
                ic.drawable?.mutate()?.setTint(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
            }
        }
        controlCenterPanel.addView(osBtn)

        if (!preserveFocus && !reducedMotion()) {
            for (i in 0 until controlCenterPanel.childCount) {
                val child = controlCenterPanel.getChildAt(i)
                child.alpha = 0f
                child.translationY = u(6).toFloat()
                child.animate().alpha(1f).translationY(0f).setStartDelay((i * 18L).coerceAtMost(110L)).setDuration(165).start()
            }
        }
        if (preserveFocus) {
            val target = ccTileViews[lastFocusedCcIdx] ?: firstCcFocusView
            controlCenterPanel.post { target?.requestFocus() }
        }
    }

    private fun accentHexFromState(): String =
        currentState.optJSONObject("theme_style")?.optString("accent_hex", "#38BDF8") ?: "#38BDF8"

    /** Dedicated compact 3-column tvOS Memory tile featuring the live circular MemoryGaugeView ring. */
    private fun addCcMemoryTile(grid: GridLayout, idx: Int, usedPct: Int, onClick: () -> Unit): View {
        val accent = accentColor()
        val r = scaledRadius(15f)
        val idleBg = GlassUi.glassPanel(this@MainActivity, 0.16f, 0.20f, r, "#FFFFFF")
        val focusBg = GlassUi.solidRounded(this@MainActivity, Color.WHITE, r)
        val darkText = Color.parseColor("#111318")
        val darkSub = Color.parseColor("#334155")
        val lightSub = Color.parseColor("#94A3B8")
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = idleBg
            setPadding(u(5), u(5), u(5), u(5))
            isFocusable = true; isClickable = true
        }
        val gauge = MemoryGaugeView(this, usedPct, accent, darkTrack = false).apply {
            layoutParams = LinearLayout.LayoutParams(u(24), u(24))
        }
        val tView = TextView(this).apply {
            text = "Memory"; textSize = sp(10f); typeface = uiFontBold; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            setPadding(0, u(3), 0, 0)
        }
        val sView = TextView(this).apply {
            text = "Clean RAM"; textSize = sp(9f); typeface = uiFont; setTextColor(lightSub)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        }
        tile.addView(gauge); tile.addView(tView); tile.addView(sView)

        tile.setOnClickListener {
            lastFocusedCcIdx = idx
            playUiSound()
            onClick()
        }
        tile.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) lastFocusedCcIdx = idx
            if (!reducedMotion()) {
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.05f else 1f).scaleY(if (hasFocus) 1.05f else 1f).setDuration(110).start()
            }
            v.translationZ = if (hasFocus) u(8).toFloat() else 0f
            v.background = if (hasFocus) focusBg else idleBg
            tView.setTextColor(if (hasFocus) darkText else Color.WHITE)
            sView.setTextColor(if (hasFocus) darkSub else lightSub)
            gauge.update(usedPct, accent, onWhiteBackground = hasFocus)
        }
        val lp = GridLayout.LayoutParams().apply {
            width = 0
            columnSpec = GridLayout.spec(idx % 3, 1f)
            rowSpec = GridLayout.spec(idx / 3)
            setMargins(u(3), u(2), u(3), u(2))
        }
        grid.addView(tile, lp)
        ccTileViews[idx] = tile
        return tile
    }

    private fun addCcTile(grid: GridLayout, idx: Int, iconRes: Int, title: String, sub: String, active: Boolean, onClick: () -> Unit): View {
        val accent = accentColor()
        val r = scaledRadius(15f)
        val idleBg = GlassUi.glassPanel(this@MainActivity, if (active) 0.22f else 0.14f, if (active) 0.34f else 0.18f, r, if (active) accentHexFromState() else "#FFFFFF")
        val focusBg = GlassUi.solidRounded(this@MainActivity, Color.WHITE, r)
        val iconIdleBg = GlassUi.solidRounded(this@MainActivity, if (active) accent else Color.argb(46, 255, 255, 255), 12f)
        val iconFocusBg = GlassUi.solidRounded(this@MainActivity, accent, 12f)
        val darkText = Color.parseColor("#111318")
        val darkSub = Color.parseColor("#334155")
        val lightSub = Color.parseColor("#94A3B8")
        val darkIcon = Color.parseColor("#050811")
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = idleBg
            setPadding(u(5), u(5), u(5), u(5))
            isFocusable = true; isClickable = true
        }
        val iconCircle = FrameLayout(this).apply {
            background = iconIdleBg
            layoutParams = LinearLayout.LayoutParams(u(24), u(24))
        }
        val iv = GlassUi.tintedIcon(this, iconRes, if (active) darkIcon else Color.WHITE, 13).apply {
            (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
        }
        iconCircle.addView(iv)

        val tView = TextView(this).apply {
            text = title; textSize = sp(10f); typeface = uiFontBold; setTextColor(Color.WHITE)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            setPadding(0, u(3), 0, 0)
        }
        val sView = TextView(this).apply {
            text = sub; textSize = sp(9f); typeface = uiFont; setTextColor(lightSub)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        }
        tile.addView(iconCircle); tile.addView(tView); tile.addView(sView)

        tile.setOnClickListener {
            lastFocusedCcIdx = idx
            playUiSound()
            onClick()
        }
        tile.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus) lastFocusedCcIdx = idx
            if (!reducedMotion()) {
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.05f else 1f).scaleY(if (hasFocus) 1.05f else 1f).setDuration(110).start()
            }
            v.translationZ = if (hasFocus) u(8).toFloat() else 0f
            v.background = if (hasFocus) focusBg else idleBg
            tView.setTextColor(if (hasFocus) darkText else Color.WHITE)
            sView.setTextColor(if (hasFocus) darkSub else lightSub)
            iconCircle.background = if (hasFocus) iconFocusBg else iconIdleBg
            iv.drawable?.mutate()?.setTint(if (hasFocus || active) darkIcon else Color.WHITE)
        }

        val lp = GridLayout.LayoutParams().apply {
            width = 0
            columnSpec = GridLayout.spec(idx % 3, 1f)
            rowSpec = GridLayout.spec(idx / 3)
            setMargins(u(3), u(2), u(3), u(2))
        }
        grid.addView(tile, lp)
        ccTileViews[idx] = tile
        return tile
    }

    private fun createCcShortcut(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val circle = createCircleIconBtn(iconRes, label, sizeU = 28, onClick = onClick).apply {
            layoutParams = LinearLayout.LayoutParams(u(28), u(28))
        }
        val tx = TextView(this).apply {
            text = label; textSize = sp(9f); typeface = uiFont; setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, u(2), 0, 0); maxLines = 1
        }
        wrap.addView(circle); wrap.addView(tx)
        return wrap
    }

    // ---- Reusable Frosted Liquid Glass Modal System (Zero ugly stock AlertDialogs!) ----

    private fun showGlassModal(title: String, buildContent: (LinearLayout) -> Unit, initialFocus: View? = null) {
        if (modalBackdrop.visibility != View.VISIBLE) {
            preModalFocusView = currentFocus
        }
        modalPanel.removeAllViews()
        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, u(12))
        }
        hdr.addView(TextView(this).apply {
            text = title; textSize = sp(17f); typeface = uiFontBold; setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        hdr.addView(createCircleIconBtn(R.drawable.ic_close, "Close", sizeU = 28) { hideModal() }, LinearLayout.LayoutParams(u(28), u(28)))
        modalPanel.addView(hdr)

        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        buildContent(inner)
        modalPanel.addView(inner, LinearLayout.LayoutParams(-1, -2))

        modalBackdrop.animate().cancel()
        modalBackdrop.visibility = View.VISIBLE
        modalBackdrop.animate().alpha(1f).setDuration(if (reducedMotion()) 80 else 160).withLayer().start()
        refreshStateFromRust()
        modalPanel.post { (initialFocus ?: inner.getChildAt(0) ?: hdr.getChildAt(1))?.requestFocus() }
    }

    private fun hideModal() {
        val restore = preModalFocusView
        preModalFocusView = null
        modalBackdrop.animate().cancel()
        modalBackdrop.animate().alpha(0f).setDuration(if (reducedMotion()) 60 else 120).withLayer().withEndAction {
            modalBackdrop.visibility = View.GONE
            refreshStateFromRust()
            when {
                restore != null && restore.isAttachedToWindow && restore.isFocusable -> restore.post { restore.requestFocus() }
                currentState.optBoolean("app_drawer_open", false) -> drawerGrid.post {
                    (drawerCardViews[lastDrawerFocusIdx] ?: firstDrawerCard)?.requestFocus()
                }
                else -> dockContainer.post {
                    val idx = lastDockFocusIdx.coerceIn(0, (dockContainer.childCount - 1).coerceAtLeast(0))
                    dockContainer.getChildAt(idx)?.requestFocus()
                }
            }
        }.start()
    }

    private fun modalRow(label: String, iconRes: Int? = null, sub: String? = null, onClick: () -> Unit): LinearLayout {
        val idleBg = GlassUi.glassPanel(this@MainActivity, 0.22f, 0.22f, 13f, "#FFFFFF")
        val focusBg = GlassUi.solidRounded(this@MainActivity, Color.WHITE, 13f)
        val darkText = Color.parseColor("#111318")
        val darkSub = Color.parseColor("#334155")
        val lightSub = Color.parseColor("#94A3B8")
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = idleBg
            setPadding(u(13), u(10), u(13), u(10))
            isFocusable = true; isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(7) }
        }
        val iv = if (iconRes != null) GlassUi.tintedIcon(this, iconRes, Color.WHITE, 16).also { row.addView(it) } else null
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(if (iconRes != null) u(10) else 0, 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val tv = TextView(this).apply { text = label; textSize = sp(13f); typeface = uiFontBold; setTextColor(Color.WHITE) }
        col.addView(tv)
        val sv = if (!sub.isNullOrBlank()) TextView(this).apply { text = sub; textSize = sp(10f); typeface = uiFont; setTextColor(lightSub) }.also { col.addView(it) } else null
        row.addView(col)
        row.setOnClickListener { playUiSound(); onClick() }
        row.setOnFocusChangeListener { v, hasFocus ->
            v.background = if (hasFocus) focusBg else idleBg
            tv.setTextColor(if (hasFocus) darkText else Color.WHITE)
            sv?.setTextColor(if (hasFocus) darkSub else lightSub)
            iv?.drawable?.mutate()?.setTint(if (hasFocus) darkText else Color.WHITE)
        }
        return row
    }

    private fun glassInput(hintText: String, prefill: String = ""): EditText = EditText(this).apply {
        hint = hintText
        setText(prefill)
        setSingleLine()
        setTextColor(Color.WHITE)
        setHintTextColor(Color.parseColor("#64748B"))
        textSize = sp(13f)
        background = GlassUi.glassPanel(this@MainActivity, 0.16f, 0.28f, 12f, "#FFFFFF")
        setPadding(u(13), u(10), u(13), u(10))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(10) }
    }

    /** Full-screen Apple TV style "Who's Watching?" profile picker overlay. */
    private fun showProfileOverlay() {
        preProfileFocusView = currentFocus
        profileOverlay.removeAllViews()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        box.addView(TextView(this).apply {
            text = "Who's Watching?"; textSize = sp(28f); typeface = uiFontBold; setTextColor(Color.WHITE)
            setPadding(0, 0, 0, u(28))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        disableClipping(box, row)
        val activeId = currentState.optString("active_profile_id", "family")
        var activeView: View? = null

        listOf(
            Triple("family", "Family", "#38BDF8"),
            Triple("cinema", "Cinema Night", "#818CF8"),
            Triple("kids", "Kids (PIN)", "#34D399")
        ).forEach { (id, name, colorHex) ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(u(18), u(8), u(18), u(8))
                isFocusable = true; isClickable = true
            }
            if (id == activeId) activeView = col
            val fillCol = GlassUi.parseColorSafe(colorHex)
            val avatarIdleBg = GlassUi.solidRounded(
                this@MainActivity, fillCol, 44f,
                if (id == activeId) Color.WHITE else Color.TRANSPARENT, 3f
            )
            val avatarFocusBg = GlassUi.solidRounded(this@MainActivity, fillCol, 44f, Color.WHITE, 3f)
            val avatar = FrameLayout(this).apply {
                background = avatarIdleBg
                layoutParams = LinearLayout.LayoutParams(u(88), u(88))
                addView(GlassUi.tintedIcon(this@MainActivity, if (id == "kids") R.drawable.ic_shield else R.drawable.ic_user, Color.parseColor("#050811"), 38).apply {
                    (layoutParams as FrameLayout.LayoutParams).gravity = Gravity.CENTER
                })
            }
            col.addView(avatar)
            col.addView(TextView(this).apply {
                text = name; textSize = sp(13.5f); typeface = uiFontBold; setTextColor(Color.WHITE); setPadding(0, u(10), 0, 0)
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
                v.translationZ = if (hasFocus) u(12).toFloat() else 0f
                v.animate().cancel()
                v.animate().scaleX(if (hasFocus) 1.14f else 1f).scaleY(if (hasFocus) 1.14f else 1f).setDuration(140).start()
                avatar.background = if (hasFocus) avatarFocusBg else avatarIdleBg
            }
            row.addView(col)
        }
        box.addView(row)
        profileOverlay.addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        profileOverlay.visibility = View.VISIBLE
        profileOverlay.animate().alpha(1f).setDuration(if (reducedMotion()) 80 else 180).withLayer().start()
        refreshStateFromRust()
        profileOverlay.post { activeView?.requestFocus() }
    }

    private fun hideProfileOverlay() {
        val restore = preProfileFocusView
        preProfileFocusView = null
        profileOverlay.animate().cancel()
        profileOverlay.animate().alpha(0f).setDuration(if (reducedMotion()) 60 else 140).withLayer().withEndAction {
            profileOverlay.visibility = View.GONE
            refreshStateFromRust()
            restore?.post { if (restore.isAttachedToWindow && restore.isFocusable) restore.requestFocus() }
        }.start()
    }

    private fun showQrRemoteModal() {
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        if (!settings.optBoolean("qr_remote_enabled", false)) {
            NativeBridge.nativeToggleSetting(nativeHandle, "qr_remote_enabled")
            saveConfigToDisk(); refreshStateFromRust()
        }
        val token = if (nativeHandle != 0L) NativeBridge.nativeGetRemoteToken(nativeHandle) else ""
        val baseUrl = "http://${getLocalIp()}:8787"
        val pairedUrl = if (token.isNotEmpty()) "$baseUrl/?token=$token" else baseUrl
        val qrBmp = QrCodeUtil.generate(pairedUrl, 320)
        showGlassModal("QR Phone Web Remote", { inner ->
            inner.gravity = Gravity.CENTER_HORIZONTAL
            if (qrBmp != null) {
                val frame = FrameLayout(this).apply {
                    background = GlassUi.solidRounded(this@MainActivity, Color.WHITE, 16f)
                    setPadding(u(10), u(10), u(10), u(10))
                    addView(ImageView(this@MainActivity).apply { setImageBitmap(qrBmp) }, FrameLayout.LayoutParams(u(160), u(160)))
                }
                inner.addView(frame, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = u(12) })
            }
            inner.addView(TextView(this).apply {
                text = baseUrl; textSize = sp(14f); typeface = uiFontBold; setTextColor(accentColor())
                gravity = Gravity.CENTER
            })
            if (token.isNotEmpty()) {
                inner.addView(TextView(this).apply {
                    text = "Pairing Code: $token"
                    textSize = sp(12f); typeface = uiFontBold; setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER; setPadding(0, u(4), 0, 0)
                })
            }
            inner.addView(TextView(this).apply {
                text = "Scan on home Wi-Fi for D-pad, media, volume, widgets, wallpaper & font upload"
                textSize = sp(11f); setTextColor(Color.parseColor("#94A3B8")); gravity = Gravity.CENTER
                setPadding(0, u(6), 0, u(14))
            })
            inner.addView(modalRow("Done") { hideModal() })
        })
    }

    private fun showWatchNextModal() {
        val cached = cachedWatchNext
        if (cached.isNotEmpty()) {
            renderWatchNextModal(cached)
        }
        thread(isDaemon = true) {
            val items = WatchNextHelper.queryItems(this)
            cachedWatchNext = items
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (cached.isEmpty() || modalBackdrop.visibility == View.VISIBLE) {
                    renderWatchNextModal(items)
                }
            }
        }
    }

    private fun sanitizeExternalIntentUri(rawUri: String): Intent? {
        if (rawUri.isBlank()) return null
        return try {
            val parsed = Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME)
            // Block intent-redirection / component hijacking & URI permission grants from untrusted rows.
            parsed.component = null
            parsed.selector = null
            parsed.flags = parsed.flags and (
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                ).inv()
            val targetPkg = parsed.`package`
            if (targetPkg != null && targetPkg == packageName) return null
            val scheme = parsed.data?.scheme?.lowercase()
            if (scheme != null && scheme in setOf("file", "content", "javascript")) return null
            parsed.addCategory(Intent.CATEGORY_BROWSABLE)
            parsed.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            parsed
        } catch (_: Exception) {
            null
        }
    }

    private fun renderWatchNextModal(items: List<WatchNextItem>) {
        showGlassModal("Continue Watching", { inner ->
            if (items.isEmpty()) {
                inner.addView(TextView(this).apply {
                    text = "No Watch Next rows published yet by your streaming apps on this TV."
                    textSize = sp(12f); setTextColor(Color.parseColor("#CBD5E1")); setPadding(0, 0, 0, u(12))
                })
                inner.addView(modalRow("Close") { hideModal() })
            } else {
                items.forEach { item ->
                    val meta = mutableListOf<String>()
                    if (item.episodeBadge.isNotEmpty()) meta.add(item.episodeBadge)
                    if (item.progressPercent > 0) meta.add("${item.progressPercent}% watched")
                    if (item.description.isNotBlank()) meta.add(item.description)
                    val sub = meta.joinToString("  •  ").ifBlank { null }
                    inner.addView(modalRow(item.title, R.drawable.ic_play, sub) {
                        hideModal()
                        val safeIntent = sanitizeExternalIntentUri(item.intentUri)
                        if (safeIntent != null) {
                            try { startActivity(safeIntent) } catch (_: Exception) {}
                        }
                    })
                }
            }
        })
    }

    private fun readBoundedHttp(urlStr: String, maxBytes: Int, timeoutMs: Int = 4500, authToken: String? = null): String? {
        var conn: java.net.HttpURLConnection? = null
        return try {
            val u = URL(urlStr)
            val proto = u.protocol.lowercase()
            if (proto != "http" && proto != "https") return null
            conn = (u.openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                if (!authToken.isNullOrBlank()) setRequestProperty("X-Glass-Token", authToken.trim())
            }
            if (conn.responseCode !in 200..299) return null
            val buf = CharArray(8192)
            val sb = StringBuilder()
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                while (sb.length < maxBytes) {
                    val n = r.read(buf)
                    if (n <= 0) break
                    sb.append(buf, 0, n)
                }
            }
            sb.toString()
        } catch (_: Exception) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun isPrivateLanIpv4(raw: String): Boolean {
        val parts = raw.trim().split('.')
        if (parts.size != 4) return false
        val oct = parts.map { it.toIntOrNull() ?: return false }
        if (oct.any { it !in 0..255 }) return false
        return when {
            oct[0] == 127 -> true
            oct[0] == 10 -> true
            oct[0] == 192 && oct[1] == 168 -> true
            oct[0] == 172 && oct[1] in 16..31 -> true
            else -> false
        }
    }

    private fun showGamingHubModal() {
        val games = currentState.optJSONArray("gaming_apps") ?: JSONArray()
        showGlassModal("Gaming Hub", { inner ->
            if (games.length() == 0) {
                inner.addView(TextView(this).apply {
                    text = "No emulators or cloud gaming apps detected (RetroArch, Moonlight, Steam Link, GeForce NOW, Xbox)."
                    textSize = sp(12f); setTextColor(Color.parseColor("#CBD5E1")); setPadding(0, 0, 0, u(12))
                })
                inner.addView(modalRow("Close") { hideModal() })
            } else {
                for (i in 0 until games.length()) {
                    val app = games.getJSONObject(i)
                    val pkg = app.optString("package_name")
                    val label = app.optString("label")
                    inner.addView(modalRow(label, R.drawable.ic_gamepad) {
                        hideModal(); launchAppWithChecks(pkg, label)
                    })
                }
            }
        })
    }

    private fun showIptvModal() {
        val input = glassInput("Paste M3U playlist URL or text")
        showGlassModal("Live TV / IPTV (M3U)", { inner ->
            inner.addView(input)
            inner.addView(modalRow("Load Playlist", R.drawable.ic_tv) {
                val raw = input.text.toString().trim()
                if (raw.isEmpty()) return@modalRow
                thread(isDaemon = true) {
                    val lower = raw.lowercase()
                    val m3u = when {
                        lower.startsWith("http://") || lower.startsWith("https://") ->
                            readBoundedHttp(raw, maxBytes = 2 * 1024 * 1024, timeoutMs = 5000).orEmpty()
                        else -> raw.take(512 * 1024)
                    }
                    val json = if (nativeHandle != 0L && m3u.isNotBlank()) NativeBridge.nativeParseM3uJson(nativeHandle, m3u) else "[]"
                    runOnUiThread {
                        val chans = try { JSONArray(json) } catch (_: Exception) { JSONArray() }
                        if (chans.length() == 0) Toast.makeText(this, "No channels found", Toast.LENGTH_SHORT).show()
                        else showGlassModal("Channels (${chans.length()})", { chList ->
                            for (i in 0 until minOf(chans.length(), 40)) {
                                val ch = chans.getJSONObject(i)
                                chList.addView(modalRow(ch.optString("name"), R.drawable.ic_play, ch.optString("group")) {
                                    hideModal()
                                    val streamUrl = ch.optString("url").trim()
                                    val parsed = try { Uri.parse(streamUrl) } catch (_: Exception) { null }
                                    val scheme = parsed?.scheme?.lowercase()
                                    if (parsed == null || scheme !in setOf("http", "https", "rtsp", "rtmp")) {
                                        Toast.makeText(this, "Blocked unsupported stream URL", Toast.LENGTH_SHORT).show()
                                        return@modalRow
                                    }
                                    try {
                                        startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(parsed, "video/*") })
                                    } catch (_: Exception) {
                                        Toast.makeText(this, "Install VLC or a video player to play stream", Toast.LENGTH_LONG).show()
                                    }
                                })
                            }
                        })
                    }
                }
            })
        }, input)
    }

    private fun showP2pSyncModal() {
        val ipInput = glassInput("Other TV LAN IP (e.g. 192.168.1.50)")
        val tokInput = glassInput("Pairing code from other TV QR screen").apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = u(8) }
        }
        showGlassModal("Local P2P Sync", { inner ->
            inner.addView(ipInput)
            inner.addView(tokInput)
            inner.addView(modalRow("Pull Layout & Settings", R.drawable.ic_sync) {
                val ip = ipInput.text.toString().trim()
                val tok = tokInput.text.toString().trim()
                if (!isPrivateLanIpv4(ip)) {
                    Toast.makeText(this, "Enter a valid local LAN IPv4 address", Toast.LENGTH_SHORT).show()
                    return@modalRow
                }
                if (tok.isEmpty()) {
                    Toast.makeText(this, "Enter the pairing code shown on the other TV", Toast.LENGTH_SHORT).show()
                    return@modalRow
                }
                thread(isDaemon = true) {
                    val json = readBoundedHttp("http://$ip:8787/sync/export", maxBytes = 512 * 1024, timeoutMs = 4000, authToken = tok)
                    runOnUiThread {
                        if (json != null && nativeHandle != 0L && NativeBridge.nativeImportConfigJson(nativeHandle, json)) {
                            saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid()
                            hideModal()
                            Toast.makeText(this, "Synced from $ip", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "Sync failed — check IP, Wi-Fi & pairing code", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            })
        }, ipInput)
    }

    private fun appRuleFor(pkg: String): JSONObject =
        currentState.optJSONObject("app_rules")?.optJSONObject(pkg) ?: JSONObject()

    private fun showAppManagerModal(pkg: String, label: String) {
        val rule = appRuleFor(pkg)
        val autoNight = rule.optBoolean("auto_night_mode", false)
        val warnVpn = rule.optBoolean("warn_no_vpn", false)
        val dailyLimit = rule.optInt("daily_limit_minutes", 0)
        showGlassModal(label, { inner ->
            inner.addView(modalRow("Move Left on Dock", R.drawable.ic_arrow_left) {
                NativeBridge.nativeMoveDockApp(nativeHandle, pkg, -1)
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid(); hideModal()
            })
            inner.addView(modalRow("Move Right on Dock", R.drawable.ic_arrow_right) {
                NativeBridge.nativeMoveDockApp(nativeHandle, pkg, 1)
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid(); hideModal()
            })
            inner.addView(modalRow("Pin / Unpin to Dock", R.drawable.ic_home) {
                NativeBridge.nativeTogglePinApp(nativeHandle, pkg)
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid(); hideModal()
            })
            inner.addView(modalRow("Rename App Label", R.drawable.ic_edit) {
                hideModal(); showRenameAppModal(pkg, label)
            })
            inner.addView(modalRow("Auto Night Mode: ${if (autoNight) "ON" else "OFF"}", R.drawable.ic_moon, "Enable warm tint automatically when launching") {
                NativeBridge.nativeSetAppRule(nativeHandle, pkg, !autoNight, warnVpn, dailyLimit)
                saveConfigToDisk(); refreshStateFromRust(); showAppManagerModal(pkg, label)
            })
            inner.addView(modalRow("Warn if VPN Disconnected: ${if (warnVpn) "ON" else "OFF"}", R.drawable.ic_shield, "Prompt before opening without active VPN") {
                NativeBridge.nativeSetAppRule(nativeHandle, pkg, autoNight, !warnVpn, dailyLimit)
                saveConfigToDisk(); refreshStateFromRust(); showAppManagerModal(pkg, label)
            })
            inner.addView(modalRow("Hide App from Drawer", R.drawable.ic_close) {
                NativeBridge.nativeToggleHideApp(nativeHandle, pkg)
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid(); hideModal()
            })
            inner.addView(modalRow("Lock / Unlock with PIN", R.drawable.ic_lock) {
                NativeBridge.nativeToggleLockApp(nativeHandle, pkg)
                saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid(); hideModal()
            })
            inner.addView(modalRow("Android App Info", R.drawable.ic_settings) {
                hideModal()
                try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.parse("package:$pkg") }) } catch (_: Exception) {}
            })
        })
    }

    private fun showRenameAppModal(pkg: String, currentLabel: String) {
        val input = glassInput("Enter custom label (blank resets)…", currentLabel)
        showGlassModal("Rename App", { inner ->
            inner.addView(input)
            inner.addView(modalRow("Save Label", R.drawable.ic_check) {
                if (nativeHandle != 0L) {
                    NativeBridge.nativeSetAppLabel(nativeHandle, pkg, input.text.toString().trim())
                    saveConfigToDisk(); refreshStateFromRust(); renderDock(); renderDrawerGrid()
                }
                hideModal()
            })
        }, input)
    }

    private fun showHdmiInputsModal() {
        showGlassModal("HDMI & TV Inputs", { inner ->
            val tim = getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
            val inputs = try {
                tim?.tvInputList?.filter { it.isPassthroughInput }.orEmpty()
            } catch (_: Exception) {
                emptyList<TvInputInfo>()
            }
            if (inputs.isEmpty()) {
                inner.addView(TextView(this).apply {
                    text = "No HDMI or passthrough inputs reported on this device."
                    textSize = sp(12.5f); typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC"))
                    setPadding(u(4), u(6), u(4), u(10))
                })
                inner.addView(modalRow("Open Display Settings", R.drawable.ic_display) {
                    hideModal()
                    GlassUi.openSystemAction(this, Settings.ACTION_DISPLAY_SETTINGS)
                })
            } else {
                inputs.forEach { info ->
                    val name = info.loadLabel(this)?.toString().orEmpty().ifBlank { info.id }
                    val stateTxt = when (try { tim?.getInputState(info.id) } catch (_: Exception) { null }) {
                        TvInputManager.INPUT_STATE_CONNECTED -> "Connected"
                        TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> "Standby"
                        TvInputManager.INPUT_STATE_DISCONNECTED -> "No signal"
                        else -> "Input"
                    }
                    inner.addView(modalRow(name, R.drawable.ic_hdmi, stateTxt) {
                        hideModal()
                        try {
                            val uri = TvContract.buildChannelUriForPassthroughInput(info.id)
                            startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        } catch (_: Exception) {
                            Toast.makeText(this, "Cannot switch to $name", Toast.LENGTH_SHORT).show()
                        }
                    })
                }
            }
        })
    }

    private fun showNotificationInboxModal() {
        showGlassModal("Notification Inbox", { inner ->
            val alerts = NotificationInboxState.items.toList()
            if (alerts.isEmpty()) {
                inner.addView(TextView(this).apply {
                    text = "You're all caught up. Enable Notification Access in Settings to receive TV alerts here."
                    textSize = sp(12.5f); typeface = uiFont; setTextColor(Color.parseColor("#B8C7DC"))
                    setPadding(u(4), u(6), u(4), u(10))
                })
                inner.addView(modalRow("Notification Access Settings", R.drawable.ic_bell) {
                    hideModal()
                    GlassUi.openSystemAction(this, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                })
            } else {
                inner.addView(modalRow("Clear All (${alerts.size})", R.drawable.ic_close) {
                    NotificationInboxState.clearAll()
                    updateClockAndHud()
                    hideModal()
                })
                alerts.forEach { n ->
                    val subtitle = listOf(n.text, n.packageName.substringAfterLast('.'))
                        .filter { it.isNotBlank() }.joinToString(" • ")
                    inner.addView(modalRow(n.title, R.drawable.ic_bell, subtitle) {
                        val pi = n.contentIntent
                        NotificationInboxState.dismiss(n.key)
                        updateClockAndHud()
                        hideModal()
                        if (pi != null) {
                            try { pi.send() } catch (_: Exception) {}
                        }
                    })
                }
            }
        })
    }

    private fun openMediaDeepLink(platform: String, query: String) {
        val q = Uri.encode(query.trim())
        val uri = when (platform) {
            "youtube" -> Uri.parse("https://www.youtube.com/results?search_query=$q")
            "plex" -> Uri.parse("https://app.plex.tv/desktop#!/search?query=$q")
            "stremio" -> Uri.parse("stremio:///search?search=$q")
            "jellyfin" -> Uri.parse("jellyfin://search?query=$q")
            else -> Uri.parse("https://www.youtube.com/results?search_query=$q")
        }
        hideModal()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
        } catch (_: Exception) {
            Toast.makeText(this, "$platform is not installed for deep-links", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchVoiceSearch() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search Glass TvOs…")
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, VOICE_SEARCH_REQ)
        } catch (_: Exception) {
            Toast.makeText(this, "Voice search unavailable on this TV", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == VOICE_SEARCH_REQ && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) showSearchModal(spoken)
        }
    }

    private fun showSearchModal(prefill: String = "") {
        val input = glassInput("Search apps or movies (try 'jf')…", prefill).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = u(8) }
        }
        val micBtn = createCircleIconBtn(R.drawable.ic_mic, "Voice Search", sizeU = 38) {
            launchVoiceSearch()
        }
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(8) }
            addView(input)
            addView(micBtn, LinearLayout.LayoutParams(u(38), u(38)))
        }
        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u(8) }
        }
        listOf("YouTube" to "youtube", "Plex" to "plex", "Jellyfin" to "jellyfin", "Stremio" to "stremio").forEach { (label, key) ->
            val chip = TextView(this).apply {
                text = label; textSize = sp(11f); typeface = uiFontBold; setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GlassUi.glassPanel(this@MainActivity, 0.24f, 0.24f, 12f, "#FFFFFF")
                setPadding(u(10), u(6), u(10), u(6))
                isFocusable = true; isClickable = true
                setOnClickListener {
                    val q = input.text.toString().trim()
                    if (q.isEmpty()) Toast.makeText(this@MainActivity, "Type or speak a title first", Toast.LENGTH_SHORT).show()
                    else openMediaDeepLink(key, q)
                }
                setOnFocusChangeListener { v, hasFocus ->
                    v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, 12f)
                    else GlassUi.glassPanel(this@MainActivity, 0.24f, 0.24f, 12f, "#FFFFFF")
                    setTextColor(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
                }
            }
            chipsRow.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = u(5) })
        }
        val resultsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun updateResults(query: String) {
            resultsBox.removeAllViews()
            if (nativeHandle == 0L) return
            val results = JSONArray(NativeBridge.nativeSearchJson(nativeHandle, query))
            for (i in 0 until minOf(results.length(), 7)) {
                val app = results.getJSONObject(i)
                val pkg = app.optString("package_name")
                val label = app.optString("label")
                resultsBox.addView(modalRow(label, null) {
                    hideModal(); launchAppWithChecks(pkg, label)
                })
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { updateResults(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) {}
        })
        showGlassModal("Search", { inner ->
            inner.addView(inputRow)
            inner.addView(chipsRow)
            inner.addView(resultsBox)
            updateResults(prefill)
        }, input)
    }

    /** tvOS-style blurred 4-digit Liquid Glass PIN Keypad modal. */
    private fun showPinKeypadModal(title: String, onSuccess: () -> Unit) {
        val entered = StringBuilder()
        showGlassModal(title, { inner ->
            inner.gravity = Gravity.CENTER_HORIZONTAL
            val dots = TextView(this).apply {
                text = "○  ○  ○  ○"
                textSize = sp(22f); typeface = uiFontBold; setTextColor(Color.WHITE)
                gravity = Gravity.CENTER; setPadding(0, u(4), 0, u(14))
            }
            fun updateDots() {
                dots.text = (0 until 4).joinToString("  ") { if (it < entered.length) "●" else "○" }
            }
            inner.addView(dots)

            val pad = GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
            val keys = listOf("1","2","3","4","5","6","7","8","9","⌫","0","OK")
            keys.forEachIndexed { idx, key ->
                val btn = TextView(this).apply {
                    text = key; textSize = sp(16f); typeface = uiFontBold; setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = GlassUi.glassPanel(this@MainActivity, 0.24f, 0.26f, 14f, "#FFFFFF")
                    isFocusable = true; isClickable = true
                    setOnClickListener {
                        playUiSound()
                        when (key) {
                            "⌫" -> if (entered.isNotEmpty()) entered.deleteCharAt(entered.length - 1)
                            "OK" -> {
                                val now = System.currentTimeMillis()
                                if (now < pinLockedUntilMs) {
                                    val secs = ((pinLockedUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
                                    entered.clear()
                                    Toast.makeText(this@MainActivity, "Too many attempts — try again in ${secs}s", Toast.LENGTH_SHORT).show()
                                } else if (nativeHandle != 0L && NativeBridge.nativeVerifyPin(nativeHandle, entered.toString())) {
                                    pinFailedAttempts = 0
                                    pinLockedUntilMs = 0L
                                    hideModal(); onSuccess(); return@setOnClickListener
                                } else {
                                    entered.clear()
                                    pinFailedAttempts++
                                    if (pinFailedAttempts >= 5) {
                                        pinFailedAttempts = 0
                                        pinLockedUntilMs = now + 30_000L
                                        Toast.makeText(this@MainActivity, "Locked for 30s after 5 wrong PINs", Toast.LENGTH_LONG).show()
                                    } else {
                                        Toast.makeText(this@MainActivity, "Incorrect PIN (${5 - pinFailedAttempts} left)", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            else -> if (entered.length < 4) entered.append(key)
                        }
                        updateDots()
                    }
                    setOnFocusChangeListener { v, hasFocus ->
                        v.background = if (hasFocus) GlassUi.solidRounded(this@MainActivity, Color.WHITE, 14f)
                        else GlassUi.glassPanel(this@MainActivity, 0.24f, 0.26f, 14f, "#FFFFFF")
                        setTextColor(if (hasFocus) Color.parseColor("#111318") else Color.WHITE)
                    }
                }
                pad.addView(btn, GridLayout.LayoutParams().apply {
                    width = u(92); height = u(46)
                    columnSpec = GridLayout.spec(idx % 3)
                    rowSpec = GridLayout.spec(idx / 3)
                    setMargins(u(5), u(5), u(5), u(5))
                })
            }
            inner.addView(pad)
        })
    }

    private fun isAppLocked(pkg: String): Boolean {
        val apps = currentState.optJSONArray("apps") ?: return false
        for (i in 0 until apps.length()) {
            val a = apps.optJSONObject(i) ?: continue
            if (a.optString("package_name") == pkg) return a.optBoolean("locked", false)
        }
        return false
    }

    private fun isVpnActive(): Boolean = try {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    } catch (_: Exception) { false }

    private fun launchAppWithChecks(pkg: String, label: String) {
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val activeId = currentState.optString("active_profile_id", "family")
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val curfewHour = settings.optInt("kids_curfew_hour", 21).coerceIn(17, 23)
        val rule = appRuleFor(pkg)

        if (isAppLocked(pkg)) {
            showPinKeypadModal("Locked App — Enter PIN") { launchWithRules(pkg, label, rule) }
            return
        }
        if (activeId == "kids" && settings.optBoolean("kids_curfew_enabled", false) && (hour >= curfewHour || hour < 6)) {
            showPinKeypadModal("Bedtime Curfew ($curfewHour:00) — Enter PIN") { launchWithRules(pkg, label, rule) }
            return
        }
        if (activeId == "kids") {
            showPinKeypadModal("Kids Profile — Enter PIN") { launchWithRules(pkg, label, rule) }
            return
        }
        launchWithRules(pkg, label, rule)
    }

    private fun launchWithRules(pkg: String, label: String, rule: JSONObject) {
        if (rule.optBoolean("warn_no_vpn", false) && !isVpnActive()) {
            showGlassModal("VPN Not Connected", { inner ->
                inner.addView(TextView(this).apply {
                    text = "You enabled a VPN safety warning for $label."
                    textSize = sp(12.5f); typeface = uiFont; setTextColor(Color.parseColor("#D1D5DB"))
                    setPadding(u(2), 0, u(2), u(12))
                })
                inner.addView(modalRow("Open VPN / Network Settings", R.drawable.ic_shield) {
                    hideModal(); GlassUi.openSystemAction(this, Settings.ACTION_VPN_SETTINGS, Settings.ACTION_WIFI_SETTINGS)
                })
                inner.addView(modalRow("Launch Anyway", R.drawable.ic_play) {
                    hideModal(); applyAutoNightIfNeeded(rule); actuallyLaunchApp(pkg, label)
                })
            })
            return
        }
        applyAutoNightIfNeeded(rule)
        actuallyLaunchApp(pkg, label)
    }

    private fun applyAutoNightIfNeeded(rule: JSONObject) {
        if (rule.optBoolean("auto_night_mode", false) && nativeHandle != 0L) {
            val nightOn = (currentState.optJSONObject("settings") ?: JSONObject()).optBoolean("night_mode_enabled", false)
            if (!nightOn) {
                NativeBridge.nativeToggleSetting(nativeHandle, "night_mode_enabled")
                saveConfigToDisk()
                refreshStateFromRust()
            }
        }
    }

    private fun actuallyLaunchApp(pkg: String, label: String) {
        if (pkg == "demo.settings") { openSettingsScreen("system"); return }
        val intent = synchronized(launchIntents) { launchIntents[pkg] }
        if (intent != null) {
            try { startActivity(intent) } catch (_: Exception) {
                Toast.makeText(this, "Could not launch $label", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "App unavailable: $label", Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleSetting(key: String) {
        if (nativeHandle == 0L) return
        NativeBridge.nativeToggleSetting(nativeHandle, key)
        drawerDirty = true
        dockDirty = true
        saveConfigToDisk(); refreshStateFromRust()
    }

    private fun applyUploadedAssetsIfPresent(force: Boolean = false) {
        val settings = currentState.optJSONObject("settings") ?: JSONObject()
        val preset = settings.optString("wallpaper_preset", "obsidian_wave")
        val wp = File(filesDir, "custom_wallpaper.png")
        val useCustom = preset == "custom" && wp.exists()
        val mod = if (useCustom) wp.lastModified() else 0L
        if (force || preset != lastWallpaperPreset || (useCustom && mod != wpLastModMs)) {
            lastWallpaperPreset = preset
            if (useCustom) wpLastModMs = mod
            val resId = GlassUi.wallpaperResForPreset(preset)
            thread(isDaemon = true) {
                val bmp = if (useCustom) {
                    GlassUi.loadBitmapFileForScreen(this, wp) ?: GlassUi.loadWallpaperForScreen(this, resId)
                } else {
                    GlassUi.loadWallpaperForScreen(this, resId)
                }
                val blurred = if (useCustom) {
                    GlassUi.loadBlurredFile(wp, radius = 7) ?: GlassUi.loadBlurredResource(this, resId, radius = 7)
                } else {
                    GlassUi.loadBlurredResource(this, resId, radius = 7)
                }
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    if (bmp != null) wallpaperView.setImageBitmap(bmp)
                    if (blurred != null) blurredWallpaperView.setImageBitmap(blurred)
                }
            }
        }
        val fn = File(filesDir, "custom_uploaded.ttf")
        if (fn.exists()) {
            val fMod = fn.lastModified()
            if (force || fMod != fontLastModMs) {
                fontLastModMs = fMod
                try {
                    val tf = Typeface.createFromFile(fn)
                    uiFont = Typeface.create(tf, Typeface.NORMAL)
                    uiFontBold = Typeface.create(tf, Typeface.BOLD)
                } catch (_: Exception) {}
            }
        } else if (fontLastModMs != 0L) {
            fontLastModMs = 0L
            uiFont = loadAssetFont("fonts/custom.ttf", Typeface.NORMAL, "sans-serif")
            uiFontBold = loadAssetFont("fonts/custom.ttf", Typeface.BOLD, "sans-serif")
        }
    }

    private fun dispatchRemoteDpad(keyCode: Int) {
        try {
            dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {}
    }

    private fun adjustRemoteVolume(direction: Int) {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        } catch (_: Exception) {}
    }

    private fun handleRemoteCommand(cmd: String) {
        when {
            cmd == "wallpaper_updated" -> {
                if (nativeHandle != 0L) {
                    NativeBridge.nativeSetWallpaperPreset(nativeHandle, "custom")
                    saveConfigToDisk()
                    refreshStateFromRust()
                }
                applyUploadedAssetsIfPresent(force = true)
                Toast.makeText(this, "Wallpaper updated!", Toast.LENGTH_SHORT).show()
            }
            cmd == "font_updated" -> {
                applyUploadedAssetsIfPresent(force = true)
                drawerDirty = true
                dockDirty = true
                renderDock()
                if (currentState.optBoolean("app_drawer_open", false)) renderDrawerGrid()
                Toast.makeText(this, "Custom font updated!", Toast.LENGTH_SHORT).show()
            }
            cmd == "widgets_updated" -> {
                saveConfigToDisk()
                refreshStateFromRust()
                lastWidgetsKey = ""
                renderWidgetsStrip()
                Toast.makeText(this, "Widgets updated from phone!", Toast.LENGTH_SHORT).show()
            }
            cmd.startsWith("open_url:") -> {
                val raw = cmd.removePrefix("open_url:").trim()
                val parsed = try { Uri.parse(raw) } catch (_: Exception) { null }
                val scheme = parsed?.scheme?.lowercase()
                if (parsed != null && (scheme == "http" || scheme == "https") && !parsed.host.isNullOrBlank()) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, parsed).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } catch (_: Exception) {
                        Toast.makeText(this, "No app available to open link", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            cmd.startsWith("type:") -> showSearchModal(cmd.removePrefix("type:"))
            cmd == "up" -> dispatchRemoteDpad(KeyEvent.KEYCODE_DPAD_UP)
            cmd == "down" -> dispatchRemoteDpad(KeyEvent.KEYCODE_DPAD_DOWN)
            cmd == "left" -> dispatchRemoteDpad(KeyEvent.KEYCODE_DPAD_LEFT)
            cmd == "right" -> dispatchRemoteDpad(KeyEvent.KEYCODE_DPAD_RIGHT)
            cmd == "select" -> dispatchRemoteDpad(KeyEvent.KEYCODE_DPAD_CENTER)
            cmd == "drawer" -> toggleAppDrawer()
            cmd == "menu" -> toggleControlCenter()
            cmd == "settings" -> openSettingsScreen()
            cmd == "home" -> {
                if (modalBackdrop.visibility == View.VISIBLE) hideModal()
                if (profileOverlay.visibility == View.VISIBLE) hideProfileOverlay()
                if (currentState.optBoolean("control_center_open", false)) toggleControlCenter()
                if (currentState.optBoolean("app_drawer_open", false)) setAppDrawerOpen(false)
                dockContainer.post { dockContainer.getChildAt(lastDockFocusIdx.coerceIn(0, (dockContainer.childCount - 1).coerceAtLeast(0)))?.requestFocus() }
            }
            cmd == "back" -> {
                when {
                    modalBackdrop.visibility == View.VISIBLE -> hideModal()
                    profileOverlay.visibility == View.VISIBLE -> hideProfileOverlay()
                    currentState.optBoolean("control_center_open", false) -> toggleControlCenter()
                    currentState.optBoolean("app_drawer_open", false) -> setAppDrawerOpen(false)
                }
            }
            cmd == "vol_up" -> adjustRemoteVolume(AudioManager.ADJUST_RAISE)
            cmd == "vol_down" -> adjustRemoteVolume(AudioManager.ADJUST_LOWER)
            cmd == "mute" -> adjustRemoteVolume(AudioManager.ADJUST_TOGGLE_MUTE)
            cmd == "play_pause" -> NowPlayingState.dispatchControl(this, NowPlayingState.playPauseIntent, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            cmd == "next" -> NowPlayingState.dispatchControl(this, NowPlayingState.nextIntent, KeyEvent.KEYCODE_MEDIA_NEXT)
            cmd == "prev" -> NowPlayingState.dispatchControl(this, NowPlayingState.prevIntent, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        }
    }

    private fun getLocalIp(): String = try {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }?.hostAddress ?: "127.0.0.1"
    } catch (_: Exception) { "127.0.0.1" }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (nativeHandle != 0L) {
            when (keyCode) {
                KeyEvent.KEYCODE_MENU -> { toggleControlCenter(); return true }
                KeyEvent.KEYCODE_ALL_APPS -> { toggleAppDrawer(); return true }
                KeyEvent.KEYCODE_SEARCH -> { showSearchModal(); return true }
                KeyEvent.KEYCODE_SETTINGS -> { openSettingsScreen(); return true }
                KeyEvent.KEYCODE_BACK -> {
                    if (event?.repeatCount == 0) backPressDownAt = System.currentTimeMillis()
                    if (modalBackdrop.visibility == View.VISIBLE) { hideModal(); return true }
                    if (profileOverlay.visibility == View.VISIBLE) { hideProfileOverlay(); return true }
                    if (currentState.optBoolean("control_center_open", false)) { toggleControlCenter(); return true }
                    if (currentState.optBoolean("app_drawer_open", false)) { setAppDrawerOpen(false); return true }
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
