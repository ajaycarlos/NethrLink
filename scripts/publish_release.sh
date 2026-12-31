#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="${1:-11.8.0}"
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
- **Desktop Portal Drag-Hover Overlay (Transfers):** Dragging files from the native file manager over the NethrLink Desktop window while on the **Transfers** page now displays a lightweight animated Nether Portal violet overlay reusing the existing 32x32 pixelated portal texture, with bounded white/lavender/purple pixel particles that clear immediately on drop, leave, or cancel.
- **Monochrome Delete Button on Received Files (Android & Desktop):** Added a compact neutral monochrome trash icon button on the right side of received transfer rows (no red fill or colored background) that removes the transfer entry and deletes the local file safely with clear error feedback if missing or locked, without affecting tap/double-click reveal.
- **Desktop Header, Host Controls & Transfers Polish:** Preserved all existing input/scroll/gesture helpers, notification teardown, overlay lifecycle, layered SVG branding, LWW cursor color sync, and strict 6-asset release packaging.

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
