#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="${1:-11.9.1}"
TAG="v${VERSION}"
DIST_DIR="${ROOT_DIR}/dist"

ASSETS=(
    "${DIST_DIR}/linux/nethrlink_${VERSION}_amd64.deb"
    "${DIST_DIR}/linux/NethrLink-${VERSION}-linux-x86_64.tar.gz"
    "${DIST_DIR}/linux/NethrLink-x86_64.AppImage"
    "${DIST_DIR}/windows/NethrLink-Windows-x64-Portable.zip"
    "${DIST_DIR}/windows/NethrLink-Windows-x86-Portable.zip"
    "${DIST_DIR}/android/NethrLink-v${VERSION}.apk"
)

# Permanent exclusion guard: Play Store AAB and Microsoft Store MSIX staging stay local-only.
for asset in "${ASSETS[@]}"; do
    base="$(basename "$asset")"
    case "$base" in
        *.aab|*MSIX-Staging*|*msix-staging*)
            echo "ERROR: Refusing to upload store-only asset: $asset" >&2
            exit 1
            ;;
    esac
    if [ ! -f "$asset" ]; then
        echo "ERROR: Missing public release asset: $asset" >&2
        exit 1
    fi
done

if [ "${#ASSETS[@]}" -ne 6 ]; then
    echo "ERROR: Expected exactly 6 public assets, found ${#ASSETS[@]}" >&2
    exit 1
fi

NOTES_FILE="$(mktemp)"
trap 'rm -f "$NOTES_FILE"' EXIT
cat > "$NOTES_FILE" <<'EOF'
## NethrLink v__VERSION__

### Highlights
- **Dynamic Orientation Sync (`0°`, `90°`, `180°`, `270°`):** Android now reads and reports live `Display.getRotation()` alongside natural (`0°`) dimensions to match Desktop's `ScreenNode` contract, eliminating upside-down (`180°`) to landscape (`90°`/`270°`) axis inversion and double-swapped bounds.
- **Coalesced, Ordered Rotation Handshake:** `NethrClientManager` serializes `DISPLAY_METRICS` updates with a 60 ms coalesce, geometry dedupe, and 260 ms post-rotation settle re-check so rapid rotation bursts never overwrite newer state with stale pre-rotation dimensions.
- **Clean Gesture & Drag Cancellation on Rotation:** `NethrAccessibilityService` listens to `DisplayManager` (handling `180°` flips that skip `onConfigurationChanged`), guards against non-geometric display ticks (brightness/VRR), resets nav-bar/scroll gesture state, and cancels active touch/ADB drags without emitting stale `UP` taps. Desktop cleanly releases held mouse buttons while keeping keyboard modifiers intact and re-clamps the cursor.
- **Multi-Device & Edge Anchoring Fixes:** Preserves shared `Left`/`Top` edges when rotating adjacent devices so tiles never jump across the host PC, validates/normalizes incoming dimensions, DPI, and orientation angles, and updates Android's Display Info card live across rotations.
- **OSS License & Hygiene:** Includes GPL-3.0-or-later repository licensing and templates (`2ce5d12`).

### Downloads
- **Linux:** `nethrlink___VERSION___amd64.deb`, `NethrLink-__VERSION__-linux-x86_64.tar.gz`, `NethrLink-x86_64.AppImage`
- **Windows:** `NethrLink-Windows-x64-Portable.zip`, `NethrLink-Windows-x86-Portable.zip`
- **Android:** `NethrLink-v__VERSION__.apk`
EOF
sed -i "s/__VERSION__/${VERSION}/g" "$NOTES_FILE"

echo "==> Publishing GitHub Release ${TAG} with 6 public assets (excluding .aab and MSIX-Staging)..."
gh release create "$TAG" "${ASSETS[@]}" \
    --title "NethrLink ${TAG}" \
    --notes-file "$NOTES_FILE"
