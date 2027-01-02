#!/usr/bin/env bash
# The Plugin Hub's own code (Hub, HubList), run off the device by host/build.sh, so ./check refuses a tree where a list or a jar that is not
# as it was signed is taken, a plugin that ended the app as it started is started again, or one that was
# removed stays in memory (Forget reads Guice's and Gson's own fields: others than it knows fail here). Needs the host's classes, built before.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
. "$ROOT/tools/env.sh"
. "$ROOT/tools/jars.sh"
OUT=$(mktemp -d); trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/stubs/android/util" "$OUT/classes" "$OUT/work"
cat > "$OUT/stubs/android/util/Log.java" <<'J'
package android.util;
public final class Log {
    public static boolean isLoggable(String tag, int level) { return false; }
    public static int i(String tag, String line) { return 0; }
    public static int w(String tag, String line) { return 0; }
    public static int w(String tag, String line, Throwable t) { return 0; }
    public static int e(String tag, String line) { return 0; }
    public static int e(String tag, String line, Throwable t) { return 0; }
}
J
javac -nowarn -d "$OUT/classes" "$OUT/stubs/android/util/Log.java"
CP=$OUT/classes:$ROOT/re/host/classes:$ROOT/re/host/resources:$(IFS=:; echo "${HOST_JARS[*]}"):${ANDROID_JAR:-$ANDROID_SDK/platforms/android-37.0/android.jar}
javac -nowarn -cp "$CP" -d "$OUT/classes" "$ROOT/host/plugins/hub/HubCheck.java"
"$ROOT/host/plugins/hub/test/build.sh" "$OUT/hub"
java -cp "$CP" net.runelite.host.HubCheck "$OUT/work" "$OUT/hub"
# What the page says a plugin lacks: a class of the desktop's, a method that the host is said not to do, and nothing of what it has.
lacks() { "$ROOT/host/plugins/hub/stubcheck.sh" "$OUT"/hub/hub-test-"$1"_*.jar | grep "^L" | sort -u || true; }
echo 'Lnet/runelite/client/ui/ClientToolbar;.addNavigation(Lnet/runelite/client/ui/NavigationButton;)V' > "$OUT/undone"
said="$(lacks lacking)|$(lacks greeter)|$(lacks buttons)|$(lacks boats)|$(UNDONE=$OUT/undone lacks buttons)"
[[ $said == "Ljava/awt/Robot;||||$(cat "$OUT/undone")" ]] || { echo "  FAIL what a plugin lacks: $said"; exit 1; }
# What plugins do with Swing's parts is answered as the JDK answers it.
mkdir "$OUT/swing"
javac -nowarn -d "$OUT/swing" "$ROOT/host/plugins/hub/SwingCheck.java"
java -Djava.awt.headless=true -cp "$OUT/swing" SwingCheck > "$OUT/desktop.txt"
java --limit-modules java.base -Xbootclasspath/a:"$OUT/swing:$CP" SwingCheck > "$OUT/app.txt" 2>&1 || true
diff "$OUT/desktop.txt" "$OUT/app.txt" || { echo "  FAIL Swing here (>) is not as desktop's (<)"; exit 1; }
