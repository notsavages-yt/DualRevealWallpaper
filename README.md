# Dual Reveal Wallpaper (v2.0)

An interactive dual-image Android live wallpaper app (`com.notsavages.dualreveal`) built with a native Android `WallpaperService` (`RevealWallpaperService`), an image-framing studio (`MainActivity` + `studio.html`), and a multi-mode reveal engine[cite: 15, 18, 24, 25].

## Features

* **Two-Photo Studio & Independent Framing:** Pick a **Base Photo** and a **Reveal Photo**, then adjust **Zoom**, **Left/Right**, and **Up/Down** sliders independently for each image (with a one-tap reset)[cite: 18].
* **EXIF Auto-Rotation & Crisp Resolution:** Reads camera EXIF orientation metadata so portrait photos stay upright, caps max image dimensions at `2200px` (`96%` JPEG quality), and enables `largeHeap` for smooth rendering[cite: 17, 25].
* **6 Interactive Reveal Modes:**
  * **Brush Trail:** Smooth fading reveal trail with a soft radial glow[cite: 18, 24].
  * **Swipe Curtain:** Dragging across the screen moves a split-screen reveal bar[cite: 18, 24].
  * **Spotlight:** Circular reveal lens with a rim highlight following touch/pointer movement[cite: 18, 24].
  * **Water Ripple:** Expanding ring waves triggered on tap and drag[cite: 18, 24].
  * **Scratch Foil:** Persistent scratch-off layer to uncover the reveal image (double-tap to reset)[cite: 18, 24].
  * **Flip Tiles:** Progressive `7x13` tile reveal across the screen (double-tap to reset)[cite: 18, 24].
* **Native Canvas Live Wallpaper:** Renders directly via `WallpaperService` onto the Android canvas and pauses frame updates when the wallpaper is not visible[cite: 24, 25].

## Project Structure

* `.github/workflows/build-apk.yml` — GitHub Actions workflow that compiles the debug APK in the cloud (`gradle assembleDebug`) and uploads `DualRevealWallpaper-APK` as an artifact[cite: 15].
* `app/build.gradle` — Android library and Kotlin dependency configuration (`compileSdk 34`, `minSdk 24`, `targetSdk 34`, `androidx.appcompat`, `androidx.exifinterface`)[cite: 15].
* `app/src/main/AndroidManifest.xml` — Declares `MainActivity`, `RevealWallpaperService`, live wallpaper feature support, and `largeHeap`[cite: 15, 17].
* `app/src/main/java/com/notsavages/dualreveal/MainActivity.java` — Handles photo picking, EXIF rotation correction, configuration persistence (`DualRevealPrefs`), and launching the live wallpaper picker[cite: 15, 25].
* `app/src/main/java/com/notsavages/dualreveal/RevealWallpaperService.java` — Native `WallpaperService.Engine` handling touch input, framing transforms, and the 6 reveal modes[cite: 15, 24].
* `app/src/main/assets/studio.html`, `app/src/main/assets/wallpaper.html`, & `app/src/main/assets/engine.js` — Studio UI, preview/wallpaper canvas logic, and interactive mode controls[cite: 15, 18, 19, 20].
* `app/src/main/res/` — Live wallpaper metadata (`xml/wallpaper.xml`), app strings (`values/strings.xml`), and launcher icon (`drawable/ic_launcher.xml`)[cite: 15, 21, 22, 23].

## Building the APK via GitHub Actions

1. Push or commit the project files to the `main` or `master` branch (or trigger **Build Dual Reveal Wallpaper APK** manually under the **Actions** tab)[cite: 15].
2. Wait for the workflow run to complete with a green check mark[cite: 15].
3. Open the workflow summary, scroll to **Artifacts**, and download **DualRevealWallpaper-APK**[cite: 15].
4. Extract `app-debug.apk` from the downloaded zip, transfer it to your Android device, and install it (enable **Install unknown apps** for your browser or file manager if prompted).

## Usage

1. Open **Dual Reveal Wallpaper** on your phone[cite: 17].
2. Tap **1. Base Photo (Crop)** and **2. Reveal Photo (Crop)** to choose your two images and adjust **Zoom**, **Left/Right**, and **Up/Down** as needed[cite: 18].
3. Select one of the 6 reveal modes and set the **Effect** size[cite: 18].
4. Tap **SET AS PHONE WALLPAPER** and confirm in Android's live wallpaper preview[cite: 18, 25].
