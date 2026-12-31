package com.fogclear.rearcam

import android.Manifest
import android.animation.ValueAnimator
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.graphics.Color
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Launcher Icon 2: "Rear Cam"
 * Full-screen mirrored rear-camera view without shifting into Reverse.
 *
 * Includes:
 *   - Remembers last working Camera ID & vendor AV-IN package
 *   - Auto-hiding HUD controls (tap to show/hide)
 *   - One-tap Snapshot saved to Pictures/RearCam with shutter flash
 *   - Pinch-to-Zoom & double-tap reset
 *   - Flip Vertical toggle (for inverted rear camera mounts)
 *   - Auto-Close Timer (OFF / 30s / 60s) with live countdown
 *   - Calibratable perspective distance lines (0.5m / 1.0m / 2.0m / 3.0m)
 *   - Night-Boost, Auto-Reconnect, and optional Beta motion beep
 */
@Suppress("DEPRECATION")
class RearCamActivity : AppCompatActivity(), TextureView.SurfaceTextureListener {

    private val prefs by lazy { getSharedPreferences("rearcam_prefs", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var rootContainer: FrameLayout
    private lateinit var preview: TextureView
    private lateinit var guides: ParkingGuidesView
    private lateinit var objectOverlay: ObjectOverlayView
    private lateinit var shutterFlash: View
    private lateinit var hudScroll: HorizontalScrollView
    private lateinit var tvStatus: TextView
    private lateinit var tvBadge: TextView
    private lateinit var tvTimer: TextView
    private lateinit var tvNightPill: TextView
    private lateinit var tvLeftAlert: TextView
    private lateinit var tvRightAlert: TextView
    private lateinit var btnSwitchCam: TextView
    private lateinit var btnMirror: TextView
    private lateinit var btnFlipV: TextView
    private lateinit var btnNightBoost: TextView
    private lateinit var btnGuides: TextView
    private lateinit var btnTimer: TextView
    private lateinit var btnBlindSpot: TextView
    private lateinit var btnProximity: TextView

    private lateinit var scaleDetector: ScaleGestureDetector
    private lateinit var gestureDetector: GestureDetector

    private var camera: Camera? = null
    private var currentCamId = 0
    private var mirrorOn = true
    private var flipVOn = false
    private var guidesOn = true
    private var nightBoostOn = false
    private var proximityEnabled = false
    private var autoCloseSeconds = 0 // 0 = OFF, 30, 60
    private var remainingCloseSeconds = 0
    private var zoomFactor = 1.0f
    private var blindSpotMode = 0 // 0 = Center, 1 = Left corner, 2 = Right corner
    private var hudVisible = true
    private var reconnectDelayMs = 800L
    private var splashDismissed = false
    private var prevMotionSample: IntArray? = null
    private var prevLeftEdgeSample: IntArray? = null
    private var prevRightEdgeSample: IntArray? = null
    private var lastBeepMs = 0L
    private var lastSideAlertMs = 0L
    private var toneGen: ToneGenerator? = null
    private var yoloDetector: YoloDetector? = null
    private val aiExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var aiBusy = false
    private var closeHazardStreak = 0 // 2-frame debounce cuts false beep spikes

    private val hideHudRunnable = Runnable { setHudVisible(false) }

    private val reconnectRunnable = Runnable {
        if (!isFinishing && preview.isAvailable && hasCameraPermission()) {
            openCamera(currentCamId)
        }
    }

    private val autoCloseTickRunnable = object : Runnable {
        override fun run() {
            if (autoCloseSeconds <= 0) {
                tvTimer.visibility = View.GONE
                return
            }
            if (remainingCloseSeconds <= 0) {
                finish()
                return
            }
            tvTimer.text = "${remainingCloseSeconds}s"
            tvTimer.visibility = View.VISIBLE
            remainingCloseSeconds--
            handler.postDelayed(this, 1000L)
        }
    }

    private val proximityCheckRunnable = object : Runnable {
        override fun run() {
            if (camera != null && preview.isAvailable) {
                if (proximityEnabled) {
                    evaluateMotionProximity()
                }
                if (yoloDetector?.isReady == true && !aiBusy) {
                    runAiDetectionFrame()
                }
            }
            handler.postDelayed(this, 300L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_rear_cam)

        // Restore saved preferences
        currentCamId = prefs.getInt("last_cam_id", 0)
        mirrorOn = prefs.getBoolean("mirror_on", true)
        flipVOn = prefs.getBoolean("flip_v_on", false)
        guidesOn = prefs.getBoolean("guides_on", true)
        nightBoostOn = prefs.getBoolean("night_boost", false)
        proximityEnabled = prefs.getBoolean("proximity_beep", false)
        autoCloseSeconds = prefs.getInt("auto_close_sec", 0)

        rootContainer = findViewById(R.id.rootContainer)
        preview = findViewById(R.id.cameraPreview)
        guides = findViewById(R.id.parkingGuides)
        objectOverlay = findViewById(R.id.objectOverlay)
        shutterFlash = findViewById(R.id.shutterFlash)
        hudScroll = findViewById(R.id.hudScroll)
        tvStatus = findViewById(R.id.tvStatus)
        tvBadge = findViewById(R.id.tvBadge)
        tvTimer = findViewById(R.id.tvTimer)
        tvNightPill = findViewById(R.id.tvNightPill)
        tvLeftAlert = findViewById(R.id.tvLeftAlert)
        tvRightAlert = findViewById(R.id.tvRightAlert)
        btnSwitchCam = findViewById(R.id.btnSwitchCam)
        btnMirror = findViewById(R.id.btnMirror)
        btnFlipV = findViewById(R.id.btnFlipV)
        btnNightBoost = findViewById(R.id.btnNightBoost)
        btnGuides = findViewById(R.id.btnGuides)
        btnTimer = findViewById(R.id.btnTimer)
        btnBlindSpot = findViewById(R.id.btnBlindSpot)
        btnProximity = findViewById(R.id.btnProximity)

        guides.topYFraction = prefs.getFloat("guide_top_y", 0.50f)
        guides.bottomHalfWidth = prefs.getFloat("guide_half_w", 0.39f)
        guides.perspectivePower = prefs.getFloat("guide_persp", 1.65f)
        guides.visibility = if (guidesOn) View.VISIBLE else View.GONE

        applyPreviewTransform()
        applyNightBoost(nightBoostOn)
        updateToggleLabels()
        setupTouchGestures()
        preview.surfaceTextureListener = this

        btnSwitchCam.setOnClickListener {
            scheduleHudAutoHide()
            val count = Camera.getNumberOfCameras()
            if (count <= 0) {
                tvStatus.visibility = View.VISIBLE
                tvStatus.text = "No standard Android camera found.\nTap \"AV-IN\" to launch your head unit's RCA camera app."
                return@setOnClickListener
            }
            currentCamId = (currentCamId + 1) % count
            prefs.edit().putInt("last_cam_id", currentCamId).apply()
            openCamera(currentCamId)
        }

        findViewById<TextView>(R.id.btnSnapshot).setOnClickListener {
            scheduleHudAutoHide()
            captureSnapshot()
        }

        btnMirror.setOnClickListener {
            scheduleHudAutoHide()
            mirrorOn = !mirrorOn
            prefs.edit().putBoolean("mirror_on", mirrorOn).apply()
            applyPreviewTransform()
            updateToggleLabels()
        }

        btnFlipV.setOnClickListener {
            scheduleHudAutoHide()
            flipVOn = !flipVOn
            prefs.edit().putBoolean("flip_v_on", flipVOn).apply()
            applyPreviewTransform()
            updateToggleLabels()
        }

        btnNightBoost.setOnClickListener {
            scheduleHudAutoHide()
            nightBoostOn = !nightBoostOn
            prefs.edit().putBoolean("night_boost", nightBoostOn).apply()
            applyNightBoost(nightBoostOn)
            updateToggleLabels()
        }

        btnGuides.setOnClickListener {
            scheduleHudAutoHide()
            guidesOn = !guidesOn
            prefs.edit().putBoolean("guides_on", guidesOn).apply()
            guides.visibility = if (guidesOn) View.VISIBLE else View.GONE
            updateToggleLabels()
        }

        findViewById<TextView>(R.id.btnCalibrate).setOnClickListener {
            handler.removeCallbacks(hideHudRunnable)
            showCalibrationDialog()
        }

        btnTimer.setOnClickListener {
            scheduleHudAutoHide()
            autoCloseSeconds = when (autoCloseSeconds) {
                0 -> 30
                30 -> 60
                else -> 0
            }
            prefs.edit().putInt("auto_close_sec", autoCloseSeconds).apply()
            restartAutoCloseTimer()
            updateToggleLabels()
        }

        btnBlindSpot.setOnClickListener {
            scheduleHudAutoHide()
            blindSpotMode = (blindSpotMode + 1) % 3
            zoomFactor = if (blindSpotMode == 0) 1.0f else 1.75f
            applyPreviewTransform()
            updateToggleLabels()
            val label = when (blindSpotMode) {
                1 -> "LEFT BLIND SPOT"
                2 -> "RIGHT BLIND SPOT"
                else -> "CENTER VIEW"
            }
            tvBadge.text = label
            tvBadge.visibility = if (blindSpotMode == 0) View.GONE else View.VISIBLE
        }

        btnProximity.setOnClickListener {
            scheduleHudAutoHide()
            proximityEnabled = !proximityEnabled
            prefs.edit().putBoolean("proximity_beep", proximityEnabled).apply()
            updateToggleLabels()
            if (proximityEnabled) {
                Toast.makeText(
                    this,
                    "Beta camera motion beep ON (not a replacement for parking sensors!)",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                tvBadge.visibility = View.GONE
            }
        }

        findViewById<TextView>(R.id.btnAvIn).setOnClickListener {
            scheduleHudAutoHide()
            launchVendorAvIn()
        }

        findViewById<TextView>(R.id.btnClose).setOnClickListener {
            finish()
        }

        toneGen = try {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
        } catch (_: Exception) {
            null
        }
        // Load YOLO off the main thread so the camera opens instantaneously!
        playSplashIntro()
        aiExecutor.execute {
            val detector = YoloDetector(this)
            yoloDetector = detector
            handler.post {
                val badge = findViewById<TextView>(R.id.splashBadge)
                if (detector.isReady) badge.text = "AI ASSIST  •  READY"
            }
        }

        if (!hasCameraPermission()) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 101)
        }
        restartAutoCloseTimer()
        scheduleHudAutoHide()
    }

    private fun setupTouchGestures() {
        scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    zoomFactor = (zoomFactor * detector.scaleFactor).coerceIn(1.0f, 3.0f)
                    applyPreviewTransform()
                    tvBadge.text = String.format(Locale.US, "ZOOM %.1fx", zoomFactor)
                    tvBadge.visibility = if (zoomFactor > 1.05f) View.VISIBLE else View.GONE
                    return true
                }
            }
        )

        gestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    setHudVisible(!hudVisible)
                    return true
                }

                override fun onDoubleTap(e: MotionEvent): Boolean {
                    zoomFactor = 1.0f
                    blindSpotMode = 0
                    applyPreviewTransform()
                    updateToggleLabels()
                    tvBadge.visibility = View.GONE
                    Toast.makeText(this@RearCamActivity, "View reset", Toast.LENGTH_SHORT).show()
                    return true
                }
            }
        )

        rootContainer.setOnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun applyPreviewTransform() {
        preview.scaleX = (if (mirrorOn) -1f else 1f) * zoomFactor
        preview.scaleY = (if (flipVOn) -1f else 1f) * zoomFactor
        val maxShift = preview.width * 0.32f
        preview.translationX = when (blindSpotMode) {
            1 -> maxShift
            2 -> -maxShift
            else -> 0f
        }
    }

    private fun captureSnapshot() {
        if (!preview.isAvailable || camera == null) {
            Toast.makeText(this, "No active camera frame to save.", Toast.LENGTH_SHORT).show()
            return
        }
        val bmp = preview.bitmap ?: run {
            Toast.makeText(this, "Could not capture frame.", Toast.LENGTH_SHORT).show()
            return
        }

        // Visual shutter flash
        shutterFlash.visibility = View.VISIBLE
        shutterFlash.alpha = 0.7f
        shutterFlash.animate().alpha(0f).setDuration(220).withEndAction {
            shutterFlash.visibility = View.GONE
        }.start()

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val filename = "RearCam_$stamp.jpg"

        val saved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/RearCam")
                }
                val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                uri?.let {
                    contentResolver.openOutputStream(it)?.use { os ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, os)
                    }
                    true
                } ?: false
            } else {
                val dir = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "RearCam")
                dir.mkdirs()
                val outFile = File(dir, filename)
                FileOutputStream(outFile).use { os ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 92, os)
                }
                true
            }
        } catch (_: Exception) {
            false
        } finally {
            bmp.recycle()
        }

        Toast.makeText(
            this,
            if (saved) "Saved $filename" else "Failed to save snapshot",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun restartAutoCloseTimer() {
        handler.removeCallbacks(autoCloseTickRunnable)
        if (autoCloseSeconds > 0) {
            remainingCloseSeconds = autoCloseSeconds
            handler.post(autoCloseTickRunnable)
        } else {
            tvTimer.visibility = View.GONE
        }
    }

    private fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    private fun applyTileStyle(view: TextView, active: Boolean) {
        view.setBackgroundResource(
            if (active) R.drawable.bg_dock_item_active_cyan else R.drawable.bg_dock_item
        )
        view.setTextColor(
            Color.parseColor(if (active) "#00E5FF" else "#E6EDF5")
        )
    }

    private fun updateToggleLabels() {
        btnSwitchCam.text = "Cam $currentCamId"
        btnMirror.text = "Mirror"
        btnFlipV.text = "Flip V"
        btnNightBoost.text = "Night"
        btnGuides.text = "Guides"
        btnTimer.text = if (autoCloseSeconds > 0) "${autoCloseSeconds}s" else "Timer"
        btnBlindSpot.text = when (blindSpotMode) {
            1 -> "View: L"
            2 -> "View: R"
            else -> "View: C"
        }
        btnProximity.text = if (proximityEnabled) "Beep ON" else "Beep"

        applyTileStyle(btnMirror, mirrorOn)
        applyTileStyle(btnFlipV, flipVOn)
        applyTileStyle(btnNightBoost, nightBoostOn)
        applyTileStyle(btnGuides, guidesOn)
        applyTileStyle(btnTimer, autoCloseSeconds > 0)
        applyTileStyle(btnBlindSpot, blindSpotMode != 0)
        applyTileStyle(btnProximity, proximityEnabled)
        tvNightPill.visibility = if (nightBoostOn) View.VISIBLE else View.GONE
    }

    private fun applyNightBoost(enabled: Boolean) {
        val lp = window.attributes
        lp.screenBrightness = if (enabled) 1.0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = lp
        preview.alpha = if (enabled) 1.0f else 0.96f
    }

    private fun setHudVisible(visible: Boolean) {
        hudVisible = visible
        hudScroll.animate().alpha(if (visible) 1f else 0f).setDuration(220).withStartAction {
            if (visible) hudScroll.visibility = View.VISIBLE
        }.withEndAction {
            if (!visible) hudScroll.visibility = View.GONE
        }.start()
        if (visible) scheduleHudAutoHide() else handler.removeCallbacks(hideHudRunnable)
    }

    private fun scheduleHudAutoHide() {
        handler.removeCallbacks(hideHudRunnable)
        handler.postDelayed(hideHudRunnable, 4000L)
    }

    private fun showCalibrationDialog() {
        guidesOn = true
        guides.visibility = View.VISIBLE
        updateToggleLabels()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }

        val lblTop = TextView(this).apply { text = "Horizon Height (align 3.0m mark)" }
        val seekTop = SeekBar(this).apply {
            max = 48
            progress = ((guides.topYFraction - 0.30f) * 100f).toInt().coerceIn(0, 48)
        }
        seekTop.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                guides.topYFraction = 0.30f + (p / 100f)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val lblWidth = TextView(this).apply { text = "Bumper Width (align car width)" }
        val seekWidth = SeekBar(this).apply {
            max = 30
            progress = ((guides.bottomHalfWidth - 0.18f) * 100f).toInt().coerceIn(0, 30)
        }
        seekWidth.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                guides.bottomHalfWidth = 0.18f + (p / 100f)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val lblPersp = TextView(this).apply { text = "Perspective Curve (match 0.5m / 1.0m tape)" }
        val seekPersp = SeekBar(this).apply {
            max = 160
            progress = ((guides.perspectivePower - 1.0f) * 100f).toInt().coerceIn(0, 160)
        }
        seekPersp.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                guides.perspectivePower = 1.0f + (p / 100f)
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        layout.addView(lblTop)
        layout.addView(seekTop)
        layout.addView(lblWidth)
        layout.addView(seekWidth)
        layout.addView(lblPersp)
        layout.addView(seekPersp)

        AlertDialog.Builder(this)
            .setTitle("Calibrate Distance Lines")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                prefs.edit()
                    .putFloat("guide_top_y", guides.topYFraction)
                    .putFloat("guide_half_w", guides.bottomHalfWidth)
                    .putFloat("guide_persp", guides.perspectivePower)
                    .apply()
                scheduleHudAutoHide()
            }
            .setNeutralButton("Reset") { _, _ ->
                guides.topYFraction = 0.50f
                guides.bottomHalfWidth = 0.39f
                guides.perspectivePower = 1.65f
                prefs.edit()
                    .putFloat("guide_top_y", 0.50f)
                    .putFloat("guide_half_w", 0.39f)
                    .putFloat("guide_persp", 1.65f)
                    .apply()
                scheduleHudAutoHide()
            }
            .show()
    }

    private fun evaluateMotionProximity() {
        val bmp: Bitmap = preview.getBitmap(48, 27) ?: return
        val bw = bmp.width
        val bh = bmp.height

        fun lumaOf(c: Int): Int {
            return ((c shr 16) and 0xFF) * 3 / 10 + ((c shr 8) and 0xFF) * 6 / 10 + (c and 0xFF) / 10
        }

        // 1. Center bumper zone (approximate approach beep)
        val yStart = (bh * 0.58f).toInt()
        val sample = IntArray(bw * (bh - yStart))
        var idx = 0
        for (y in yStart until bh) {
            for (x in 0 until bw) {
                sample[idx++] = lumaOf(bmp.getPixel(x, y))
            }
        }

        // 2. Left & Right cross-traffic blind-spot strips (RCTA-style arrows)
        val edgeW = (bw * 0.22f).toInt().coerceAtLeast(6)
        val yTop = (bh * 0.25f).toInt()
        val yBot = (bh * 0.85f).toInt()
        val leftSample = IntArray(edgeW * (yBot - yTop))
        val rightSample = IntArray(edgeW * (yBot - yTop))
        var li = 0
        var ri = 0
        for (y in yTop until yBot) {
            for (x in 0 until edgeW) {
                leftSample[li++] = lumaOf(bmp.getPixel(x, y))
            }
            for (x in (bw - edgeW) until bw) {
                rightSample[ri++] = lumaOf(bmp.getPixel(x, y))
            }
        }
        bmp.recycle()

        fun diffRatio(cur: IntArray, prev: IntArray?): Float {
            if (prev == null || prev.size != cur.size) return 0f
            var changed = 0
            for (i in cur.indices) {
                if (abs(cur[i] - prev[i]) > 28) changed++
            }
            return changed.toFloat() / cur.size.toFloat()
        }

        val centerRatio = diffRatio(sample, prevMotionSample)
        val leftRatio = diffRatio(leftSample, prevLeftEdgeSample)
        val rightRatio = diffRatio(rightSample, prevRightEdgeSample)
        prevMotionSample = sample
        prevLeftEdgeSample = leftSample
        prevRightEdgeSample = rightSample

        val now = System.currentTimeMillis()
        if (centerRatio > 0.24f && now - lastBeepMs > 900L) {
            lastBeepMs = now
            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            tvBadge.text = "MOTION NEAR BUMPER (APPROX)"
            tvBadge.visibility = View.VISIBLE
            handler.postDelayed({
                if (System.currentTimeMillis() - lastBeepMs >= 1100L && blindSpotMode == 0) {
                    tvBadge.visibility = View.GONE
                }
            }, 1200L)
        }

        // Flash amber cross-traffic side arrows independently
        if (leftRatio > 0.22f || rightRatio > 0.22f) {
            lastSideAlertMs = now
            tvLeftAlert.visibility = if (leftRatio > 0.22f) View.VISIBLE else View.GONE
            tvRightAlert.visibility = if (rightRatio > 0.22f) View.VISIBLE else View.GONE
            handler.postDelayed({
                if (System.currentTimeMillis() - lastSideAlertMs >= 850L) {
                    tvLeftAlert.visibility = View.GONE
                    tvRightAlert.visibility = View.GONE
                }
            }, 900L)
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (hasCameraPermission()) openCamera(currentCamId)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        releaseCamera()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (!splashDismissed) dismissSplash()
    }

    private fun openCamera(camId: Int) {
        handler.removeCallbacks(reconnectRunnable)
        releaseCamera()
        val total = Camera.getNumberOfCameras()
        if (total == 0) {
            tvStatus.visibility = View.VISIBLE
            tvStatus.text = "No Camera API device exposed.\nTap \"AV-IN\" to view your yellow RCA camera."
            return
        }
        val safeId = camId.coerceIn(0, total - 1)
        try {
            val cam = Camera.open(safeId)
            camera = cam
            preview.surfaceTexture?.let { cam.setPreviewTexture(it) }
            cam.startPreview()
            currentCamId = safeId
            prefs.edit().putInt("last_cam_id", safeId).apply()
            reconnectDelayMs = 800L
            btnSwitchCam.text = "Cam $safeId"
            tvStatus.visibility = View.GONE
        } catch (_: Exception) {
            tvStatus.visibility = View.VISIBLE
            tvStatus.text = "Cam $safeId disconnected — retrying…\n(Or tap \"AV-IN\" for RCA camera)"
            handler.postDelayed(reconnectRunnable, reconnectDelayMs)
            reconnectDelayMs = (reconnectDelayMs * 2L).coerceAtMost(5000L)
        }
    }

    private fun releaseCamera() {
        try {
            camera?.stopPreview()
            camera?.release()
        } catch (_: Exception) {
        }
        camera = null
    }

    private fun launchVendorAvIn() {
        val pm = packageManager
        val savedPkg = prefs.getString("last_avin_pkg", null)
        if (!savedPkg.isNullOrEmpty()) {
            val savedIntent = pm.getLaunchIntentForPackage(savedPkg)
            if (savedIntent != null) {
                startActivity(savedIntent)
                return
            }
        }

        val keywords = listOf("avin", "av_in", "av-in", "aux", "fcam", "f-cam", "rearcam", "backcar", "camera", "dvr", "cvbs")
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = pm.queryIntentActivities(intent, 0)
            .filter { info ->
                val pkg = info.activityInfo.packageName.lowercase()
                val label = info.loadLabel(pm).toString().lowercase()
                pkg != packageName && keywords.any { pkg.contains(it) || label.contains(it) }
            }

        if (candidates.isEmpty()) {
            Toast.makeText(
                this,
                "No built-in AV-IN app found. Ensure rear cam power is on ACC 12V.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (candidates.size == 1) {
            val pkg = candidates[0].activityInfo.packageName
            prefs.edit().putString("last_avin_pkg", pkg).apply()
            pm.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
            return
        }

        val labels = candidates.map { it.loadLabel(pm).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Select Head-Unit Camera / AV-IN")
            .setItems(labels) { _, idx ->
                val pkg = candidates[idx].activityInfo.packageName
                prefs.edit().putString("last_avin_pkg", pkg).apply()
                pm.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
            }
            .show()
    }

    private fun playSplashIntro() {
        val overlay = findViewById<FrameLayout>(R.id.splashOverlay)
        val center = findViewById<LinearLayout>(R.id.splashCenter)
        val track = findViewById<FrameLayout>(R.id.splashTrack)
        val fill = findViewById<View>(R.id.splashProgressFill)
        val badge = findViewById<TextView>(R.id.splashBadge)

        badge.text = "CAMERA  •  STARTING"
        center.alpha = 1f
        center.scaleX = 0.96f
        center.scaleY = 0.96f
        center.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        track.post {
            val targetW = (track.width - 2).coerceAtLeast(1)
            ValueAnimator.ofInt(0, targetW).apply {
                duration = 380L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val lp = fill.layoutParams
                    lp.width = anim.animatedValue as Int
                    fill.layoutParams = lp
                }
            }.start()
        }

        // Hard cap so even without a camera the splash clears in < 0.55s
        handler.postDelayed({ dismissSplash() }, 550L)
    }

    private fun dismissSplash() {
        if (splashDismissed) return
        splashDismissed = true
        val overlay = findViewById<FrameLayout>(R.id.splashOverlay)
        overlay.animate()
            .alpha(0f)
            .setDuration(160L)
            .withEndAction { overlay.visibility = View.GONE }
            .start()
    }

    private fun runAiDetectionFrame() {
        val detector = yoloDetector ?: return
        if (!detector.isReady || !preview.isAvailable) return
        val bmp = preview.getBitmap(320, 320) ?: return
        val vw = preview.width
        val vh = preview.height
        val guideTopY = guides.topYFraction
        val guidePersp = guides.perspectivePower
        aiBusy = true
        aiExecutor.execute {
            try {
                val results = detector.detect(bmp, vw, vh, guideTopY, guidePersp)
                handler.post {
                    objectOverlay.updateDetections(results)
                    val closest = results.mapNotNull { it.distanceMeters }.minOrNull()
                    if (closest != null && closest < 1.2f) {
                        closeHazardStreak++
                    } else {
                        closeHazardStreak = 0
                    }
                    // Require 2 consecutive frames < 1.2m before beeping (anti-false-alarm debounce)
                    if (proximityEnabled && closeHazardStreak >= 2) {
                        val now = System.currentTimeMillis()
                        if (now - lastBeepMs > 700L) {
                            lastBeepMs = now
                            toneGen?.startTone(ToneGenerator.TONE_PROP_BEEP, 130)
                        }
                    }
                }
            } finally {
                bmp.recycle()
                aiBusy = false
            }
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(hideHudRunnable)
        handler.removeCallbacks(reconnectRunnable)
        handler.removeCallbacks(proximityCheckRunnable)
        handler.removeCallbacks(autoCloseTickRunnable)
        releaseCamera()
    }

    override fun onResume() {
        super.onResume()
        if (preview.isAvailable && hasCameraPermission()) {
            openCamera(currentCamId)
        }
        handler.postDelayed(proximityCheckRunnable, 400L)
        restartAutoCloseTimer()
        scheduleHudAutoHide()
    }

    override fun onDestroy() {
        super.onDestroy()
        yoloDetector?.close()
        yoloDetector = null
        aiExecutor.shutdownNow()
        toneGen?.release()
        toneGen = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (preview.isAvailable) openCamera(currentCamId)
        }
    }
}
