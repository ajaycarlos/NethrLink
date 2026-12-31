# Contributing to NethrLink

Thank you for helping improve NethrLink! Copyright (C) 2026 `ajaycarlos`.

## License Agreement

NethrLink is licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)** (see [LICENSE](LICENSE)). By submitting a pull request or patch, you agree that your contributions are licensed under the same terms. Do not introduce third-party code or assets that are incompatible with GPL-3.0 or lack clear attribution in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Reporting Bugs

Use the [Bug Report](.github/ISSUE_TEMPLATE/bug_report.yml) form. All bug reports **must** include:
- NethrLink Desktop and Android versions
- OS / Android version and device model
- USB / ADB connection status (`adb devices`)
- **Numbered steps to reproduce**
- Expected vs. actual behavior
- Relevant logs (Desktop `startup.log` / `--verbose` output and/or Android **Transfers & Diagnostics** log)

Issues without reproducible steps may be closed or labeled `needs-repro`.

## Feature Requests

Use the [Feature Request](.github/ISSUE_TEMPLATE/feature_request.yml) form. Keep proposals aligned with NethrLink's **wired-only USB/ADB**, local-first design (no cloud relays, accounts, or analytics; see [PRIVACY.md](PRIVACY.md)).

## Local Build & Verification

```bash
# Regenerate icons, headers, and store assets (only when modifying visual assets)
python3 scripts/generate_assets.py

# Linux Desktop + Core CTest unit tests + packages (.deb, AppImage, .tar.gz)
./scripts/build_linux.sh

# Windows cross-compile (x64 & x86 portable ZIPs + local-only MSIX staging)
./scripts/build_windows.sh

# Android JVM unit tests + APK + local-only AAB
./scripts/build_android.sh
```

## Pull Request Guidelines

- **Focused scope:** One logical fix or feature per PR; avoid unrelated refactors or formatting churn.
- **Test before opening:** Run CTest (`build_linux.sh`) for C++ changes and `./gradlew testDebugUnitTest` (`build_android.sh`) for Android changes. Note any physical devices tested.
- **No scratch or store-only artifacts:** Never commit `dist/`, `build-*/`, `test_artifacts/`, `.apk`, `.aab`, `MSIX-Staging`, signing keys, passwords, or real device serials.
- **Release policy:** Public GitHub Releases strictly publish **6 assets only** (Linux `.deb`, `.tar.gz`, `AppImage`; Windows `x64` & `x86` Portable ZIPs; Android `.apk`). `.aab` and `MSIX-Staging` remain local-only in `dist/`.
- **Asset hygiene:** Do not add copyrighted third-party textures or fonts without license verification and updating [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- **Security & privacy:** Never log keystrokes, passwords, or screen contents. For security or privacy concerns, contact the maintainer directly (see [PRIVACY.md](PRIVACY.md)).
