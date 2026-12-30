# FogClear + One-Tap Rear Cam (Android Car Panel App)

A lightweight native Android (Kotlin) app built specifically for **Android car head units** with a **yellow RCA / AV-IN rear camera**.

Installing this single APK adds **two separate icons** to your Android car panel home screen:
1. **`FogClear`** — Opens the **FogClear Vision** HUD (and includes a one-tap **↺ Rear Cam** button right inside the app).
2. **`Rear Cam`** — Opens **directly** into full-screen mirrored rear camera view with parking guidelines—**without shifting into Reverse**.

---

## Important Wiring Note (Yellow RCA Back Camera)
- If your rear camera’s **`+12V` red power wire** is tapped into the **reverse light bulb**, it physically has no power until you shift into Reverse.
- To view it anytime while driving forward, have a car electrician move that single power wire to **ACC (ignition 12V)**.
- Some Android head units (TS10, FYT, Topway, Allwinner, XY Auto) lock their yellow RCA chip behind a built-in system app instead of Android's standard Camera API—that's why the **Rear Cam** screen includes a one-tap **`Open AV-IN`** button that auto-discovers and launches it!

---

## How to Build the `.apk`
1. Open **Android Studio** and select **Open** → `D:\rear-cam-android`.
2. Let Gradle sync (takes ~1 minute the first time).
3. Go to **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Copy the generated `.apk` (`app\build\outputs\apk\debug\app-debug.apk`) onto a USB drive, plug it into your Android car panel, and install it!
5. Both icons (**`FogClear`** and **`Rear Cam`**) will appear on your car panel home screen.
