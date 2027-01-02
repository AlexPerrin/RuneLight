#!/usr/bin/env bash
# Builds the Android plugin host: re/host/host.jar (classes*.dex), embedded into libosrsrl.so.
# Inputs: the rows of tools/deps.txt that name no directory: RuneLite's API and client, and what the client runs on.
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
. "$ROOT/tools/jars.sh"
OUT=$ROOT/re/host
. "$ROOT/tools/env.sh"
SDK=$ANDROID_SDK
ANDROID_JAR=${ANDROID_JAR:-$SDK/platforms/android-37.0/android.jar}
D8="java -cp ${D8_JAR:-$SDK/build-tools/36.0.0/lib/d8.jar} com.android.tools.r8.D8"

API=$(jar_of runelite-api); CLIENT=$(jar_of client); OKHTTP=$(jar_of okhttp)
CP=$(IFS=:; echo "${HOST_JARS[*]}")

rm -rf "$OUT/gen" "$OUT/classes" "$OUT/client-classes" "$OUT/awt-classes" "$OUT/awt-shim.jar" "$OUT/resources"
mkdir -p "$OUT/gen/net/runelite/host" "$OUT/classes" "$OUT/client-classes"

# 0. The app's java.awt answers about its shapes as the JDK's does.
"$ROOT/host/tools/awt-table.sh"

