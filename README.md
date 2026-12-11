# NethrLink

> Cross-device cursor & keyboard portal connecting your PC (Linux / Windows) with one or more Android devices over USB (ADB) and Wi-Fi (mDNS + encrypted TCP/UDP).

![NethrLink](assets/store/play/feature_graphic_1024x500.png)

## Product Vision

NethrLink makes a computer and one or more Android devices feel like one continuous workspace:

- **Cursor-Driven Seamless Handoff:** Moving the cursor past any configured screen edge transfers both mouse and keyboard input together to the adjacent Android device. Returning across the edge immediately restores control to the PC.
- **Unified Input Guarantee:** Mouse and keyboard always travel together—never split across devices.
- **Simultaneous Multi-Device Workspace:** Connect multiple Android devices simultaneously over mixed USB and Wi-Fi transports, arranged freely on a 2D canvas with DPI/scaling and orientation awareness.
- **Dual Connectivity:**
  - **USB Mode:** Auto-detects Android devices via ADB (`adb forward`) with guided USB debugging setup and automatic reconnect.
  - **Wi-Fi Mode:** LAN auto-discovery via mDNS / UDP broadcast + QR code & 6-digit PIN pairing, using authenticated encrypted TCP for control/state and low-latency sequenced UDP for pointer/key frames.
- **Reliability & Safety:** Real-time link latency (`ms`), active portal edge glow, global emergency panic hotkey (`Ctrl+Alt+Shift+Esc`) to reclaim PC input immediately, and one-click Disconnect on both Desktop and Android.

## Architecture

```text
nethrlink/
├── core/        # C++20 shared engine (workspace geometry, edge math, state machine, NethrProto v1, crypto/pairing)
├── desktop/     # C++20 + SDL2 + Dear ImGui UI + native X11/evdev & Win32/Win7 hooks + ADB & Wi-Fi manager + tray
├── android/     # Kotlin + Jetpack Compose (Material 3) companion app (AccessibilityService + Pointer Overlay + USB/Wi-Fi)
├── assets/      # Master Nether Portal SVGs, generated PNG/ICO assets, bundled Inter & JetBrains Mono fonts
├── packaging/   # Windows (Portable ZIP, MSIX) & Linux (.deb, AppImage, .tar.gz, udev rules, .desktop)
├── scripts/     # Asset generation & reproducible Linux/Windows/Android build & packaging scripts
└── tests/       # Catch2/CTest unit tests for core engine + Android unit tests
```

## Building from Source (Linux Mint x86_64)

### 1. Generate Visual & Store Assets
```bash
python3 scripts/generate_assets.py
```

### 2. Build & Test Core + Linux Desktop
```bash
./scripts/build_linux.sh
```
Produces native binary, runs CTest unit tests, and builds `.deb`, `AppImage`, and `.tar.gz` packages in `dist/linux/`.

### 3. Cross-Compile Windows Binaries (`x64` & `x86`)
```bash
./scripts/build_windows.sh
```
Builds Windows 7/10/11 (`x86_64`) and Windows 10 32-bit (`i686`) statically linked executables, Portable ZIPs, and MSIX staging layout in `dist/windows/`.

### 4. Build Android Companion App (`APK` & `AAB`)
```bash
./scripts/build_android.sh
```
Produces `NethrLink-v4.5.0.apk` and `app-release.aab` in `dist/android/`.

## Quick Setup Guide

1. **Install & Launch Desktop App** on Linux or Windows.
2. **Install Android Companion App** (`NethrLink-v4.5.0.apk`) and complete the guided onboarding:
   - Grant **Display over other apps** (for the Nether Portal cursor overlay).
   - Enable **NethrLink Input Service** in Android Accessibility settings.
   - Connect via **USB** (enable USB Debugging and accept RSA prompt) or **Wi-Fi** (scan QR code or enter 6-digit PIN).
3. **Arrange Your Screens** on the 2D Workspace Canvas by dragging Android tiles against any monitor edge.
4. **Cross the Portal!** Move your cursor past the linked edge to control Android, or press `Ctrl+Alt+Shift+Esc` anytime to immediately snap input back to your PC.
