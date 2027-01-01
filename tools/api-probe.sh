#!/usr/bin/env bash
# Runtime probe of the RuneLite API in the Android app (goal client-api):
#   ANDROID_SERIAL=<your own instance> HD_ROOT=<the harness's checkout> tools/api-probe.sh [out-dir]   (default re/out/api-probe)
# The app must run this repo's build (host.jar carries osrsrl-build.txt and api-native.txt), be logged in on the test
# server with an account of its own (it is given items, levels and a friend, and fights) and serve osrs-devtools
# (tools/devtools_mcp.py: every set-up step below is one of its calls; each is waited for by what it changes, and fails
# naming itself once the game has run 100 ticks without it). Builds the probe jar (host/plugins/api-probe),
# pushes it to plugins/, has the running host load it (`debug.osrsrl.set 'load api-probe.jar <n>'`), waits for its
# report, pulls it to <out-dir>/api-probe.tsv, removes the jar and the report from the device by name and prints one
# line: pass / denominator. The denominator is every abstract method of every net.runelite.api interface in
# the runelite-api jar tools/deps.txt pins, less the interfaces the report's header lists as excluded.
#
# The state the rows need is set up here, no human step:
#  - a friend whose presence changes while the probe waits (PendingLogin; Nameable/ChatPlayer from the list): a
#    RuneLite desktop with an account of its own ($HD_ROOT/stack/desktop.py) on the server the mobile plays on, added to
#    the mobile's list; its private chat is set to "Show friends" (the mobile is not on its list, so the server shows it
#    offline) and is set to "Show all" once the probe waits: a login notice
#  - a teleport to Lumbridge's courtyard, open ground wherever the account last logged out
#  - a fight (Hitsplat, GraphicsObject, HealthBarConfig): `::item scythe_of_vitur` (ItemContainer), the levels to wield
#    it (::setxp), wielded, and `::npc 6000 poh_combat_dummy_npc` attacked under an overhead camera: a hitsplat and the scythe's map spotanim per swing
#  - the world map open (WorldMapRegion/Icon, setWorldMapPositionTarget), closed before the last rows (they drag the camera
#    on the scene under it); a song plays by itself at Lumbridge (MidiRequest); the skills tab opened once the probe waits (its
#    "Total level" settext raises skillTabTotalLevel: Script)
#  - a modal for closeInterface once it waits for one (logcat `closeInterface waits`): auto retaliate off and a
#    teleport out of the dummy's reach (the server closes a modal at a hit), then `::interface 84` (equipment stats),
#    opened by a chat command: no devtools touch moves the virtual mouse before the menuAction walk
# The game's idle logout is moved to 10 hours first (`debug.osrsrl.set 'afk 600 <n>'`): the desktop takes minutes to start.
# The probe waits for each in `debug.osrsrl.probewait`. Last it writes its report with Client.stopNow "called"; the
# set-up is undone (a teleport out of the dummy's reach, then the spawned scythe unwielded and dropped, one the account
# came with kept, the xp and auto retaliate restored, the friend deleted; the dummy despawns after its 6000 ticks),
# "stopNow" in probewait has the probe call Client.stopNow, and the row is pass once the app process ended (mismatch if
# the call returned). However the run ends, the desktop it started is stopped and no other (a run that leaves it fails),
# and the app gets the preferences file it had before the run (it holds the idle logout, and the world changeWorld's row
# picked), is started again, signed out, and must reach its login screen. A run ended by KILL undoes nothing: its desktop
# was started for its process, with which the harness's sweep removes it.
# The calls that change the session (setGameState, openWorldHopper, hopToWorld) are skipped, never called: the session and
# world stay as they are through the report.
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT=${1:-$ROOT/re/out/api-probe}
: "${ANDROID_SERIAL:?set ANDROID_SERIAL to your own instance (127.0.0.1:<adb port>)}"
. "$(dirname "$0")/env.sh"
: "${HD_ROOT:?set HD_ROOT to the harness's checkout: its stack/desktop.py starts the friend's client}"
F=/sdcard/Android/data/$PKG/files
WAIT=PendingLogin,Script,Hitsplat,GraphicsObject,HealthBarConfig,modal
PREFS="'files/Old School Runescape/preferences_client.dat'" PREFS0=files/preferences_client.before-probe   # the game saves the idle logout in it, and the world changeWorld's row picks
SPOT="3222 3218 0"   # Lumbridge's courtyard, open to the sky
AWAY="3213 3424 0"   # Varrock's square, out of every dummy's reach: its hits close a modal and the drop's dialogue, and hitting back earns xp
SCYTHE=22325; INV_TAB=39387233; WORN_TAB=39387234; SKILLS_TAB=39387207; FRIENDS_TAB=39387211   # 601: the mobile toplevel's side tabs
ADD_FRIEND=28114958; DEL_FRIEND=28114960; MAP_ORB=58785842; MAP_CLOSE=38993958; WORN_WEAPON=25362450   # 429:14, 429:16, 897:50 (the mobile gameframe's), 595:38, 387:18
why=
fail() { why=$1; echo "api-probe: $1" >&2; return 1; }   # the reason; a run that ends on it says it again last, after its undo
adb() { "$ADB" -s "$ANDROID_SERIAL" "$@"; }
alive() { adb shell pidof $PKG >/dev/null 2>&1 || adb shell pidof $PKG >/dev/null 2>&1; }  # adb.exe from WSL fails now and then
dt() {  # dt <tool> [json arguments]: one osrs-devtools call on the mobile; its text, or fails naming the refusal
  local a=${2-}; [ -n "$a" ] || a='{}'
  python3 "$ROOT/tools/devtools_mcp.py" --call tools/call "{\"name\":\"$1\",\"arguments\":$a}" | python3 -c '
import json, sys
m = json.load(sys.stdin); r = m.get("result") or {}
t = "".join(c.get("text", "") for c in r["content"]) if "content" in r else json.dumps(r)   # list_friends answers bare
e = m.get("error") or (t if r.get("isError") or t.startswith("Error") else None)
if e: sys.exit(f"api-probe: {sys.argv[1]}: {e}")
print(t)' "$1"
}
field() { python3 -c 'import json,sys; v=json.load(sys.stdin)
for k in sys.argv[1:]: v=v[int(k)] if isinstance(v, list) else v[k]
print(v)' "$@"; }
desk() {  # desk <tool> [json arguments]: one osrs-devtools call on the desktop (its <port>-<key>, as its start printed it, names it)
  local a=${2-}; [ -n "$a" ] || a='{}'
  python3 -c 'import json, sys; sys.path.insert(0, sys.argv[1]); import desktop_login as d; print(d.call(sys.argv[2], sys.argv[3], **json.loads(sys.argv[4])))' \
    "$HD_ROOT/stack" "$port" "$1" "$a"
}
desktop() { python3 "$HD_ROOT/stack/desktop.py" "$1" "$server" as "$me" "${@:2}" 2>&1; }   # desktop <start for <pid>|stop>: this run's own on that server, no other's; what it said
private() {  # private <Show all|Show friends>: the desktop's chatbox private filter (162:15); its account keeps it between logins
  local o; o=$(desk widget_action "{\"componentId\":10616847,\"option\":\"$1\"}") && [[ $o != *Error* && $o != *"No menu entry"* ]] || { fail "the desktop's private filter not set to $1: $o"; }; }
chat() { dt type_chat "{\"text\":\"$1\"}" >/dev/null; }
scythes() {  # scythes <93 held|94 worn>: how many of them; none where the container is empty, which the client then has not loaded
  local t n=0
  until t=$(dt get_inventory "{\"inventoryId\":$1}" 2>&1); do
    [[ $t != *"not loaded"* ]] || { echo 0; return; }
    n=$((n + 1)); [ $n -lt 10 ] || { echo "$t" >&2; return 1; }; sleep 1
  done
  python3 -c 'import json,sys; print(sum(i["quantity"] for i in json.load(sys.stdin)["items"] if i["itemId"] == int(sys.argv[1])))' $SCYTHE <<< "$t"; }
worn() { [ "$(scythes 94)" -gt 0 ]; }
over() { local h w; h=$(scythes 93) && w=$(scythes 94) && [ $((h + w)) -gt "$scythes0" ]; }   # more of them than the account came with
fighting() { dt list_players | python3 -c 'import json,sys; print(next((p.get("interacting") or "") for p in json.load(sys.stdin)["players"] if p.get("isLocal")))'; }
idle() { [ -z "$(fighting)" ]; }
hits() { dt get_combat_history '{"actorName":"Combat dummy"}' | grep -q '"actorType":"npc"'; }
listed() { dt list_friends | grep -qiF "$friend"; }
at() { [[ $(dt get_client_state) == *"\"worldX\":$1,\"worldY\":$2,\"plane\":$3,"* ]]; }
overhead() { [ "$(dt get_client_state | field cameraPitch)" = 3064 ]; }
camera() { dt set_camera "{\"pitch\":$1,\"yaw\":$2}" >/dev/null; }   # in the mobile's units: 1024 the lowest, 3064 overhead
xp() { dt get_skills | python3 -c 'import json,sys; print(next(s["xp"] for s in json.load(sys.stdin)["skills"] if s["skill"].lower() == sys.argv[1]))' "$1"; }
shown() { [[ $(dt get_widget "{\"componentId\":$(($1 << 16)),\"depth\":0}" 2>/dev/null) == *'"hidden":false'* ]]; }
xp_is() { [ "$(xp "$1")" = "$2" ]; }
tick() { dt get_status 2>/dev/null | python3 -c 'import json,sys; c=json.load(sys.stdin)["client"]; print(c["tick"]) if c["loggedIn"] else sys.exit(1)' 2>/dev/null; }   # the game tick; fails while the mobile is not in game (its login screen reads tick 0)
within() {  # within <what> <condition...>: until the condition holds; fails naming <what> once the game has run 100 ticks (it answers an action in the next few) or ten reads in a row found the mobile not in game
  local what=$1 t0= t none=0; shift
  until "$@"; do
    if t=$(tick); then none=0; : "${t0:=$t}"; else t=$t0; none=$((none + 1)); fi
    [ $none -lt 10 ] || { fail "$what: the mobile is not in game any more"; return; }
    [ $((t - t0)) -le 100 ] || { fail "$what: not so 100 game ticks later; the host's last menu action: $(adb logcat -d -v brief -s osrsrl-host 2>/dev/null | tr -d '\r' | grep -F menuAction | tail -1)"; return; }
    sleep 1
  done
}
tab() {  # tab <side tab> <its interface>: shown (a click on the open tab closes it); its widgets exist once it is
  shown "$2" && return; dt click_component "{\"componentId\":$1}" >/dev/null; within "interface $2 opened by its tab" shown "$2"; }
wielded() { ! worn || return 0; dt item_action "{\"itemId\":$SCYTHE,\"option\":\"Wield\"}" >/dev/null || true; return 1; }   # one try each time it is not worn yet
removed() { worn || return 0; dt widget_action "{\"componentId\":$WORN_WEAPON,\"option\":\"Remove\"}" >/dev/null || true; return 1; }
dropped() {  # one step on the screen it reads: Drop, the valuable prompt, "Put it down."
  over || return 0
  case $(dt get_dialogue | field type) in
    none) dt item_action "{\"itemId\":$SCYTHE,\"option\":\"Drop\"}" >/dev/null && dt wait_for '{"condition":"dialogue","timeoutMs":5000}' >/dev/null || true ;;
    item) dt continue_dialogue >/dev/null || true ;;
    options) dt select_option '{"option":1}' >/dev/null || true ;;
  esac; return 1; }
