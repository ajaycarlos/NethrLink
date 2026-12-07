#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODE="${1:---all}"

kill_running_nethrlink() {
    local sig="$1"
    if command -v pgrep >/dev/null 2>&1; then
        while IFS= read -r pid; do
            [ -z "$pid" ] && continue
            if [ "$pid" != "$$" ] && [ "$pid" != "$PPID" ]; then
                kill "-${sig}" "$pid" 2>/dev/null || true
            fi
        done < <(pgrep -u "$(id -u)" -x "nethrlink" 2>/dev/null || true)
    fi
    # Also catch mounted AppImage runtime processes whose argv[0] ends in .AppImage and contains NethrLink
    local uid
    uid="$(id -u)"
    for cmdf in /proc/[0-9]*/cmdline; do
        [ -r "$cmdf" ] || continue
        local pid_dir pid owner arg0
        pid_dir="$(dirname "$cmdf")"
        pid="$(basename "$pid_dir")"
        [ "$pid" = "$$" ] || [ "$pid" = "$PPID" ] && continue
        owner="$(stat -c '%u' "$pid_dir" 2>/dev/null || true)"
        [ "$owner" = "$uid" ] || continue
        arg0="$(tr '\0' '\n' < "$cmdf" 2>/dev/null | head -n1 || true)"
        case "$(basename "$arg0")" in
            *NethrLink*.AppImage|*nethrlink*.AppImage)
                kill "-${sig}" "$pid" 2>/dev/null || true
                ;;
        esac
    done
}

echo "==> Purging running NethrLink / AppImage instances..."
kill_running_nethrlink TERM
sleep 0.5
kill_running_nethrlink KILL

echo "==> Cleaning stale staging & leftover build directories outside dist/..."
rm -rf \
    "${ROOT_DIR}/packaging/linux/deb/pkg" \
    "${ROOT_DIR}/packaging/linux/tarball/staging" \
    "${ROOT_DIR}/packaging/linux/appimage/AppDir" \
    "${ROOT_DIR}/packaging/windows/staging" \
    "${ROOT_DIR}/build-core"

if [ "$MODE" = "--all" ]; then
    echo "==> Purging stray test AppImages, local installs, and old packages outside dist/..."
    rm -f \
        "${HOME}/.local/bin/nethrlink" \
        "${HOME}/.local/share/applications/nethrlink.desktop" \
        "${HOME}/.local/share/icons/hicolor/256x256/apps/nethrlink.png" \
        /tmp/nethrlink*.log \
        /tmp/nethrlink-*.lock \
        /tmp/nethrlink-*.sock
    rm -rf "${HOME}/.local/share/nethrlink"

    if [ -n "${XDG_RUNTIME_DIR:-}" ]; then
        rm -f "${XDG_RUNTIME_DIR}/nethrlink.lock" "${XDG_RUNTIME_DIR}/nethrlink.sock"
    fi

    for dir in "${HOME}/Downloads" "${HOME}/Desktop" "${HOME}"; do
        [ -d "$dir" ] || continue
        find "$dir" -maxdepth 1 -type f \( \
            -iname "NethrLink*.AppImage" -o \
            -iname "nethrlink_*.deb" -o \
            -iname "NethrLink-*.tar.gz" -o \
            -iname "NethrLink-v*.apk" \
        \) -print -delete 2>/dev/null || true
    done

    echo "==> Clearing old release packages in dist/ prior to clean rebuild..."
    rm -f \
        "${ROOT_DIR}/dist/linux/"*.deb \
        "${ROOT_DIR}/dist/linux/"*.AppImage \
        "${ROOT_DIR}/dist/linux/"*.tar.gz \
        "${ROOT_DIR}/dist/android/"*.apk \
        "${ROOT_DIR}/dist/android/"*.aab \
        "${ROOT_DIR}/dist/windows/"*.zip
    rm -rf "${ROOT_DIR}/dist/windows/msix-staging"
fi

echo "==> Purge complete."
