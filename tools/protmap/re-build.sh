#!/usr/bin/env bash
# One official build from the archive to its reversing workspace, in one step:
#
#   tools/protmap/re-build.sh <build> [<previous build>]
#
# <archive>/<build>/split_config.arm64_v8a.apk -> re/<build>/osclient.so (+ .sha256), then the Ghidra project
# re/<build>/ghidra/osclient (program osclient.so): import with auto-analysis and FixSwitches.java, then one more
# auto-analysis (the reverse skill's rebuild, scripted). With a previous build, tools/protmap/rematch.py
# carries that build's names, protocol anchors and native offsets to this one (re/<build>/match/).
# Idempotent: a project whose .so sha matches the archive's is kept. Each Ghidra pass is logged in
# re/<build>/build.log with its seconds (the per-build cost row of protmap/PROCESS.md).
# ARCHIVE (default ~/osrs-plugins-reverse), RE (default $ARCHIVE/re), GHIDRA_HEADLESS, GHIDRA_HEADLESS_MAXMEM.
set -euo pipefail
build=${1:?usage: re-build.sh <build> [<previous build>]}
prev=${2:-}
HERE=$(cd "$(dirname "$0")" && pwd)
ARCHIVE=${ARCHIVE:-$HOME/osrs-plugins-reverse}
RE=${RE:-$ARCHIVE/re}
GHIDRA_HEADLESS=${GHIDRA_HEADLESS:-$HOME/tools/ghidra_12.1.4_PUBLIC/support/analyzeHeadless}
export GHIDRA_HEADLESS_MAXMEM=${GHIDRA_HEADLESS_MAXMEM:-6G}
split=$ARCHIVE/$build/split_config.arm64_v8a.apk
[[ -f $split ]] || { echo "no archived build $build: $split" >&2; exit 2; }
d=$RE/$build
mkdir -p "$d"
log=$d/build.log
note() { printf '%s %s\n' "$(date -u +%FT%TZ)" "$*" | tee -a "$log"; }

so=$d/osclient.so
unzip -p "$split" lib/arm64-v8a/liblibs.hal.system.osclient.so > "$so.tmp"
sha=$(sha256sum "$so.tmp" | cut -d' ' -f1)
if [[ -f $d/ghidra/osclient.gpr && "$(cat "$so.sha256" 2>/dev/null)" == "$sha" ]]; then
    rm -f "$so.tmp"
    note "kept: $build .so $sha, project up to date"
else
    mv "$so.tmp" "$so"
    echo "$sha" > "$so.sha256"
    note "extracted: $build .so $sha"
    rm -rf "$d/ghidra.new"; mkdir -p "$d/ghidra.new"
    t=$SECONDS
    "$GHIDRA_HEADLESS" "$d/ghidra.new" osclient -import "$so" -scriptPath "$HERE/../ghidra_scripts" \
        -postScript FixSwitches.java > "$d/import.log" 2>&1 || { note "FAILED pass 1 (import.log)"; exit 1; }
    note "ghidra pass 1 (import, auto-analysis, FixSwitches): $((SECONDS - t)) s"
    t=$SECONDS
    "$GHIDRA_HEADLESS" "$d/ghidra.new" osclient -process osclient.so >> "$d/import.log" 2>&1 \
        || { note "FAILED pass 2 (import.log)"; exit 1; }
    note "ghidra pass 2 (auto-analysis): $((SECONDS - t)) s"
    rm -rf "$d/ghidra"; mv "$d/ghidra.new" "$d/ghidra"
fi
if [[ -n $prev ]]; then
    python3 "$HERE/rematch.py" "$RE/$prev" "$d" | tee -a "$log"
fi
