package com.fogclear.rearcam

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.os.Bundle
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Launcher Icon 2: "Rear Cam"
 * Opens directly into a full-screen mirrored rear-camera view without needing
 * to put the car into Reverse gear.
 *
 * Supports:
 *   1. Direct Android Camera API feed (cycles Cam 0, 1, 2... for units that
 *      expose the yellow RCA/AV-IN decoder or USB camera to Android).
 *   2. One-tap "Open AV-IN" launcher that finds hidden vendor AV-IN / AUX /
 *      F-CAM / Rear-Cam apps on TS10, FYT, Topway, Allwinner, and XY Auto panels.
 *
 * Note: For RCA reverse cameras, the camera's +12V power wire must be wired to
 * ACC (ignition 12V) instead of the reverse tail-light bulb so it stays powered
 * while driving forward.
 */
@Suppress("DEPRECATION")
class RearCamActivity : AppCompatActivity(), TextureView.SurfaceTextureListener {

    private lateinit var preview: TextureView
    private lateinit var guides: ParkingGuidesView
    private lateinit var tvStatus: TextView
    private lateinit var btnSwitchCam: Button
    private lateinit var btnMirror: Button
    private lateinit var btnGuides: Button

    private var camera: Camera? = null
    private var currentCamId = 0
    private var mirrorOn = true
    private var guidesOn = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_rear_cam)

        preview = findViewById(R.id.cameraPreview)
        guides = findViewById(R.id.parkingGuides)
        tvStatus = findViewById(R.id.tvStatus)
        btnSwitchCam = findViewById(R.id.btnSwitchCam)
        btnMirror = findViewById(R.id.btnMirror)
        btnGuides = findViewById(R.id.btnGuides)

        preview.scaleX = -1f // Start mirrored like a real rear-view mirror
        preview.surfaceTextureListener = this

        btnSwitchCam.setOnClickListener {
            val count = Camera.getNumberOfCameras()
            if (count <= 0) {
                tvStatus.visibility = View.VISIBLE
                tvStatus.text = "No standard Android camera found.\nTap \"Open AV-IN\" to launch your head unit's RCA camera app."
                return@setOnClickListener
            }
            currentCamId = (currentCamId + 1) % count
            btnSwitchCam.text = "Cam $currentCamId"
            openCamera(currentCamId)
        }

        btnMirror.setOnClickListener {
            mirrorOn = !mirrorOn
            preview.scaleX = if (mirrorOn) -1f else 1f
            btnMirror.text = if (mirrorOn) "Mirror: ON" else "Mirror: OFF"
        }

        btnGuides.setOnClickListener {
            guidesOn = !guidesOn
            guides.visibility = if (guidesOn) View.VISIBLE else View.GONE
            btnGuides.text = if (guidesOn) "Guides: ON" else "Guides: OFF"
        }

        findViewById<Button>(R.id.btnAvIn).setOnClickListener {
            launchVendorAvIn()
        }

        findViewById<Button>(R.id.btnClose).setOnClickListener {
            finish()
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 101)
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera(currentCamId)
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        releaseCamera()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}

    private fun openCamera(camId: Int) {
        releaseCamera()
        val total = Camera.getNumberOfCameras()
        if (total == 0) {
            tvStatus.visibility = View.VISIBLE
            tvStatus.text = "No Camera API device exposed.\nTap \"Open AV-IN\" to view your yellow RCA camera."
            return
        }
        try {
            val cam = Camera.open(camId)
            camera = cam
            preview.surfaceTexture?.let { cam.setPreviewTexture(it) }
            cam.startPreview()
            btnSwitchCam.text = "Cam $camId"
            tvStatus.visibility = View.GONE
        } catch (e: Exception) {
            tvStatus.visibility = View.VISIBLE
            tvStatus.text = "Could not open Cam $camId.\nTry tapping \"Cam\" to cycle, or tap \"Open AV-IN\"."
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

    /**
     * Scans installed apps for common Android head-unit AV-IN / AUX / Back-Cam
     * activities (used when the yellow RCA decoder chip is locked behind a
     * manufacturer system app instead of standard Android Camera API).
     */
    private fun launchVendorAvIn() {
        val keywords = listOf("avin", "av_in", "av-in", "aux", "fcam", "f-cam", "rearcam", "backcar", "camera", "dvr", "cvbs")
        val pm = packageManager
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
            val target = candidates[0].activityInfo
            pm.getLaunchIntentForPackage(target.packageName)?.let { startActivity(it) }
            return
        }

        val labels = candidates.map { it.loadLabel(pm).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Select Head-Unit Camera / AV-IN")
            .setItems(labels) { _, idx ->
                val pkg = candidates[idx].activityInfo.packageName
                pm.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
            }
            .show()
    }

    override fun onPause() {
        super.onPause()
        releaseCamera()
    }

    override fun onResume() {
        super.onResume()
        if (preview.isAvailable && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera(currentCamId)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (preview.isAvailable) openCamera(currentCamId)
        }
    }
}
