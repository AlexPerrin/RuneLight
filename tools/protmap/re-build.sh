#!/usr/bin/env bash
# Official builds from the archive to their reversing workspaces:
#
#   tools/protmap/re-build.sh <build> [<previous build>]    one build
#   tools/protmap/re-build.sh --all [<build>...]            the named builds (default every archived build), each
#                                                           from its predecessor in index.tsv
#
# The build's archive directory is the one whose base.apk has that versionName (index.tsv: 242/ holds 242.3).
# <archive dir>/split_config.arm64_v8a.apk -> re/<build>/osclient.so (+ .sha256), then the Ghidra project
# re/<build>/ghidra/osclient (program osclient.so): import with auto-analysis and FixSwitches.java, then one more
# auto-analysis (the reverse skill's rebuild, scripted). With a previous build, tools/protmap/rematch.py
# carries that build's names, protocol anchors and native offsets to this one (re/<build>/match/).
# Idempotent: a project whose .so sha matches the archive's is kept. Each Ghidra pass is logged in
# re/<build>/build.log with its seconds (the per-build cost row of protmap/PROCESS.md).
# --all: the projects are independent, so they are built in parallel: another starts while MemAvailable, less what
# the running ones may still take (GHIDRA_HEADLESS_MAXMEM each, less their resident size), holds one more
# GHIDRA_HEADLESS_MAXMEM, else when one ends; one runs whatever memory says. rematch then runs in build order (each
# reads its predecessor's protmap/<prev>/anchors.json). index.tsv is rewritten first and last (tools/protmap/index.py).
# ARCHIVE (default ~/osrs-plugins-reverse), RE (default $ARCHIVE/re), GHIDRA_HEADLESS, GHIDRA_HEADLESS_MAXMEM.
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
ARCHIVE=${ARCHIVE:-$HOME/osrs-plugins-reverse}
RE=${RE:-$ARCHIVE/re}
GHIDRA_HEADLESS=${GHIDRA_HEADLESS:-$HOME/tools/ghidra_12.1.4_PUBLIC/support/analyzeHeadless}
export GHIDRA_HEADLESS_MAXMEM=${GHIDRA_HEADLESS_MAXMEM:-6G}
[[ $# -ge 1 ]] || { echo "usage: re-build.sh <build> [<previous build>] | re-build.sh --all [<build>...]" >&2; exit 2; }

index() { python3 "$HERE/index.py" "$ARCHIVE" > /dev/null; }
col() {  # col <build> <column>: the build's value in index.tsv
    awk -F'\t' -v b="$1" -v c="$2" 'NR == 1 { for (i = 1; i <= NF; i++) h[$i] = i; next } $1 == b { print $h[c] }' \
        "$ARCHIVE/index.tsv"
}

project() {  # project <build>: re/<build>/osclient.so and its Ghidra project
    local build=$1 dir split d log so sha t
    dir=$(col "$build" archive)
    split=$ARCHIVE/$dir/split_config.arm64_v8a.apk
    [[ -n $dir && $dir != - && -f $split ]] || { echo "no archived build $build (index.tsv: '${dir:-none}')" >&2; return 2; }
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
        return 0
    fi
    mv "$so.tmp" "$so"
    echo "$sha" > "$so.sha256"
    note "extracted: $build .so $sha"
    rm -rf "$d/ghidra.new"; mkdir -p "$d/ghidra.new"
    t=$SECONDS
    "$GHIDRA_HEADLESS" "$d/ghidra.new" osclient -import "$so" -scriptPath "$HERE/../ghidra_scripts" \
        -postScript FixSwitches.java > "$d/import.log" 2>&1 || { note "FAILED pass 1 (import.log)"; return 1; }
    note "ghidra pass 1 (import, auto-analysis, FixSwitches): $((SECONDS - t)) s"
    t=$SECONDS
    "$GHIDRA_HEADLESS" "$d/ghidra.new" osclient -process osclient.so >> "$d/import.log" 2>&1 \
        || { note "FAILED pass 2 (import.log)"; return 1; }
    note "ghidra pass 2 (auto-analysis): $((SECONDS - t)) s"
    rm -rf "$d/ghidra"; mv "$d/ghidra.new" "$d/ghidra"
}

rematch() {  # rematch <build> <previous build>
    python3 "$HERE/rematch.py" "$RE/$2" "$RE/$1" | tee -a "$RE/$1/build.log"
}

need_kib() { numfmt --from=iec "$GHIDRA_HEADLESS_MAXMEM" | awk '{ print int($1 / 1024) }'; }

room() {  # true when one more project fits: MemAvailable less what the running ones may still take holds one more
    local avail need owed=0 p rss
    need=$(need_kib)
    avail=$(awk '/^MemAvailable:/ { print $2 }' /proc/meminfo)
    for p in "${!running[@]}"; do
        rss=$(ps -o rss= -g "$p" 2>/dev/null | awk '{ s += $1 } END { print s + 0 }')
        (( owed += rss < need ? need - rss : 0 )) || true
    done
    (( avail - owed >= need ))
}

index
if [[ $1 != --all ]]; then
    project "$1"
    [[ -z ${2:-} ]] || rematch "$1" "$2"
    index
    exit 0
fi
shift
if [[ $# -eq 0 ]]; then
    mapfile -t builds < <(awk -F'\t' 'NR > 1 && $5 != "-" { print $1 }' "$ARCHIVE/index.tsv")
else
    builds=("$@")
fi
set -m  # each project in its own process group, so its JVM's resident size is read by group
declare -A running=() failed=()
pending=("${builds[@]}")
while (( ${#pending[@]} || ${#running[@]} )); do
    if (( ${#pending[@]} )) && { (( ${#running[@]} == 0 )) || room; }; then
        b=${pending[0]}; pending=("${pending[@]:1}")
        project "$b" &
        running[$!]=$b
        echo "re-build: $b started (${#running[@]} running)"
        continue
    fi
    set +e; wait -n -p done_pid "${!running[@]}"; rc=$?; set -e
    b=${running[$done_pid]}; unset "running[$done_pid]"
    (( rc == 0 )) || failed[$b]=$rc
    echo "re-build: $b done (exit $rc, ${#running[@]} running)"
done
set +m
for b in "${builds[@]}"; do
    p=$(col "$b" predecessor)
    if [[ -n ${failed[$b]:-} ]]; then echo "re-build: $b failed, no rematch" >&2; continue; fi
    if [[ $p == - || ! -f $RE/$p/osclient.so ]]; then echo "re-build: $b has no predecessor project ($p)"; continue; fi
    rematch "$b" "$p"
done
index
(( ${#failed[@]} == 0 ))
