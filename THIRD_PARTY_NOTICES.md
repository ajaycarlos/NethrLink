# Third-Party Notices

NethrLink (`Copyright (C) 2026 ajaycarlos`) is licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**. See [LICENSE](LICENSE) for the full license text.

This document lists the third-party libraries, system runtimes, bundled fonts, build/test dependencies, and original asset notes for NethrLink Desktop (`core/`, `desktop/`) and NethrLink Android (`android/`).

---

## 1. Compiled / Bundled Third-Party Software

| Component | Version / Tag | Scope | License | Link Mode | Upstream |
| :--- | :--- | :--- | :--- | :--- | :--- |
| SDL2 | `release-2.30.10` | Desktop | zlib | Static (`FetchContent`) | https://github.com/libsdl-org/SDL |
| Dear ImGui | `v1.91.5` | Desktop | MIT | Static (`FetchContent`) | https://github.com/ocornut/imgui |
| `stb_rect_pack.h`, `stb_textedit.h`, `stb_truetype.h` (vendored inside Dear ImGui) | bundled with ImGui `v1.91.5` | Desktop | MIT / Public Domain | Static (via ImGui) | https://github.com/nothings/stb |
| QR Code generator (Nayuki, C++) | `v1.8.0` | Desktop | MIT | Static (`FetchContent`) | https://github.com/nayuki/QR-Code-generator |
| AndroidX Core KTX | `1.15.0` | Android | Apache-2.0 | Gradle | https://developer.android.com/jetpack/androidx |
| AndroidX Lifecycle Runtime KTX | `2.8.7` | Android | Apache-2.0 | Gradle | https://developer.android.com/jetpack/androidx |
| AndroidX Activity Compose | `1.9.3` | Android | Apache-2.0 | Gradle | https://developer.android.com/jetpack/androidx |
| Jetpack Compose BOM (`ui`, `ui-graphics`, `ui-tooling-preview`, `material3`, `material-icons-extended`) | `2024.12.01` | Android | Apache-2.0 | Gradle | https://developer.android.com/compose |
| Kotlin / Kotlin Compose Plugin | `2.0.21` | Android | Apache-2.0 | Gradle | https://github.com/JetBrains/kotlin |
| ZXing Core (`com.google.zxing:core`) | `3.5.3` | Android | Apache-2.0 | Gradle | https://github.com/zxing/zxing |

### Test-Only & Build-Time Dependencies (Not Distributed in App Binaries)

| Component | Version / Tag | Scope | License | Upstream |
| :--- | :--- | :--- | :--- | :--- |
| Catch2 | `v3.7.1` | C++ Unit Tests | BSL-1.0 | https://github.com/catchorg/Catch2 |
| JUnit 4 | `4.13.2` | Android JVM Tests | EPL-1.0 | https://github.com/junit-team/junit4 |
| Android Gradle Plugin | `8.7.3` | Build tool | Apache-2.0 | https://developer.android.com/build |
| Gradle Wrapper (`gradle-wrapper.jar`) | `8.11.1` | Build tool | Apache-2.0 | https://github.com/gradle/gradle |

---

## 2. System Libraries & Runtime Dependencies

### Linux (`desktop/CMakeLists.txt`, `packaging/linux/deb/control`, AppImage)
- **X11 / XFixes / XTest / XI2 / XRandR / OpenGL (`libx11-6`, `libxfixes3`, `libxtst6`, `libxi6`, `libxrandr2`, `libgl1`):** MIT/X11 & Apache-2.0 (dynamically linked from host OS).
- **GTK 3 & GLib/GIO (`libgtk-3-0t64` / `libgtk-3-0`, `libglib2.0-0t64` / `libglib2.0-0`):** LGPL-2.1+ (dynamically linked from host OS).
- **AppIndicator3 & DBusMenu (`libayatana-appindicator3-1`, `libdbusmenu-glib4`, `libdbusmenu-gtk3-4`):** LGPL-2.1 / LGPL-3.0 / GPL-3.0. Dynamically linked in `.deb`/tarball; bundled as unmodified separate shared libraries in `AppDir/usr/lib/` inside `NethrLink-x86_64.AppImage`.

### Windows (`desktop/CMakeLists.txt`, `scripts/build_windows.sh`)
- **MinGW-w64 `libgcc` / `libstdc++` (static link via `-static -static-libgcc -static-libstdc++`):** GPL-3.0 with **GCC Runtime Library Exception 3.1**. When cross-compiled with `llvm-mingw`, uses **Apache-2.0 with LLVM Exception** (`compiler-rt` / `libc++`).
- **Windows System DLLs (`ws2_32`, `iphlpapi`, `opengl32`, `shell32`, `user32`, `gdi32`, `advapi32`, `ole32`, `bcrypt`):** Provided by the host OS.

### External User-Installed Runtime Tool (Not Bundled)
- **Android Debug Bridge (`adb` / Android SDK Platform-Tools):** Apache-2.0. Invoked as an external CLI process; not bundled in the repository or installers.

---

## 3. Bundled Fonts (SIL Open Font License 1.1)

All bundled fonts remain licensed under the **SIL Open Font License, Version 1.1 (OFL-1.1)** as separate font assets (not relicensed under GPL-3.0). Full license text: https://openfontlicense.org

