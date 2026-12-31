package com.fogclear.rearcam

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class DetectedHazard(
    val label: String,
    val confidence: Float,
    val boxNorm: RectF,          // Normalized [0..1] coordinates in view space
    val distanceMeters: Float? = null
)

/**
 * High-contrast automotive bounding-box & approximate distance overlay view
 * with temporal EMA smoothing to eliminate box/meter flicker between frames.
 *
 * Color-coded by urgency:
 *   - Red:   < 1.2m (close bumper hazard)
 *   - Amber: < 2.5m (caution)
 *   - Cyan:  >= 2.5m (tracking)
 */
class ObjectOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var detections: List<DetectedHazard> = emptyList()
    private val smoothAlpha = 0.45f // 0..1 (lower = smoother, higher = snappier)

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24f
        isFakeBoldText = true
    }

    fun updateDetections(items: List<DetectedHazard>) {
        if (items.isEmpty()) {
            detections = emptyList()
            invalidate()
            return
        }

        // Smooth each detection against its closest matching previous box
        val previous = detections
        val smoothed = items.map { cur ->
            val match = previous
                .filter { it.label == cur.label }
                .maxByOrNull { iou(it.boxNorm, cur.boxNorm) }

            if (match != null && iou(match.boxNorm, cur.boxNorm) > 0.25f) {
                val b = RectF(
                    lerp(match.boxNorm.left, cur.boxNorm.left),
                    lerp(match.boxNorm.top, cur.boxNorm.top),
                    lerp(match.boxNorm.right, cur.boxNorm.right),
                    lerp(match.boxNorm.bottom, cur.boxNorm.bottom)
                )
                val dist = when {
                    match.distanceMeters != null && cur.distanceMeters != null ->
                        lerp(match.distanceMeters, cur.distanceMeters)
                    else -> cur.distanceMeters
                }
                cur.copy(boxNorm = b, distanceMeters = dist)
            } else {
                cur
            }
        }

        detections = smoothed
        invalidate()
    }

    fun clear() {
        if (detections.isNotEmpty()) {
            detections = emptyList()
            invalidate()
        }
    }

    private fun lerp(prev: Float, cur: Float): Float {
        return prev + (cur - prev) * smoothAlpha
    }

    private fun iou(a: RectF, b: RectF): Float {
        val il = max(a.left, b.left)
        val it = max(a.top, b.top)
        val ir = min(a.right, b.right)
        val ib = min(a.bottom, b.bottom)
        val iw = max(0f, ir - il)
        val ih = max(0f, ib - it)
        val inter = iw * ih
        val union = (a.width() * a.height()) + (b.width() * b.height()) - inter
        return if (union <= 0f) 0f else inter / union
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || detections.isEmpty()) return

        for (item in detections) {
            val left = item.boxNorm.left * w
            val top = item.boxNorm.top * h
            val right = item.boxNorm.right * w
            val bottom = item.boxNorm.bottom * h

            val color = when {
                item.distanceMeters != null && item.distanceMeters < 1.2f -> Color.rgb(239, 68, 68)
                item.distanceMeters != null && item.distanceMeters < 2.5f -> Color.rgb(245, 158, 11)
                else -> Color.rgb(0, 229, 255)
            }

            boxPaint.color = color
            bgPaint.color = Color.argb(200, Color.red(color), Color.green(color), Color.blue(color))
            canvas.drawRoundRect(left, top, right, bottom, 10f, 10f, boxPaint)

            val distStr = item.distanceMeters?.let { String.format(Locale.US, " • %.1fm", it) } ?: ""
            val tag = "${item.label.uppercase(Locale.US)}$distStr"
            val tw = textPaint.measureText(tag)
            val ty = (top - 8f).coerceAtLeast(30f)
            canvas.drawRoundRect(left, ty - 26f, left + tw + 18f, ty + 6f, 8f, 8f, bgPaint)
            canvas.drawText(tag, left + 9f, ty, textPaint)
        }
    }
}
