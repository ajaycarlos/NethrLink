#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="${1:-11.7.8}"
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
- **Layered Editable SVG Brand Mark & Desktop Header Fix:** Master SVGs now use explicit `viewBox="0 0 512 512"` and separate movable `<g>` layers (`layer-background`, `layer-aura`, `layer-frame`, `layer-portal`, `layer-cursor`). Desktop renders the canonical mark via an OpenGL texture inside the vertically centered header slot.
- **Clean `Connect` Button & Disabled Host Controls:** Removed leading icon from `Connect` buttons for clean centered text. `Snap to PC` and `Reclaim Control` are disabled and blacked out across Desktop UI and system tray whenever control is on the host PC, re-enabling automatically during remote handoff.
- **Default White Cursor (Xiaomi Force-Dark Fix) & LWW Color Sync:** Disabled Android/MIUI Force Dark inversion on the cursor overlay so Xiaomi `M2006C3LII` renders crisp `#FFFFFF` fill + `#000000` border. Added cross-platform `CursorStyle` (`0x17`) sync using monotonic revision + origin tie-break + scope, with a dedicated Android **Cursor** page (tablet rail + Input/Settings link) and inline Desktop **Workspace** color controls.
- **Transfers Split, Native Reveal & File Clipboard Guardrails:** Separated Transfers into `All / Sent / Received` with byte/count accounting; click (Android) or double-click (Desktop) received items to reveal them in the native file manager. Hardened bidirectional file copy-paste with 512 MiB size cap, symlink/traversal/reserved-name guards, executable MIME/extension warnings, strict chunk-bounds checks, atomic staging + SHA-256 verification, and echo suppression.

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
