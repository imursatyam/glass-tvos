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
    private var dayText: TextView? = null
    private var dateText: TextView? = null
    private var timeText: TextView? = null
    private var glowView: View? = null
    private var videoView: VideoView? = null
    private var animator: ValueAnimator? = null
    @Volatile private var ambientRunning = false

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            dayText?.text = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            dateText?.text = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            timeText?.text = "- ${SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now)} -"
            handler.postDelayed(this, 10_000L)
        }
    }

    private fun readSetting(key: String, fallback: Boolean): Boolean {
        return try {
            val file = File(filesDir, "glass_tvos_config.json")
            if (!file.exists()) return fallback
            val settings = JSONObject(file.readText()).optJSONObject("settings") ?: return fallback
            settings.optBoolean(key, fallback)
        } catch (_: Exception) {
            fallback
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#04060D"))
        }

        val aerialFile = File(filesDir, "aerial.mp4")
        if (readSetting("screensaver_video_enabled", true) && aerialFile.exists()) {
            val vv = VideoView(this).apply {
                setVideoURI(Uri.fromFile(aerialFile))
                setOnPreparedListener { mp ->
                    mp.isLooping = true
                    mp.setVolume(0f, 0f)
                    start()
                }
            }
            videoView = vv
            root.addView(vv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        } else {
            val wallpaper = ImageView(this).apply {
                setImageResource(R.drawable.bg_glass_wallpaper)
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0.85f
            }
            root.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))
        }

        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = 640f
                colors = intArrayOf(
                    Color.parseColor("#3338BDF8"),
                    Color.parseColor("#11818CF8"),
                    Color.TRANSPARENT
                )
            }
        }
        glowView = glow
        root.addView(glow, FrameLayout.LayoutParams(900, 900, Gravity.CENTER))

        val displayFont = try {
            Typeface.createFromAsset(assets, "fonts/display_mond.ttf")
        } catch (_: Exception) {
            Typeface.create("sans-serif-thin", Typeface.NORMAL)
        }
        val uiFont = try {
            Typeface.createFromAsset(assets, "fonts/custom.ttf")
        } catch (_: Exception) {
            Typeface.create("sans-serif-light", Typeface.NORMAL)
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(48, 32, 48, 32)
        }

        dayText = TextView(this).apply {
            textSize = 56f
            letterSpacing = 0.34f
            setTextColor(Color.parseColor("#FFFFFF"))
            typeface = displayFont
            gravity = Gravity.CENTER
        }
        dateText = TextView(this).apply {
            textSize = 18f
            letterSpacing = 0.20f
            setTextColor(Color.parseColor("#DCE6F5"))
            typeface = uiFont
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 10)
        }
        timeText = TextView(this).apply {
            textSize = 16f
            letterSpacing = 0.16f
            setTextColor(Color.parseColor("#9FB2CE"))
            typeface = uiFont
            gravity = Gravity.CENTER
        }

        column.addView(dayText)
        column.addView(dateText)
        column.addView(timeText)
        root.addView(
            column,
            FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { bottomMargin = 80 }
        )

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

        if (readSetting("screensaver_ambient_sound", false)) {
            startAmbientRainAudio()
        }
    }

    private fun startAmbientRainAudio() {
        ambientRunning = true
        thread {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .build()
            } catch (_: Exception) {
                return@thread
            }

            try {
                track.play()
                val pcm = ShortArray(minBuf / 2)
                var last = 0f
                while (ambientRunning) {
                    // Gentle low-pass filtered noise (soft rain soundscape)
                    for (i in pcm.indices) {
                        val white = (Random.nextFloat() * 2f - 1f) * 1400f
                        last = last * 0.92f + white * 0.08f
                        pcm[i] = last.toInt().toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        ambientRunning = false
        handler.removeCallbacks(tickRunnable)
        animator?.cancel()
        videoView?.stopPlayback()
    }
}
