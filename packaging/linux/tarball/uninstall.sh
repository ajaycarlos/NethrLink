#!/bin/bash
set -euo pipefail
PREFIX="${PREFIX:-/usr/local}"
rm -f "${PREFIX}/bin/nethrlink"
rm -rf "${PREFIX}/share/nethrlink"
rm -rf "${HOME}/.local/share/nethrlink"
rm -f "${HOME}/.local/share/applications/nethrlink.desktop"
rm -f "${HOME}/.local/share/icons/hicolor/256x256/apps/nethrlink.png"
echo "NethrLink uninstalled."