leave_fight() { chat "::tele $AWAY" && within "teleported away from the fight" at $AWAY; }
gone() { ! "$@"; }
close_map() { ! shown 595 || { dt click_component "{\"componentId\":$MAP_CLOSE}" >/dev/null; within "the world map closed" gone shown 595; }; }
dummies() { dt list_npcs | python3 -c 'import json,sys; print(*[n["index"] for n in json.load(sys.stdin)["npcs"] if "Combat dummy" in (n.get("name") or "")])'; }
dummy() { npc=$(dummies | tr ' ' '\n' | grep -vxF "${dummies0:-none}" | head -1); [ -n "$npc" ]; }   # the one this run spawned, not an earlier run's that is about to despawn
stopped() { ! alive || [ -n "$(plog 'stopNow returned')" ]; }
waits_modal() { [ -n "$(plog 'closeInterface waits')" ]; }   # the probe has every instance it waited for and is at its last rows
took_modal() { [[ $(plog '' | tail -1) != *"closeInterface waits"* ]]; }   # it closes the modal the tick after it sees it: too short to look for
plog() { adb logcat -d -v brief -T "$mark" 2>/dev/null | tr -d '\r' | grep -F "api-probe: $1" || true; }

alive || { echo "api-probe: $PKG is not running on $ANDROID_SERIAL (start it and log in first)"; exit 1; }
game=$(adb reverse --list | tr -d '\r' | sed -n 's/.*tcp:43594 tcp://p')
server=$(docker ps --filter "label=hd.game=${game:-none}" --format '{{.Label "hd.stack"}}')
[ -n "$server" ] || { echo "api-probe: no test server at the port the mobile plays on (adb reverse tcp:43594: ${game:-none})"; exit 1; }
no_idle_logout() { [[ $(adb logcat -d -v brief -s osrsrl-host 2>/dev/null | grep -F 'idle timeout: ' | tail -1) == *"-> 600 min (set)"* ]]; }
in_app() { adb shell "run-as $PKG $*"; }   # a debuggable build, as ./check makes
"$ROOT/host/plugins/api-probe/build.sh" >/dev/null
mkdir -p "$OUT"
adb shell rm -f $F/api-probe.tsv $F/api-probe.tsv.part

