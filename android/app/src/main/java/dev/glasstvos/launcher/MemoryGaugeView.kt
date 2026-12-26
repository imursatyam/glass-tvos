package dev.glasstvos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Crisp circular RAM ring gauge for the tvOS Control Center Memory tile.
 * Automatically switches between active accent color, amber (>75%), and coral (>88%).
 */
class MemoryGaugeView(
    context: Context,
    private var usedPercent: Int,
    private var accentColor: Int,
    private var darkTrack: Boolean = false
) : View(context) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val oval = RectF()

    fun update(percent: Int, accent: Int, onWhiteBackground: Boolean) {
        usedPercent = percent.coerceIn(0, 100)
        accentColor = accent
        darkTrack = onWhiteBackground
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = minOf(w, h)
        val stroke = (size * 0.13f).coerceAtLeast(3f)
        val pad = stroke / 2f + 1f
        oval.set(pad, pad, w - pad, h - pad)

        trackPaint.strokeWidth = stroke
        trackPaint.color = if (darkTrack) Color.argb(42, 11, 17, 32) else Color.argb(54, 255, 255, 255)
        canvas.drawOval(oval, trackPaint)

        arcPaint.strokeWidth = stroke
        arcPaint.color = when {
            usedPercent >= 88 -> Color.parseColor("#FB7185")
            usedPercent >= 75 -> Color.parseColor("#FBBF24")
            else -> accentColor
        }
        val sweep = (usedPercent / 100f) * 360f
        canvas.drawArc(oval, -90f, sweep, false, arcPaint)

        textPaint.textSize = size * 0.30f
        textPaint.color = if (darkTrack) Color.parseColor("#111318") else Color.WHITE
        val fm = textPaint.fontMetrics
        val baseline = h / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText("$usedPercent", w / 2f, baseline, textPaint)
    }
}
