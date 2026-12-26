#!/bin/bash
set -euo pipefail
PREFIX="${PREFIX:-/usr/local}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo "Installing NethrLink into ${PREFIX}..."
install -Dm755 "${SCRIPT_DIR}/bin/nethrlink" "${PREFIX}/bin/nethrlink"
mkdir -p "${PREFIX}/share/nethrlink/assets"
cp -r "${SCRIPT_DIR}/share/nethrlink/assets/"* "${PREFIX}/share/nethrlink/assets/"

install -Dm644 "${SCRIPT_DIR}/share/applications/nethrlink.desktop" "${HOME}/.local/share/applications/nethrlink.desktop"
install -Dm644 "${SCRIPT_DIR}/share/icons/hicolor/256x256/apps/nethrlink.png" "${HOME}/.local/share/icons/hicolor/256x256/apps/nethrlink.png"

if [ "$(id -u)" -eq 0 ] && [ -d /etc/udev/rules.d ]; then
    install -Dm644 "${SCRIPT_DIR}/99-nethrlink-android.rules" /etc/udev/rules.d/99-nethrlink-android.rules
    udevadm control --reload-rules || true
    udevadm trigger --subsystem-match=usb || true
fi

echo "NethrLink installed! Run 'nethrlink' or launch from your application menu."