me=apiprobe:$$-$(date +%s%N)   # names this run's desktop: two runs may play on one server. No "<change>-" begins it, by which a sweep would take it for a run's that has ended
asked=; port=; cleaned=; kept=
undo() {  # the set-up undone while the mobile plays, each step tried whether or not the one before it held
  [ -n "$cleaned" ] && return; cleaned=1; local bad=
  if alive && [ "$(dt get_client_state | field gameState)" = LOGGED_IN ]; then
    close_map || bad=1
    leave_fight || bad=1
    if [ -n "${scythes0:-}" ] && [ "$worn0" = 0 ] && worn; then { tab $WORN_TAB 387 && within "the scythe taken off" removed; } || bad=1; fi
    if [ -n "${scythes0:-}" ] && over; then { tab $INV_TAB 149 && within "the scythe dropped" dropped; } || bad=1; fi
    for s in "${!xp0[@]}"; do chat "::setxp $s ${xp0[$s]}" && within "$s xp restored" xp_is "$s" "${xp0[$s]}" || bad=1; done
    [ -z "${retaliate0:-}" ] || chat "::varp 172 $retaliate0" || bad=1
    [ -z "${cam0:-}" ] || camera $cam0 || bad=1
    if [ -n "${friend:-}" ] && listed; then { tab $FRIENDS_TAB 429 && dt click_component "{\"componentId\":$DEL_FRIEND}" >/dev/null && dt enter_input "{\"text\":\"$friend\"}" >/dev/null && within "$friend deleted from the friends list" gone listed; } || bad=1; fi
  fi
  [ -z "$port" ] || private "Show friends" || bad=1
  if [ -z "$bad" ]; then echo "api-probe: the set-up is undone"; else echo "api-probe: not all of the set-up is undone" >&2; fi
}
clear_device() {  # the probe's jar, reports and props off the device
  adb shell rm -f $F/plugins/api-probe.jar $F/api-probe.tsv $F/api-probe.tsv.part; adb shell setprop debug.osrsrl.set "''"; adb shell setprop debug.osrsrl.probewait "''"; adb shell setprop debug.osrsrl.netallow "''"; }
