#!/usr/bin/env bash
# tools/not-debuggable.sh <apk>: reads the APK's manifest. exit 0: it is not android:debuggable="true". 1: it is.
# Any other exit: the manifest could not be read (no such APK, no apktool, java failed), which says nothing of the APK.
# `./check --release` refuses a debuggable APK (DEBUGGABLE=1 repacks are the agents' dev builds only).
unread() { echo "$1" >&2; exit 2; }   # no `set -e`: a command that fails would exit 1, which is the answer "debuggable"
[[ -f ${1:-} ]] || unread "usage: tools/not-debuggable.sh <apk>"
. "$(dirname "$0")/jars.sh"
apktool=$(jar_of apktool) || unread "$1: no apktool to read it with"
d=$(mktemp -d) || unread "$1: no temporary directory"
trap 'rm -rf "$d"' EXIT
java -jar "$apktool" d -q -s --no-assets -f "$1" -o "$d/x" || unread "$1: apktool could not decode it"
app=$(grep -m1 '<application[ >]' "$d/x/AndroidManifest.xml") || unread "$1: no <application> in its manifest"
if [[ $app == *' android:debuggable="true"'* ]]; then echo "$1: debuggable"; exit 1; fi
echo "$1: not debuggable"
