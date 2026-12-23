package dev.glasstvos.launcher

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var nativeHandle: Long = 0L
    private val uiHandler = Handler(Looper.getMainLooper())
    private val iconCache = mutableMapOf<String, Drawable>()
    private val launchIntents = mutableMapOf<String, Intent>()

    private lateinit var rootLayout: FrameLayout
    private lateinit var ambientGlow: View
    private lateinit var nightOverlay: View
    private lateinit var wallpaperView: ImageView
    private lateinit var clockView: TextView
    private lateinit var profilePill: TextView
    private lateinit var themeBadge: TextView
    private lateinit var heroTitle: TextView
    private lateinit var heroSubtitle: TextView
    private lateinit var heroIcon: ImageView
    private lateinit var heroCard: LinearLayout
    private lateinit var appGrid: GridLayout
    private lateinit var controlCenter: LinearLayout
    private lateinit var controlCenterScroll: ScrollView
    private lateinit var customFont: Typeface
    private lateinit var customFontBold: Typeface

    private val appCardViews = mutableListOf<LinearLayout>()
    private var currentState: JSONObject = JSONObject()
    private val gridColumns = 5

    private val accentPalette = listOf(
        "#38BDF8", "#818CF8", "#A78BFA", "#34D399", "#F472B6", "#FB923C", "#22D3EE"
    )

    private val clockAndTickRunnable = object : Runnable {
        override fun run() {
            clockView.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            if (nativeHandle != 0L) {
                val expired = NativeBridge.nativeTick(nativeHandle, 1L)
                if (expired) {
                    Toast.makeText(
                        this@MainActivity,
                        "Sleep timer finished — dimming screen",
                        Toast.LENGTH_LONG
                    ).show()
                    NativeBridge.nativeSetNightDim(nativeHandle, 0.72f)
                }
                refreshStateFromRust()
            }
            uiHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        customFont = loadCustomFont(Typeface.NORMAL)
        customFontBold = loadCustomFont(Typeface.BOLD)

        if (NativeBridge.isLoaded) {
            nativeHandle = NativeBridge.nativeCreate()
        }

        buildUi()
        loadInstalledAppsIntoRust()
        refreshStateFromRust()
        renderAppGrid()
        uiHandler.post(clockAndTickRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        uiHandler.removeCallbacks(clockAndTickRunnable)
        if (nativeHandle != 0L) {
            NativeBridge.nativeDestroy(nativeHandle)
            nativeHandle = 0L
        }
    }

    private fun loadCustomFont(style: Int): Typeface {
        return try {
            val tf = Typeface.createFromAsset(assets, "fonts/custom.ttf")
            Typeface.create(tf, style)
        } catch (_: Exception) {
            Typeface.create("sans-serif", style)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun glassDrawable(
        fillAlpha: Float,
        borderAlpha: Float,
        radiusDp: Float,
        tintHex: String = "#FFFFFF"
    ): GradientDrawable {
        val base = Color.parseColor(tintHex)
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
            setStroke(dp(1), border)
        }
    }

    private fun buildUi() {
        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#070A14"))
        }

        wallpaperView = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        rootLayout.addView(wallpaperView, FrameLayout.LayoutParams(-1, -1))

        ambientGlow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(420).toFloat()
                colors = intArrayOf(
                    Color.parseColor("#5538BDF8"),
                    Color.parseColor("#18818CF8"),
                    Color.TRANSPARENT
                )
            }
        }
        rootLayout.addView(
            ambientGlow,
            FrameLayout.LayoutParams(dp(760), dp(760), Gravity.TOP or Gravity.END).apply {
                topMargin = -dp(180)
                marginEnd = -dp(120)
            }
        )

        val mainColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(42), dp(26), dp(42), dp(26))
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        val brandText = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 20f
            typeface = customFontBold
            setTextColor(Color.parseColor("#F8FAFC"))
            setPadding(dp(12), 0, dp(10), 0)
        }
        themeBadge = TextView(this).apply {
            text = "GLASS"
            textSize = 10f
            letterSpacing = 0.14f
            typeface = customFontBold
            setTextColor(Color.parseColor("#38BDF8"))
            background = glassDrawable(0.14f, 0.30f, 12f, "#38BDF8")
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        brandRow.addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)))
        brandRow.addView(brandText)
        brandRow.addView(themeBadge)
        topBar.addView(brandRow, LinearLayout.LayoutParams(0, -2, 1f))

        profilePill = createTopPill("Family") { showProfileDialog() }
        val searchPill = createTopPill("Search") { showSearchDialog() }
        val controlPill = createTopPill("Control Center") {
            if (nativeHandle != 0L) {
                NativeBridge.nativeHandleKey(nativeHandle, "menu")
                refreshStateFromRust()
            }
        }
        clockView = TextView(this).apply {
            text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            textSize = 18f
            typeface = customFont
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(dp(14), 0, 0, 0)
        }

        topBar.addView(profilePill, pillParams())
        topBar.addView(searchPill, pillParams())
        topBar.addView(controlPill, pillParams())
        topBar.addView(clockView)
        mainColumn.addView(topBar, LinearLayout.LayoutParams(-1, -2))

        // Top Shelf Hero Card
        heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassDrawable(0.16f, 0.34f, 26f)
            setPadding(dp(28), dp(22), dp(28), dp(22))
        }
        val heroTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val heroKicker = TextView(this).apply {
            text = "TOP SHELF  •  READY TO LAUNCH"
            textSize = 11f
            letterSpacing = 0.18f
            typeface = customFontBold
            setTextColor(Color.parseColor("#38BDF8"))
        }
        heroTitle = TextView(this).apply {
            text = "Glass TvOs"
            textSize = 34f
            typeface = customFontBold
            setTextColor(Color.parseColor("#FFFFFF"))
            setPadding(0, dp(4), 0, dp(4))
        }
        heroSubtitle = TextView(this).apply {
            text = "Press OK to launch • Menu for Control Center • Rust core active"
            textSize = 14f
            typeface = customFont
            setTextColor(Color.parseColor("#C7D2E4"))
        }
        heroTextCol.addView(heroKicker)
        heroTextCol.addView(heroTitle)
        heroTextCol.addView(heroSubtitle)

        heroIcon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        heroCard.addView(heroTextCol, LinearLayout.LayoutParams(0, -2, 1f))
        heroCard.addView(heroIcon, LinearLayout.LayoutParams(dp(92), dp(92)))
        mainColumn.addView(
            heroCard,
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(20)
                bottomMargin = dp(18)
            }
        )

        // Scrollable App Grid
        val gridScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        appGrid = GridLayout(this).apply {
            columnCount = gridColumns
            useDefaultMargins = false
        }
        gridScroll.addView(appGrid, FrameLayout.LayoutParams(-1, -2))
        mainColumn.addView(gridScroll, LinearLayout.LayoutParams(-1, 0, 1f))

        rootLayout.addView(mainColumn, FrameLayout.LayoutParams(-1, -1))

        // Control Center Overlay (Right-side Liquid Glass Drawer)
        controlCenterScroll = ScrollView(this).apply {
            visibility = View.GONE
            background = glassDrawable(0.84f, 0.35f, 28f, "#0B1120")
            setPadding(dp(24), dp(24), dp(24), dp(24))
            elevation = dp(20).toFloat()
        }
        controlCenter = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        controlCenterScroll.addView(controlCenter)
        rootLayout.addView(
            controlCenterScroll,
            FrameLayout.LayoutParams(dp(340), -1, Gravity.END).apply {
                topMargin = dp(20)
                bottomMargin = dp(20)
                marginEnd = dp(20)
            }
        )

        // True Night Mode / Warm Tint Overlay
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
            textSize = 13f
            typeface = customFontBold
            setTextColor(Color.parseColor("#F1F5F9"))
            background = glassDrawable(0.16f, 0.32f, 18f)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isFocusable = true
            isClickable = true
            setOnClickListener { onClick() }
            setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.07f else 1f).scaleY(if (hasFocus) 1.07f else 1f)
                    .setDuration(140).start()
                v.background = if (hasFocus) {
                    glassDrawable(0.32f, 0.80f, 18f, "#38BDF8")
                } else {
                    glassDrawable(0.16f, 0.32f, 18f)
                }
            }
        }
    }

    private fun pillParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = dp(10)
        }
    }

    private fun loadInstalledAppsIntoRust() {
        val pm = packageManager
        val discovered = linkedMapOf<String, ResolveInfo>()

        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        pm.queryIntentActivities(leanbackIntent, 0).forEach {
            discovered[it.activityInfo.packageName] = it
        }

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcherIntent, 0).forEach {
            discovered.putIfAbsent(it.activityInfo.packageName, it)
        }

        val arr = JSONArray()
        var idx = 0
        for ((pkg, info) in discovered) {
            if (pkg == packageName) continue
            val label = info.loadLabel(pm).toString()
            iconCache[pkg] = info.loadIcon(pm)
            val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
                ?: pm.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                launchIntents[pkg] = intent
            }

            arr.put(JSONObject().apply {
                put("package_name", pkg)
                put("label", label)
                put("category", if (pkg.contains("settings", true)) "system" else "app")
                put("accent_hex", accentPalette[idx % accentPalette.size])
                put("pinned", idx < 5)
                put("locked", false)
            })
            idx++
        }

        if (arr.length() == 0) {
            val samples = listOf("YouTube", "Jellyfin", "Netflix", "Spotify", "Kodi", "Settings")
            samples.forEachIndexed { i, name ->
                arr.put(JSONObject().apply {
                    put("package_name", "demo.${name.lowercase()}")
                    put("label", name)
                    put("category", if (name == "Settings") "system" else "media")
                    put("accent_hex", accentPalette[i % accentPalette.size])
                    put("pinned", i < 3)
                    put("locked", name == "Netflix")
                })
            }
        }

        if (nativeHandle != 0L) {
            NativeBridge.nativeSetAppsJson(nativeHandle, arr.toString())
        }
    }

    private fun refreshStateFromRust() {
        if (nativeHandle == 0L) return
        val json = NativeBridge.nativeGetStateJson(nativeHandle)
        currentState = try {
            JSONObject(json)
        } catch (_: Exception) {
            JSONObject()
        }

        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val themeName = style.optString("name", "Glass")
        val blurDp = style.optDouble("blur_radius_dp", 22.0).toFloat()
        val cardOpacity = style.optDouble("card_opacity", 0.16).toFloat()
        val borderOpacity = style.optDouble("border_opacity", 0.34).toFloat()
        val accentHex = currentState.optString("ambient_accent_hex", "#38BDF8")
        val glowOn = currentState.optBoolean("ambient_glow_enabled", true)
        val nightOn = currentState.optBoolean("night_mode_enabled", false)
        val nightLevel = currentState.optDouble("night_dim_level", 0.30).toFloat()

        themeBadge.text = themeName.uppercase(Locale.getDefault())
        profilePill.text = currentState.optString("active_profile_name", "Family")
        heroCard.background = glassDrawable(cardOpacity, borderOpacity, 26f)

        ambientGlow.visibility = if (glowOn) View.VISIBLE else View.GONE
        if (glowOn) {
            val accent = try {
                Color.parseColor(accentHex)
            } catch (_: Exception) {
                Color.parseColor("#38BDF8")
            }
            val glowInner = Color.argb(95, Color.red(accent), Color.green(accent), Color.blue(accent))
            ambientGlow.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(420).toFloat()
                colors = intArrayOf(glowInner, Color.TRANSPARENT)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            wallpaperView.setRenderEffect(
                if (blurDp > 0f) {
                    RenderEffect.createBlurEffect(blurDp * 0.45f, blurDp * 0.45f, Shader.TileMode.CLAMP)
                } else {
                    null
                }
            )
        }

        nightOverlay.alpha = if (nightOn) (nightLevel * 0.42f).coerceIn(0f, 0.40f) else 0f

        val apps = currentState.optJSONArray("apps") ?: JSONArray()
        val focusedIdx = currentState.optInt("focused_index", 0)
        if (apps.length() > 0 && focusedIdx in 0 until apps.length()) {
            val app = apps.getJSONObject(focusedIdx)
            val pkg = app.optString("package_name")
            heroTitle.text = app.optString("label", "App")
            heroSubtitle.text = "${app.optString("category", "app").uppercase(Locale.getDefault())}  •  $pkg"
            heroIcon.setImageDrawable(iconCache[pkg] ?: getDrawable(R.mipmap.ic_launcher))
        }

        val ccOpen = currentState.optBoolean("control_center_open", false)
        controlCenterScroll.visibility = if (ccOpen) View.VISIBLE else View.GONE
        if (ccOpen) {
            renderControlCenter()
        }
    }

    private fun renderAppGrid() {
        appGrid.removeAllViews()
        appCardViews.clear()
        val apps = currentState.optJSONArray("apps") ?: return
        val style = currentState.optJSONObject("theme_style") ?: JSONObject()
        val focusScale = style.optDouble("focus_scale", 1.09).toFloat()
        val cardOpacity = style.optDouble("card_opacity", 0.16).toFloat()
        val borderOpacity = style.optDouble("border_opacity", 0.34).toFloat()

        for (i in 0 until apps.length()) {
            val app = apps.getJSONObject(i)
            val pkg = app.optString("package_name")
            val label = app.optString("label")
            val accentHex = app.optString("accent_hex", "#38BDF8")

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = glassDrawable(cardOpacity, borderOpacity, 22f)
                setPadding(dp(14), dp(18), dp(14), dp(14))
                isFocusable = true
                isClickable = true
            }

            val icon = ImageView(this).apply {
                setImageDrawable(iconCache[pkg] ?: getDrawable(R.mipmap.ic_launcher))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val title = TextView(this).apply {
                text = label
                textSize = 13f
                maxLines = 1
                typeface = customFontBold
                setTextColor(Color.parseColor("#F8FAFC"))
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, 0)
            }

            card.addView(icon, LinearLayout.LayoutParams(dp(64), dp(64)))
            card.addView(title, LinearLayout.LayoutParams(-1, -2))

            card.setOnFocusChangeListener { v, hasFocus ->
                v.animate()
                    .scaleX(if (hasFocus) focusScale else 1f)
                    .scaleY(if (hasFocus) focusScale else 1f)
                    .setInterpolator(OvershootInterpolator(1.2f))
                    .setDuration(180)
                    .start()
                v.elevation = if (hasFocus) dp(14).toFloat() else 0f
                v.background = if (hasFocus) {
                    glassDrawable(0.32f, 0.85f, 22f, accentHex)
                } else {
                    glassDrawable(cardOpacity, borderOpacity, 22f)
                }
                if (hasFocus && nativeHandle != 0L) {
                    syncFocusToRust(i)
                }
            }

            card.setOnClickListener {
                launchAppWithPinCheck(pkg, label)
            }

            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(136)
                columnSpec = GridLayout.spec(i % gridColumns, 1f)
                rowSpec = GridLayout.spec(i / gridColumns)
                setMargins(dp(8), dp(8), dp(8), dp(8))
            }
            appGrid.addView(card, lp)
            appCardViews.add(card)
        }

        if (appCardViews.isNotEmpty()) {
            appCardViews[0].requestFocus()
        }
    }

    private fun syncFocusToRust(targetIndex: Int) {
        val cur = currentState.optInt("focused_index", 0)
        if (cur == targetIndex) return
        val curRow = cur / gridColumns
        val curCol = cur % gridColumns
        val tgtRow = targetIndex / gridColumns
        val tgtCol = targetIndex % gridColumns

        repeat(kotlin.math.abs(tgtRow - curRow)) {
            NativeBridge.nativeHandleKey(nativeHandle, if (tgtRow > curRow) "down" else "up")
        }
        repeat(kotlin.math.abs(tgtCol - curCol)) {
            NativeBridge.nativeHandleKey(nativeHandle, if (tgtCol > curCol) "right" else "left")
        }
        refreshStateFromRust()
    }

    private fun launchAppWithPinCheck(pkg: String, label: String) {
        val activeId = currentState.optString("active_profile_id", "family")
        if (activeId == "kids") {
            promptPinAndRun("Enter Kids PIN (default 0000)") {
                actuallyLaunchApp(pkg, label)
            }
        } else {
            actuallyLaunchApp(pkg, label)
        }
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
        val theme = currentState.optString("theme", "glass").uppercase(Locale.getDefault())
        val nightOn = currentState.optBoolean("night_mode_enabled", false)
        val glowOn = currentState.optBoolean("ambient_glow_enabled", true)
        val sleepRem = currentState.optLong("sleep_timer_seconds_remaining", 0L)
        val sleepLabel = if (sleepRem > 0) "${(sleepRem + 59) / 60} min" else "Off"

        val header = TextView(this).apply {
            text = "Control Center"
            textSize = 22f
            typeface = customFontBold
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(14))
        }
        controlCenter.addView(header)

        controlCenter.addView(ccButton("Theme Preset: $theme") {
            NativeBridge.nativeCycleTheme(nativeHandle)
            refreshStateFromRust()
            renderAppGrid()
        })
        controlCenter.addView(ccButton("Night Mode Tint: ${if (nightOn) "ON" else "OFF"}") {
            NativeBridge.nativeToggleNightMode(nativeHandle)
            refreshStateFromRust()
        })
        controlCenter.addView(ccButton("Ambient Glow: ${if (glowOn) "ON" else "OFF"}") {
            NativeBridge.nativeToggleAmbientGlow(nativeHandle)
            refreshStateFromRust()
        })
        controlCenter.addView(ccButton("Sleep Timer: $sleepLabel") {
            NativeBridge.nativeCycleSleepTimer(nativeHandle)
            refreshStateFromRust()
        })
        controlCenter.addView(ccButton("Switch Profile") { showProfileDialog() })
        controlCenter.addView(ccButton("Search Apps") { showSearchDialog() })

        val divider = TextView(this).apply {
            text = "SYSTEM SHORTCUTS"
            textSize = 11f
            letterSpacing = 0.16f
            typeface = customFontBold
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(18), 0, dp(8))
        }
        controlCenter.addView(divider)

        controlCenter.addView(ccButton("Wi-Fi Settings") { openSystem(Settings.ACTION_WIFI_SETTINGS) })
        controlCenter.addView(ccButton("Bluetooth Settings") { openSystem(Settings.ACTION_BLUETOOTH_SETTINGS) })
        controlCenter.addView(ccButton("Display Settings") { openSystem(Settings.ACTION_DISPLAY_SETTINGS) })
        controlCenter.addView(ccButton("Sound Settings") { openSystem(Settings.ACTION_SOUND_SETTINGS) })
        controlCenter.addView(ccButton("All Settings") { openSystem(Settings.ACTION_SETTINGS) })
        controlCenter.addView(ccButton("Close Control Center") {
            NativeBridge.nativeHandleKey(nativeHandle, "back")
            refreshStateFromRust()
        })
    }

    private fun ccButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 14f
            typeface = customFontBold
            setTextColor(Color.parseColor("#F8FAFC"))
            background = glassDrawable(0.14f, 0.28f, 16f)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isFocusable = true
            isClickable = true
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(8)
            }
            setOnClickListener { onClick() }
            setOnFocusChangeListener { v, hasFocus ->
                v.background = if (hasFocus) {
                    glassDrawable(0.32f, 0.80f, 16f, "#38BDF8")
                } else {
                    glassDrawable(0.14f, 0.28f, 16f)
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
                    refreshStateFromRust()
                }
            }
            .show()
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            hint = "Search apps (fuzzy Rust search)..."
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
            for (i in 0 until minOf(results.length(), 8)) {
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
                        launchAppWithPinCheck(pkg, label)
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
                val pin = input.text.toString()
                if (nativeHandle != 0L && NativeBridge.nativeVerifyPin(nativeHandle, pin)) {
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
                    if (currentState.optBoolean("control_center_open", false)) {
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
