#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VERSION="11.9.6"
BUILD_DIR="${ROOT_DIR}/build-linux"
DIST_DIR="${ROOT_DIR}/dist/linux"
mkdir -p "$DIST_DIR" "${ROOT_DIR}/.tools"

if [ "${1:-}" = "--purge" ]; then
    "${ROOT_DIR}/scripts/purge_stale_artifacts.sh" --all
else
    "${ROOT_DIR}/scripts/purge_stale_artifacts.sh" --staging
    rm -f "${DIST_DIR}/"*.deb "${DIST_DIR}/"*.AppImage "${DIST_DIR}/"*.tar.gz
fi

echo "==> [1/6] Generating assets..."
python3 scripts/generate_assets.py

echo "==> [2/6] Configuring & building Linux desktop + CTest..."
cmake -S . -B "$BUILD_DIR" -DCMAKE_BUILD_TYPE=Release -DNETHRLINK_BUILD_DESKTOP=ON -DNETHRLINK_BUILD_TESTS=ON
cmake --build "$BUILD_DIR" -j"$(nproc)"
ctest --test-dir "$BUILD_DIR" --output-on-failure

BIN_PATH="${BUILD_DIR}/desktop/nethrlink"

echo "==> [3/6] Building Debian package (.deb)..."
DEB_ROOT="${ROOT_DIR}/packaging/linux/deb/pkg"
rm -rf "$DEB_ROOT"
mkdir -p \
    "${DEB_ROOT}/DEBIAN" \
    "${DEB_ROOT}/usr/bin" \
    "${DEB_ROOT}/usr/share/applications" \
    "${DEB_ROOT}/usr/share/nethrlink/assets" \
    "${DEB_ROOT}/etc/udev/rules.d"

cp packaging/linux/deb/control "${DEB_ROOT}/DEBIAN/control"
cp packaging/linux/deb/postinst "${DEB_ROOT}/DEBIAN/postinst"
chmod 755 "${DEB_ROOT}/DEBIAN/postinst"

