#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="${1:-11.2.7}"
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
- **Logo Consistency Across All Surfaces:** Unified NethrLink Obsidian & Nether Portal icon, Desktop header mark, notification icon, and Linux/Windows system tray icons with a crisp smaller tilted cursor on the right side and zero stale variants.
- **Idle & Multi-Device Connection Hardening:** Pre-`HELLO` TCP socket authentication on Android prevents localhost port scanners from dropping active USB sessions or triggering background FGS wakes; thread-safe socket lifecycle + `12s` keepalive margin + active-session partial WakeLock + ADB poll debouncing keep idle multi-device links rock-solid with explicit disconnect reasons.
- **Multi-Device Auto-Align & Clean UI Polish:** Instant alignment on `Left`/`Right`/`Top`/`Bottom` without a separate `Auto-align` button, adaptive multi-device selector chips in the Position Bar, centered compact bottom status strip above Android navigation bar, status dots removed everywhere, clean `Workspace` card headers, and neutral top-right `USB Guide` button.
- **Stronger Vertical Flick Coast:** Tuned vertical trackpad momentum (`0.944x` glide decay and eliminated double-damping on ADB daemon frames) for brisk, natural fast-flick coasting while preserving 1:1 micro-ticks and instant reversals.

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
