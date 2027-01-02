#!/usr/bin/env bash
# Rebuilds the official OSRS app with libosrsrl.so injected, as an app of its own (tools/patch_package.py): RuneLight, package $PKG.
#   tools/repack.sh            -> re/out/RuneLight.apk, one universal arm64 APK, signed with re/debug.keystore
#   tools/repack.sh --install  -> also installs it on the connected device, over an older one (`adb install -r`)
#   SERVER=10.0.2.2:8080 tools/repack.sh
#                              -> also points the game at the test server (config URLs +
#                                 login RSA modulus from $SERVER_TOOLS/sidecar/data/rsa.properties, or $MODULUS)
#   LOCAL_AUTH=1 SERVER=... tools/repack.sh
#                              -> also lets the app sign in against the server's local OpenID
#                                 provider (server LOCAL_AUTH=true) instead of a Jagex account
#   GAME_PORT=40255 SERVER=... tools/repack.sh
#                              -> also patches the game port the client connects to (it ignores
#                                 jav_config for that; tools/openrune/patch_port.py)
#   DEBUGGABLE=1 ... tools/repack.sh
#                              -> also marks the app android:debuggable (run-as reaches its data): the agents'
#                                 dev builds only; `./check --release` refuses a debuggable APK
#   OPENRUNE=1 LOCAL_AUTH=1 tools/repack.sh
#                            -> the build for OpenRune ($SERVER_TOOLS, the fork's local/server-tools):
#                                 SERVER=10.0.2.2:8080 (its jav_config sidecar), GAME_PORT=43594 and
#                                 the modulus from `$SERVER_TOOLS/scripts/openrune.sh modulus`, unless set explicitly
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/.." && pwd)
RE=$ROOT/re
OUT=$RE/out
. "$ROOT/tools/env.sh"
. "$ROOT/tools/jars.sh"
APKTOOL_JAR=$(jar_of apktool)
HOOK_SO=$RE/build/libosrsrl.so
KEYSTORE=$RE/debug.keystore
KS_PASS=android

[[ -f $HOOK_SO ]] || { echo "build native/ first (missing $HOOK_SO)"; exit 1; }
# The official pair the native hooks are ported to: store.sha256 names it under re/ (not provided) and pins it.
(cd "$RE" && sha256sum -c --quiet "$ROOT/store.sha256") || { echo "re/ lacks the official APK pair of store.sha256"; exit 1; }
BASE_APK=$RE/$(sed -n '1s/^[0-9a-f]*  //p' "$ROOT/store.sha256"); SPLIT_APK=$RE/$(sed -n '2s/^[0-9a-f]*  //p' "$ROOT/store.sha256")

if [[ -n ${OPENRUNE:-} ]]; then
    SERVER=${SERVER:-10.0.2.2:8080}
    GAME_PORT=${GAME_PORT:-43594}
    MODULUS=${MODULUS:-$("${SERVER_TOOLS:-$HOME/src/openrune-work/server-tools}/scripts/openrune.sh" modulus)}
fi
mkdir -p "$OUT"

# 1. Decode classes and resources (the manifest must be text for the telemetry switches; LOCAL_AUTH
#    also edits the network security config).
rm -rf "$RE/apk/base"
java -jar "$APKTOOL_JAR" d -q -f "$BASE_APK" -o "$RE/apk/base"
if [[ -n ${LOCAL_AUTH:-} ]]; then
    python3 -I "$ROOT/tools/patch_local_auth.py" "$RE/apk/base"
fi
# 1a. DEBUGGABLE=1, the agents' dev builds only (never a release): run-as reaches the app's data.
if [[ -n ${DEBUGGABLE:-} ]]; then
    python3 -I - "$RE/apk/base/AndroidManifest.xml" <<'EOF'
import sys
p = sys.argv[1]
s = open(p).read()
if "android:debuggable=" in s: sys.exit("android:debuggable already set in " + p)
t = s.replace("<application ", '<application android:debuggable="true" ', 1)
if t == s: sys.exit("<application> not found in " + p)
open(p, "w").write(t)
print("patched", p, "debuggable")
EOF
fi
# 1b. Telemetry off, every build (docs/app-telemetry.md): Singular never starts, the consent sync
#     POST to account.jagex.com is disabled, OneTrust never starts, Firebase Messaging asks for no token, Braze is
#     disabled, Firebase Analytics deactivated, Crashlytics collection off.
python3 -I "$ROOT/tools/patch_telemetry.py" "$RE/apk/base"

