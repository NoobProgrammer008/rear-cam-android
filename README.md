# FogClear + One-Tap Rear Cam (Android Car Panel App)

A lightweight native Android (Kotlin) project built specifically for **Android car head units** with a **yellow RCA / AV-IN or USB rear camera**.

## Previews
| Splash Screen (Concept C) | Rear Cam HUD | Selected Icon (`F`) |
| :---: | :---: | :---: |
| ![Splash Concept C](docs/screenshots/splash_concept_c.jpg) | ![Rear Cam HUD](docs/screenshots/rear_cam_hud_concept.jpg) | ![Icon Concepts E-H](docs/screenshots/icon_concepts_e_h.jpg) |

Installing this single APK adds **two separate icons** to your Android car panel home screen:
1. **`FogClear`** — Opens the **FogClear Vision** HUD (and includes a one-tap **↺ Rear Cam** button right inside the app).
2. **`Rear Cam`** — Opens **directly** into full-screen mirrored rear camera view with parking guidelines—**without shifting into Reverse**.

---

## Important Wiring Note (Yellow RCA Back Camera)
- If your rear camera’s **`+12V` red power wire** is tapped into the **reverse light bulb**, it physically has no power until you shift into Reverse.
- To view it anytime while driving forward, have a car electrician move that single power wire to **ACC (ignition 12V)**.
- Some Android head units (TS10, FYT, Topway, Allwinner, XY Auto) lock their yellow RCA chip behind a built-in system app instead of Android's standard Camera API—that's why the **Rear Cam** screen includes a one-tap **`Open AV-IN`** button that auto-discovers and launches it!

---

## Features Included
- **Dual Launcher Icons:** `FogClear` (HUD) and `Rear Cam` (standalone 1-tap rear view).
- **Remembers Last Source:** Saves last working `Cam ID` and vendor `AV-IN` package for instant 1-tap launch.
- **Auto-Hide Car HUD:** Bottom buttons auto-fade after 4 seconds; tap anywhere to bring them back.
- **One-Tap Snapshot (`Snap`):** Saves rear-view `.jpg` frames directly to `Pictures/RearCam` with shutter flash.
- **Pinch-to-Zoom & Flip Vertical:** Pinch up to `3.0x` (double-tap to reset) and flip upside-down camera mounts (`Flip V`).
- **Auto-Close Timer (`Timer`):** Cycles `OFF` → `30s` → `60s` with a live countdown badge so the app returns to maps/music automatically.
- **Perspective Distance Guides (`0.5m` / `1.0m` / `2.0m` / `3.0m`):** Non-linear perspective-spaced bars + dashed centerline. Tap **`Calibrate`** to align **Height**, **Width**, and **Perspective Curve** to your exact bumper.
- **Night-Boost & Auto-Reconnect:** Full-brightness dark-road boost + automatic retry with backoff if the signal drops.
- **Experimental Motion Beep (`Beep: BETA`):** Optional camera-only motion alert in the close-bumper zone (*OFF by default; not a substitute for real ultrasonic parking sensors or radar*).

### 2-Minute Distance-Line Calibration Tip
1. Park on flat ground and place two markers behind your bumper at **`0.5m`** and **`3.0m`**.
2. Tap **`Calibrate`**: align **Horizon Height** with `3.0m`, **Bumper Width** with your tires/bumper, and **Perspective Curve** with `0.5m` / `1.0m`.
3. Tap **Save** — settings persist permanently on your car panel.

## How to Build the `.apk`
1. Open **Android Studio** and select **Open** → `D:\rear-cam-android`.
2. Let Gradle sync (takes ~1 minute the first time).
3. Go to **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Copy the generated `.apk` (`app\build\outputs\apk\debug\app-debug.apk`) onto a USB drive, plug it into your Android car panel, and install it!
5. Both icons (**`FogClear`** and **`Rear Cam`**) will appear on your car panel home screen.
