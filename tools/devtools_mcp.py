#!/usr/bin/env python3
"""stdio <-> HTTP bridge for OpenRune-Developer-Tools' MCP server running in the Android plugin host.

The server binds the device's 127.0.0.1 only and needs a per-process token, which the host writes
to logcat ("httpserver token <hex> port <n>"). Each JSON-RPC line from stdin is POSTed to /mcp
through `adb shell -T nc 127.0.0.1 <port>` (a Windows `adb forward` isn't reachable from WSL), and
the response is written to stdout as one line. Notifications (202, no body) print nothing.

An adb call can be lost on its way: under WSL the Linux adb's connect to the Windows adb server (127.0.0.1:5037) now and
then gets no answer, and adb waits on it for two minutes. So nothing is sent until the mobile has answered: the remote shell
prints its pid and waits, and only then gets the request. A call that a later one overtakes is lost, with nothing sent; a call
the mobile answered is never sent again, and ends early only when its process on the mobile is seen gone without a reply.

Enable on the device first: push the devtools plugin jar, `adb shell setprop debug.osrsrl.devtools 1`,
restart the game (docs/plugin-host.md). Env: ADB, ANDROID_SERIAL (required, as tools/agent.py).
  tools/devtools-mcp.sh                       # MCP stdio server (registered in the harness repo's .mcp.json)
  tools/devtools_mcp.py --call tools/list     # one request, for testing
"""
import json
import os
import queue
import re
import subprocess
import sys
import tempfile
import threading
import time

def _find_adb():
    # ANDROID_SDK / ANDROID_HOME / ~/Android/Sdk / the Windows SDK under WSL, as tools/env.sh
    import glob, shutil
    def sdks():
        yield from (os.environ.get("ANDROID_SDK"), os.environ.get("ANDROID_HOME"), os.path.expanduser("~/Android/Sdk"))
        yield from glob.glob("/mnt/c/Users/*/AppData/Local/Android/Sdk")   # the Windows drive is read only when no other has adb
    for d in sdks():
        for n in ("adb.exe", "adb"):
            p = os.path.join(d or "", "platform-tools", n)
            if d and os.access(p, os.X_OK):
                return p
    return shutil.which("adb") or "adb"


ADB = os.environ.get("ADB") or _find_adb()
SERIAL = os.environ.get("ANDROID_SERIAL") or sys.exit("devtools-mcp: set ANDROID_SERIAL to your emulator")
_auth = None


def log(msg):
    print(f"devtools-mcp: {msg}", file=sys.stderr, flush=True)


CACHE = os.path.join(os.path.expanduser("~"), ".cache", "osrs-devtools", "token-" + re.sub(r"[^\w.-]", "_", SERIAL))
PORT = os.environ.get("DEVTOOLS_PORT", "7780")


BESIDE = 3   # seconds an adb call has not reached the mobile before another is started beside it
CALLS = 5    # adb calls started for one request; when none of them reaches the mobile, the request fails, unsent
LOOK = 10    # seconds without output from a call that reached the mobile before a look at its process there


class Adb:
    """One `adb shell` of a command that starts on the mobile only when told to: the remote shell prints its pid, then
    waits for a line. Its events go to a queue, from a thread: starting a Windows adb.exe can itself hang."""

    def __init__(self, command, events):
        self.events, self.out, self.err, self.proc, self.dropped = events, b"", b"", None, False
        self.lock = threading.Lock()
        threading.Thread(target=self._run, args=(f"echo $$; read -r go && exec {command}",), daemon=True).start()

    def _run(self, remote):
        try:
            with tempfile.TemporaryFile() as err:
                p = subprocess.Popen([ADB, "-s", SERIAL, "shell", "-T", remote], stdin=subprocess.PIPE,
                                     stdout=subprocess.PIPE, stderr=err, bufsize=0)
                with self.lock:
                    self.proc = p
                    if self.dropped:
                        p.kill()
                while chunk := p.stdout.read(1 << 16):
                    self.out += chunk
                    self.events.put((self, "output"))
                p.wait()
                err.seek(0)
                self.err = err.read()
        except OSError as e:
            self.err = str(e).encode()
        self.events.put((self, "ended"))

    def pid(self):
        """The command's pid on the mobile, None until the mobile has answered."""
        line, end, _ = self.out.partition(b"\n")
        return int(line) if end and line.strip().isdigit() else None

    def reply(self):
        out = self.out.partition(b"\n")[2]
        # Windows adb's `shell -T` turns every LF of the output into CRLF; undo it (exact inverse). Linux adb passes bytes as-is.
        return out.replace(b"\r\n", b"\n") if ADB.lower().endswith(".exe") else out

    def send(self, data):
        def write():
            try:
                with self.proc.stdin as f:
                    left = b"go\n" + data
                    while left:
                        left = left[f.write(left):]
            except OSError:
                pass   # adb ended: its "ended" event tells
        threading.Thread(target=write, daemon=True).start()

    def wait(self):
        """The call's next event, "output" or "ended"; None when LOOK seconds bring none."""
        until = time.monotonic() + LOOK
        while (left := until - time.monotonic()) > 0:
            try:
                call, what = self.events.get(timeout=left)
            except queue.Empty:
                break
            if call is self:   # not the end of one it overtook
                return what
        return None

    def drop(self):
        with self.lock:
            self.dropped = True
            if self.proc:
                self.proc.kill()


