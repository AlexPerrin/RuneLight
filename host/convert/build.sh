#!/usr/bin/env bash
# Builds the converter of plugin jars (Convert.java), once when one of its inputs changed:
#   re/host/convert/classes        to run on this machine: java -cp "$(host/convert/build.sh --classpath)" net.runelite.host.convert.Convert in.jar out.jar
#   re/host/convert/converter.jar  the same for the phone: with d8 and ASM, trimmed by R8 to what Convert uses. host/build.sh puts it in host.jar.
# d8 is the SDK's (build-tools 36.0.0), ASM the one tools/deps.txt pins.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
. "$ROOT/tools/env.sh"
. "$ROOT/tools/jars.sh"
OUT=$ROOT/re/host/convert
D8=${D8_JAR:-$ANDROID_SDK/build-tools/36.0.0/lib/d8.jar}
ASM=$(jar_of asm)
ANDROID_JAR=${ANDROID_JAR:-$ANDROID_SDK/platforms/android-37.0/android.jar}
SRC=("$ROOT"/host/convert/net/runelite/host/convert/*.java "$ROOT/host/src/net/runelite/host/NetScan.java")
STAMP=$(cat "${SRC[@]}" "$0" "$ASM" "$D8" | sha256sum | cut -d' ' -f1)
mkdir -p "$OUT"
exec 9> "$OUT/.lock"; flock 9
if [[ $(cat "$OUT/.stamp" 2>/dev/null) != "$STAMP" ]]; then
    rm -rf "$OUT/classes" "$OUT/converter.jar" "$OUT/.stamp" "$OUT/stub" && mkdir -p "$OUT/classes" "$OUT/stub"
    # NetScan asks the phone for a property, which the converter never does
    echo 'package net.runelite.host; final class Native { static String property(String name) { return ""; } }' > "$OUT/stub/Native.java"
    javac --release 11 -nowarn -cp "$D8:$ASM" -d "$OUT/classes" "${SRC[@]}" "$OUT/stub/Native.java" >&2
    (cd "$OUT/classes" && jar cf ../converter-classes.jar .)
    cat > "$OUT/keep.pro" <<'K'
-keep class net.runelite.host.convert.Convert { public static void main(java.lang.String[]); }
# d8 finds these by name
-keep class com.android.tools.r8.threading.providers.** { *; }
-dontwarn **
K
    java -cp "$D8" com.android.tools.r8.R8 --release --min-api 26 --lib "$ANDROID_JAR" --pg-conf "$OUT/keep.pro" --output "$OUT/converter.zip" \
        "$D8" "$ASM" "$OUT/converter-classes.jar" > "$OUT/r8.log" 2>&1 || { tail -5 "$OUT/r8.log" >&2; exit 1; }
    mkdir "$OUT/stub/dex" && (cd "$OUT/stub/dex" && unzip -q "$OUT/converter.zip" 'classes*.dex' && zip -qX -9 "$OUT/converter.jar" classes*.dex)
    rm -rf "$OUT/stub" "$OUT/converter.zip" "$OUT/converter-classes.jar"
    echo "$STAMP" > "$OUT/.stamp"
    ls -la "$OUT/converter.jar" >&2
fi
if [[ ${1:-} == --classpath ]]; then echo "$OUT/classes:$D8:$ASM"; fi
