#!/usr/bin/env bash
# What plugin jars ask for that the app does not have, by the app's own code (LinkScan), against the host that host/build.sh last made:
#   host/plugins/hub/stubcheck.sh <plugin.jar>...      as RuneLite has them: each is converted first, and none of their code is run
#   host/plugins/hub/stubcheck.sh --api                the methods of RuneLite's API that the host does not do (StubCheck): its api-missing.txt
# UNDONE=<file>: in place of the host's api-missing.txt. Java's own classes (java.base) are this machine's, not Android's: what Android
# lacks of those, host/tools/api_gaps.py lists.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../.." && pwd)
. "$ROOT/tools/env.sh"
. "$ROOT/tools/jars.sh"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
mkdir "$W/classes" "$W/jars"
# The host's java.awt and javax.swing in place of the JDK's: without its modules, and where such classes may come from.
CP=$ROOT/re/host/classes:$ROOT/re/host/client-subset.jar
for j in "${HOST_JARS[@]}"; do [[ $j == "$(jar_of client)" ]] || CP+=:$j; done
CP+=:$(jar_of asm):${ANDROID_JAR:-$ANDROID_SDK/platforms/android-37.0/android.jar}
javac -nowarn -cp "$CP" -d "$W/classes" "$ROOT"/host/plugins/hub/{StubCheck,LinkCheck}.java
host() { java --limit-modules java.base -Xbootclasspath/a:"$W/classes:$CP" "$@"; }
if [[ $1 == --api ]]; then host StubCheck "$ROOT/re/host/classes" "$(jar_of runelite-api)"; exit; fi
CONVERT=$("$ROOT/host/convert/build.sh" --classpath)
for jar in "$@"; do java -cp "$CONVERT" net.runelite.host.convert.Convert "$jar" "$W/jars/$(basename "$jar")"; done
host net.runelite.host.LinkCheck "${UNDONE:-$ROOT/re/host/resources/api-missing.txt}" "$W"/jars/*.jar
