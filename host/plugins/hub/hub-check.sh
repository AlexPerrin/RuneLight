#!/usr/bin/env bash
# The Plugin Hub's own code (Hub, HubList), run off the device by host/build.sh, so ./check refuses a tree where a list or a jar that is not
# as it was signed is taken, or a plugin that ended the app as it started is started again. Needs the host's classes, built before.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
. "$ROOT/tools/env.sh"
OUT=$(mktemp -d); trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/stubs/android/util" "$OUT/classes" "$OUT/work"
cat > "$OUT/stubs/android/util/Log.java" <<'J'
package android.util;
public final class Log {
    public static int i(String tag, String line) { return 0; }
    public static int w(String tag, String line) { return 0; }
    public static int w(String tag, String line, Throwable t) { return 0; }
    public static int e(String tag, String line) { return 0; }
    public static int e(String tag, String line, Throwable t) { return 0; }
}
J
javac -nowarn -d "$OUT/classes" "$OUT/stubs/android/util/Log.java"
CP=$OUT/classes:$ROOT/re/host/classes:$ROOT/re/host/resources:$(ls "$ROOT"/re/runelite/*.jar | grep -v slf4j-simple | paste -sd:):${ANDROID_JAR:-$ANDROID_SDK/platforms/android-37.0/android.jar}
javac -nowarn -cp "$CP" -d "$OUT/classes" "$ROOT/host/plugins/hub/HubCheck.java"
"$ROOT/host/plugins/hub/test/build.sh" "$OUT/hub"
java -cp "$CP" net.runelite.host.HubCheck "$OUT/work" "$OUT/hub"
