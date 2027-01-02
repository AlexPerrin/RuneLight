#!/usr/bin/env bash
# What plugin jars ask for that the app does not have, by the app's own code (LinkScan), against the host that host/build.sh last made:
#   host/plugins/hub/stubcheck.sh <plugin.jar>...      as RuneLite has them: each is converted first, and none of their code is run
# UNDONE=<file>: in place of the host's api-missing.txt. Java's own classes (java.base) are this machine's, not Android's: what Android
# lacks of those, host/tools/api_gaps.py lists.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
. "$ROOT/tools/env.sh"
. "$ROOT/tools/jars.sh"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
mkdir "$W/classes" "$W/jars"
CONVERT=$("$ROOT/host/convert/build.sh" --classpath)
for jar in "$@"; do java -cp "$CONVERT" net.runelite.host.convert.Convert "$jar" "$W/jars/$(basename "$jar")"; done
# The host's java.awt and javax.swing in place of the JDK's: without its modules, and where such classes may come from.
HOST=$ROOT/re/host/classes:$ROOT/re/host/client-subset.jar
for j in "${HOST_JARS[@]}"; do [[ $j == "$(jar_of client)" ]] || HOST+=:$j; done
HOST+=:${ANDROID_JAR:-$ANDROID_SDK/platforms/android-37.0/android.jar}
javac -nowarn -cp "$ROOT/re/host/classes" -d "$W/classes" "$ROOT/host/plugins/hub/LinkCheck.java"
java --limit-modules java.base -Xbootclasspath/a:"$W/classes:$HOST" net.runelite.host.LinkCheck "${UNDONE:-$ROOT/re/host/resources/api-missing.txt}" "$W"/jars/*.jar
