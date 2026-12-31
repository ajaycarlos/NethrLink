#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="${1:-11.9.6}"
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
- **Responsive Workspace Quick Controls Layout:** The Workspace right-hand column (`Connection Status & Controls`, `Quick Controls`, and `Cursor Color`) now adapts cleanly to tight window widths and heights by dynamically reflowing action buttons, stacking checkboxes when narrow, tightening card spacing on short viewports, wrapping color swatches cleanly, and switching the pane columns to `ImGuiChildFlags_AutoResizeY` with bottom clearance so the outer scroll reaches the bottom without clipping.
- **High-Contrast Scrollbar Visibility:** Updated ImGui scrollbar theme colors (`ImGuiCol_ScrollbarGrab`, `Hovered`, `Active`) to a crisp white/light-neutral tone over a subtle dark track (`ScrollbarSize = 10px`) so scrollbars remain clearly visible against dark obsidian surfaces.
- **Maintained from v11.9.1:** Keeps live `0°`/`90°`/`180°`/`270°` orientation sync, coalesced rotation handshakes, input/scroll/gesture helpers, portal drag-drop multi-device zones, monochrome delete actions, and the 6-asset public GitHub Release policy (`.aab` and `MSIX-Staging` remain local-only in `dist/`).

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