fresh_start() {  # the app started again, signed out, with the preferences it had before the run: it must reach its login screen
  local started reads=0
  adb shell am force-stop $PKG
  in_app mv "$PREFS0" "$PREFS"; kept=
  started=$(adb shell date +%s.000 | tr -d '\r')
  adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
  until adb logcat -d -v brief -T "$started" -s osrsrl-host 2>/dev/null | grep -F 'GameStateChanged LOGIN_SCREEN' >/dev/null; do
    reads=$((reads + 1)); [ $reads -lt 180 ] || { fail "the app started again after the run does not reach its login screen"; return; }
    sleep 1
  done
}
declare -A xp0
stop_desktop() {  # asked for whatever the start said, or was ended before it said; one that was logged in must be there to stop
  local said; said=$(desktop stop) && [[ -z $port || $said == *"stopped 1 of $server" ]] || fail "its desktop on $server ($me) was not stopped: $said"; }
ended() {
  local rc=$? because=$why
  trap '' TERM INT HUP PIPE   # nothing ends the clean-up half way, nor a caller that no longer reads
  undo || true
  [ -z "$asked" ] || stop_desktop || { [ $rc != 0 ] || because=$why; rc=1; }
  clear_device || true; [ -z "$kept" ] || fresh_start || true
  [ $rc = 0 ] || echo "api-probe: failed: ${because:-its last step above}"   # its reason is the last line
  exit $rc
}
trap ended EXIT
trap 'exit 143' TERM INT HUP PIPE   # a killed run cleans up too

