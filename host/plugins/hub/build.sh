#!/usr/bin/env bash
# Builds Plugin Hub plugins from source for the Android host:
#   host/plugins/hub/build.sh <hub-name>...      e.g. visual-metronome shortest-path
# For each name, the pinned repository/commit come from host/plugins/hub/plugins.txt (copied from
# runelite/plugin-hub's plugins/<name>; refresh with --pin <name>). The source is cloned into the
# git-ignored re/hub-src/<name>, compiled with Lombok against our RuneLite 1.13.1 jars, and packed
# with its resources, LICENSE and a manifest (re/hub-build/<name>.jar), then converted with
# tools/dex-plugin.sh into re/host/plugins-extra/hub-<name>.jar. Never part of the default plugin set.
# A Maven dependency a plugin declares in build.gradle is used only from its row of tools/deps.txt, which tools/setup.sh
# fetches: for one without a row the build stops and prints the row to add once the dependency is reviewed.
# Every built jar goes through host/plugins/hub/netcheck.sh; NET-RAW (java.net/javax.net I/O, which
# NetGuard doesn't see) stops the build unless ALLOW_NET=1.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
PINS=$ROOT/host/plugins/hub/plugins.txt
OUT=$ROOT/re/hub-build
mkdir -p "$OUT" "$ROOT/re/hub-src" "$ROOT/re/host/plugins-extra"

if [[ ${1:-} == --pin ]]; then
    shift
    for name in "$@"; do
        d=$(curl -sf "https://raw.githubusercontent.com/runelite/plugin-hub/master/plugins/$name")
        repo=$(sed -n 's/^repository=//p' <<<"$d"); commit=$(sed -n 's/^commit=//p' <<<"$d")
        [[ -n $repo && -n $commit ]] || { echo "$name: no descriptor"; exit 1; }
        grep -v "^$name " "$PINS" > "$PINS.tmp" 2>/dev/null || true
        echo "$name $repo $commit" >> "$PINS.tmp"; sort -o "$PINS" "$PINS.tmp"; rm -f "$PINS.tmp"
        echo "pinned $name $commit"
    done
    exit 0
fi

