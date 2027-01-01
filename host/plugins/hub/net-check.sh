#!/usr/bin/env bash
# The network gates of the host (docs/app-telemetry.md, "What a plugin may reach"), run off the device on the app's own code:
#   host/plugins/hub/net-check.sh [<dexed plugin jar>...]
# First NetCheck.java: NetGuard as OkHttp asks it, against servers on loopback, NetScan on jars made for it, and the websites HubSites finds in a jar. Then, per jar
# given, "load" or "REFUSE <reason>". host/build.sh runs it, so ./check does; host/plugins/hub/build.sh runs it on each jar it makes.
# exit 0: passed, 1: a gate fails its test, 2: a jar given is refused.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
. "$ROOT/tools/env.sh"
RL=$ROOT/re/runelite
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
mkdir -p "$OUT/src/net/runelite/host" "$OUT/src/android/util"
cat > "$OUT/src/net/runelite/host/Native.java" <<'J'
package net.runelite.host;
final class Native { static String property(String name) { return ""; } }
J
cat > "$OUT/src/android/util/Log.java" <<'J'
package android.util;
public final class Log {
    public static final java.util.List<String> LINES = new java.util.concurrent.CopyOnWriteArrayList<>();
    public static int i(String tag, String line) { LINES.add(tag + ": " + line); return 0; }
}
J
CP=$RL/okhttp-3.14.9.jar:$RL/okio-1.17.2.jar:$RL/jsr305-3.0.2.jar:$RL/guava-23.2-jre.jar:${D8_JAR:-$ANDROID_SDK/build-tools/36.0.0/lib/d8.jar}
mapfile -t gate < <(find "$ROOT/host/src/okhttp3" "$OUT/src" -name '*.java' 2>/dev/null)
javac -nowarn -XDsuppressNotes -cp "$CP" -d "$OUT/classes" "${gate[@]}" "$ROOT"/host/src/net/runelite/host/Net{Guard,Scan}.java "$ROOT/host/src/net/runelite/host/HubSites.java" "$ROOT/host/plugins/hub/NetCheck.java"
cp "$ROOT/host/plugins/vetted-jars.txt" "$OUT/classes/"
# the certificate of the test's own servers, which stand on loopback for every name
keytool -genkeypair -keyalg RSA -alias t -dname CN=test -ext san=dns:api.runelite.net,dns:elsewhere.test,dns:secure.runescape.com,dns:third.test -validity 2 \
    -keystore "$OUT/keys" -storetype PKCS12 -storepass loopback > "$OUT/keytool.log" 2>&1 || { cat "$OUT/keytool.log"; exit 1; }
java -cp "$OUT/classes:$CP" net.runelite.host.NetCheck "$OUT" "$@"
