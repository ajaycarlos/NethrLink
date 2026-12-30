# NethrLink Privacy Policy

**Effective Date:** December 30, 2026  
**Applies to:** NethrLink Desktop (Linux & Windows) and NethrLink Android Companion (`com.nethrlink.app`, version `10.5.0` / `versionCode 22`)

---

## 1. Summary: Local-First, Wired-Only Architecture

NethrLink is a cross-device cursor, keyboard, clipboard, and file-transfer utility that operates **exclusively over a direct wired USB connection using Android Debug Bridge (`ADB`) port forwarding** (`127.0.0.1:55123`, plus an optional local ADB input helper daemon on `127.0.0.1:55129`).

- **No Cloud Relay:** NethrLink does not connect to any cloud server, relay, or backend controlled by the developer or third parties.
- **No Accounts or Tracking:** NethrLink requires no user account, contains **no advertisements**, and includes **no third-party analytics, crash-reporting, or telemetry SDKs**.
- **No Wi-Fi / LAN Discovery:** NethrLink does not scan local networks, broadcast mDNS/UDP beacons, or transmit input over Wi-Fi.

---

## 2. Permissions & How Each Capability Is Used

### A. Android Companion App (`com.nethrlink.app`)

1. **Accessibility Service (`NethrLink Input Service` / `BIND_ACCESSIBILITY_SERVICE`)**
   - **Purpose:** Translates pointer coordinates, mouse clicks, drags, scroll impulses, navigation-bar gestures, and keyboard events received from your USB-connected computer into touch gestures, global navigation actions (Back, Home, Recents, Notifications), and text/key actions on your Android device.
   - **Scope:** NethrLink uses accessibility focus/window metadata locally in real time only to route scrolling, text editing, and system-shade gestures accurately. It **does not** read, record, store, or transmit screen contents, passwords, or keystroke histories off the device.

2. **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**
   - **Purpose:** Renders the desktop virtual cursor arrow above Android applications when the Accessibility overlay window is unavailable or blocked by the OS.
   - **Scope:** Draws only the local cursor graphic; no screen pixels or app views are captured or transmitted.

3. **USB / ADB Local Loopback Transport (`INTERNET` permission restricted to `127.0.0.1`)**
   - **Purpose:** Android requires the `INTERNET` permission to open loopback TCP sockets (`127.0.0.1:55123`) used by `adb forward`. All protocol traffic (`NethrProto`) stays on the local USB/ADB loopback tunnel between your PC and your Android device.
   - **Optional ADB Input Helper (`NethrInputDaemon` on `127.0.0.1:55129`):** When launched via `adb shell` by NethrLink Desktop, this local daemon injects standard Android `MotionEvent` / `KeyEvent` events directly via `InputManager` over loopback only.

4. **Clipboard & Local File Transfers (`READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` on older Android, Storage Access Framework & `Downloads/NethrLink`)**
   - **Purpose:** Syncs clipboard text when you enable Clipboard Sync on Desktop, and transfers files you explicitly drag-and-drop, paste (`Ctrl+V`), pick, or share via Android's **Share → NethrLink** sheet.
   - **Scope:** Files received on Android are saved locally in `Downloads/NethrLink`. No files are uploaded to external servers.

5. **Foreground Service & Notifications (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`)**
   - **Purpose:** Keeps the wired USB bridge alive during an active session and displays an ongoing status notification with a one-tap **Disconnect** control. On Disconnect or USB cable unplug, the foreground notification is removed immediately.

### B. NethrLink Desktop (Windows & Linux)

1. **Low-Level Input Hooks (`WH_MOUSE_LL` / `WH_KEYBOARD_LL` on Windows; X11 / XFixes / XTest / XI2 / XRandR on Linux)**
   - **Purpose:** Detects monitor edge crossings and routes mouse, scroll, and keyboard input exclusively to your USB-connected Android device while remote control is active.
   - **Emergency Reclaim:** Pressing **`Ctrl+Alt+Shift+Esc`** immediately returns input control to your PC. Keystrokes and mouse movements are never logged or transmitted anywhere except to the active USB-connected device.

2. **ADB Binary Execution & `runFullTrust` (Windows MSIX)**
   - **Purpose:** Invokes the local `adb` tool (`android-tools-adb` / Android Platform-Tools) to detect USB-authorized devices and configure `adb forward tcp:<port> tcp:55123`.

3. **Optional External Link (User-Initiated)**
   - Inside the **About / Get Desktop App** modal, NethrLink displays a QR code and link pointing to the public GitHub Releases page (`https://github.com/ajaycarlos/NethrLink/releases`). Opening this URL happens only when you explicitly tap/click the link or scan the QR code.

---

## 3. Data Storage, Retention & User Controls

All configuration and diagnostic state is stored **locally on your own devices**:

- **Android:**
  - App preferences (`onboarding_completed`, `theme_mode`) are stored in private `SharedPreferences` (`nethrlink_prefs`).
  - Recent in-app diagnostic log entries are kept in memory only (ring buffer) and can be cleared or copied at any time from **Transfers & Diagnostics**.
  - **User Deletion / Reset:** You can reset all local app preferences inside **Settings → Reset Local Preferences**, clear app data/uninstall in Android Settings, and revoke Accessibility or Overlay permissions at any time.

- **Desktop:**
  - Preferences (`config.cfg`), display arrangement (`layout.cfg`), and startup error log (`startup.log`) are stored locally in:
    - **Linux:** `~/.config/nethrlink/`
    - **Windows:** `%APPDATA%\NethrLink\`
  - **User Deletion / Reset:** You can reset preferences inside **Settings → Reset Local Preferences** or delete the local configuration directory above at any time.

---

## 4. Children's Privacy

NethrLink is a general-purpose device utility and does not knowingly collect personal information from anyone, including children under 13.

---

## 5. Changes to This Policy

Updates to this Privacy Policy will be published in `PRIVACY.md` in the NethrLink source repository and reflected in the in-app **Privacy Policy** screen.

---

## 6. Maintainer Contact

If you have privacy questions, security concerns, or feedback, contact the maintainer:

- **Maintainer:** Ajay Carlos  
- **Email:** [ajaypulikkal940@gmail.com](mailto:ajaypulikkal940@gmail.com)  
- **Source & Issue Tracker:** [https://github.com/ajaycarlos/NethrLink](https://github.com/ajaycarlos/NethrLink)
