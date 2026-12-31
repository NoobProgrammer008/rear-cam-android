package com.fogclear.rearcam

/**
 * Monocular pinhole-camera distance estimator for rear-view object detections.
 *
 * Formula:
 *   distance_m = (realObjectHeight_m * focalLengthPx) / boxHeightPx
 *
 * Note: This is an *approximate* estimate based on typical object sizes.
 * Calibrate `focalLengthPx` once by placing a known object at 2.0m behind the bumper.
 */
object DistanceEstimator {

    // Approximate real-world heights (meters) for common rear-camera classes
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

    /**
     * Default normalized focal length factor relative to frame height.
     * Tune once per camera lens (wide-angle 150-170° dashcams use ~0.48 - 0.65).
     */
    var focalFactor: Float = 0.58f

    fun estimateMeters(label: String, boxHeightPx: Float, frameHeightPx: Int): Float? {
        if (boxHeightPx <= 8f || frameHeightPx <= 0) return null
        val realH = REAL_HEIGHTS_M[label.lowercase()] ?: return null
        val focalPx = frameHeightPx * focalFactor
        val meters = (realH * focalPx) / boxHeightPx
        return meters.coerceIn(0.3f, 25.0f)
    }

    fun isSupportedClass(label: String): Boolean {
        return REAL_HEIGHTS_M.containsKey(label.lowercase())
    }
}
