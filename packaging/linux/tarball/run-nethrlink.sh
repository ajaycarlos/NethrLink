#!/bin/bash
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export LD_LIBRARY_PATH="${HERE}/lib${LD_LIBRARY_PATH:+:${LD_LIBRARY_PATH}}"
export NETHRLINK_ASSETS_DIR="${HERE}/share/nethrlink/assets"
exec "${HERE}/bin/nethrlink" "$@"
