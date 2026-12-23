package dev.glasstvos.launcher

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GlassDreamService : DreamService() {
    private val handler = Handler(Looper.getMainLooper())
    private var dayText: TextView? = null
    private var dateText: TextView? = null
    private var timeText: TextView? = null
    private var glowView: View? = null
    private var animator: ValueAnimator? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            dayText?.text = SimpleDateFormat("EEEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            dateText?.text = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
            timeText?.text = "- ${SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now)} -"
            handler.postDelayed(this, 10_000L)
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

        val wallpaper = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.85f
        }
        root.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))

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
            FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply {
                bottomMargin = 80
            }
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
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        handler.removeCallbacks(tickRunnable)
        animator?.cancel()
    }
}
