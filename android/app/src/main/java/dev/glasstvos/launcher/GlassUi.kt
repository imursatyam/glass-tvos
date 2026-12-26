package dev.glasstvos.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat

/**
 * Shared Liquid Glass styling, 960x540 TV design-grid scaling, fast cross-version
 * wallpaper blur (works smoothly on Android 7–14+), concentric corner geometry,
 * tvOS white halo focus rings, real TV banner loading, and animated pill switches.
 */
object GlassUi {
    /**
     * Scales logical units against a 960x540 TV design grid so layout proportions,
     * Control Center height, dock size, and banner cards fit cleanly on 720p, 1080p, and 4K.
     */
    fun u(context: Context, designUnits: Float): Int {
        val dm = context.resources.displayMetrics
        val scale = minOf(dm.widthPixels / 960f, dm.heightPixels / 540f).coerceIn(0.8f, 4.5f)
        return (designUnits * scale).toInt()
    }

    fun u(context: Context, designUnits: Int): Int = u(context, designUnits.toFloat())

    fun dp(context: Context, value: Float): Int = u(context, value)
    fun dp(context: Context, value: Int): Int = u(context, value.toFloat())

    fun sp(context: Context, designSp: Float): Float {
        val dm = context.resources.displayMetrics
        val scale = minOf(dm.widthPixels / 960f, dm.heightPixels / 540f).coerceIn(0.8f, 4.5f)
        val density = dm.scaledDensity.coerceAtLeast(1f)
        return (designSp * scale) / density
    }

    fun parseColorSafe(hex: String, fallback: Int = Color.parseColor("#38BDF8")): Int =
        try { Color.parseColor(hex) } catch (_: Exception) { fallback }

    /** Maps a Rust wallpaper_preset key to its bundled high-res procedural drawable. */
    fun wallpaperResForPreset(preset: String): Int = when (preset.trim().lowercase()) {
        "aurora_silk", "aurora" -> R.drawable.wp_aurora
        "crimson_dusk", "sunset" -> R.drawable.wp_sunset
        "violet_nebula", "nebula" -> R.drawable.wp_nebula
        "slate_minimal", "minimal" -> R.drawable.wp_minimal
        else -> R.drawable.bg_glass_wallpaper
    }

    fun wallpaperPresetLabel(preset: String): String = when (preset.trim().lowercase()) {
        "aurora_silk", "aurora" -> "Aurora Silk"
        "crimson_dusk", "sunset" -> "Crimson Dusk"
        "violet_nebula", "nebula" -> "Violet Nebula"
        "slate_minimal", "minimal" -> "Slate Minimal"
        "custom" -> "Custom Uploaded"
        else -> "Obsidian Wave"
    }

