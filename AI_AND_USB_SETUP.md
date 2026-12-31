# Optional AI Detection (`YOLOv11n`) & USB Camera (`AndroidUSBCamera`) Setup

This project already includes the clean UI & math layers:
- `DistanceEstimator.kt` — pinhole camera approximate distance calculator (`person`, `car`, `truck`, `bus`, `motorcycle`, `bicycle`, `dog`, `stop sign`).
- `ObjectOverlayView.kt` — color-coded bounding-box + distance-label overlay (`Red < 1.2m`, `Amber < 2.5m`, `Cyan >= 2.5m`).

The heavy ML model / native USB binaries are **kept optional** so your default Gradle build stays fast and never fails offline.

---

## Hardware Compatibility Check
| Feature | Special Camera Needed? | Head-Unit CPU / RAM Needed |
| :--- | :--- | :--- |
| **`Rear Cam` + Guides + RCTA + Blind Spot** | **No** (any RCA/USB/phone cam) | Any Android panel (`1–2 GB+`) |
| **`YOLOv11n` LiteRT / TFLite Object Detection** | **No** (works on normal single cam) | Smooth on modern phone / TS10 / UIS7862 (`4 GB+` RAM) |
| **`Depth Anything V2 Small` Monocular Depth** | **No** (works on normal single cam) | Modern Snapdragon / flagship chip recommended (slow on old T3/T5 panels) |
| **`AndroidUSBCamera` (`libausbc`)** | **USB/UVC camera** (or \$10 RCA→USB dongle) | Any Android panel with USB OTG |

---

## 1. Add On-Device `YOLOv11n` (LiteRT / TFLite)
1. Export a tiny INT8/FP16 model on your PC:
   ```bash
   pip install ultralytics
   yolo export model=yolo11n.pt format=tflite int8=True imgsz=320
   ```
2. Copy the generated `.tflite` file into:
   `D:\rear-cam-android\app\src\main\assets\yolo11n.tflite`
3. Add LiteRT dependency in `app/build.gradle.kts`:
   ```kotlin
   implementation("com.google.ai.edge.litert:litert:1.0.1")
   ```
4. Feed each detected bounding box into `DistanceEstimator.estimateMeters(...)` and pass the list to `ObjectOverlayView.updateDetections(...)`.

## 2. Add `AndroidUSBCamera` (For USB / UVC Rear Cams)
1. Add JitPack in `settings.gradle.kts`:
   ```kotlin
   maven { url = uri("https://jitpack.io") }
   ```
2. Add the active maintained fork (`ernestp/AndroidUSBCamera` or `jiangdongguo/AndroidUSBCamera`) in `app/build.gradle.kts`.
3. For a **yellow RCA camera** that you want to read directly in Kotlin (bypassing locked head-unit AV-IN apps), plug the yellow RCA cable into a cheap **USB EasyCap / UVC video capture dongle**.
