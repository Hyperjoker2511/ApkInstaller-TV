# APK Installer (Android TV)

A simple installer for Android TV: pick an APK file and install it directly on the device, **no ADB needed**.

## Why

The Jio set-top box's ADB/debug access is controlled by Jio and could be locked at any time. Install this app **once** via ADB (while ADB works) and it stays on the box as an installer. Afterwards, any APK on USB or in storage can be installed through it — no computer, no ADB.

## How it works

1. Open the app. If it says "Install permission: Not allowed", tap **Allow in Settings** and turn on "Allow from this source" for APK Installer, then come back.
2. Tap **Pick APK file** and choose an `.apk` from USB or storage (the system file picker).
3. Tap **Install** and confirm on the system install screen.

It uses the system's PackageInstaller API (`REQUEST_INSTALL_PACKAGES`). The APK is read through the Storage Access Framework, so no storage permission is needed.

## Honest limit (v1.0.0, unproven on the Jio box)

The install confirmation screen is drawn by the system package installer. If the box has that component disabled, the install may fail or show nothing. The only way to know is to test it on the box — which is why this app is installed via ADB first, while ADB still works.

## Build

Push to `main` builds a debug APK (GitHub Actions, `.github/workflows/build-debug.yml`). The debug APK is what you sideload via ADB.

- Package: `com.apkinstaller.tv`
- minSdk 26, targetSdk 36, compileSdk 37
- Version: 1.0.0 (versionCode 1)