| Font Family | Bundled Files | Copyright Notice |
| :--- | :--- | :--- |
| **Inter** | `assets/fonts/Inter-Regular.ttf` | Copyright 2016 The Inter Project Authors (https://github.com/rsms/inter) |
| **JetBrains Mono** | `assets/fonts/JetBrainsMono-{Regular,Bold}.ttf`, `android/app/src/main/res/font/jetbrains_mono_{regular,bold}.ttf` | Copyright 2020 The JetBrains Mono Project Authors (https://github.com/JetBrains/JetBrainsMono) |
| **Plus Jakarta Sans** | `assets/fonts/PlusJakartaSans-{Regular,Medium,SemiBold,Bold,ExtraBold}.ttf`, `android/app/src/main/res/font/plus_jakarta_sans_{regular,medium,semibold,bold,extrabold}.ttf` | Copyright 2020 The Plus Jakarta Sans Project Authors (https://github.com/tokotype/PlusJakartaSans) |

> **Distribution Note:** Under OFL-1.1, redistributed packages containing these font files must retain the copyright notice and OFL-1.1 license text (see Section 5 below or bundle standalone `OFL.txt` files alongside packaged font assets).

---

## 4. Original Code & Visual Assets Provenance

- **SHA-256 Implementation (`core/src/crypto.cpp`):** Original C++20 implementation following FIPS 180-4.
- **Icons, Logos, Banners & Textures (`assets/icons/`, `assets/store/`, `desktop/resources/`, `desktop/src/ui/logo_rgba.hpp`, `desktop/src/ui/portal_texture.hpp`, `android/app/src/main/res/drawable/ic_*.xml`, `mipmap-*/`):** Programmatically generated by [`scripts/generate_assets.py`](scripts/generate_assets.py).
  - **IP / Trademark Note:** No Mojang/Minecraft texture files or proprietary images are included in this repository. The obsidian-and-purple pixel vortex motif (`PORTAL_TILE_16` / `ICON_PORTAL_12`) is an original pixel grid aesthetically inspired by Minecraft's Nether Portal concept. NethrLink is an independent project and is **not** affiliated with or endorsed by Mojang AB or Microsoft.

---

## 5. Reproduced Permissive License Texts

### SDL2 (zlib License)

```text
Copyright (C) 1997-2024 Sam Lantinga <slouken@libsdl.org>

This software is provided 'as-is', without any express or implied
warranty.  In no event will the authors be held liable for any damages
arising from the use of this software.

Permission is granted to anyone to use this software for any purpose,
including commercial applications, and to alter it and redistribute it
freely, subject to the following restrictions:

1. The origin of this software must not be misrepresented; you must not
   claim that you wrote the original software. If you use this software
   in a product, an acknowledgment in the product documentation would be
   appreciated but is not required.
2. Altered source versions must be plainly marked as such, and must not be
   misrepresented as being the original software.
3. This notice may not be removed or altered from any source distribution.
```

### Dear ImGui (MIT License)

```text
The MIT License (MIT)

Copyright (c) 2014-2024 Omar Cornut

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

### Nayuki QR Code Generator Library (MIT License)

```text
Copyright (c) Project Nayuki. (MIT License)
https://www.nayuki.io/page/qr-code-generator-library

Permission is hereby granted, free of charge, to any person obtaining a copy of
this software and associated documentation files (the "Software"), to deal in
the Software without restriction, including without limitation the rights to
use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of
the Software, and to permit persons to whom the Software is furnished to do so,
subject to the following conditions:
- The above copyright notice and this permission notice shall be included in
  all copies or substantial portions of the Software.
- The Software is provided "as is", without warranty of any kind, express or
  implied, including but not limited to the warranties of merchantability,
  fitness for a particular purpose and noninfringement. In no event shall the
  authors or copyright holders be liable for any claim, damages or other
  liability, whether in an action of contract, tort or otherwise, arising from,
  out of or in connection with the Software or the use or other dealings in the
  Software.
```

### Catch2 (Boost Software License 1.0 — Tests Only)

```text
Boost Software License - Version 1.0 - August 17th, 2003

Permission is hereby granted, free of charge, to any person or organization
obtaining a copy of the software and accompanying documentation covered by
this license (the "Software") to use, reproduce, display, distribute,
execute, and transmit the Software, and to prepare derivative works of the
Software, and to permit third-parties to whom the Software is furnished to
do so, all subject to the following:

The copyright notices in the Software and this entire statement, including
the above license grant, this restriction and the following disclaimer,
must be included in all copies of the Software, in whole or in part, and
all derivative works of the Software, unless such copies or derivative
works are solely in the form of machine-executable object code generated by
a source language processor.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE, TITLE AND NON-INFRINGEMENT. IN NO EVENT
SHALL THE COPYRIGHT HOLDERS OR ANYONE DISTRIBUTING THE SOFTWARE BE LIABLE
FOR ANY DAMAGES OR OTHER LIABILITY, WHETHER IN CONTRACT, TORT OR OTHERWISE,
ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
DEALINGS IN THE SOFTWARE.
```

### Apache License 2.0 Components

AndroidX, Jetpack Compose, Kotlin, ZXing Core, Android Gradle Plugin, Gradle Wrapper, and external `adb` are licensed under the **Apache License, Version 2.0**: https://www.apache.org/licenses/LICENSE-2.0
