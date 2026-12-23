package dev.glasstvos.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Shared Liquid Glass styling, concentric corner geometry, icon/banner helpers,
 * animated iOS/tvOS pill toggle switches, and safe Android TV Settings launchers.
 */
object GlassUi {
    fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun dp(context: Context, value: Int): Int = dp(context, value.toFloat())

    fun parseColorSafe(hex: String, fallback: Int = Color.parseColor("#38BDF8")): Int =
        try { Color.parseColor(hex) } catch (_: Exception) { fallback }

    /** Multi-layer Liquid Glass panel with subtle top specular highlight rim. */
    fun glassPanel(
        context: Context,
        fillAlpha: Float = 0.22f,
        borderAlpha: Float = 0.28f,
        radiusDp: Float = 20f,
        tintHex: String = "#0E1628",
        borderHex: String = "#FFFFFF",
        strokeDp: Float = 1f
    ): LayerDrawable {
        val baseColor = parseColorSafe(tintHex, Color.parseColor("#0E1628"))
        val edgeColor = parseColorSafe(borderHex, Color.WHITE)
        val r = radiusDp * context.resources.displayMetrics.density

        val fill = GradientDrawable().apply {
            cornerRadius = r
            setColor(
                Color.argb(
                    (fillAlpha.coerceIn(0f, 1f) * 255).toInt(),
                    Color.red(baseColor),
                    Color.green(baseColor),
                    Color.blue(baseColor)
                )
            )
        }

        val rim = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                Color.argb((0.18f * 255).toInt(), 255, 255, 255),
                Color.argb((0.02f * 255).toInt(), 255, 255, 255),
                Color.TRANSPARENT
            )
        ).apply {
            cornerRadius = r
            setStroke(
                dp(context, strokeDp).coerceAtLeast(1),
                Color.argb(
                    (borderAlpha.coerceIn(0f, 1f) * 255).toInt(),
                    Color.red(edgeColor),
                    Color.green(edgeColor),
                    Color.blue(edgeColor)
                )
            )
        }

        return LayerDrawable(arrayOf(fill, rim))
    }

    fun solidRounded(
        context: Context,
        colorInt: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeDp: Float = 1f
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = radiusDp * context.resources.displayMetrics.density
        setColor(colorInt)
        if (strokeColor != null) {
            setStroke(dp(context, strokeDp).coerceAtLeast(1), strokeColor)
        }
    }

    fun roundedOutline(context: Context, view: View, radiusDp: Float) {
        val r = radiusDp * context.resources.displayMetrics.density
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, r)
            }
        }
        view.clipToOutline = true
    }

    fun tintedIcon(context: Context, resId: Int, colorInt: Int, sizeDp: Int): ImageView {
        val iv = ImageView(context)
        val drawable = ContextCompat.getDrawable(context, resId)?.mutate()
        drawable?.setTint(colorInt)
        iv.setImageDrawable(drawable)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        iv.layoutParams = FrameLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
        return iv
    }

    /** Crisp animated iOS / tvOS pill toggle switch. */
    fun createSwitch(context: Context, checked: Boolean, accentInt: Int): FrameLayout {
        val w = dp(context, 48)
        val h = dp(context, 28)
        val thumbSize = dp(context, 22)
        val pad = dp(context, 3)

        val track = FrameLayout(context).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(w, h)
            background = solidRounded(
                context,
                if (checked) accentInt else Color.argb(65, 255, 255, 255),
                14f,
                Color.argb(if (checked) 120 else 70, 255, 255, 255),
                1f
            )
            tag = checked
        }
        val thumb = View(context).apply {
            background = solidRounded(context, Color.WHITE, 12f)
            elevation = dp(context, 2).toFloat()
            layoutParams = FrameLayout.LayoutParams(thumbSize, thumbSize, Gravity.CENTER_VERTICAL).apply {
                marginStart = if (checked) (w - thumbSize - pad) else pad
            }
        }
        track.addView(thumb)
        return track
    }

    fun updateSwitch(context: Context, track: FrameLayout, checked: Boolean, accentInt: Int) {
        val w = dp(context, 48)
        val thumbSize = dp(context, 22)
        val pad = dp(context, 3)
        track.background = solidRounded(
            context,
            if (checked) accentInt else Color.argb(65, 255, 255, 255),
            14f,
            Color.argb(if (checked) 120 else 70, 255, 255, 255),
            1f
        )
        val thumb = track.getChildAt(0) ?: return
        val targetX = if (checked) (w - thumbSize - pad).toFloat() else pad.toFloat()
        thumb.animate().x(targetX).setDuration(150).start()
        track.tag = checked
    }

    /** Load real Android TV 16:9 / 5:3 Leanback banner when available. */
    fun loadBanner(pm: PackageManager, pkg: String, activityName: String? = null): Drawable? {
        return try {
            if (activityName != null) {
                val cn = android.content.ComponentName(pkg, activityName)
                pm.getActivityBanner(cn) ?: pm.getApplicationBanner(pkg)
            } else {
                pm.getApplicationBanner(pkg)
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Sample a rich dominant color from an app icon for tvOS-style gradient fallback cards. */
    fun extractDominantColor(drawable: Drawable?, fallbackHex: String): Int {
        if (drawable == null) return parseColorSafe(fallbackHex)
        return try {
            val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, 24, 24)
            drawable.draw(canvas)
            var r = 0L; var g = 0L; var b = 0L; var count = 0L
            for (x in 4 until 20) {
                for (y in 4 until 20) {
                    val px = bmp.getPixel(x, y)
                    if (Color.alpha(px) < 200) continue
                    val rr = Color.red(px); val gg = Color.green(px); val bb = Color.blue(px)
                    val max = maxOf(rr, gg, bb); val min = minOf(rr, gg, bb)
                    // Favor saturated non-white/non-black pixels
                    if (max > 45 && (max - min) > 18) {
                        r += rr; g += gg; b += bb; count++
                    }
                }
            }
            bmp.recycle()
            if (count > 0) Color.rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt())
            else parseColorSafe(fallbackHex)
        } catch (_: Exception) {
            parseColorSafe(fallbackHex)
        }
    }

    fun darken(colorInt: Int, factor: Float): Int = Color.rgb(
        (Color.red(colorInt) * factor).toInt().coerceIn(0, 255),
        (Color.green(colorInt) * factor).toInt().coerceIn(0, 255),
        (Color.blue(colorInt) * factor).toInt().coerceIn(0, 255)
    )

    fun openSystemAction(context: Context, action: String, fallbackAction: String = Settings.ACTION_SETTINGS) {
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(fallbackAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                Toast.makeText(context, "Settings screen unavailable on this TV", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
