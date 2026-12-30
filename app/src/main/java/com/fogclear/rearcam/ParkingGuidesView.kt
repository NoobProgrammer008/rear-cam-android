package com.fogclear.rearcam

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * Draws classic trapezoidal parking guidelines (green / yellow / red zones)
 * over the full-screen rear camera feed.
 */
class ParkingGuidesView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val greenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 60, 220, 90)
        strokeWidth = 7f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val yellowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 255, 220, 0)
        strokeWidth = 7f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 255, 60, 60)
        strokeWidth = 9f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Far (Green)
        canvas.drawLine(w * 0.28f, h * 0.70f, w * 0.36f, h * 0.54f, greenPaint)
        canvas.drawLine(w * 0.72f, h * 0.70f, w * 0.64f, h * 0.54f, greenPaint)
        canvas.drawLine(w * 0.36f, h * 0.54f, w * 0.64f, h * 0.54f, greenPaint)

        // Caution (Yellow)
        canvas.drawLine(w * 0.20f, h * 0.84f, w * 0.28f, h * 0.70f, yellowPaint)
        canvas.drawLine(w * 0.80f, h * 0.84f, w * 0.72f, h * 0.70f, yellowPaint)
        canvas.drawLine(w * 0.28f, h * 0.70f, w * 0.72f, h * 0.70f, yellowPaint)

        // Bumper Zone (Red)
        canvas.drawLine(w * 0.12f, h * 0.96f, w * 0.20f, h * 0.84f, redPaint)
        canvas.drawLine(w * 0.88f, h * 0.96f, w * 0.80f, h * 0.84f, redPaint)
        canvas.drawLine(w * 0.20f, h * 0.84f, w * 0.80f, h * 0.84f, redPaint)
    }
}
