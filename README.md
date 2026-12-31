# NethrLink

> Cross-device **wired-only USB (ADB)** cursor, keyboard, clipboard, and file-transfer bridge connecting your Linux or Windows PC with one or more Android devices.

![NethrLink](assets/store/play/feature_graphic_1024x500.png)

## Overview

NethrLink lets your PC and Android devices behave like one unified workspace over a direct wired USB connection:

- **Cursor-Driven Seamless Handoff:** Glide your pointer past any linked screen edge to move mouse and keyboard control onto the adjacent Android screen; glide back to return to your PC.
- **Unified Input Guarantee:** Mouse, trackpad gestures, and keyboard focus always travel together—never split across devices.
- **Simultaneous Multi-Device Workspace:** Connect multiple Android phones or tablets concurrently via USB (ADB) and arrange them freely on the 2D canvas with DPI, scaling, and orientation awareness.
- **Wired-Only USB / ADB Transport:** Runs exclusively over ADB port forwarding (`adb forward` on loopback TCP `127.0.0.1:55123` + optional input daemon `127.0.0.1:55129`) with zero Wi-Fi discovery or wireless transport dependencies.
- **Safety & Reliability:** Live link state, global emergency reclaim hotkey (`Ctrl+Alt+Shift+Esc`), one-click Disconnect on Desktop, Android, and the active notification, and automatic teardown on USB cable unplug.

## Architecture

```text
nethrlink/
├── core/        # C++20 shared engine (workspace geometry, edge math, state machine, NethrProto v1, SHA-256)
├── desktop/     # C++20 + SDL2 + Dear ImGui Obsidian Desk UI + X11/evdev & Win32 hooks + USB/ADB transport + tray
├── android/     # Kotlin + Jetpack Compose companion app (AccessibilityService gestures/shortcuts + Overlay + USB ADB)
├── assets/      # SVG iconography, generated PNG/ICO/banner assets, bundled Inter & JetBrains Mono fonts
├── packaging/   # Windows (Portable ZIP, MSIX) & Linux (.deb, AppImage, .tar.gz, udev rules, .desktop)
├── scripts/     # Asset generation & reproducible Linux/Windows/Android build & packaging scripts
└── tests/       # Catch2/CTest unit tests for core/desktop + Android JVM unit tests
```

## Compatibility & Tested Platforms