# the mobile: no idle logout while the desktop starts, on open ground, armed
in_app cp "$PREFS" "$PREFS0"; kept=1
adb shell setprop debug.osrsrl.set "'afk 600 $(date +%s%N)'"; within "the idle logout after 10 hours" no_idle_logout
s=$(dt get_client_state); cam0="$(field cameraPitch <<< "$s") $(field cameraYaw <<< "$s")"
chat "::tele $SPOT"; within "teleported to $SPOT" at $SPOT
worn0=$(scythes 94); held0=$(scythes 93); scythes0=$((worn0 + held0))   # one it came with stays
chat "::item scythe_of_vitur"; within "::item gave the scythe" over
for s in attack:1986068 strength:5346332 hitpoints:13034431; do   # 80 and 90 wield it; 99 hitpoints outlast the dummy's hits
  xp0[${s%:*}]=$(xp "${s%:*}"); chat "::setxp ${s%:*} ${s#*:}"; within "::setxp ${s%:*}" xp_is "${s%:*}" "${s#*:}"
done
tab $INV_TAB 149; within "the scythe wielded" wielded

# the friend: the desktop logged in (it idles out after 5 minutes too: the probe starts at once), added to the mobile's list
asked=1; d=$(desktop start for $$) || true   # $$: the probe itself, here too
[[ ${d##*$'\n'} =~ ^LOGGED_IN\ .*\ port\ ([^ ]+)\ account\ ([^ ]+)$ ]] || { fail "no desktop for the friend: ${d##*$'\n'}"; }
port=${BASH_REMATCH[1]} friend=${BASH_REMATCH[2]}
private "Show friends"   # the mobile is not on its list: added, it is offline
tab $FRIENDS_TAB 429; dt click_component "{\"componentId\":$ADD_FRIEND}" >/dev/null; dt enter_input "{\"text\":\"$friend\"}" >/dev/null
within "$friend on the friends list (the server's list update, before the probe reads Nameable/ChatPlayer)" listed || {
    said=$(dt get_chat_history | grep -oE "Unable to [^\"]*|That player is already on your friend list|You can't perform[^\"]*|Your list is full|Social is not available[^\"]*" | tail -1) || true
    fail "$why${said:+; the server answered: $said}"; }

# the fight, begun once the desktop is up (begun before it, one had ended 480 ticks later, before a slow desktop was in game), and the world map
dummies0=$(dummies | tr ' ' '\n')
chat "::npc 6000 poh_combat_dummy_npc"; within "::npc spawned the combat dummy" dummy
camera 3064 0; within "the camera overhead" overhead   # the Attack is the menu entry under the dummy: from a low camera walls and trees hide it
dt interact_npc "{\"npcIndex\":$npc,\"option\":\"Attack\"}" >/dev/null; within "the player hits the dummy" hits
camera 2048 0   # half way: the probe drags the camera both ways
shown 595 || dt click_component "{\"componentId\":$MAP_ORB}" >/dev/null; within "the world map opened by its orb" shown 595

mark=$(adb shell date +%s.000 | tr -d '\r')
adb push "$(wslpath -w "$ROOT/re/host/plugins-extra/api-probe.jar")" $F/plugins/api-probe.jar >/dev/null 2>&1
adb shell setprop debug.osrsrl.probewait $WAIT
adb shell setprop debug.osrsrl.netallow api-probe   # NetScan refuses a jar that names the host's own classes, as the probe does
adb shell setprop debug.osrsrl.set "'load api-probe.jar $(date +%s%N)'"
waited=; modal=; line=; since=; out=0
until adb shell ls $F/api-probe.tsv >/dev/null 2>&1; do
    alive || fail "the app exited during the probe; its last line: ${line:-none}"
    l=$(plog '' | tail -1)
    if t=$(tick); then out=0; else out=$((out + 1)); [ $out -lt 10 ] || fail "the mobile is not in game any more, where alone the probe runs; its last line: $line"; fi
    if [ "$l" != "$line" ]; then line=$l; since=$t; fi; : "${since:=$t}"   # the probe logs each row it starts
    [ -z "$t" ] || [ $((t - since)) -le 100 ] || fail "no progress of the probe in 100 game ticks; its last line: $line"
    if [ -z "$waited" ] && [ -n "$(plog 'waiting for')" ]; then   # the rows that need no waited instance are done
        waited=1; tab $SKILLS_TAB 320
        private "Show all"   # the friend comes online for the mobile: a login notice
        within "every waited instance seen (${WAIT%,modal})" waits_modal; since=
    fi
    if [ -z "$modal" ] && [ -n "$(plog 'closeInterface waits')" ]; then
        modal=1; retaliate0=$(dt get_var '{"type":"varp","id":172}' | field value)
        close_map   # its rows are done, and the last rows drag the camera on the scene under it
        chat "::varp 172 1"; leave_fight   # the server closes a modal at the dummy's next hit
        within "the teleport ended the fight" idle
        chat "::interface 84"; within "::interface opened equipment stats and the probe took it" took_modal; since=
    fi
    sleep 3
done
adb exec-out cat $F/api-probe.tsv > "$OUT/api-probe.tsv"
adb shell rm $F/plugins/api-probe.jar
undo

R=$OUT/api-probe.tsv
! grep '^# error' "$R" || exit 1
if grep -qP '^net\.runelite\.api\.Client\tstopNow\(\)V\tcalled\t' "$R"; then   # the probe calls it now; its row is the app's end
    adb shell setprop debug.osrsrl.probewait stopNow
    within "the app ended or Client.stopNow returned" stopped
    if alive; then r=mismatch; e="the app process still runs: $(plog 'stopNow returned' | tail -1 | sed 's/.*api-probe: //')"; else r=pass; e="the app process ended (pidof $PKG empty) after the report was written"; fi
    python3 - "$R" "$r" "$e" <<'EOF'
import collections, re, sys
path, result, evidence = sys.argv[1:]
lines = open(path, encoding="utf-8").read().splitlines()
rows = [i for i, l in enumerate(lines) if not l.startswith("#") and "\t" in l][1:]
for i in rows:
    f = lines[i].split("\t")
    if f[0] == "net.runelite.api.Client" and f[1] == "stopNow()V": f[2], f[4] = result, evidence; lines[i] = "\t".join(f)
counts = collections.Counter(lines[i].split("\t")[2] for i in rows); n = len(rows); p = counts["pass"]
for i, l in enumerate(lines):
    if l.startswith("# counts: "): lines[i] = "# counts: {" + ", ".join(f"{k}={v}" for k, v in sorted(counts.items())) + "}"
    if l.startswith("# result: "): lines[i] = f"# result: pass {p} / {n} = {100 * p / n:.1f}%"
open(path, "w", encoding="utf-8").write("\n".join(lines) + "\n")
EOF
    fresh_start
fi
adb shell setprop debug.osrsrl.probewait "''"
denominator=$(sed -n 's/^# denominator: //p' "$R" | tr -d '\r')
rows=$(grep -vc '^#' "$R")
rows=$((rows - 1))  # the column header
result=$(sed -n 's/^# result: //p' "$R" | tr -d '\r')
build=$(sed -n 's/^# build: //p' "$R" | tr -d '\r')
[[ $rows == "$denominator" ]] || { echo "api-probe: $rows rows but denominator $denominator in $R"; exit 1; }
echo "api-probe: $result (build $build, $rows rows) -> $R"