# pinned <group:artifact:version>: the path of its jar in re/, which is the one its row of tools/deps.txt pins
pinned() {
    local g a v url sum dir jar
    IFS=: read -r g a v <<<"$1"
    url=https://repo1.maven.org/maven2/${g//.//}/$a/$v/$a-$v.jar
    read -r sum dir < <(awk -v u="$url" '$2 == u { print $1, ($3 ? $3 : "runelite") }' "$ROOT/tools/deps.txt") || {
        echo "$1 is not pinned -> review it (its licence must allow packing it), add this row to tools/deps.txt and run tools/setup.sh:" >&2
        echo "<the jar's SHA-256>  $url  hub-deps" >&2; return 1; }
    jar=$ROOT/re/$dir/${url##*/}
    [[ -f $jar && $(sha256sum "$jar" | cut -d' ' -f1) == "$sum" ]] || { echo "$jar is not the jar tools/deps.txt pins -> run tools/setup.sh" >&2; return 1; }
    echo "$jar"
}
LOMBOK=$(pinned org.projectlombok:lombok:1.18.30)
# FlatLaf (compile only, never packed): RuneLite's laf classes extend it (RuneLiteTabbedPaneUI); the
# host supplies a stand-in for the parts plugins reach (host/src/com/formdev/flatlaf).
FLATLAF=$(pinned com.formdev:flatlaf:3.2.5)
CP=$(ls "$ROOT"/re/runelite/*.jar | grep -v slf4j-simple | tr '\n' ':')$LOMBOK:$FLATLAF
for name in "$@"; do
    read -r _ repo commit < <(grep "^$name " "$PINS") || { echo "$name: not pinned (use --pin)"; exit 1; }
    src=$ROOT/re/hub-src/$name
    [[ -d $src/.git ]] || git clone -q "$repo" "$src"
    git -C "$src" cat-file -e "$commit^{commit}" 2>/dev/null || git -C "$src" fetch -q origin
    git -C "$src" checkout -q -f "$commit"
    # Dependencies beyond what the hub's gradle template provides.
    deps=$(grep -hE "^\s*(implementation|compile|api|runtimeOnly)\b" "$src"/build.gradle* 2>/dev/null \
        | grep -vE "runelite|lombok|junit|mockito|hamcrest|guice-testlib|testImplementation" || true)
    # Each is put on the compile classpath and unpacked into the plugin jar (as the hub's shadow jar does), with
    # the transitive runtime dependencies (Gradle resolves them, we don't) that host/plugins/hub/deps.txt lists
    # per plugin: "<name> group:artifact:version...".
    gavs=$(sed -n "s/^$name //p" "$ROOT/host/plugins/hub/deps.txt")
    while read -r dep; do
        [[ -n $dep ]] || continue
        gav=$(grep -oE "['\"][a-zA-Z0-9_.-]+:[a-zA-Z0-9_.-]+:[0-9][a-zA-Z0-9_.-]*['\"]" <<<"$dep" | tr -d "'\"") \
            || { echo "$name: a dependency that is not 'group:artifact:version': $dep"; exit 1; }
        gavs="$gav $gavs"
    done <<<"$deps"
    depjars=""
    for gav in $gavs; do
        dj=$(pinned "$gav") || { echo "$name: needs $gav"; exit 1; }
        depjars="$depjars:$dj"
    done
    lic=$(ls "$src" | grep -iE '^(license|licence|copying)' | head -1 || true)
    [[ -n $lic ]] || echo "$name: WARNING no LICENSE file in the repository"
    w=$OUT/$name; rm -rf "$w" && mkdir -p "$w/classes" "$w/jar"
    jlog=$w/javac.log
    javac --release 11 -nowarn -proc:full -encoding UTF-8 -cp "$CP$depjars" -processorpath "$LOMBOK" -d "$w/classes" \
        $(find "$src/src/main/java" -name '*.java') > "$jlog" 2>&1 || true
    grep -vE "^Note:" "$jlog" || true
    # javac can leave some classes behind on an error; never pack a partial plugin.
    if grep -qE "^[0-9]+ errors?$" "$jlog" || [[ -z $(find "$w/classes" -name '*.class' | head -1) ]]; then
        echo "$name: compile failed"; exit 1
    fi
    cp -r "$w/classes/." "$w/jar/"
    for dj in ${depjars//:/ }; do (cd "$w/jar" && unzip -qo "$dj" -x 'META-INF/MANIFEST.MF' 'META-INF/*.SF' 'META-INF/*.RSA' 'META-INF/*.DSA' 'module-info.class'); done
    [[ -d $src/src/main/resources ]] && cp -r "$src/src/main/resources/." "$w/jar/"
    [[ -n $lic ]] && cp "$src/$lic" "$w/jar/LICENSE-$name.txt"
    # Resources a gradle task generates: version.txt = "version=<project version>" (Bank Tag Layouts).
    if grep -q 'version.txt").text' "$src"/build.gradle* 2>/dev/null; then
        v=$(sed -nE "s/^version *= *['\"]([^'\"]+)['\"].*/\1/p" "$src"/build.gradle* | head -1)
        printf 'version=%s' "$v" > "$w/jar/version.txt"
    fi
    printf 'Manifest-Version: 1.0\nImplementation-Title: %s\nImplementation-Version: %s\n' "$name" "${commit:0:10}" > "$w/MANIFEST.MF"
    rm -f "$OUT/$name.jar"
    jar cfm "$OUT/$name.jar" "$w/MANIFEST.MF" -C "$w/jar" .
    # Network check (netcheck.sh): NET-RAW plugins bypass NetGuard; they are not dexed unless
    # ALLOW_NET=1 (orchestrator's OK). NET-OKHTTP ones go through NetGuard but still need Network QA.
    if ! "$ROOT/host/plugins/hub/netcheck.sh" "$OUT/$name.jar"; then
        if [[ -z ${ALLOW_NET:-} ]]; then
            echo "$name: NET-RAW (network outside NetGuard); not dexed. Review; ALLOW_NET=1 to build anyway"
            rm -f "$ROOT/re/host/plugins-extra/hub-$name.jar"; exit 1
        fi
    fi
    "$ROOT/tools/dex-plugin.sh" "$OUT/$name.jar" "$ROOT/re/host/plugins-extra/hub-$name.jar"
done