| OS / Platform | Architecture | Status | Tested / Notes |
| :--- | :--- | :--- | :--- |
| **Linux (Mint / Ubuntu / Debian-based)** | `x86_64` (`amd64`) | **Supported** | Tested on Linux Mint (X11/GTK + [`adb`](#1-prepare-your-pc-adb--usb-drivers)); `.deb`, `.AppImage`, `.tar.gz` |
| **Linux (Fedora / Arch / other desktop distros)** | `x86_64` (`amd64`) | **Expected to work** | Requires X11/GTK/AppIndicator libs, `udev` rules, and [`adb`](#1-prepare-your-pc-adb--usb-drivers) |
| **Linux (ARM / 32-bit / Wayland-only)** | `arm64` / `x86` | **Unsupported** | No official build or Wayland-native input hook |
| **Windows 10 (22H2)** | `x64` (`amd64`) | **Supported** | Minimum Windows target; cross-compiled via MinGW (VM smoke test pending) |
| **Windows 11** | `x64` (`amd64`) | **Supported (expected)** | Shares `x64` Win32/UCRT stack; check SmartScreen & DPI scaling |
| **Windows 10 (32-bit)** | `x86` | **Untested / Unsupported** | Not verified; no official support |
| **Windows 11 (32-bit)** | `x86` | **N/A** | 32-bit Windows 11 does not exist |
| **Windows 7 / 8.1** | Any | **Unsupported** | End-of-life; modern `adb` and runtime APIs unsupported |
| **Android** | `arm64` / `arm` | **Supported** | Tested on Samsung `SM-X115` & Xiaomi `M2006C3LII` ([USB/ADB](#2-enable-usb-debugging-on-android)) |

## Setup Guide

### 1. Prepare Your PC (ADB & USB Drivers)
- **Linux:** Ensure `adb` (`android-tools-adb`) is installed. Installing the `.deb` package or running the tarball `install.sh` installs `packaging/linux/99-nethrlink-android.rules` so non-root USB access works immediately (`sudo udevadm control --reload-rules && sudo udevadm trigger`).
- **Windows:** Ensure Google Android SDK Platform-Tools (`adb.exe`) is in your `PATH`, or place `adb.exe`, `AdbWinApi.dll`, and `AdbWinUsbApi.dll` next to `nethrlink.exe` in the portable folder.

### 2. Enable USB Debugging on Android
1. Open **Settings → About phone/tablet** and tap **Build number** 7 times to enable **Developer options**.
2. Open **Settings → Developer options** and enable **USB debugging**.
3. Plug your Android device into your PC using a **data-capable USB cable** and tap **Allow** on the **Allow USB debugging** RSA prompt (check *Always allow from this computer*).
4. Verify your PC detects the device:
   ```bash
   adb devices
   ```
   *(NethrLink Desktop runs `adb forward tcp:<local_port> tcp:55123` automatically when you click **Connect**—no manual `adb forward` command is needed during normal use.)*

### 3. Install & Configure the Android Companion (`NethrLink-v11.9.6.apk`)
1. Install `NethrLink-v11.9.6.apk` and open **NethrLink**.
2. Grant **Display over other apps** (`Cursor Pointer Overlay`) so the desktop pointer renders above Android apps.
3. Enable **NethrLink Input Service** in **Android Accessibility Settings** so taps, drags, scrolls, navigation bar gestures, and keyboard typing work.
4. *(Optional)* Grant **Notifications** permission on Android 13+ so active wired sessions show the persistent status notification with a quick **Disconnect** action.

### Platform Notes (Android 10 vs. Android 13–15+)
- **Android 10 (API 29):**
  - Returning from the **Display over other apps** toggle automatically re-checks and binds the overlay without needing to toggle the permission off and on again.
  - The service notification is only shown as ongoing while an active USB session is connected and is cleanly dismissed (`STOP_FOREGROUND_REMOVE`) on **Disconnect** or USB cable unplug.
  - Both **Gesture navigation** and **3-button navigation** bars support two-finger swipe up → **Home**.
- **Android 13–15+ (including One UI / `SM-X115`):**
  - Sideloaded APKs show *"Controlled by restricted setting"* when enabling Accessibility the first time: tap **OK**, open **Open App Info** inside NethrLink, tap **`⋮` (top-right) → Allow restricted settings**, authenticate, then return and enable **NethrLink Input Service**.
  - Edge-to-edge UI clears both the status bar and display cutouts cleanly in portrait and landscape.

### 4. Connect & Arrange Displays
1. Launch **NethrLink Desktop** on Linux or Windows and keep **NethrLink** installed/open on Android.
2. Click **Connect** beside your USB-connected Android device in NethrLink Desktop.
3. Drag the Android tile against any edge of your PC monitor in **Display Arrangement** (use pan and cursor-anchored zoom as needed).
4. Move your mouse across the linked edge to control Android, or press **`Ctrl+Alt+Shift+Esc`** anytime to snap control back to your PC.

## Controls & Gestures

| Input | Action on Android |
| :--- | :--- |
| Left Click / Double Click / Hold | Tap, double-tap, long-press, or live click-and-drag |
| Right Click / Side Back | Android Back |
| Middle Click | Recents |
| Side Forward | Home |
| Mouse Wheel / Touchpad Scroll | Smooth vertical & horizontal scroll (`Shift+Wheel` for horizontal) |
| Two-Finger Swipe Up on Nav / Gesture Bar | Android Home (no accidental long-press) |
| Vertical Swipe on Home / Shade | Notification Shade, Quick Settings (2nd swipe), or All-Apps Drawer |
| `Ctrl + Scroll` | Two-finger pinch-to-zoom |
| `Alt + Scroll` | Two-finger parallel pan |
| `Ctrl+C / V / X / A / Z` | Copy, paste, cut, select all, undo |
| `Shift+Enter` / `Enter` | Newline vs. send/submit |
| `Ctrl+Alt+Shift+Esc` | Emergency reclaim back to host PC |

## Building from Source (Linux x86_64)

### 1. Generate Visual & Store Assets
```bash
python3 scripts/generate_assets.py
```

### 2. Build & Test Core + Linux Desktop
```bash
./scripts/build_linux.sh
```
Produces native binary, runs CTest unit tests, and builds `nethrlink_11.9.6_amd64.deb`, `NethrLink-x86_64.AppImage`, and `NethrLink-11.9.6-linux-x86_64.tar.gz` in `dist/linux/`.

### 3. Cross-Compile Windows Binaries (`x64` & `x86`)
```bash
./scripts/build_windows.sh
```
Builds Windows (`x86_64`) and 32-bit (`i686`) statically linked executables, `NethrLink-Windows-x64-Portable.zip`, `NethrLink-Windows-x86-Portable.zip`, and `NethrLink-MSIX-Staging-x64.zip` in `dist/windows/`.

### 4. Build Android Companion App (`APK` & `AAB`)
```bash
./scripts/build_android.sh
```
Runs Android JVM unit tests and produces `NethrLink-v11.9.6.apk` and `app-release.aab` in `dist/android/`.

## Privacy Policy

NethrLink operates exclusively over a wired USB/ADB connection with zero cloud relays, ads, or analytics. See [PRIVACY.md](PRIVACY.md) for complete permission and local-data disclosures.

## Open Source & License

NethrLink is copyright © 2026 `ajaycarlos` and licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**.

- [LICENSE](LICENSE) — Full GPL-3.0 license text
- [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — Dependency licenses, bundled OFL-1.1 fonts, and asset provenance notes
- [CONTRIBUTING.md](CONTRIBUTING.md) — Local build steps, repro-required issue rules, and PR checklist
- [PRIVACY.md](PRIVACY.md) — Permission disclosures and wired-only local-first policy