# 1. Throwing implementations of the API interfaces; host classes override what works.
for iface in Client Player NPC Projectile GraphicsObject WorldView MessageNode widgets.Widget ItemContainer ItemComposition NPCComposition ObjectComposition Scene Tile EnumComposition; do
    name=${iface##*.}
    java -cp "$API" "$ROOT/host/gen/GenStub.java" net.runelite.api.$iface net.runelite.host ${name}Stub \
        > "$OUT/gen/net/runelite/host/${name}Stub.java"
done
# Widgets are tolerant: plugins set many properties (and create children) that aren't written
# back into the game yet; the bag stores them instead of throwing.
java -cp "$API" "$ROOT/host/gen/GenStub.java" net.runelite.api.widgets.Widget net.runelite.host WidgetBag --bag \
    > "$OUT/gen/net/runelite/host/WidgetBag.java"
# The world map isn't read from the game yet; plugins get inert bags.
for iface in worldmap.WorldMap worldmap.WorldMapData; do
    name=${iface##*.}
    java -cp "$API" "$ROOT/host/gen/GenStub.java" net.runelite.api.$iface net.runelite.host ${name}Bag --bag \
        > "$OUT/gen/net/runelite/host/${name}Bag.java"
done

# 1b. Headless java.awt/javax.swing for everything the client and the plugin jars in re/hub (and
#     re/hub-build, Plugin Hub builds from host/plugins/hub/build.sh)
#     reference but the hand-written shim lacks (plugins build Swing panels in startUp).
#     Regenerated only when an input changes.
HUB_JARS=$(ls "$ROOT"/re/hub/*.jar "$ROOT"/re/hub-build/*.jar "$ROOT"/re/devtools-build/devtools.jar 2>/dev/null || true)
# host/gen/awt-baseline-*.txt: the refs and classes of the full set of core and Hub plugins this host supports. They are
# merged into what the jars above reference, so the host compiles the same with or without the Hub jars present.
STAMP=$( (cat "$CLIENT" $HUB_JARS "$ROOT/host/gen/GenHeadless.java" "$ROOT/host/tools/awt_refs.py" "$ROOT"/host/gen/awt-baseline-*.txt; find "$ROOT/host/awt" -name '*.java' | sort) | md5sum | cut -d' ' -f1)
if [[ ! -f $OUT/headless/.stamp || $(cat "$OUT/headless/.stamp") != "$STAMP" ]]; then
    python3 "$ROOT/host/tools/awt_refs.py" "$OUT/swing-refs.txt" "$OUT/swing-classes.txt" "$CLIENT" "$API" $HUB_JARS
    LC_ALL=C sort -u "$OUT/swing-refs.txt" "$ROOT/host/gen/awt-baseline-refs.txt" -o "$OUT/swing-refs.txt"
    LC_ALL=C sort -u "$OUT/swing-classes.txt" "$ROOT/host/gen/awt-baseline-classes.txt" -o "$OUT/swing-classes.txt"
    rm -rf "$OUT/headless"
    java "$ROOT/host/gen/GenHeadless.java" "$OUT/swing-refs.txt" "$OUT/swing-classes.txt" "$ROOT/host/awt" \
        "$OUT/headless" "$ANDROID_JAR" 2>&1 | grep -v "^skipped" || true
    echo "$STAMP" > "$OUT/headless/.stamp"
fi

# 2. Compile the host, the generated stubs and the java.awt shim (host/awt) together against
#    android.jar: -source 8 with a boot class path has no module system, so the shim's
#    java.awt classes are accepted and everything is checked against what ART provides.
rm -rf "$OUT/compile-stubs" && mkdir -p "$OUT/compile-stubs"
javac -nowarn -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d "$OUT/compile-stubs" \
    $(find "$ROOT/host/compile-stubs" -name '*.java') 2>&1 | grep -v -E "^warning|^[0-9]+ warnings?$" || true
javac -nowarn -Xlint:none -source 8 -target 8 -bootclasspath "$ANDROID_JAR:$OUT/compile-stubs" -cp "$CP" -d "$OUT/classes" \
    $(find "$ROOT/host/src" "$OUT/gen" "$ROOT/host/awt" "$OUT/headless" -name '*.java') > "$OUT/javac.log" 2>&1 || true
grep -v -E "^warning|^Note|^[0-9]+ warnings?$" "$OUT/javac.log" || true
# javac still writes some classes when others fail; a partial host.jar fails at runtime instead.
if grep -qE "^[0-9]+ errors?$" "$OUT/javac.log" || [[ ! -f $OUT/classes/net/runelite/host/Host.class ]]; then
    echo "host compile failed"; exit 1
fi

# 3. The RuneLite client jar, so plugins find the utility classes, events, components and
#    services they reference. Classes only load when used, so the Swing UI costs nothing until
#    touched. Same-name host replacements are removed below.
(cd "$OUT/client-classes" && unzip -q "$CLIENT" -x 'META-INF/*')
# Classes the host replaces with same-name sources (d8 rejects duplicates).
while read -r f; do
    f=$OUT/client-classes/${f%.java}
    rm -f "$f.class" "$f"\$*.class
done < <(cd "$ROOT/host/src" && find net/runelite/client -name '*.java')
# RuneLite's sign-in at Jagex is not in the app: ./check refuses a host that holds or names a class of it (tools/core_plugins.py).
rm -rf "$OUT"/client-classes/net/runelite/client/{rs/auth,plugins/jagexauth}
# Grand Exchange keeps its trade history, which getEnvironment()'s 1 would stop; the build ends where that could open an upload.
java -cp "$(jar_of asm)" "$ROOT/host/gen/OfferHistory.java" "$OUT/client-classes"
(cd "$OUT/client-classes" && jar cf ../client-subset.raw.jar .)
# Java 9+ calls in the client classes (Moonlight potion's toArray(IntFunction), Fairy Ring's
# Collectors.toUnmodifiableMap) -> JdkCompat, as the converter does for plugin jars.
ASM=$(jar_of asm)
java -cp "$("$ROOT/host/convert/build.sh" --classpath)" net.runelite.host.convert.CompatRewrite "$OUT/client-subset.raw.jar" "$OUT/client-subset.jar"
# Resources (fonts, runelite.properties, icons, ...) go into host.jar beside the dex files.
mkdir -p "$OUT/resources"
(cd "$OUT/client-classes" && find . -type f ! -name '*.class' -exec cp --parents {} "$OUT/resources/" \;)
cp "$ROOT/host/plugins/core.txt" "$OUT/resources/core-plugins.txt"   # the plugins the app comes with (Host.loadBuiltIn)
# The jars NetScan passes by their checksum: those looked at, and the devtools just built from this tree (its local server).
cp "$ROOT/host/plugins/vetted-jars.txt" "$OUT/resources/"
DEVTOOLS=$OUT/plugins-extra/devtools.jar
[[ ! -f $DEVTOOLS ]] || echo "$(sha256sum < "$DEVTOOLS" | cut -d' ' -f1)  devtools  its server on the phone's loopback, reached over adb alone" >> "$OUT/resources/vetted-jars.txt"
# The Plugin Hub's converter, which the app runs as a process of its own, and what is known of its plugins here (Hub).
cp "$OUT/convert/converter.jar" "$ROOT/host/plugins/hub/tried.txt" "$OUT/resources/"
# For tools/api-probe.sh: the commit this host was built from, and the host methods that reach native hooks.
git -C "$ROOT" describe --always --dirty --abbrev=12 > "$OUT/resources/osrsrl-build.txt" 2>/dev/null || echo unknown > "$OUT/resources/osrsrl-build.txt"
java -cp "$ASM" "$ROOT/host/gen/NativeCalls.java" "$OUT/classes" > "$OUT/resources/api-native.txt"
# The methods of RuneLite's API that nothing of the host does, and those of java.awt and javax.swing that do nothing though a phone has need of them, for what the Hub's page says of a plugin (LinkScan).
{ "$ROOT/host/plugins/hub/stubcheck.sh" --api; grep -vEf <(grep -v '^#' "$ROOT/host/gen/awt-needless.txt") "$OUT/headless/nothing.txt"; } > "$OUT/resources/api-missing.txt"
(cd "$OUT/classes" && jar cf ../host-classes.jar .)

# 4. Dex everything into one jar. Missing desktop-only classes (java.awt, Swing) only warn;
#    code touching them fails when it runs, not when it loads. OkHttp goes in without the class the host has its own of
#    (host/src/okhttp3), through which every request asks NetGuard.
cp "$OKHTTP" "$OUT/okhttp.jar"
zip -qd "$OUT/okhttp.jar" okhttp3/internal/http/RealInterceptorChain.class
jars=()
for j in "${HOST_JARS[@]}"; do [[ $j == "$CLIENT" || $j == "$OKHTTP" ]] || jars+=("$j"); done
rm -f "$OUT/host.jar"
$D8 --release --min-api 26 --lib "$ANDROID_JAR" --output "$OUT/host.jar" \
    "$OUT/host-classes.jar" "$OUT/client-subset.jar" "$OUT/okhttp.jar" "${jars[@]}" 2>&1 \
    | grep -v -E "^Warning|Missing class|referenced from" | head -20 || true
[[ -f $OUT/host.jar ]] || { echo "host dex failed"; exit 1; }
(cd "$OUT/resources" && zip -qr "$OUT/host.jar" .)

# 5. java.awt members the API or the reused client classes call but the shim lacks
#    (these would be NoSuchMethodErrors at runtime). Also run it on plugin jars.
python3 "$ROOT/host/tools/check_awt.py" "$OUT/classes" "$OUT/client-subset.jar" "$API" | sed 's/^/awt shim missing: /' 

# 6. The network gates do what docs/app-telemetry.md says.
"$ROOT/host/plugins/hub/net-check.sh"
# 7. And the Plugin Hub takes only what RuneLite signed.
"$ROOT/host/plugins/hub/hub-check.sh"
ls -la "$OUT/host.jar"