# 1c. An app of its own: its package, links, name and icon.
python3 -I "$ROOT/tools/patch_package.py" "$RE/apk/base" "$PKG" "$ROOT/docs/assets/logo.svg"

# 1d. No setting changed while the app is open restarts the game's screen, which ends the game and asks for the sign-in again. The official
#     manifest names what it takes itself; these are the rest that Android restarts an activity for: bold text, a theme's or wallpaper's
#     colours and other resource overlays, the form of address, the display's colour range. The game draws none of it from resources.
python3 -I - "$RE/apk/base/AndroidManifest.xml" <<'EOF'
import re, sys
p = sys.argv[1]
s = open(p).read()
m = re.search(r'<activity [^>]*android:name="com\.jagex\.android\.MainActivity"[^>]*>', s)
c = m and re.search(r'android:configChanges="([^"]*)"', m[0])
if not c: sys.exit("no configChanges on the game's activity in " + p)
names = c[1].split("|")
names += [n for n in ("fontWeightAdjustment", "assetsPaths", "grammaticalGender", "colorMode") if n not in names]
open(p, "w").write(s.replace(m[0], m[0].replace(c[0], 'android:configChanges="%s"' % "|".join(names))))
print("patched", p, "configChanges", "|".join(names))
EOF

# 2. Load our library right after the game's.
SMALI=$(grep -rl 'const-string [vp][0-9]*, "libs.hal.system.osclient"' "$RE/apk/base"/smali*/com/jagex/android/)
python3 -I - "$SMALI" <<'EOF'
import re, sys
path = sys.argv[1]
src = open(path).read()
pat = re.compile(r'(const-string ([vp]\d+), "libs\.hal\.system\.osclient"\n(?:\s*(?:\.line \d+)?\n)*\s*'
                 r'invoke-static \{\2\}, Ljava/lang/System;->loadLibrary\(Ljava/lang/String;\)V\n)')
m = pat.search(src)
if not m: sys.exit("loadLibrary call not found in " + path)
reg = m.group(2)
inject = (f'\n    const-string {reg}, "osrsrl"\n\n'
          f'    invoke-static {{{reg}}}, Ljava/lang/System;->loadLibrary(Ljava/lang/String;)V\n')
open(path, "w").write(src[:m.end()] + inject + src[m.end():])
print("patched", path)
EOF

# 2b. One APK: without the split-required flags (android:requiredSplitTypes/splitTypes on <manifest>, android:isSplitRequired
#     and the com.android.vending.splits.required meta-data) the base installs without the ABI split.
python3 -I - "$RE/apk/base/AndroidManifest.xml" <<'EOF'
import re, sys
p = sys.argv[1]
s = open(p).read()
n = 0
for pat in (r' android:requiredSplitTypes="[^"]*"', r' android:splitTypes="[^"]*"', r' android:isSplitRequired="[^"]*"',
            r'\s*<meta-data android:name="com\.android\.vending\.splits\.required"[^>]*/>'):
    s, k = re.subn(pat, "", s); n += k
if "requiredSplitTypes" in s or "splits.required" in s or "isSplitRequired" in s or n < 3:
    sys.exit("split-required flags not removed as expected (%d edits)" % n)
open(p, "w").write(s)
print("single: removed %d split-required attributes/meta-data" % n)
EOF
java -jar "$APKTOOL_JAR" b -q "$RE/apk/base" -o "$OUT/base-unsigned.apk"

# 3. The game library: consent sync URLs zeroed in every build (patch_telemetry.py --native, so the
#    app never posts to account.jagex.com), then optionally retargeted at the test server.
GAME_SO=$OUT/liblibs.hal.system.osclient.so
unzip -p "$SPLIT_APK" lib/arm64-v8a/liblibs.hal.system.osclient.so > "$GAME_SO.orig"
python3 -I "$ROOT/tools/patch_telemetry.py" --native "$GAME_SO.orig" "$GAME_SO"
mv "$GAME_SO" "$GAME_SO.orig"
python3 -I "$ROOT/tools/patch_package.py" --native "$GAME_SO.orig" "$GAME_SO" "$PKG"
rm "$GAME_SO.orig"
if [[ -n ${SERVER:-} ]]; then
    MODULUS=${MODULUS:-$(grep '^modulus=' "${SERVER_TOOLS:-$HOME/src/openrune-work/server-tools}/sidecar/data/rsa.properties" | cut -d= -f2)}
    mv "$GAME_SO" "$GAME_SO.orig"
    python3 -I "$ROOT/tools/patch_server.py" "$GAME_SO.orig" "$GAME_SO" --server "$SERVER" --modulus "$MODULUS"
    rm "$GAME_SO.orig"
    if [[ -n ${GAME_PORT:-} ]]; then
        python3 -I "$ROOT/tools/openrune/patch_port.py" "$GAME_SO" "$GAME_SO.port" "$GAME_PORT"
        mv "$GAME_SO.port" "$GAME_SO"
    fi
