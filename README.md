# NethrLink

> Cross-device wired USB (ADB) input bridge connecting your Linux or Windows PC with one or more Android devices.

![NethrLink](assets/store/play/feature_graphic_1024x500.png)

## Product Vision

NethrLink makes a computer and one or more Android devices feel like one continuous workspace:

- **Cursor-Driven Seamless Handoff:** Moving the cursor past any configured screen edge transfers both mouse and keyboard input together to the adjacent Android device. Returning across the edge immediately restores control to the PC.
- **Unified Input Guarantee:** Mouse and keyboard always travel together—never split across devices.
- **Simultaneous Multi-Device Workspace:** Connect multiple Android devices simultaneously over USB (ADB), arranged freely on a 2D canvas with DPI/scaling and orientation awareness.
- **Direct Wired USB Transport:** Auto-detects Android devices via ADB (`adb forward`) over loopback TCP for consistent low-jitter cursor tracking, shortcuts, multi-finger gestures, and file transfers.
- **Reliability & Safety:** Real-time link latency (`ms`), active transition edge strips, global emergency panic hotkey (`Ctrl+Alt+Shift+Esc`) to reclaim PC input immediately, and one-click Disconnect on both Desktop and Android.

## Architecture

```text
nethrlink/
├── core/        # C++20 shared engine (workspace geometry, edge math, state machine, NethrProto v1, SHA-256)
├── desktop/     # C++20 + SDL2 + Dear ImGui Obsidian Desk UI + X11/evdev & Win32 hooks + ADB/USB transport + tray
├── android/     # Kotlin + Jetpack Compose companion app (AccessibilityService gestures/shortcuts + Pointer Overlay + USB ADB)
├── assets/      # SVG iconography, generated PNG/ICO assets, bundled Inter & JetBrains Mono fonts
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
Produces native binary, runs CTest unit tests, and builds `nethrlink_8.0.0_amd64.deb`, `NethrLink-x86_64.AppImage`, and `NethrLink-8.0.0-linux-x86_64.tar.gz` in `dist/linux/`.

### 3. Cross-Compile Windows Binaries (`x64` & `x86`)
```bash
./scripts/build_windows.sh
```
Builds Windows (`x86_64`) and 32-bit (`i686`) statically linked executables, `NethrLink-Windows-x64-Portable.zip`, `NethrLink-Windows-x86-Portable.zip`, and `NethrLink-MSIX-Staging-x64.zip` in `dist/windows/`.

### 4. Build Android Companion App (`APK` & `AAB`)
```bash
./scripts/build_android.sh
```
Produces `NethrLink-v8.0.0.apk` and `app-release.aab` in `dist/android/`.

## Quick Setup Guide

1. **Install & Launch Desktop App** on Linux or Windows.
2. **Install Android Companion App** (`NethrLink-v8.0.0.apk`) and complete the guided setup:
   - Grant **Display over other apps** (for the cursor overlay).
   - Enable **NethrLink Input Service** in Android Accessibility settings.
   - Connect via **USB** (enable USB Debugging in Developer Options, accept the RSA prompt, and click Connect on Desktop).
3. **Arrange Your Screens** in Display Arrangement by dragging Android tiles against any monitor edge.
4. **Move Across Displays** past the linked edge to control Android, use desktop mouse buttons / smooth scrolling / `Ctrl+Wheel` pinch zoom / `Alt+Wheel` two-finger pan / keyboard shortcuts, or press `Ctrl+Alt+Shift+Esc` anytime to snap control back to your PC.

## Controls & Gestures

| Input | Action on Android |
| :--- | :--- |
| Left Click / Double Click / Hold | Tap, double-tap, long-press, or live click-and-drag |
| Right Click / Side Back | Android Back |
| Middle Click | Recents |
| Side Forward | Home |
| Mouse Wheel / Touchpad Scroll | Smooth vertical & horizontal scroll (`Shift+Wheel` for horizontal) |
| `Ctrl + Scroll` | Two-finger pinch-to-zoom |
| `Alt + Scroll` | Two-finger parallel pan |
| `Ctrl+C / V / X / A / Z` | Copy, paste, cut, select all, undo |
| `Shift+Enter` / `Enter` | Newline vs send/submit |
| `Ctrl+Alt+Shift+Esc` | Emergency reclaim back to host PC |
