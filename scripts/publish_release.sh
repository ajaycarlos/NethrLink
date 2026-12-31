#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="${1:-11.9.0}"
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
- **Portal Drag-Hover Opacity (+15%):** Boosted the Desktop Transfers full-window Nether Portal drag-hover overlay opacity safely (+38/255 alpha clamped) while preserving crisp text and pixel particles.
- **Multi-Device Drag-Drop Routing Fix (Samsung `SM-X115` + Xiaomi `M2006C3LII`):** Fixed Transfers-page drops silently defaulting to the first-connected device (`selected_screen_id_`), added Xdnd drop-position tracking and per-device `FileAck`/`FileCancel` session matching, and scoped ImGui transfer row IDs by device.
- **Dynamic Multi-Device Drop Zones + "Send to All":** Dragging over Transfers with `N >= 2` connected devices partitions the overlay into `N` equal labeled device columns plus a non-overlapping bottom **Send to All** broadcast dock target.
- **Type-Aware Direct File Open (Android & Desktop):** Kept tap/double-click folder reveal working and added a neutral monochrome **Open** button on received items (Android `FileProvider`/`MediaStore` typed `ACTION_VIEW` chooser; Desktop `execvp("xdg-open")` / `ShellExecuteW` without shell invocation).
- **Transfers History Icon (Dates & Devices):** Added a **History** icon button on Transfers (Android & Desktop) opening a compact persisted modal of past Sent/Received transfers with timestamps and device names.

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