fi

# 4. The APK: the base plus every native library of the official arm64 split (crashlytics, ...), the game library as
#    patched in step 3, and the hook library. The split's manifest, signature and stamp files are not carried over.
#    THIRD_PARTY_NOTICES.md travels inside it as assets/THIRD_PARTY_NOTICES.md (next to assets/LICENCE.txt).
python3 -I - "$OUT/base-unsigned.apk" "$SPLIT_APK" "$GAME_SO" "$HOOK_SO" "$OUT/RuneLight-unsigned.apk" "$ROOT/THIRD_PARTY_NOTICES.md" <<'EOF'
import re, sys, zipfile
base, split, game_so, hook_so, dst, notices = sys.argv[1:]
GAME = "lib/arm64-v8a/liblibs.hal.system.osclient.so"
with zipfile.ZipFile(base) as zb, zipfile.ZipFile(split) as zs, zipfile.ZipFile(dst, "w") as zout:
    for item in zb.infolist():
        # signature files go (apksigner re-signs); META-INF/services and the rest stay (kotlinx's Main dispatcher
        # is found through META-INF/services, without it the consent library crashes at sign-in)
        if re.fullmatch(r"META-INF/(MANIFEST\.MF|[^/]+\.(SF|RSA|DSA|EC))", item.filename) or item.filename.startswith("lib/"): continue
        zout.writestr(item, zb.read(item.filename))
    libs = [i for i in zs.infolist() if i.filename.startswith("lib/arm64-v8a/")]
    if GAME not in [i.filename for i in libs]: sys.exit("the official split holds no game library")
    for item in libs:
        zout.writestr(item, open(game_so, "rb").read() if item.filename == GAME else zs.read(item.filename))
    zout.write(hook_so, "lib/arm64-v8a/libosrsrl.so", compress_type=zipfile.ZIP_DEFLATED)
    zout.write(notices, "assets/THIRD_PARTY_NOTICES.md", compress_type=zipfile.ZIP_DEFLATED)
    print("%d entries, %d native libraries" % (len(zout.namelist()), len(libs) + 1))
EOF
rm "$OUT/base-unsigned.apk"

# 5. Align + sign with our key.
if [[ ! -f $KEYSTORE ]]; then
    keytool -genkeypair -keystore "$KEYSTORE" -storepass $KS_PASS -keypass $KS_PASS -alias osrsrl \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=osrsrl" >/dev/null
fi
zipalign -p -f 4 "$OUT/RuneLight-unsigned.apk" "$OUT/RuneLight.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass pass:$KS_PASS "$OUT/RuneLight.apk"
rm "$OUT/RuneLight-unsigned.apk"
echo "built $OUT/RuneLight.apk"

if [[ ${1:-} == --install ]]; then
    # Under WSL the emulator is only visible to Windows adb: ADB=/mnt/c/.../adb.exe
    SERIAL_ARGS=(); [[ -n ${ANDROID_SERIAL:-} ]] && SERIAL_ARGS=(-s "$ANDROID_SERIAL")
    apk_path() { [[ $ADB == *.exe ]] && wslpath -w "$1" || echo "$1"; }
    # Update in place so app data (the sign-in, the settings) survives. Only when the installed RuneLight has another
    # signer (one built with another keystore) does it have to be uninstalled first.
    install() { "$ADB" "${SERIAL_ARGS[@]}" install -r "$(apk_path "$OUT/RuneLight.apk")"; }
    if ! out=$(install 2>&1); then
        echo "$out"
        if [[ $out == *INSTALL_FAILED_UPDATE_INCOMPATIBLE* ]]; then
            echo "signer differs: uninstalling the installed RuneLight (its settings go with it)"
            "$ADB" "${SERIAL_ARGS[@]}" uninstall "$PKG"
            install
        else
            exit 1
        fi
    else
        echo "$out"
    fi
fi
