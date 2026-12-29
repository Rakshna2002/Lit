# Lit

Lit turns music playing on your device into a fluid line along the screen edge. It can also open a full-screen Black or Album Colour listening space with album art, song details, and a playback timeline. This repository contains the **Windows desktop UI** and the **Android app**. The Windows UI is a native desktop app, not a hosted website.

The public repository contains source code only. **No license has been granted yet.** You may read the code, but a public repository alone does not grant permission to copy, modify, or redistribute it. A license can be added later.

## What Lit does

- The Line travels continuously around the edge, changes shape with music, and briefly splits on detected beats.
- Outside a full-screen space, the Android Line uses a restrained 50–55% perimeter span. The full-screen Line is longer and more expressive.
- Black and Album Colour spaces center the cover art, song details, and tracker as one composition. Tap three times to leave an Android space; press **Esc** or **Ctrl** on Windows.
- Album Colour takes its palette from media artwork when a player supplies it.
- Audio samples are analyzed in memory for motion. Lit does not save or transmit audio or artwork.

## Repository layout

| Path | Purpose |
| --- | --- |
| `windows/` | Python and PyQt5 desktop app, icon, requirements, and optional NSIS installer script |
| `android/` | Native Android app and Gradle project |
| `.gitignore` | Excludes local settings, credentials, caches, build outputs, installers, and APKs |

## Windows: run from source

**Requirements:** Windows 10 or 11, Python 3.13 (64 bit), and a working audio output device. Python 3.13 is the development version used for this project. Other versions may work but have not been verified. Internet access is needed once to install Python packages unless you already have the wheels locally.

In PowerShell, from the repository root:

```powershell
cd .\windows
py -3.13 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe main.py
```

The app reads Windows system media sessions for title, artist, artwork, and playback timing when the player publishes them. It analyzes local output audio for the Line. Play music in a desktop player, then choose Desktop Line, Black Stage, or Colour Stage. The desktop overlay is click-through. Exit from the Lit window or tray to remove the overlay and stop its workers.

Settings are saved at `%APPDATA%\Lit\settings.json`. On first run, Lit reads existing `%APPDATA%\AuraLine\settings.json` settings if present; it can also import compatible AuraSync Line choices. Existing AuraLine and AuraSync settings are not deleted. If the overlay or media details do not appear, check that the player exposes a Windows media session and that Windows is sending audio to the active output device.

`windows/scripts/installer.nsi` is an **optional packaging template**, not a ready-to-run source build. It requires NSIS and a staged `windows/release/Lit-Portable/` directory containing a portable Python runtime, installed dependencies, the Windows source files, and `assets/`. The staged directory and generated installer are intentionally excluded from Git. Test an installer on a clean Windows account before distributing it; code signing requires your own publisher certificate.

## Android: build and run

**Requirements:** Android Studio with Android SDK Platform 34 and Build Tools 34, JDK 17, and a phone or emulator running Android 10 (API 29) or newer. The project uses Android Gradle Plugin 8.2.2 and Gradle 8.4. Android Studio can install the SDK and create a Galaxy A55-sized emulator; an emulator approximates the screen, not Samsung firmware or real system audio behavior.

1. Open `android/` as a project in Android Studio. Allow Gradle to sync and install the requested SDK components.
2. Select a device and run the `app` configuration. For a debug APK, choose **Build → Build APK(s)**, or run `cd android` and `.\gradlew.bat assembleDebug` in PowerShell.
3. The debug APK is at `android/app/build/outputs/apk/debug/app-debug.apk`. Install it through Android Studio or with `adb install -r <path-to-apk>` on a device with USB debugging enabled.
4. Open **Music access → Allow song details** and grant Lit notification-listener access if you want cover art, title, artist, and timeline. This permission reads media-session information supplied through notifications.
5. Tap **Start Line**. Android may request **Display over other apps** and **Record audio**. Start music in another app. Use **Stop** or the persistent notification to end the overlay and audio analysis.
6. Open **Black** or **Album colour** from the home screen for a full-screen listening space. Confirm entry; tap anywhere three times to leave. Back/Escape is a fallback. **Tune the Line** holds motion, colour, outside-presence, sensitivity, and reset controls.

The main Start button uses Android's output-mix Visualizer and does **not** start screen recording. **Music access → Playback capture** is an optional source that opens Android's screen-capture consent prompt. Some music apps block that source; Spotify did so in testing on a Galaxy A55. The output-mix Visualizer responded to Spotify on that device. Audio-route and device support vary.

For a command-line build without Gradle, `android/build-debug-local.ps1` requires `ANDROID_HOME` (or `ANDROID_SDK_ROOT`), `JAVA_HOME` pointing to JDK 17, Python on `PATH`, and SDK Platform and Build Tools 34. It creates a **development debug keystore** under `android/.local/`. Keep that key private. This path is for local testing, not a signed public release.

The Android package identifier remains `app.auraline.android` internally so existing AuraLine installations can update to Lit and retain their settings. Its visible app name, UI, and notifications are Lit. Changing the package identifier would create a different Android app and would not carry those settings over automatically.

## Privacy, permissions, and release notes

Lit has no account, telemetry, or server component. Windows media metadata and Android notification-listener access are used only for the on-device display. Android overlay access draws over other apps; the audio permission enables local visual analysis. The optional Android playback-capture path asks for separate, visible consent. Android and Windows enforce their own permission and media-capture limits.

This repository excludes generated APKs, Windows installers, portable runtimes, SDK paths, debug keystores, user settings, and credentials. For a public release, build on a clean machine, verify the generated package, and sign Android and Windows distributions with publisher-controlled credentials. Debug APKs and unsigned Windows installers are development artifacts; Play Protect or SmartScreen may warn about them.

## Summary

Open `windows/` with Python 3.13 to run Lit on Windows, or open `android/` in Android Studio to build the phone app. Both provide a music-reactive edge Line and Black/Album Colour spaces. The repository is public source without a license or prebuilt downloads at this stage.
