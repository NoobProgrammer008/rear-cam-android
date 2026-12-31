package com.fogclear.rearcam

import kotlin.math.pow

/**
 * Dual-mode monocular distance estimator for rear-view object detections:
 *
 *  1. **Ground-Plane Contact-Point (Primary — much more accurate across sizes!):**
 *     Uses the *bottom edge* of the bounding box (where tires/feet touch the road)
 *     mapped inversely through the user's calibrated perspective parking-line math
 *     (`topYFraction` = 3.0m mark, `perspectivePower` = lens curve).
 *
 *  2. **Pinhole Box-Height Fallback:**
 *     Used only when an object's base is above the calibrated horizon line.
 *
 * Note: Still an *approximate* estimate — never a substitute for ultrasonic sensors.
 */
object DistanceEstimator {

    // Approximate real-world heights (meters) for pinhole fallback
    private val REAL_HEIGHTS_M = mapOf(
        "person" to 1.70f,
        "car" to 1.48f,
        "truck" to 2.90f,
        "bus" to 3.10f,
        "motorcycle" to 1.25f,
        "bicycle" to 1.15f,
        "dog" to 0.55f,
        "stop sign" to 0.75f
    )

    var focalFactor: Float = 0.58f

    /**
     * Inverse of `ParkingGuidesView`'s perspective projection.
     * Returns approximate meters (0.3m .. 10.0m) from the bumper based on where
     * the object's base touches the ground plane.
     */
    fun estimateFromGroundPlane(
        boxBottomNorm: Float,
        topYFraction: Float = 0.50f,
        perspectivePower: Float = 1.65f,
        bottomYFraction: Float = 0.96f
    ): Float? {
        val span = (bottomYFraction - topYFraction).coerceAtLeast(0.08f)
        if (boxBottomNorm <= topYFraction - 0.12f) return null
        val proj = ((bottomYFraction - boxBottomNorm) / span).coerceIn(0f, 1.35f)
        // Forward formula: proj = 1 - (1 - dNorm)^p  =>  dNorm = 1 - (1 - proj)^(1/p)
        val p = perspectivePower.coerceIn(1.0f, 2.6f)
        val dNorm = if (proj >= 1.0f) {
            1.0f + (proj - 1.0f) * 2.2f
        } else {
            1f - (1f - proj).pow(1f / p)
        }
        return (dNorm * 3.0f).coerceIn(0.3f, 12.0f)
    }

    /**
     * Combined estimator: prefers calibrated ground-plane contact point,
     * falling back to pinhole box-height only when the base is too high in frame.
     */
    fun estimateMeters(
        label: String,
        boxHeightPx: Float,
        frameHeightPx: Int,
        boxBottomNorm: Float? = null,
        topYFraction: Float = 0.50f,
        perspectivePower: Float = 1.65f
    ): Float? {
        if (boxBottomNorm != null) {
            val groundM = estimateFromGroundPlane(boxBottomNorm, topYFraction, perspectivePower)
            if (groundM != null) return groundM
        }
        if (boxHeightPx <= 8f || frameHeightPx <= 0) return null
        val realH = REAL_HEIGHTS_M[label.lowercase()] ?: return null
        val focalPx = frameHeightPx * focalFactor
        return ((realH * focalPx) / boxHeightPx).coerceIn(0.3f, 25.0f)
    }

    fun isSupportedClass(label: String): Boolean {
        return REAL_HEIGHTS_M.containsKey(label.lowercase())
    }
}
