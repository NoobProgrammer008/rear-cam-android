package com.fogclear.rearcam

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight on-device YOLOv8n / YOLOv11n LiteRT (TFLite) object detector.
 *
 * Gracefully checks for `assets/yolo11n.tflite` at startup:
 *   - If missing, `isReady == false` and Rear Cam runs normally with zero crashes.
 *   - If present, detects road hazards (person, car, truck, bus, motorcycle,
 *     bicycle, dog, stop sign), applies NMS, and computes approximate distance
 *     via `DistanceEstimator`.
 */
class YoloDetector(
    context: Context,
    private val modelAssetName: String = "yolo11n.tflite",
    private val confidenceThreshold: Float = 0.38f,
    private val iouThreshold: Float = 0.45f
) {
    private var interpreter: Interpreter? = null
    private var inputSize: Int = 320
    var isReady: Boolean = false
        private set

    // Standard COCO-80 labels (indices 0..79)
    private val cocoLabels = arrayOf(
        "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck",
        "boat", "traffic light", "fire hydrant", "stop sign", "parking meter", "bench",
        "bird", "cat", "dog", "horse", "sheep", "cow", "elephant", "bear", "zebra",
        "giraffe", "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee",
        "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove",
        "skateboard", "surfboard", "tennis racket", "bottle", "wine glass", "cup",
        "fork", "knife", "spoon", "bowl", "banana", "apple", "sandwich", "orange",
        "broccoli", "carrot", "hot dog", "pizza", "donut", "cake", "chair", "couch",
        "potted plant", "bed", "dining table", "toilet", "tv", "laptop", "mouse",
        "remote", "keyboard", "cell phone", "microwave", "oven", "toaster", "sink",
        "refrigerator", "book", "clock", "vase", "scissors", "teddy bear", "hair drier",
        "toothbrush"
    )

    init {
        try {
            val modelBuffer = loadModelFile(context, modelAssetName)
            val options = Interpreter.Options().apply { setNumThreads(2) }
            val interp = Interpreter(modelBuffer, options)
            val inShape = interp.getInputTensor(0).shape() // [1, H, W, 3]
            if (inShape.size >= 3 && inShape[1] > 0) {
                inputSize = inShape[1]
            }
            interpreter = interp
            isReady = true
        } catch (_: Exception) {
            // Model asset not present yet — keep app working cleanly without AI boxes
            isReady = false
        }
    }

    private fun loadModelFile(context: Context, assetName: String): MappedByteBuffer {
        val afd = context.assets.openFd(assetName)
        FileInputStream(afd.fileDescriptor).use { fis ->
            val channel = fis.channel
            return channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength)
        }
    }

    fun detect(
        sourceBitmap: Bitmap,
        viewWidth: Int,
        viewHeight: Int,
        guideTopYFraction: Float = 0.50f,
        guidePerspectivePower: Float = 1.65f
    ): List<DetectedHazard> {
        val interp = interpreter ?: return emptyList()
        if (!isReady || viewWidth <= 0 || viewHeight <= 0) return emptyList()

        val scaled = Bitmap.createScaledBitmap(sourceBitmap, inputSize, inputSize, true)
        val inputBuffer = ByteBuffer.allocateDirect(4 * inputSize * inputSize * 3).apply {
            order(ByteOrder.nativeOrder())
        }
        val pixels = IntArray(inputSize * inputSize)
        scaled.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)
        scaled.recycle()

        for (p in pixels) {
            inputBuffer.putFloat(((p shr 16) and 0xFF) / 255.0f)
            inputBuffer.putFloat(((p shr 8) and 0xFF) / 255.0f)
            inputBuffer.putFloat((p and 0xFF) / 255.0f)
        }
        inputBuffer.rewind()

        // YOLOv8/YOLOv11 float output tensor: [1, 4 + numClasses, numAnchors]
        val outShape = interp.getOutputTensor(0).shape()
        if (outShape.size != 3) return emptyList()
        val channels = outShape[1]
        val anchors = outShape[2]
        val output = Array(1) { Array(channels) { FloatArray(anchors) } }

        try {
            interp.run(inputBuffer, output)
        } catch (_: Exception) {
            return emptyList()
        }

        val numClasses = channels - 4
        if (numClasses <= 0) return emptyList()

        val candidates = ArrayList<DetectedHazard>()
        for (a in 0 until anchors) {
            var bestScore = confidenceThreshold
            var bestCls = -1
            for (c in 0 until min(numClasses, cocoLabels.size)) {
                val score = output[0][4 + c][a]
                if (score > bestScore) {
                    bestScore = score
                    bestCls = c
                }
            }
            if (bestCls < 0) continue
            val label = cocoLabels[bestCls]
            if (!DistanceEstimator.isSupportedClass(label)) continue

            val cx = output[0][0][a]
            val cy = output[0][1][a]
            val bw = output[0][2][a]
            val bh = output[0][3][a]

            // Handle both normalized [0..1] and pixel-space [0..inputSize] coordinates
            val normScale = if (bw > 2f || bh > 2f || cx > 2f || cy > 2f) inputSize.toFloat() else 1f
            val nCx = cx / normScale
            val nCy = cy / normScale
            val nW = bw / normScale
            val nH = bh / normScale

            val left = (nCx - nW * 0.5f).coerceIn(0f, 1f)
            val top = (nCy - nH * 0.5f).coerceIn(0f, 1f)
            val right = (nCx + nW * 0.5f).coerceIn(0f, 1f)
            val bottom = (nCy + nH * 0.5f).coerceIn(0f, 1f)
            if (right <= left || bottom <= top) continue

            val boxHPx = (bottom - top) * viewHeight
            val distM = DistanceEstimator.estimateMeters(
                label = label,
                boxHeightPx = boxHPx,
                frameHeightPx = viewHeight,
                boxBottomNorm = bottom,
                topYFraction = guideTopYFraction,
                perspectivePower = guidePerspectivePower
            )
            candidates.add(DetectedHazard(label, bestScore, RectF(left, top, right, bottom), distM))
        }

        return nonMaxSuppression(candidates)
    }

    private fun nonMaxSuppression(items: List<DetectedHazard>): List<DetectedHazard> {
        val sorted = items.sortedByDescending { it.confidence }
        val kept = ArrayList<DetectedHazard>()
        for (item in sorted) {
            val overlaps = kept.any { it.label == item.label && iou(it.boxNorm, item.boxNorm) > iouThreshold }
            if (!overlaps) kept.add(item)
            if (kept.size >= 12) break
        }
        return kept
    }

    private fun iou(a: RectF, b: RectF): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = max(0f, interRight - interLeft)
        val interH = max(0f, interBottom - interTop)
        val interArea = interW * interH
        val unionArea = (a.width() * a.height()) + (b.width() * b.height()) - interArea
        return if (unionArea <= 0f) 0f else interArea / unionArea
    }

    fun close() {
        interpreter?.close()
        interpreter = null
        isReady = false
    }
}
