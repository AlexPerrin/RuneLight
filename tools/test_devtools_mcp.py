"""devtools_mcp.py over an adb that loses calls, no mobile needed: python3 -m unittest discover -s tools -p test_devtools_mcp.py

The adb is a script at ~/Android/Sdk/platform-tools/adb, where the front finds the Linux adb. It runs the remote command in a local
shell, whose `nc` and `logcat` are scripts too, against an HTTP server that counts the requests it receives. `plan` holds a word
per adb call: `lost` (never reaches the mobile, neither fails nor ends), `mute` (runs, its reply lost, never ends), `cut` (runs, its
reply lost, ends), `unsent` (its shell starts, no input reaches it), `part` (only the start of its input does), `late` (its input
does after a while), `linger` (its command ends, its shell only later), `down` (fails at once); past the last word every call is sound."""
import json
import os
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

FRONT = Path(__file__).resolve().parent / "devtools_mcp.py"
TOKEN = "0123456789abcdef" * 2
# the front with its waits shortened, its arguments passed on
RUN = ("import sys, importlib.util as u; s = u.spec_from_file_location('front', sys.argv.pop(1)); m = u.module_from_spec(s); "
       "s.loader.exec_module(m); m.BESIDE, m.LOOK = 0.7, 0.7; m.main()")
ADB = """#!{python} -I
import fcntl, os, re, subprocess, sys, time
os.chdir({dir!r})
with open("calls", "a+") as f:   # calls start side by side
    fcntl.flock(f, fcntl.LOCK_EX); f.seek(0); n = len(f.readlines()); f.write(str(os.getpid()) + "\\n")
plan = open("plan").read().split(); how = plan[n] if n < len(plan) else "sound"
if how == "down": sys.exit("adb: device 'emulator-test' not found")
if how == "lost": time.sleep(600)
args = sys.argv[3:]
command = " ".join(args[1:] if args[0] == "shell" else args).removeprefix("-T ")
if how in ("mute", "cut"):   # the pid line passes, what follows is lost
    p = subprocess.Popen(["sh", "-c", command], stdout=subprocess.PIPE)
    if command.startswith("echo"): os.write(1, p.stdout.readline())
    p.stdout.read(); p.wait()
    if how == "mute": time.sleep(600)
    sys.exit(0)
if how == "linger":   # the shell waits in a builtin, so without a child
    os.mkfifo("end"); p = subprocess.Popen(["sh", "-c", command + "; read -r x <end"]); time.sleep(3)
    open("end", "w").close()
if how in ("unsent", "part", "late"):
    p = subprocess.Popen(["sh", "-c", command], stdin=subprocess.PIPE)
    if how == "late": time.sleep(2)
    if how != "unsent":
        data = sys.stdin.buffer.read()
        try: os.write(p.stdin.fileno(), data[:60] if how == "part" else data)
        except BrokenPipeError: pass
    if "read -r r &&" in command: time.sleep(600)
look = re.search("kill -STOP ([0-9]+)", command)
if look and os.path.exists("hold"):
    os.environ["PS4"] = "$(step " + look[1] + ")"; sys.exit(subprocess.run(["sh", "-xc", command]).returncode)
sys.exit(subprocess.run(["sh", "-c", command]).returncode if how == "sound" else p.wait())
"""
NC = """#!{python} -I
import socket, sys
s = socket.create_connection((sys.argv[1], int(sys.argv[2]))); s.sendall(sys.stdin.buffer.read())
while d := s.recv(65536): sys.stdout.buffer.write(d)
"""
# run by the shell of a look before each of its commands: number `hold` starts only once the process looked at has ended
STEP = """#!{python} -I
import os, sys, time
with open("steps", "a+") as f:
    f.seek(0); n = len(f.readlines()) + 1; f.write("step\\n")
if n == int(open("hold").read()):
    while os.path.exists("/proc/" + sys.argv[1]): time.sleep(0.02)
"""
LOGCAT = "#!/bin/sh\necho 'I osrsrl-host: httpserver token {token} port {port}'\n"


