# RingLight Studio (Redmi Turbo 4 Pro · HyperOS 2 · Android 15)

Kotlin + Jetpack Compose (Material 3) + Koin + Room/DataStore + Chaquopy (Python 3.11) + Shizuku.

## Build
1. Open the folder in Android Studio (Ladybug or newer, JDK 17). It downloads Gradle 8.9 and all dependencies
   (needs access to google(), mavenCentral() and https://chaquo.com/maven).
2. Run `./gradlew assembleRelease` (signed with the debug key) or press Run. APK: `app/build/outputs/apk/`.
3. Build tools needing Python on the build machine: Chaquopy needs a local `python3.11` on PATH
   (or set `buildPython` in app/build.gradle.kts).

## First run
1. Install Shizuku, start it (Wireless debugging), then System -> Shizuku -> Grant access.
2. HyperOS: Settings -> Additional settings -> Back light effects ON; Autostart ON; Battery "No restrictions".
3. The app drives the ring through Xiaomi's `miui.lights.ILightsManager` binder (code taken from the working
   RingGlow project). System -> Test ring LED (Red/Green/Blue/White). The two rings share ONE colour in hardware.
   If the badge says Simulation, open System -> Command log for the reason.

## Features
Home · Modes (15 effects with live sliders) · Studio (8-step keyframes, JSON import/export) ·
Code Lab (Python + Easy-Code, `ring` API) · Audio Vibe (file player, FFT bass/mid/treble, 5 styles) ·
Any-App Vibe (MediaProjection playback capture or Visualizer fallback, now-playing badge, auto-pause,
foreground service, Quick Settings tile) · Color Lab (wheel, HSV/RGB sliders, hex/rgb()/hsv() input, random,
apply/save/copy/send to Studio or Code Lab) · Synced sound effects (generated in code; override by putting
WAV/OGG named e.g. `thunder.wav` in the app's `files/sfx_override`).

## Limits
- Apps that block audio capture (some DRM video) are silent in playback-capture mode.
- Python is real CPython: `while ring.is_running():` loops stop instantly on Stop.
