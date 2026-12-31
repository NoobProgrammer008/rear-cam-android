package com.fogclear.rearcam

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.pow

/**
 * Calibratable perspective-projected parking distance guidelines.
 *
 * Uses non-linear perspective spacing so lines near the bumper (0.5m, 1m)
 * are separated accurately relative to farther zones (2m, 3m), plus a dashed
 * centerline and crisp distance labels.
 */
class ParkingGuidesView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var topYFraction: Float = 0.50f
        set(value) {
            field = value.coerceIn(0.30f, 0.78f)
            invalidate()
        }

    var bottomHalfWidth: Float = 0.39f
        set(value) {
            field = value.coerceIn(0.18f, 0.48f)
            invalidate()
        }

    /** Perspective exponent controlling how fast distance lines compress near the horizon. */
    var perspectivePower: Float = 1.65f
        set(value) {
            field = value.coerceIn(1.0f, 2.6f)
            invalidate()
        }

    private fun linePaint(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = width
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val greenPaint = linePaint(Color.argb(215, 50, 220, 95), 7f)
    private val yellowPaint = linePaint(Color.argb(225, 255, 225, 30), 7f)
    private val amberPaint = linePaint(Color.argb(230, 255, 145, 20), 8f)
    private val redPaint = linePaint(Color.argb(240, 255, 55, 55), 9f)

    private val centerLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 0, 229, 255)
        strokeWidth = 3f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(14f, 14f), 0f)
    }

    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 26f
        isFakeBoldText = true
        setShadowLayer(4f, 0f, 2f, Color.argb(220, 0, 0, 0))
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 8, 12, 17)
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val yBottom = h * 0.96f
        val yTop = h * topYFraction
        val spanY = yBottom - yTop

        val hwBottom = w * bottomHalfWidth
        val hwTop = hwBottom * 0.34f

        // Real-world normalized distance stops (0.0 = bumper bottom, 1.0 = 3m top)
        // Perspective projection: closer distances occupy more vertical screen pixels.
        fun yForMeters(meters: Float): Float {
            val dNorm = (meters / 3.0f).coerceIn(0f, 1f)
            val proj = 1f - (1f - dNorm).pow(perspectivePower)
            return yBottom - proj * spanY
        }

        fun hwAt(y: Float): Float {
            val t = ((yBottom - y) / spanY).coerceIn(0f, 1f)
            return hwBottom + (hwTop - hwBottom) * t
        }

        val y05 = yForMeters(0.5f)
        val y10 = yForMeters(1.0f)
        val y20 = yForMeters(2.0f)
        val y30 = yForMeters(3.0f)

        // Dashed centerline for aligning straight into tight spots
        canvas.drawLine(cx, yBottom, cx, y30, centerLinePaint)

        // Draw side rail segments colored by proximity zone
        fun drawSegment(yNear: Float, yFar: Float, paint: Paint) {
            canvas.drawLine(cx - hwAt(yNear), yNear, cx - hwAt(yFar), yFar, paint)
            canvas.drawLine(cx + hwAt(yNear), yNear, cx + hwAt(yFar), yFar, paint)
        }

        drawSegment(yBottom, y05, redPaint)
        drawSegment(y05, y10, amberPaint)
        drawSegment(y10, y20, yellowPaint)
        drawSegment(y20, y30, greenPaint)

        // Cross-bars with distance labels
        fun drawTick(y: Float, label: String, paint: Paint) {
            val hw = hwAt(y)
            canvas.drawLine(cx - hw, y, cx + hw, y, paint)

            val tw = labelPaint.measureText(label)
            val padH = 10f
            val tx = (cx + hw + 12f).coerceAtMost(w - tw - padH * 2f)
            val ty = y + 9f
            canvas.drawRoundRect(
                tx - padH,
                ty - 25f,
                tx + tw + padH,
                ty + 7f,
                8f,
                8f,
                labelBgPaint
            )
            canvas.drawText(label, tx, ty, labelPaint)
        }

        drawTick(y05, "0.5m", redPaint)
        drawTick(y10, "1.0m", amberPaint)
        drawTick(y20, "2.0m", yellowPaint)
        drawTick(y30, "3.0m", greenPaint)
    }
}
