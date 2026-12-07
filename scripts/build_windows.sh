#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

DIST_DIR="${ROOT_DIR}/dist/windows"
TOOLS_DIR="${ROOT_DIR}/.tools"
mkdir -p "$DIST_DIR" "$TOOLS_DIR"

ensure_mingw() {
    if command -v x86_64-w64-mingw32-g++ >/dev/null 2>&1 && command -v i686-w64-mingw32-g++ >/dev/null 2>&1; then
        export MINGW_CC_X64="x86_64-w64-mingw32-gcc"
        export MINGW_CXX_X64="x86_64-w64-mingw32-g++"
        export MINGW_RC_X64="x86_64-w64-mingw32-windres"
        export MINGW_CC_X86="i686-w64-mingw32-gcc"
        export MINGW_CXX_X86="i686-w64-mingw32-g++"
        export MINGW_RC_X86="i686-w64-mingw32-windres"
        return 0
    fi

    local LLVM_MINGW_TAG="20241217"
    local LLVM_MINGW_NAME="llvm-mingw-${LLVM_MINGW_TAG}-msvcrt-ubuntu-20.04-x86_64"
    local LLVM_MINGW_DIR="${TOOLS_DIR}/${LLVM_MINGW_NAME}"
    if [ ! -d "${LLVM_MINGW_DIR}/bin" ]; then
        echo "==> Downloading portable llvm-mingw (${LLVM_MINGW_TAG} MSVCRT for Win7/10/11)..."
        local TAR_PATH="${TOOLS_DIR}/${LLVM_MINGW_NAME}.tar.xz"
        curl -sSL -o "$TAR_PATH" \
            "https://github.com/mstorsjo/llvm-mingw/releases/download/${LLVM_MINGW_TAG}/${LLVM_MINGW_NAME}.tar.xz"
        tar -xf "$TAR_PATH" -C "$TOOLS_DIR"
        rm -f "$TAR_PATH"
    fi

    export PATH="${LLVM_MINGW_DIR}/bin:${PATH}"
    export MINGW_CC_X64="${LLVM_MINGW_DIR}/bin/x86_64-w64-mingw32-clang"
    export MINGW_CXX_X64="${LLVM_MINGW_DIR}/bin/x86_64-w64-mingw32-clang++"
    export MINGW_RC_X64="${LLVM_MINGW_DIR}/bin/x86_64-w64-mingw32-windres"
    export MINGW_CC_X86="${LLVM_MINGW_DIR}/bin/i686-w64-mingw32-clang"
    export MINGW_CXX_X86="${LLVM_MINGW_DIR}/bin/i686-w64-mingw32-clang++"
    export MINGW_RC_X86="${LLVM_MINGW_DIR}/bin/i686-w64-mingw32-windres"
}

package_portable() {
    local arch_label="$1"
    local exe_path="$2"
    local zip_name="$3"

    local stage="${ROOT_DIR}/packaging/windows/staging/${arch_label}"
    rm -rf "$stage"
    mkdir -p "${stage}/assets"
    cp "$exe_path" "${stage}/nethrlink.exe"
    cp -r assets/fonts assets/icons "${stage}/assets/"
    cp packaging/windows/README.txt "${stage}/README.txt"

    (cd "$stage" && zip -rq "${DIST_DIR}/${zip_name}" .)
}

python3 scripts/generate_assets.py
ensure_mingw

echo "==> [1/3] Cross-compiling Windows x64 (Win 7/10/11 64-bit)..."
cmake -S . -B build-win-x64 \
    -DCMAKE_TOOLCHAIN_FILE=packaging/windows/toolchain-mingw-x64.cmake \
    -DCMAKE_BUILD_TYPE=Release \
    -DNETHRLINK_BUILD_DESKTOP=ON \
    -DNETHRLINK_BUILD_TESTS=OFF
cmake --build build-win-x64 -j"$(nproc)"
package_portable "x64" "build-win-x64/desktop/nethrlink.exe" "NethrLink-Windows-x64-Portable.zip"

echo "==> [2/3] Cross-compiling Windows x86 (Win 10 32-bit)..."
cmake -S . -B build-win-x86 \
    -DCMAKE_TOOLCHAIN_FILE=packaging/windows/toolchain-mingw-x86.cmake \
    -DCMAKE_BUILD_TYPE=Release \
    -DNETHRLINK_BUILD_DESKTOP=ON \
    -DNETHRLINK_BUILD_TESTS=OFF
cmake --build build-win-x86 -j"$(nproc)"
package_portable "x86" "build-win-x86/desktop/nethrlink.exe" "NethrLink-Windows-x86-Portable.zip"

echo "==> [3/3] Staging Microsoft Store MSIX layout..."
MSIX_STAGE="${DIST_DIR}/msix-staging"
rm -rf "$MSIX_STAGE"
mkdir -p "${MSIX_STAGE}/Assets" "${MSIX_STAGE}/assets"
cp "build-win-x64/desktop/nethrlink.exe" "${MSIX_STAGE}/nethrlink.exe"
cp -r assets/fonts assets/icons "${MSIX_STAGE}/assets/"
cp assets/store/microsoft/*.png "${MSIX_STAGE}/Assets/"
cp packaging/windows/msix/AppxManifest.xml "${MSIX_STAGE}/AppxManifest.xml"
cp packaging/windows/msix/MSIX_SUBMISSION_GUIDE.md "${MSIX_STAGE}/MSIX_SUBMISSION_GUIDE.md"
(cd "$MSIX_STAGE" && zip -rq "${DIST_DIR}/NethrLink-MSIX-Staging-x64.zip" .)

echo "==> Windows cross-compile & packaging complete:"
ls -lh "$DIST_DIR"
