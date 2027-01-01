# Releasing

Releases are one universal arm64-v8a APK of the official OSRS app (build 243.3 at present) with `libosrsrl.so` and the
plugin host added, plus the third-party notices. The APK is an app of its own, RuneLight (`app.runelight.client`), always
signed with the same key: a release installs over the one before it and beside the official app.

**Name.** `<OSRS build>-v<n>`: tag `243.3-v1`, title `RuneLight 243.3-v1`, asset `RuneLight-243.3-v1.apk`.
The OSRS build is the repacked `base.apk`'s `versionName`; its major number is the game revision the build speaks, so a
243.3 build needs a revision-243 server. `n` is the next count among the published releases of that same build: after
243.3-v1 the next of 243.3 is 243.3-v2, and build 243.4 starts at 243.4-v1.

**Assets.** Every release attaches:
- `RuneLight-<tag>.apk`, the APK;
- `THIRD_PARTY_NOTICES.md`, the licences of the third-party code inside `libosrsrl.so` (also embedded in the APK).

The notes link `docs/offsets.md` and `docs/android-protocol.md` at the tag: the offset map and protocol of exactly this build.

**Never a release.** `./check --phone` builds an app for one's own phone, which asks for the server's address. `./check --release`
refuses an APK that does, read in the APK itself.

**Build and checks.** `./check --release` in a clean checkout of the commit to release builds `build/check/client.apk`, the
APK to attach. It refuses one whose repack log lacks any of the 10 `telemetry:` lines, that is debuggable, that does
not carry the server's login modulus and `jav_config` address, or that carries a key or personal data (a private key or
key file, our name, a home path, a gmail address `THIRD_PARTY_NOTICES.md` does not credit) in a file we add or change or
in the plugin host's jar inside `libosrsrl.so`. It needs the server's public login modulus: `MODULUS` (256 hex digits) or
`KEY_PAIR` (a directory with `client.key`; when it also holds `game.key`, the APK is refused if it carries that key's
private exponent); `SERVER` defaults to `127.0.0.1:8443`.

**Gate.** Every official release is signed off by the maintainer after a device run (core and Hub plugins, network
capture, sign-in) of the exact artifact. Dev builds are not published.