install -m755 "$BIN_PATH" "${DEB_ROOT}/usr/bin/nethrlink"
cp -r assets/* "${DEB_ROOT}/usr/share/nethrlink/assets/"
install -m644 packaging/linux/nethrlink.desktop "${DEB_ROOT}/usr/share/applications/nethrlink.desktop"
install -m644 packaging/linux/99-nethrlink-android.rules "${DEB_ROOT}/etc/udev/rules.d/99-nethrlink-android.rules"

for sz in 16 24 32 48 64 128 256 512; do
    install -Dm644 "assets/icons/nethrlink_${sz}.png" \
        "${DEB_ROOT}/usr/share/icons/hicolor/${sz}x${sz}/apps/nethrlink.png"
done

dpkg-deb --build --root-owner-group "$DEB_ROOT" "${DIST_DIR}/nethrlink_${VERSION}_amd64.deb"

echo "==> [4/6] Building portable tarball (.tar.gz)..."
TAR_STAGING="${ROOT_DIR}/packaging/linux/tarball/staging/NethrLink-${VERSION}-linux-x86_64"
rm -rf "${ROOT_DIR}/packaging/linux/tarball/staging"
mkdir -p \
    "${TAR_STAGING}/bin" \
    "${TAR_STAGING}/lib" \
    "${TAR_STAGING}/share/nethrlink/assets" \
    "${TAR_STAGING}/share/applications" \
    "${TAR_STAGING}/share/icons/hicolor/256x256/apps"

install -m755 "$BIN_PATH" "${TAR_STAGING}/bin/nethrlink"
cp -r assets/* "${TAR_STAGING}/share/nethrlink/assets/"
install -m644 packaging/linux/nethrlink.desktop "${TAR_STAGING}/share/applications/nethrlink.desktop"
install -m644 assets/icons/nethrlink_256.png "${TAR_STAGING}/share/icons/hicolor/256x256/apps/nethrlink.png"
install -m644 packaging/linux/99-nethrlink-android.rules "${TAR_STAGING}/99-nethrlink-android.rules"
install -m755 packaging/linux/tarball/install.sh "${TAR_STAGING}/install.sh"
install -m755 packaging/linux/tarball/uninstall.sh "${TAR_STAGING}/uninstall.sh"
install -m755 packaging/linux/tarball/run-nethrlink.sh "${TAR_STAGING}/run-nethrlink.sh"

tar -C "${ROOT_DIR}/packaging/linux/tarball/staging" -czf \
    "${DIST_DIR}/NethrLink-${VERSION}-linux-x86_64.tar.gz" \
    "NethrLink-${VERSION}-linux-x86_64"

echo "==> [5/6] Building AppImage..."
APPDIR="${ROOT_DIR}/packaging/linux/appimage/AppDir"
rm -rf "$APPDIR"
mkdir -p "${APPDIR}/usr/bin" "${APPDIR}/usr/lib" "${APPDIR}/usr/share/nethrlink/assets"

install -m755 "$BIN_PATH" "${APPDIR}/usr/bin/nethrlink"
cp -r assets/* "${APPDIR}/usr/share/nethrlink/assets/"
install -m644 packaging/linux/nethrlink.desktop "${APPDIR}/nethrlink.desktop"
install -m644 assets/icons/nethrlink_256.png "${APPDIR}/nethrlink.png"

cat > "${APPDIR}/AppRun" <<'EOF'
#!/bin/sh
HERE="$(dirname "$(readlink -f "$0")")"
export LD_LIBRARY_PATH="${HERE}/usr/lib${LD_LIBRARY_PATH:+:${LD_LIBRARY_PATH}}"
export NETHRLINK_ASSETS_DIR="${HERE}/usr/share/nethrlink/assets"
exec "${HERE}/usr/bin/nethrlink" "$@"
EOF
chmod 755 "${APPDIR}/AppRun"

# Bundle only non-standard indicator libraries into AppDir/usr/lib so host
# glibc, Mesa/GLX, X11, Wayland, GLib/GIO, and GTK3 modules remain ABI-compatible.
while IFS= read -r lib; do
    base="$(basename "$lib")"
    case "$base" in
        libayatana-*.so*|libdbusmenu-*.so*|libappindicator*.so*)
            cp -L "$lib" "${APPDIR}/usr/lib/" || true
            ;;
    esac
done < <(ldd "$BIN_PATH" | awk '/=> \// {print $3}')

APPIMAGETOOL="$(command -v appimagetool || true)"
if [ -z "$APPIMAGETOOL" ]; then
    APPIMAGETOOL="${ROOT_DIR}/.tools/appimagetool-x86_64.AppImage"
    if [ ! -x "$APPIMAGETOOL" ]; then
        curl -sSL -o "$APPIMAGETOOL" \
            "https://github.com/AppImage/appimagetool/releases/download/continuous/appimagetool-x86_64.AppImage"
        chmod +x "$APPIMAGETOOL"
    fi
    ARCH=x86_64 "$APPIMAGETOOL" --appimage-extract-and-run "$APPDIR" "${DIST_DIR}/NethrLink-x86_64.AppImage"
else
    ARCH=x86_64 "$APPIMAGETOOL" "$APPDIR" "${DIST_DIR}/NethrLink-x86_64.AppImage"
fi

echo "==> [6/6] Verifying Linux packages & startup..."
DEB_PATH="${DIST_DIR}/nethrlink_${VERSION}_amd64.deb"
APPIMAGE_PATH="${DIST_DIR}/NethrLink-x86_64.AppImage"

if ldd "$BIN_PATH" | grep -q "not found"; then
    echo "ERROR: Unresolved shared library in $BIN_PATH:" >&2
    ldd "$BIN_PATH" | grep "not found" >&2
    exit 1
fi

if command -v desktop-file-validate >/dev/null 2>&1; then
    desktop-file-validate packaging/linux/nethrlink.desktop
fi

DEB_DEPENDS="$(dpkg-deb -f "$DEB_PATH" Depends)"
for req in libayatana-appindicator3-1 libgtk-3 libglib2.0 libgl1 libx11-6; do
    if ! printf '%s' "$DEB_DEPENDS" | grep -q "$req"; then
        echo "ERROR: .deb Depends missing required package '$req': $DEB_DEPENDS" >&2
        exit 1
    fi
done

VERIFY_TMP="$(mktemp -d)"
trap 'rm -rf "$VERIFY_TMP"' EXIT

dpkg-deb -x "$DEB_PATH" "${VERIFY_TMP}/deb-extract"
test -x "${VERIFY_TMP}/deb-extract/usr/bin/nethrlink"
test -f "${VERIFY_TMP}/deb-extract/usr/share/nethrlink/assets/fonts/Inter-Regular.ttf"
test -f "${VERIFY_TMP}/deb-extract/usr/share/applications/nethrlink.desktop"
if ldd "${VERIFY_TMP}/deb-extract/usr/bin/nethrlink" | grep -q "not found"; then
    echo "ERROR: Unresolved shared library in extracted .deb binary" >&2
    exit 1
fi

(
    cd "${VERIFY_TMP}"
    "$APPIMAGE_PATH" --appimage-extract >/dev/null
    test -x squashfs-root/AppRun
    test -x squashfs-root/usr/bin/nethrlink
    test -f squashfs-root/usr/share/nethrlink/assets/fonts/Inter-Regular.ttf
    if LD_LIBRARY_PATH="${PWD}/squashfs-root/usr/lib${LD_LIBRARY_PATH:+:${LD_LIBRARY_PATH}}" \
        ldd squashfs-root/usr/bin/nethrlink | grep -q "not found"; then
        echo "ERROR: Unresolved shared library in extracted AppImage" >&2
        exit 1
    fi
)

smoke_launch() {
    local label="$1"
    shift
    local log_file="${VERIFY_TMP}/smoke-${label}.log"
    local rc=0
    set +e
    timeout 2s "$@" >"$log_file" 2>&1
    rc=$?
    set -e
    if [ "$rc" -ne 124 ]; then
        echo "ERROR: Smoke launch '$label' exited prematurely (rc=$rc):" >&2
        cat "$log_file" >&2
        exit 1
    fi
    if grep -qE "X Error of failed request|Bus error|Segmentation fault" "$log_file"; then
        echo "ERROR: Smoke launch '$label' logged fatal error:" >&2
        cat "$log_file" >&2
        exit 1
    fi
    echo "  [OK] $label stayed running cleanly"
}

if [ "${NETHRLINK_SKIP_SMOKE:-0}" != "1" ] && [ -n "${DISPLAY:-}" ]; then
    smoke_launch "deb-extracted" env NETHRLINK_ASSETS_DIR="${VERIFY_TMP}/deb-extract/usr/share/nethrlink/assets" \
        "${VERIFY_TMP}/deb-extract/usr/bin/nethrlink" --verbose
    smoke_launch "appimage-extract-and-run" "$APPIMAGE_PATH" --appimage-extract-and-run --verbose
    if [ -e /dev/fuse ] && [ -r /dev/fuse ] && [ -w /dev/fuse ]; then
        smoke_launch "appimage-fuse" "$APPIMAGE_PATH" --verbose
    fi
fi

echo "==> Linux build & packaging complete:"
ls -lh "$DIST_DIR"
