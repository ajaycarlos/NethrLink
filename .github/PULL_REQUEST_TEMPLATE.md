## Summary

<!-- Briefly describe what this PR changes and why. -->

Fixes #<!-- issue number, or N/A -->

## Scope
- [ ] Core (`core/`)
- [ ] Desktop (`desktop/`)
- [ ] Android (`android/`)
- [ ] Packaging / Scripts (`packaging/`, `scripts/`)
- [ ] Docs / Assets (`README.md`, `assets/`, etc.)

## Verification
- [ ] C++ unit tests pass (`ctest --test-dir build-linux --output-on-failure` or `./scripts/build_linux.sh`)
- [ ] Android JVM unit tests pass (`./gradlew testDebugUnitTest` or `./scripts/build_android.sh`)
- [ ] Tested on real hardware (list OS / Android version / device models if applicable):
  - <!-- e.g., Ubuntu 24.04 X11, Android 14 SM-X115 -->

## Hygiene & Policy Checklist
- [ ] No unrelated changes or regressions to scroll/gesture/input helpers
- [ ] No scratch/build/store-only files staged (`test_artifacts/`, `dist/`, `.aab`, `MSIX-Staging`, keys/passwords, real device serials)
- [ ] Preserves the 6-asset GitHub Release policy (`.aab` and `MSIX-Staging` local-only in `dist/`)
- [ ] Any new third-party dependencies or assets are GPL-3.0 compatible and listed in `THIRD_PARTY_NOTICES.md`
- [ ] Contributions are submitted under **GPL-3.0-or-later** (`LICENSE`)

## Screenshots / Recordings (UI changes only)
<!-- Attach before/after screenshots or a short recording if UI changed. -->