def _reach(command):
    """An Adb whose remote shell has answered. While none has, another is started beside it: the first to answer is taken and
    the ones it overtook are ended. Nothing was sent to them, and their remote shells end at the end of their input."""
    events, calls = queue.Queue(), []
    try:
        while True:
            if len(calls) < CALLS:
                calls.append(Adb(command, events))
                more = time.monotonic() + BESIDE
            elif time.monotonic() >= more:
                raise RuntimeError(f"adb call lost: none of {CALLS} adb calls reached {SERIAL}, so nothing was sent to it ({ADB})")
            while (left := more - time.monotonic()) > 0:
                try:
                    call, what = events.get(timeout=left)
                except queue.Empty:
                    break
                if call.pid():
                    if len(calls) > 1:
                        log(f"adb call lost before {SERIAL}: call {calls.index(call) + 1} of {len(calls)} reached it first")
                    calls.remove(call)
                    return call
                if what == "ended":
                    said = (call.err + call.out).decode("utf-8", "replace").strip()
                    if "accept4 failed" not in said:
                        raise RuntimeError(f"adb failed before it reached {SERIAL}: {said[-300:] or 'no message'}")
                    break   # WSL interop dropped this adb.exe: the next one now
    finally:
        for c in calls:
            c.drop()


def _running(pid, command):
    """Whether the mobile still runs that command, asked through a call of its own; None when that one brings no answer."""
    call = _reach(f"cat /proc/{pid}/cmdline")
    try:
        call.send(b"")
        while what := call.wait():
            if what == "ended":
                return command.split()[0].encode() in call.reply()
    finally:
        call.drop()


def _adb(command, data=b""):
    """(stdout, stderr) of a command on the mobile, sent once. It may take as long as it runs there; when its process there
    is seen gone and its adb call brings nothing more after that, its reply is lost."""
    call, gone = _reach(command), False
    try:
        call.send(data)
        while (what := call.wait()) != "ended":
            if what == "output":
                gone = False
            elif gone:
                raise RuntimeError(f"adb call lost: `{command}` ran on {SERIAL} and ended there, but its reply did not come "
                                   "back; not sent again, as it may have acted")
            else:
                try:
                    gone = _running(call.pid(), command) is False
                except RuntimeError as e:
                    raise RuntimeError(f"adb call lost: `{command}` was sent to {SERIAL}, which answers neither it nor a look at "
                                       f"it; not sent again, as it may have acted. The look: {e}")
        return call.reply(), call.err
    finally:
        call.drop()


def _from_logcat():
    out = _adb("logcat -d -s osrsrl-host")[0].decode("utf-8", "replace")
    found = re.findall(r"httpserver token ([0-9a-f]{32}) port (\d+)", out)
    return found[-1] if found else None


def auth(refresh=False):
    """(token, port): cached in ~/.cache/osrs-devtools (0600), else from logcat. When logcat no longer
    has it (cleared/rotated), an unauthenticated request makes the server log it again."""
    global _auth
    if _auth is not None and not refresh:
        return _auth
    if not refresh and os.path.exists(CACHE):
        _auth = tuple(open(CACHE).read().split())
        return _auth
    found = _from_logcat()
    if not found:
        _raw(b"{}", "", PORT)  # 401 -> the server re-logs its token
        found = _from_logcat()
    if not found:
        raise RuntimeError("no devtools server on the device (push the plugin, setprop debug.osrsrl.devtools 1, "
                           "restart the game)")
    _auth = found
    os.makedirs(os.path.dirname(CACHE), exist_ok=True)
    fd = os.open(CACHE, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, "w") as f:
        f.write(" ".join(found))
    return _auth


def _forget():
    global _auth
    _auth = None
    if os.path.exists(CACHE):
        os.remove(CACHE)


def _raw(body: bytes, token: str, port: str):
    req = (f"POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nContent-Type: application/json\r\n"
           f"Accept: application/json, text/event-stream\r\nAuthorization: Bearer {token}\r\n"
           f"Content-Length: {len(body)}\r\nConnection: close\r\n\r\n").encode() + body
    raw, err = _adb(f"nc 127.0.0.1 {port}", req)
    head, _, payload = raw.partition(b"\r\n\r\n")
    status = int(head.split(b" ", 2)[1]) if head.startswith(b"HTTP/") else 0
    return status, payload, err


def post(body: bytes):
    status, payload, err = _raw(body, *auth())
    if status == 401:  # refused, not run: the game restarted and has a new token (the old one is cached)
        status, payload, err = _raw(body, *auth(refresh=True))
    if status == 0:  # whether it ran is not known: never sent again; the next request reads the token and port anew
        _forget()
        raise RuntimeError(f"no HTTP response (is the game running with the server on?) {err[-200:]!r}")
    return status, payload


def handle(line):
    line = line.strip()
    if not line:
        return
    try:
        msg = json.loads(line)
    except ValueError:
        return
    try:
        status, payload = post(line.encode())
    except Exception as e:  # report to the client instead of dying
        if "id" in msg:
            print(json.dumps({"jsonrpc": "2.0", "id": msg["id"],
                              "error": {"code": -32000, "message": f"devtools bridge: {e}"}}), flush=True)
        log(str(e))
        return
    if payload.strip() and "id" in msg:
        text = payload.decode("utf-8", "replace").strip()
        print(json.dumps(json.loads(text), separators=(",", ":")) if text.startswith("{") else text, flush=True)


def main():
    if len(sys.argv) >= 3 and sys.argv[1] == "--call":
        params = json.loads(sys.argv[3]) if len(sys.argv) > 3 else {}
        handle(json.dumps({"jsonrpc": "2.0", "id": 1, "method": sys.argv[2], "params": params}))
        return
    for line in sys.stdin:
        handle(line)


if __name__ == "__main__":
    main()