    /** Multi-layer Liquid Glass panel with subtle neutral top specular highlight rim. */
    fun glassPanel(
        context: Context,
        fillAlpha: Float = 0.28f,
        borderAlpha: Float = 0.26f,
        radiusDp: Float = 20f,
        tintHex: String = "#121418",
        borderHex: String = "#FFFFFF",
        strokeDp: Float = 1.0f
    ): LayerDrawable {
        val baseColor = parseColorSafe(tintHex, Color.parseColor("#121418"))
        val edgeColor = parseColorSafe(borderHex, Color.WHITE)
        val r = u(context, radiusDp).toFloat()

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
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb((0.20f * 255).toInt(), 255, 255, 255),
                Color.argb((0.05f * 255).toInt(), 255, 255, 255),
                Color.TRANSPARENT,
                Color.argb((0.04f * 255).toInt(), 255, 255, 255)
            )
        ).apply {
            cornerRadius = r
            setStroke(
                u(context, strokeDp).coerceAtLeast(1),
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

    /** Crisp white tvOS focus halo border layered on top of focused icons/banners. */
    fun focusHalo(context: Context, radiusDp: Float, colorInt: Int = Color.WHITE, strokeDp: Float = 2.6f): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = u(context, radiusDp).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(u(context, strokeDp).coerceAtLeast(2), colorInt)
        }
    }

    fun solidRounded(
        context: Context,
        colorInt: Int,
        radiusDp: Float,
        strokeColor: Int? = null,
        strokeDp: Float = 1f
    ): GradientDrawable = GradientDrawable().apply {
        cornerRadius = u(context, radiusDp).toFloat()
        setColor(colorInt)
        if (strokeColor != null) {
            setStroke(u(context, strokeDp).coerceAtLeast(1), strokeColor)
        }
    }

    fun roundedOutline(context: Context, view: View, radiusDp: Float) {
        val r = u(context, radiusDp).toFloat()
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
        iv.layoutParams = FrameLayout.LayoutParams(u(context, sizeDp), u(context, sizeDp))
        return iv
    }

    /** Crisp animated iOS / tvOS pill toggle switch. */
    fun createSwitch(context: Context, checked: Boolean, accentInt: Int): FrameLayout {
        val w = u(context, 46)
        val h = u(context, 26)
        val thumbSize = u(context, 20)
        val pad = u(context, 3)

        val track = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(w, h)
            background = solidRounded(
                context,
                if (checked) accentInt else Color.argb(65, 255, 255, 255),
                13f,
                Color.argb(if (checked) 130 else 70, 255, 255, 255),
                1f
            )
            tag = checked
        }
        val thumb = View(context).apply {
            background = solidRounded(context, Color.WHITE, 10f)
            elevation = u(context, 2).toFloat()
            layoutParams = FrameLayout.LayoutParams(thumbSize, thumbSize, Gravity.START or Gravity.CENTER_VERTICAL).apply {
                marginStart = pad
            }
            translationX = if (checked) (w - thumbSize - pad * 2).toFloat() else 0f
        }
        track.addView(thumb)
        return track
    }

    fun updateSwitch(context: Context, track: FrameLayout, checked: Boolean, accentInt: Int) {
        val w = u(context, 46)
        val thumbSize = u(context, 20)
        val pad = u(context, 3)
        track.background = solidRounded(
            context,
            if (checked) accentInt else Color.argb(65, 255, 255, 255),
            13f,
            Color.argb(if (checked) 130 else 70, 255, 255, 255),
            1f
        )
        val thumb = track.getChildAt(0) ?: return
        val targetTx = if (checked) (w - thumbSize - pad * 2).toFloat() else 0f
        thumb.animate().cancel()
        thumb.animate().translationX(targetTx).setDuration(150).start()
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

    /** Sample a clean saturated color from an app icon (falls back cleanly, never muddy grey). */
    fun extractDominantColor(drawable: Drawable?, fallbackHex: String): Int {
        if (drawable == null) return parseColorSafe(fallbackHex)
        return try {
            val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, 24, 24)
            drawable.draw(canvas)
            var r = 0L; var g = 0L; var b = 0L; var count = 0L
            for (x in 3 until 21) {
                for (y in 3 until 21) {
                    val px = bmp.getPixel(x, y)
                    if (Color.alpha(px) < 200) continue
                    val rr = Color.red(px); val gg = Color.green(px); val bb = Color.blue(px)
                    val max = maxOf(rr, gg, bb); val min = minOf(rr, gg, bb)
                    if (max > 70 && (max - min) > 36) {
                        r += rr; g += gg; b += bb; count++
                    }
                }
            }
            bmp.recycle()
            if (count >= 12) Color.rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt())
            else parseColorSafe(fallbackHex)
        } catch (_: Exception) {
            parseColorSafe(fallbackHex)
        }
    }

    /**
     * Generates a silky pre-blurred bitmap copy of any wallpaper for cross-version frosted
     * glass (Android 7 through Android 14+ without requiring RenderEffect).
     */
    fun createBlurredBackdrop(source: Bitmap, targetWidth: Int = 240, targetHeight: Int = 135, radius: Int = 10): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        return fastBoxBlur(scaled, radius, passes = 3, recycleSrc = (scaled !== source))
    }

    /**
     * Decodes the 4K (3840x2160) wallpaper matched to the actual display resolution:
     * full native 4K on 4K TVs, crisp 1080p on FHD TVs, and memory-safe 720p on low-RAM boxes.
     * Uses RGB_565 (no alpha channel needed for opaque backdrops) to cut RAM usage by 50%.
     */
    fun loadWallpaperForScreen(context: Context, resId: Int): Bitmap? {
        return try {
            val dm = context.resources.displayMetrics
            val targetW = dm.widthPixels.coerceAtLeast(1280)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetW) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeResource(context.resources, resId, opts)
        } catch (_: OutOfMemoryError) {
            try {
                BitmapFactory.decodeResource(context.resources, resId, BitmapFactory.Options().apply {
                    inSampleSize = 4
                    inPreferredConfig = Bitmap.Config.RGB_565
                })
            } catch (_: Exception) { null }
        } catch (_: Exception) {
            null
        }
    }

    /** OOM-safe display-matched decoder for user-uploaded custom wallpapers. */
    fun loadBitmapFileForScreen(context: Context, file: java.io.File): Bitmap? {
        if (!file.exists()) return null
        return try {
            val dm = context.resources.displayMetrics
            val targetW = dm.widthPixels.coerceAtLeast(1280)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetW) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: OutOfMemoryError) {
            try {
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                    inSampleSize = 4
                    inPreferredConfig = Bitmap.Config.RGB_565
                })
            } catch (_: Exception) { null }
        } catch (_: Exception) {
            null
        }
    }

    /** Safe blurred backdrop generator for user-uploaded wallpaper files (always recycles temp bitmap). */
    fun loadBlurredFile(file: java.io.File, radius: Int = 12): Bitmap? {
        if (!file.exists()) return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 240) {
                sample *= 2
            }
            val raw = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }) ?: return null
            val out = createBlurredBackdrop(raw, 240, 135, radius)
            if (out !== raw && !raw.isRecycled) raw.recycle()
            out
        } catch (_: Exception) {
            null
        }
    }

    fun loadBlurredResource(context: Context, resId: Int, radius: Int = 10): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 8
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val raw = BitmapFactory.decodeResource(context.resources, resId, opts) ?: return null
            val out = createBlurredBackdrop(raw, 240, 135, radius)
            if (out !== raw && !raw.isRecycled) raw.recycle()
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int, passes: Int, recycleSrc: Boolean = true): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        val tmp = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val r = radius.coerceIn(1, 20)
        val div = r * 2 + 1

        repeat(passes) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOff = y * w
                var sr = 0; var sg = 0; var sb = 0
                for (i in -r..r) {
                    val p = pix[rowOff + i.coerceIn(0, w - 1)]
                    sr += Color.red(p); sg += Color.green(p); sb += Color.blue(p)
                }
                for (x in 0 until w) {
                    tmp[rowOff + x] = Color.rgb(sr / div, sg / div, sb / div)
                    val pOut = pix[rowOff + (x - r).coerceIn(0, w - 1)]
                    val pIn = pix[rowOff + (x + r + 1).coerceIn(0, w - 1)]
                    sr += Color.red(pIn) - Color.red(pOut)
                    sg += Color.green(pIn) - Color.green(pOut)
                    sb += Color.blue(pIn) - Color.blue(pOut)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                var sr = 0; var sg = 0; var sb = 0
                for (i in -r..r) {
                    val p = tmp[i.coerceIn(0, h - 1) * w + x]
                    sr += Color.red(p); sg += Color.green(p); sb += Color.blue(p)
                }
                for (y in 0 until h) {
                    pix[y * w + x] = Color.rgb(sr / div, sg / div, sb / div)
                    val pOut = tmp[(y - r).coerceIn(0, h - 1) * w + x]
                    val pIn = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
                    sr += Color.red(pIn) - Color.red(pOut)
                    sg += Color.green(pIn) - Color.green(pOut)
                    sb += Color.blue(pIn) - Color.blue(pOut)
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        if (recycleSrc && src !== out && !src.isRecycled) src.recycle()
        return out
    }

    fun darken(colorInt: Int, factor: Float): Int = Color.rgb(
        (Color.red(colorInt) * factor).toInt().coerceIn(0, 255),
        (Color.green(colorInt) * factor).toInt().coerceIn(0, 255),
        (Color.blue(colorInt) * factor).toInt().coerceIn(0, 255)
    )

    fun lighten(colorInt: Int, amount: Float): Int = Color.rgb(
        (Color.red(colorInt) + (255 - Color.red(colorInt)) * amount).toInt().coerceIn(0, 255),
        (Color.green(colorInt) + (255 - Color.green(colorInt)) * amount).toInt().coerceIn(0, 255),
        (Color.blue(colorInt) + (255 - Color.blue(colorInt)) * amount).toInt().coerceIn(0, 255)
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
