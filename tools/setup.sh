#!/usr/bin/env bash
# One-time setup of a clean clone: checks the toolchain, fetches the jars the plugin host and the plugins are built from and with
# (tools/deps.txt: SHA-256, URL, and the directory of re/ it goes in where that is not runelite; each is verified) and
# configures the native build in re/build.
#   tools/setup.sh
#   tools/setup.sh jars     the jars alone: what ./check runs, so that a row of tools/deps.txt is all a new version takes
# Needs the official OSRS app pair (build 243.3; not distributed here) under re/ at the paths store.sha256 names and pins.
# Environment (all optional, see tools/env.sh): ANDROID_SDK, ANDROID_NDK, APKTOOL_JAR, ADB.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
cd "$ROOT"
. tools/env.sh
jars() {
    local sum url dir f part
    while read -r sum url dir; do
        f=re/${dir:-runelite}/${url##*/}
        mkdir -p "${f%/*}"
        if [[ ! -f $f ]] || [[ $(sha256sum "$f" | cut -d' ' -f1) != "$sum" ]]; then
            echo "setup: fetching ${url##*/}"
            part=$f.part.$$   # several checkouts may share re/runelite
            curl -sfL -A RuneHarness -o "$part" "$url" || { rm -f "$part"; echo "setup: download failed: $url" >&2; exit 1; }
            [[ $(sha256sum "$part" | cut -d' ' -f1) == "$sum" ]] || { rm -f "$part"; echo "setup: checksum mismatch: ${url##*/}" >&2; exit 1; }
            mv "$part" "$f"
        fi
    done < tools/deps.txt
}
if [[ ${1:-} == jars ]]; then jars; exit; fi
fail=0
need() { command -v "$1" >/dev/null 2>&1 || { echo "setup: missing '$1' ($2)" >&2; fail=1; }; }
need java "JDK 17+"; need jar "JDK 17+"; need python3 "Python 3"; need curl curl; need unzip unzip; need zip zip
need cmake "CMake 3.22+"; need ninja ninja; need keytool "JDK"; need zipalign "Android build-tools"; need apksigner "Android build-tools"
[[ -f $APKTOOL_JAR ]] || { echo "setup: apktool not found at $APKTOOL_JAR (download apktool.jar from https://apktool.org, or set APKTOOL_JAR)" >&2; fail=1; }
[[ -f $ANDROID_SDK/platforms/android-37.0/android.jar ]] || { echo "setup: Android SDK platform android-37.0 not found under $ANDROID_SDK (set ANDROID_SDK)" >&2; fail=1; }
[[ -f $ANDROID_SDK/build-tools/36.0.0/lib/d8.jar ]] || { echo "setup: Android build-tools 36.0.0 not found under $ANDROID_SDK" >&2; fail=1; }
NDK=${ANDROID_NDK:-${ANDROID_NDK_HOME:-}}
if [[ -z $NDK ]]; then NDK=$(ls -d "$ANDROID_SDK"/ndk/*/ "$HOME"/Android/Sdk/ndk/*/ 2>/dev/null | sort -V | tail -1 || true); NDK=${NDK%/}; fi
TOOLCHAIN=$NDK/build/cmake/android.toolchain.cmake
[[ -n $NDK && -f $TOOLCHAIN ]] || { echo "setup: Android NDK not found (install one under \$ANDROID_SDK/ndk, or set ANDROID_NDK)" >&2; fail=1; }
(cd re && sha256sum -c --quiet ../store.sha256) || { echo "setup: re/ lacks the official OSRS app pair (build 243.3) that store.sha256 names" >&2; fail=1; }
(( fail == 0 )) || exit 1

jars

cmake -S native -B re/build -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$TOOLCHAIN" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 > /dev/null
echo "setup: done. Build with: host/build.sh && ninja -C re/build && tools/repack.sh"
