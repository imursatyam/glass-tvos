package dev.glasstvos.launcher

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.VideoView
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.random.Random

class GlassDreamService : DreamService() {
    private val handler = Handler(Looper.getMainLooper())
    private var clockColumn: LinearLayout? = null
    private var dayText: TextView? = null
    private var dateText: TextView? = null
    private var timeText: TextView? = null
    private var glowView: View? = null
    private var videoView: VideoView? = null
    private var fallbackWallpaper: ImageView? = null
    private var animator: ValueAnimator? = null
    private var shiftStep = 0
    @Volatile private var cachedSettings: JSONObject = JSONObject()
    @Volatile private var ambientRunning = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            val settings = cachedSettings
            val use24 = settings.optBoolean("use_24h_clock", false)
            val clockStyle = settings.optString("clock_style", "mond")
            val timeFmt = if (use24) "HH:mm" else "hh:mm a"

            val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val fullDate = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val shortDate = SimpleDateFormat("d MMMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            val compactTime = SimpleDateFormat(if (use24) "HH:mm" else "h:mm", Locale.getDefault()).format(now)

            if (clockStyle == "stacked_color") {
                dayText?.text = compactTime
                dateText?.text = dayStr
                timeText?.text = shortDate
            } else {
                dayText?.text = dayStr
                dateText?.text = fullDate
                timeText?.text = "- ${SimpleDateFormat(timeFmt, Locale.getDefault()).format(now)} -"
            }

            // Subtle OLED burn-in protection drift every ~30s
            shiftStep = (shiftStep + 1) % 12
            val dx = listOf(0, 8, 14, 10, 4, -6, -12, -14, -8, -2, 6, 12)[shiftStep]
            val dy = listOf(0, -4, 4, 10, 8, 4, -6, -10, -6, 2, 8, -2)[shiftStep]
            clockColumn?.animate()
                ?.translationX(GlassUi.u(this@GlassDreamService, dx).toFloat())
                ?.translationY(GlassUi.u(this@GlassDreamService, dy).toFloat())
                ?.setDuration(2400L)
                ?.start()

            handler.postDelayed(this, 30_000L)
        }
    }

    private fun readSettingsJson(): JSONObject = try {
        val file = File(filesDir, "glass_tvos_config.json")
        if (!file.exists()) JSONObject()
        else JSONObject(file.readText()).optJSONObject("settings") ?: JSONObject()
    } catch (_: Exception) {
        JSONObject()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        val settings = readSettingsJson()
        cachedSettings = settings
        val clockStyle = settings.optString("clock_style", "mond")

        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#04060D")) }

        val wp = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.86f
        }
        fallbackWallpaper = wp
        root.addView(wp, FrameLayout.LayoutParams(-1, -1))
        thread(isDaemon = true) {
            val wpPreset = settings.optString("wallpaper_preset", "obsidian_wave")
            val presetRes = GlassUi.wallpaperResForPreset(wpPreset)
            val customWp = File(filesDir, "custom_wallpaper.png")
            val bmp = if (wpPreset == "custom" && customWp.exists()) {
                GlassUi.loadBitmapFileForScreen(this@GlassDreamService, customWp)
                    ?: GlassUi.loadWallpaperForScreen(this@GlassDreamService, presetRes)
            } else {
                GlassUi.loadWallpaperForScreen(this@GlassDreamService, presetRes)
            }
            if (bmp != null) {
                handler.post {
                    if (fallbackWallpaper === wp) wp.setImageBitmap(bmp)
                }
            }
        }

        val aerialFile = File(filesDir, "aerial.mp4")
        if (settings.optBoolean("screensaver_video_enabled", true) && aerialFile.exists()) {
            val vv = VideoView(this).apply {
                setVideoURI(Uri.fromFile(aerialFile))
                setOnPreparedListener { mp ->
                    mp.isLooping = true
                    mp.setVolume(0f, 0f)
                    wp.animate().alpha(0f).setDuration(400).start()
                    start()
                }
                setOnErrorListener { _, _, _ ->
                    // Gracefully keep wallpaper instead of showing an ugly system error popup
                    visibility = View.GONE
                    wp.alpha = 0.86f
                    true
                }
            }
            videoView = vv
            root.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }

        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = GlassUi.u(this@GlassDreamService, 340).toFloat()
                colors = intArrayOf(
                    Color.parseColor("#3338BDF8"),
                    Color.parseColor("#11818CF8"),
                    Color.TRANSPARENT
                )
            }
        }
        glowView = glow
        root.addView(glow, FrameLayout.LayoutParams(GlassUi.u(this, 620), GlassUi.u(this, 620), Gravity.CENTER))

        val displayFont = try {
            Typeface.createFromAsset(assets, "fonts/display_mond.ttf")
        } catch (_: Exception) {
            Typeface.create("sans-serif-thin", Typeface.NORMAL)
        }
        val customUploaded = File(filesDir, "custom_uploaded.ttf")
        val uiFont = try {
            if (customUploaded.exists()) Typeface.createFromFile(customUploaded)
            else Typeface.createFromAsset(assets, "fonts/custom.ttf")
        } catch (_: Exception) {
            Typeface.create("sans-serif-light", Typeface.NORMAL)
        }
        val uiBold = Typeface.create(uiFont, Typeface.BOLD)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            if (clockStyle == "stacked_color") {
                background = GlassUi.glassPanel(this@GlassDreamService, 0.50f, 0.24f, 26f, "#121418")
                setPadding(GlassUi.u(this@GlassDreamService, 44), GlassUi.u(this@GlassDreamService, 24), GlassUi.u(this@GlassDreamService, 44), GlassUi.u(this@GlassDreamService, 24))
            } else {
                setPadding(GlassUi.u(this@GlassDreamService, 28), GlassUi.u(this@GlassDreamService, 18), GlassUi.u(this@GlassDreamService, 28), GlassUi.u(this@GlassDreamService, 18))
            }
        }
        clockColumn = column

        if (clockStyle == "stacked_color") {
            dayText = TextView(this).apply {
                textSize = GlassUi.sp(this@GlassDreamService, 58f); letterSpacing = 0.02f
                fontFeatureSettings = "tnum"
                setTextColor(Color.WHITE); typeface = uiBold; gravity = Gravity.CENTER; includeFontPadding = false
            }
            dateText = TextView(this).apply {
                textSize = GlassUi.sp(this@GlassDreamService, 22f); letterSpacing = 0.10f
                setTextColor(Color.parseColor("#2DD4BF")); typeface = uiBold; gravity = Gravity.CENTER
                setPadding(0, GlassUi.u(this@GlassDreamService, 4), 0, GlassUi.u(this@GlassDreamService, 4))
            }
            timeText = TextView(this).apply {
                textSize = GlassUi.sp(this@GlassDreamService, 16f); letterSpacing = 0.08f
                setTextColor(Color.parseColor("#FB923C")); typeface = uiBold; gravity = Gravity.CENTER
            }
        } else {
            dayText = TextView(this).apply {
                textSize = GlassUi.sp(this@GlassDreamService, 48f); letterSpacing = 0.30f
                setTextColor(Color.WHITE); typeface = displayFont; gravity = Gravity.CENTER; includeFontPadding = false
            }
            dateText = TextView(this).apply {
                textSize = GlassUi.sp(this@GlassDreamService, 15f); letterSpacing = 0.22f
                setTextColor(Color.parseColor("#DCE6F5")); typeface = uiFont; gravity = Gravity.CENTER
                setPadding(0, GlassUi.u(this@GlassDreamService, 11), 0, GlassUi.u(this@GlassDreamService, 8))
            }
            timeText = TextView(this).apply {
                textSize = GlassUi.sp(this@GlassDreamService, 13.5f); letterSpacing = 0.16f
                fontFeatureSettings = "tnum"
                setTextColor(Color.parseColor("#B8C7DC")); typeface = uiFont; gravity = Gravity.CENTER
            }
        }

        column.addView(dayText)
        column.addView(dateText)
        column.addView(timeText)
        root.addView(column, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { bottomMargin = GlassUi.u(this@GlassDreamService, 44) })

        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        handler.post(tickRunnable)
        animator = ValueAnimator.ofFloat(0.92f, 1.15f).apply {
            duration = 6500L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                val s = anim.animatedValue as Float
                glowView?.scaleX = s
                glowView?.scaleY = s
            }
            start()
        }

        if (cachedSettings.optBoolean("screensaver_ambient_sound", false)) {
            startAmbientRainAudio()
        }
    }

    private fun startAmbientRainAudio() {
        ambientRunning = true
        thread(isDaemon = true) {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(2048)
            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(sampleRate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(minBuf)
                    .build()
            } catch (_: Exception) { return@thread }

            try {
                track.play()
                val pcm = ShortArray(minBuf / 2)
                var last = 0f
                while (ambientRunning) {
                    for (i in pcm.indices) {
                        val white = (Random.nextFloat() * 2f - 1f) * 1400f
                        last = last * 0.92f + white * 0.08f
                        pcm[i] = last.toInt().toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                }
            } catch (_: Exception) {
            } finally {
                try { track.stop(); track.release() } catch (_: Exception) {}
            }
        }
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        ambientRunning = false
        handler.removeCallbacks(tickRunnable)
        animator?.cancel()
        clockColumn?.animate()?.cancel()
        videoView?.stopPlayback()
    }

    override fun onDetachedFromWindow() {
        ambientRunning = false
        handler.removeCallbacksAndMessages(null)
        animator?.cancel()
        clockColumn?.animate()?.cancel()
        videoView?.stopPlayback()
        videoView = null
        fallbackWallpaper?.setImageDrawable(null)
        fallbackWallpaper = null
        super.onDetachedFromWindow()
    }
}
