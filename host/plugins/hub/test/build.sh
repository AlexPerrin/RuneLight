#!/usr/bin/env bash
# Builds the developer tools' own little Plugin Hub into <dir>: six plugins of ours and a list signed with a key made for this build
# (the tool hub_source, host/plugins/devtools/zz-plugin-hub.patch).   host/plugins/hub/test/build.sh <dir>
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/../../../.." && pwd)
HERE=$ROOT/host/plugins/hub/test
OUT=$(realpath -m "$1")
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
. "$ROOT/tools/jars.sh"
CP=$(IFS=:; echo "${HOST_JARS[*]}")
plugin() {  # plugin <class> <version>: its jar, $W/<class>-<version>.jar
    mkdir -p "$W/$1-$2/src" "$W/$1-$2/classes"
    sed "s/VERSION/$2/" "$HERE/$1.java" > "$W/$1-$2/src/$1.java"
    javac --release 11 -nowarn -proc:none -cp "$CP" -d "$W/$1-$2/classes" "$W/$1-$2/src/$1.java"
    jar cf "$W/$1-$2.jar" -C "$W/$1-$2/classes" .
}
plugin HubTestGreeter 1.0; plugin HubTestGreeter 2.0; plugin HubTestSocket 1.0; plugin HubTestReader 1.0; plugin HubTestLacking 1.0; plugin HubTestButtons 1.0; plugin HubTestBoats 1.0
keytool -genkeypair -keyalg RSA -alias t -dname CN=hub-test -validity 3650 -keystore "$W/keys" -storetype PKCS12 -storepass hub-test > "$W/keytool.log" 2>&1 || { cat "$W/keytool.log"; exit 1; }
rm -rf "$OUT"
for v in 1.0 2.0; do
    java "$HERE/MakeHub.java" "$W/keys" hub-test "$OUT" "list-$v.js" "hub-test-greeter|Hub Test Greeter|$v|Says hello in the log|$W/HubTestGreeter-$v.jar" \
        "hub-test-socket|Hub Test Socket|1.0|Connects by itself|$W/HubTestSocket-1.0.jar" "hub-test-reader|Hub Test Reader|1.0|Reads a page of example.org|$W/HubTestReader-1.0.jar" \
        "hub-test-lacking|Hub Test Lacking|1.0|Would move the mouse|$W/HubTestLacking-1.0.jar" "hub-test-buttons|Hub Test Buttons|1.0|A panel of two buttons|$W/HubTestButtons-1.0.jar" \
        "hub-test-boats|Hub Test Boats|1.0|Looks at the boats|$W/HubTestBoats-1.0.jar"
done
