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
    private var clockText: TextView? = null
    private var dateText: TextView? = null
    private var glowView: View? = null
    private var animator: ValueAnimator? = null

    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            clockText?.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            dateText?.text = SimpleDateFormat("EEEE, MMMM d", Locale.getDefault()).format(now)
            handler.postDelayed(this, 10_000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#050812"))
        }

        val wallpaper = ImageView(this).apply {
            setImageResource(R.drawable.bg_glass_wallpaper)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.72f
        }
        root.addView(wallpaper, FrameLayout.LayoutParams(-1, -1))

        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = 620f
                colors = intArrayOf(
                    Color.parseColor("#5538BDF8"),
                    Color.parseColor("#22818CF8"),
                    Color.TRANSPARENT
                )
            }
            alpha = 0.6f
        }
        glowView = glow
        root.addView(
            glow,
            FrameLayout.LayoutParams(900, 900, Gravity.CENTER)
        )

        val customFont = try {
            Typeface.createFromAsset(assets, "fonts/custom.ttf")
        } catch (_: Exception) {
            Typeface.create("sans-serif-light", Typeface.NORMAL)
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                cornerRadius = 40f
                setColor(Color.parseColor("#22FFFFFF"))
                setStroke(2, Color.parseColor("#44FFFFFF"))
            }
            setPadding(72, 48, 72, 48)
        }

        val clock = TextView(this).apply {
            textSize = 96f
            setTextColor(Color.parseColor("#F8FAFC"))
            typeface = customFont
            letterSpacing = 0.04f
        }
        clockText = clock

        val date = TextView(this).apply {
            textSize = 22f
            setTextColor(Color.parseColor("#B8C4D8"))
            typeface = customFont
        }
        dateText = date

        val brand = TextView(this).apply {
            text = "GLASS TVOS"
            textSize = 12f
            letterSpacing = 0.28f
            setTextColor(Color.parseColor("#8838BDF8"))
            setPadding(0, 18, 0, 0)
        }

        column.addView(clock)
        column.addView(date)
        column.addView(brand)
        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        handler.post(tickRunnable)
        animator = ValueAnimator.ofFloat(0.92f, 1.18f).apply {
            duration = 6500L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                val s = anim.animatedValue as Float
                glowView?.scaleX = s
                glowView?.scaleY = s
                glowView?.alpha = 0.35f + (s - 0.92f) * 1.1f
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
