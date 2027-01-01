<h1 align="center">
  <img src="docs/assets/logo.svg" width="150" alt=""><br>
  RuneLight
</h1>

<p align="center"><b>RuneLite plugins on your phone.</b></p>

<p align="center">
RuneLight adds a plugin host to the official Old School RuneScape Android app,<br>
so <a href="https://runelite.net">RuneLite</a> plugins run inside it: overlays, item prices, boss info, Plugin Hub plugins.
</p>

<p align="center">
  <a href="#status">Status</a> ·
  <a href="#get-started">Get started</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#protocol-mapping">Protocol mapping</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#contributing">Contributing</a> ·
  <a href="#licence-and-disclaimer">Licence</a>
</p>

https://github.com/user-attachments/assets/98dc3048-cbac-419f-98fa-5626cba65262

The video shows Quest Helper, Ground Items, Hunter and other plugins at work, filmed on an emulator with some settings changed for the picture.

---

> [!IMPORTANT]
> RuneLight is for private test servers running [OpenRune](https://github.com/OpenRune/OpenRune-Server), an open-source Old School
> RuneScape server. It is not a way to play on the official game, and it is still early software.

## Status

| | Working | Total | |
|---|---:|---:|---:|
| **RuneLite API methods** that pass when called in the running app | 1211 | 1252 | 96.7% |
| **Core plugins** that do their job on a device | 89 | 90 | 98.9% |
| **Plugin Hub plugins** that do their job, of those tried | 85 | 110 | 77.3% |
| **Game packets** identified | 249 | 263 | 94.7% |

The app never uses 13 of the 263 packets, so 249 of the 250 that matter are identified.

[![Map of the packets and RuneLite API methods that are implemented](docs/progress.svg)](docs/progress.md)

Each square is one packet or one API method. The map is generated from the code and covers the 14 main API interfaces; the
table's first row covers all of them. More detail: [progress](docs/progress.md) and [every plugin's status](docs/plugin-host.md).

**Next:** the remaining API methods, more Plugin Hub plugins, a touch-friendly plugin panel, and the GPU and 117 HD plugins.

## Get started