class Front(unittest.TestCase):
    def setUp(s):
        tmp = tempfile.TemporaryDirectory()
        s.addCleanup(tmp.cleanup)
        s.dir, s.received, s.slow = Path(tmp.name), [], 0

        class Mobile(BaseHTTPRequestHandler):
            def do_POST(h):
                body = h.rfile.read(int(h.headers["Content-Length"]))
                if h.headers["Authorization"] != f"Bearer {TOKEN}":
                    h.send_response(401); h.end_headers(); return
                s.received.append(json.loads(body)["params"]["name"])
                time.sleep(s.slow)
                h.send_response(200); h.end_headers()
                h.wfile.write(json.dumps({"jsonrpc": "2.0", "id": json.loads(body)["id"], "result": "done"}).encode())

            def log_message(h, *a): pass
        s.server = ThreadingHTTPServer(("127.0.0.1", 0), Mobile)
        threading.Thread(target=s.server.serve_forever, daemon=True).start()
        s.addCleanup(s.server.server_close); s.addCleanup(s.server.shutdown)
        port = s.server.server_address[1]
        sdk = s.dir / "Android/Sdk/platform-tools"
        sdk.mkdir(parents=True); (s.dir / "bin").mkdir()
        for path, text in ((sdk / "adb", ADB.format(python=sys.executable, dir=str(s.dir))), (s.dir / "bin/nc", NC.format(python=sys.executable)),
                           (s.dir / "bin/logcat", LOGCAT.format(token=TOKEN, port=port))):
            path.write_text(text); path.chmod(0o755)
        s.env = {"HOME": str(s.dir), "PATH": f"{s.dir}/bin:/usr/bin:/bin", "ANDROID_SERIAL": "emulator-test", "DEVTOOLS_PORT": str(port)}
        s.cache = s.dir / ".cache/osrs-devtools/token-emulator-test"
        s.cache.parent.mkdir(parents=True); s.token(TOKEN)

    def token(s, token):
        s.cache.write_text(f"{token} {s.server.server_address[1]}")

    def front(s, plan, *args, stdin=""):
        """The front's answers over adb calls that go as planned; it has to end by itself, with none of its adb calls left."""
        (s.dir / "plan").write_text(plan); (s.dir / "calls").write_text("")
        p = subprocess.Popen([sys.executable, "-I", "-c", RUN, str(FRONT), *args], env=s.env, text=True, start_new_session=True,
                             stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        try:
            out = p.communicate(stdin, timeout=20)[0]
        except subprocess.TimeoutExpired:
            s.fail(f"the front hangs over: {plan}")
        finally:
            left = [pid for pid in (s.dir / "calls").read_text().split() if s.alive(pid)]
            try:
                os.killpg(p.pid, 9)
            except ProcessLookupError:
                pass
            p.communicate()
        s.assertEqual(left, [], "adb calls left behind")
        return [json.loads(l) for l in out.splitlines()]

    @staticmethod
    def alive(pid):
        try:
            return Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()[0] not in "ZX"
        except OSError:
            return False

    def call(s, plan, tool="click"):
        return s.front(plan, "--call", "tools/call", json.dumps({"name": tool, "arguments": {}}))[0]

    def test_a_call_lost_before_the_mobile_is_run_again(s):
        s.assertEqual(s.call("lost")["result"], "done")
        s.assertEqual(s.call("lost lost lost")["result"], "done")
        s.assertEqual(s.received, ["click", "click"])

    def test_every_call_lost_is_an_error_naming_it(s):
        s.assertIn("adb call lost: none of 5", s.call("lost " * 9)["error"]["message"])
        s.assertIn("not found", s.call("down")["error"]["message"])
        s.assertEqual(s.received, [])

    def test_the_token_read_is_recovered_too(s):
        s.cache.unlink()
        s.assertEqual(s.call("lost")["result"], "done")
        s.token("f" * 32)   # the game restarted: 401, then logcat, lost once, then the request with the new token
        s.assertEqual(s.call("sound lost")["result"], "done")
        s.assertEqual(s.received, ["click", "click"])

    def test_a_lost_reply_is_never_sent_again(s):
        s.assertIn("its reply did not come back", s.call("mute")["error"]["message"])
        s.assertEqual(s.received, ["click"])
        s.assertIn("no HTTP response", s.call("cut")["error"]["message"])
        s.assertEqual(s.received, ["click", "click"])

    def test_a_request_that_did_not_arrive_is_sent_again(s):
        for how in ("unsent", "part", "late"):   # late: it arrives after the look that ended its shell
            s.received.clear()
            s.assertEqual(s.call(how)["result"], "done", how)
            time.sleep(2 if how == "late" else 0)
            s.assertEqual(s.received, ["click"], how)
        s.received.clear()
        s.assertIn("never started", s.call("unsent " * 20)["error"]["message"])
        s.assertEqual(s.received, [])

    def test_looks_without_an_answer_end_the_call(s):
        s.assertIn("nor a look at it", s.call("mute " * 20)["error"]["message"])
        s.assertEqual(s.received, ["click"])

    def test_a_slow_call_is_left_alone(s):
        s.slow = 4   # several looks long, the first of them lost
        s.assertEqual(s.call("sound lost")["result"], "done")
        s.assertEqual(s.received, ["click"])

    def test_a_command_that_ends_during_a_look_is_not_sent_again(s):
        path = s.dir / "bin/step"
        path.write_text(STEP.format(python=sys.executable)); path.chmod(0o755)
        s.slow, hold, steps = 1.1, 0, 1   # it runs at the first look (0.7 s), and ends before that look is itself given up (1.4 s)
        while hold < steps:
            hold += 1
            (s.dir / "steps").write_text(""); (s.dir / "hold").write_text(str(hold)); s.received.clear()
            s.assertEqual(s.call("sound")["result"], "done", hold)
            s.assertEqual(s.received, ["click"], hold)
            steps = len((s.dir / "steps").read_text().split())
        s.assertGreater(hold, 3, "the look was not held at its commands")

    def test_a_shell_whose_command_has_ended_is_not_a_waiting_one(s):
        s.assertEqual(s.call("linger")["result"], "done")
        s.assertEqual(s.received, ["click"])

    def test_the_server_answers_the_request_after_a_lost_one(s):
        lines = "".join(json.dumps({"jsonrpc": "2.0", "id": i, "method": "tools/call", "params": {"name": f"n{i}"}}) + "\n" for i in (1, 2))
        a, b = s.front("lost " * 5, stdin=lines)
        s.assertIn("adb call lost", a["error"]["message"])
        s.assertEqual((b["id"], b["result"], s.received), (2, "done", ["n2"]))


if __name__ == "__main__":
    unittest.main()