You need an arm64 device or emulator with Android 8.0 or newer, `adb`, and an OpenRune server with the
[Android codecs](#protocol-mapping) of the same game revision. RuneLight is tested against [our fork of OpenRune](https://github.com/AlexPerrin/OpenRune-Server), which has them.

An app is built for one server: its address and login key are written into it. The
[releases](https://github.com/AlexPerrin/RuneLight/releases) are built for the project's own test server, so to play on yours,
build the app yourself.

### Build it

Install JDK 17 or newer, Python 3, CMake, Ninja, [apktool](https://apktool.org), and the Android NDK (r27) and SDK (platform
`android-37.0`, build-tools `36.0.0`). You also supply the official app, build 243.3: put its two APKs under `re/` at the paths
in [`store.sha256`](store.sha256), which also pins their checksums.

```sh
tools/setup.sh          # once: checks the tools and fetches the pinned libraries
host/build.sh           # the plugin host
ninja -C re/build       # the native library
```

Then put them into the app, with your server's details:

```sh
export OPENRUNE=1 LOCAL_AUTH=1
export SERVER=<host:port>          # the server's http port: jav_config and the sign-in
export GAME_PORT=43594             # the game port
export MODULUS=<256 hex digits>    # the public login key: "Modulus" in the server's .data/client.key
tools/repack.sh                    # writes re/out/RuneLight.apk
```

A correct build prints 10 lines that start with `telemetry:`, one for each [privacy patch](#privacy).

### Install it

```sh
adb install re/out/RuneLight.apk
```

RuneLight is an app of its own, `app.runelight.client`, and installs beside the official one. A release up to 243.3-v2 used the
official app's package: it stays as a second app, whose settings and plugins RuneLight does not take over.

The device must reach both ports of the server, and any other its `jav_config` names. For a server on your computer, build with
`SERVER=127.0.0.1:8443` and forward them:

```sh
adb reverse tcp:8443 tcp:<the server's http port>
adb reverse tcp:43594 tcp:43594
```

Without a cable, on your home network or over [Tailscale](https://tailscale.com), build an app that asks for the server's address.
`KEY_PAIR` is the directory of the server's `client.key`:

```sh
KEY_PAIR=<directory> ./check --phone    # writes build/phone/client.apk
```

When no server answers at its start, it asks for the address and the http port, such as `192.168.1.20:8080`, and keeps them. It takes
addresses of private networks alone. The sign-in goes there as plain http, which Tailscale encrypts and a home network does not. The
game's port on the server has to be 43594.

### Add plugins

The app comes with [89 of RuneLite's core plugins](host/plugins/core.txt), on and off as they are in RuneLite (HiScore is off). The
Plugins tab of the RL menu turns each on or off, and that is kept over restarts and updates.

Any other RuneLite plugin is a jar, converted for Android and put in the app's `plugins` directory:

```sh
tools/dex-plugin.sh <plugin.jar> re/out/<name>.jar

PLUGINS=/sdcard/Android/data/app.runelight.client/files/plugins
adb shell "mkdir -p $PLUGINS && chmod 777 $PLUGINS"
adb push re/out/<name>.jar $PLUGINS/
```

The app loads them when it starts, so restart it after adding one. A plugin there replaces the app's own of the same class. It refuses a jar that opens its own network connections instead of
using RuneLite's HTTP client, unless we [reviewed it](docs/app-telemetry.md#r1-load-time-gate-implemented).

## How it works

RuneLight does not emulate or rewrite the game. The official app runs as it is, and RuneLight loads beside it in the same process.

<p align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/architecture-dark.svg">
  <img src="docs/assets/architecture-light.svg" alt="Inside the app, from top to bottom: plugins, RuneLight's plugin host, RuneLight's native library, and the official game engine. The engine talks to an OpenRune server, which uses RuneLight's Android codecs.">
</picture></p>

| Part | What it does | Code |
|---|---|---|
| **Native library** | Hooks the game's own thread, so it sees every client cycle. Reads the game's state from memory, carries out actions, and draws the overlays just before each frame is shown | [`native/`](native/src) |
| **Plugin host** | Implements the RuneLite API on that state. Gives plugins their events, settings and overlays, and stands in for the desktop Java classes that Android lacks | [`host/`](host) |
| **Plugins** | Core plugins come from RuneLite's own client. Plugin Hub plugins are built from their source and converted for Android | [`host/plugins/`](host/plugins) |
| **Repack** | Patches the official app: makes it an app of its own, loads the native library, sets the server and turns telemetry off | [`tools/repack.sh`](tools/repack.sh) |

## Protocol mapping

The Android app and the desktop client send the same messages, but write them differently. An OpenRune server knows the desktop
form through [RSProt](https://github.com/blurite/rsprot), so for a phone to log in and play, someone has to work out the Android form.
That is the protocol mapping.

<p align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/protocol-dark.svg">
  <img src="docs/assets/protocol-light.svg" alt="The packet VARP_SMALL as bytes. Desktop: 53 83 AB 00. Android: 52 00 2B 03. The opcode, the field order and the byte transforms differ.">
</picture></p>

This is `VARP_SMALL` in build 243.3, in hexadecimal and before the opcode is encrypted. The numbers change with the game's revision:
in 241 the same Android packet was opcode 34.

### How a build is mapped

The answers come from the app's own code. For each new official build, the [tools](tools/protmap/README.md):

1. **Match the code** with the previous build's. From 243.2 to 243.3, all but 4 of 23,861 functions were matched, and 420 had changed.
2. **Read each packet's layout** from the function that reads or writes it: which bytes, in what order, under which transform.
3. **Name the packet** by comparing its size, layout and code with the previous build and with RSProt. A near-tie is never guessed:
   it is settled by a further fact, by a person who records the reason, or left open.
4. **Check it** by comparing the layout read from the app with what the server's codec writes or reads. For 243.3, 190 packets
   pass and none fail. The other 60 cannot be compared this way, and each is [listed with its reason](protmap/243.3/check.md).
5. **Generate the codecs** as an Android module for RSProt. Those the tools cannot write safely are written by hand.

The same matching moves the native library's memory addresses to the new build, which is what keeps the hooks working after an
app update.

| To see | Read |
|---|---|
| Every packet of build 243.3 | [`protmap/243.3/mapping.md`](protmap/243.3/mapping.md) |
| The process, with the figures for each build | [`protmap/PROCESS.md`](protmap/PROCESS.md) |
| The finished codecs | [`android/243`](https://github.com/AlexPerrin/rsprot/tree/android/243) in our fork of RSProt |
| The packets of build 243.3 and what changed since 241.4 | [`docs/android-protocol.md`](docs/android-protocol.md) |
| The offsets of build 243.3, and the research notes begun on 241.4 | [`docs/offsets.md`](docs/offsets.md) |

## Privacy

- **Telemetry is off.** The official app contains several analytics, attribution and push services. The repack turns them off, and a
  build that misses one of its patches fails the project's checks. [What was found and what is patched](docs/app-telemetry.md).
- **The game connects to the server you built it for.** Always set `SERVER`: without it the repack leaves the official addresses in place.
- **Plugins can go online.** Some fetch data such as item prices, as they do on desktop.

## Contributing

Issues and pull requests are welcome.

- Back a reverse-engineering finding with something others can check: an address, decompiled code or a log line.
- Never add code or tests that contact Jagex's servers.
- Server work, such as game content, belongs in [OpenRune](https://github.com/OpenRune/OpenRune-Server).

To measure API coverage on your own device, run `ANDROID_SERIAL=<device> tools/api-probe.sh`.

## Credits

- [RuneLite](https://github.com/runelite/runelite), whose API and plugins this project brings to Android
- [OpenRune](https://github.com/OpenRune) and [RSProt](https://github.com/blurite/rsprot), the server and the protocol library it is tested with
- [AnyPS5](https://github.com/boykopovar/AnyPS5), whose progress map inspired ours

RuneLight is developed with [RuneHarness](https://github.com/AlexPerrin/RuneHarness).

## Licence and disclaimer

RuneLight's own code is under the [ISC licence](LICENSE). The third-party code it includes is listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

**The Old School RuneScape app belongs to Jagex** and is not covered by that licence. RuneLight grants no rights to it. RuneLight is an
independent project, not affiliated with or endorsed by Jagex Ltd or RuneLite. "RuneScape" and "Old School RuneScape" are
trademarks of Jagex Ltd.
