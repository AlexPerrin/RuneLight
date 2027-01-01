#!/usr/bin/env python3
"""native/src/relay.cpp on this machine: the addresses it takes, where it listens, what it carries. python3 tools/test_relay.py"""
import os, socket, subprocess, tempfile, threading, unittest
from pathlib import Path

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LOG = "#pragma once\n#include <cstdio>\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_ERROR 6\n" \
      "#define __android_log_print(p, t, ...) (fprintf(stderr, __VA_ARGS__), fputc('\\n', stderr))\n"
# The inet_pton below reads as Android's does, in place of glibc's, which refuses leading zeros by itself.
MAIN = """#include <arpa/inet.h>
#include <unistd.h>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include "relay.h"
extern "C" int inet_pton(int, const char* text, void* to) noexcept {
    auto* out = static_cast<unsigned char*>(to);
    for (int i = 0; i < 4; i++) {
        int n = 0, digits = 0;
        for (; *text >= '0' && *text <= '9'; text++, digits++)
            if ((n = n * 10 + (*text - '0')) > 255) return 0;
        if (!digits || *text != (i < 3 ? '.' : 0)) return 0;
        if (i < 3) text++;
        out[i] = n;
    }
    return 1;
}
int main(int argc, char** argv) {
    if (!strcmp(argv[1], "set")) {  // set <file> <address>
        relay::start(argv[2], 1);
        puts(relay::set_address(argv[3]).c_str());
    } else if (!strcmp(argv[1], "port")) {
        printf("%d\\n", relay::loopback_port(argv[2], strlen(argv[2])));
    } else {  // run <file> <port>
        relay::start(argv[2], atoi(argv[3]));
        puts("started");
        fflush(stdout);
        pause();
    }
}
"""


def free():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


def reached():
    """A server on a private address of this machine at which it reaches itself, or None."""
    for a in subprocess.run(["hostname", "-I"], capture_output=True, text=True).stdout.split():
        if a.startswith(("10.", "192.168.", "172.16.", "172.17.", "172.18.")):
            s = socket.create_server((a, 0))
            try:
                socket.create_connection(s.getsockname(), timeout=2).close()
                s.accept()[0].close()
                return s
            except OSError:
                s.close()
    return None


class Relay(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.tmp = tempfile.TemporaryDirectory()
        d = cls.tmp.name
        os.mkdir(f"{d}/android")
        Path(f"{d}/android/log.h").write_text(LOG)
        Path(f"{d}/main.cpp").write_text(MAIN)
        cls.exe, cls.file = f"{d}/relay", f"{d}/server-address"
        subprocess.run(["g++", "-std=c++20", "-Wall", "-Werror", "-pthread", f"-I{d}", f"-I{ROOT}/native/src", f"{d}/main.cpp", f"{ROOT}/native/src/relay.cpp", "-o", cls.exe], check=True)

    @classmethod
    def tearDownClass(cls):
        cls.tmp.cleanup()

    def setUp(self):
        if os.path.exists(self.file):
            os.remove(self.file)

    def said(self, *a):
        return subprocess.run([self.exe, *a], capture_output=True, text=True, check=True).stdout.strip()

    def test_private_addresses_alone(self):
        for ok in ("10.0.0.1:1", "172.16.0.1:80", "172.31.255.254:80", "192.168.1.20:8084", "100.64.0.1:8084", "100.127.255.254:65535"):
            self.assertEqual(self.said("set", self.file, ok), "", ok)
            self.assertEqual(Path(self.file).read_text(), ok)
        for no in ("8.8.8.8:80", "172.15.0.1:80", "172.32.0.1:80", "192.169.0.1:80", "100.63.255.255:80", "100.128.0.1:80", "127.0.0.1:80", "0.0.0.0:80", "169.254.1.1:80",
                   "oldschool.runescape.com:80", "server.ts.net:8084", "192.168.1.20", "192.168.1.20:", "192.168.1.20:0", "192.168.1.20:65536", "192.168.1.20:80x",
                   "010.8.8.8:80", "0100.64.0.1:80", "010.0.0.1:80", "10.0.0.010:80", "10.00.0.1:80", "0xa.0.0.1:80", "192.168.1.20:080000",
                   "192.168.1.20:80:80", "http://192.168.1.20:80", "::1", "", "192.168.1:80", "192.168.1.20 :80"):
            self.assertNotEqual(self.said("set", self.file, no), "", no)
            self.assertEqual(Path(self.file).read_text(), ok)

        self.assertEqual(self.said("set", self.file, "192.168.1.20:08084"), "")
        self.assertEqual(Path(self.file).read_text(), "192.168.1.20:8084")

    def test_the_apks_own_port(self):
        self.assertEqual(self.said("port", "x http://127.0.0.1:1/other http://127.0.0.1:8443/jav_config.ws?m=0&p=jagex.com"), "8443")
        self.assertEqual(self.said("port", "http://10.0.2.2:8080/jav_config.ws?m=0"), "0")

    def run_relay(self, port):
        p = subprocess.Popen([self.exe, "run", self.file, str(port)], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True)
        self.addCleanup(lambda: (p.kill(), p.wait(), p.stdout.close()))
        self.assertEqual(p.stdout.readline(), "started\n")

    def test_listens_only_with_a_private_address(self):
        for kept in ("", "8.8.8.8:80", "010.8.8.8:80", "0100.64.0.1:80"):
            Path(self.file).write_text(kept)
            self.run_relay(port := free())
            self.assertRaises(ConnectionRefusedError, socket.create_connection, ("127.0.0.1", port))

    def test_sends_the_browser_where_it_connects(self):
        Path(self.file).write_text("192.168.1.20:08084")
        self.run_relay(port := free())
        with socket.create_connection(("127.0.0.1", port)) as c:
            c.sendall(b"GET /oauth2/auth?a HTTP/1.1\r\n\r\n")
            self.assertIn(b"\r\nLocation: http://192.168.1.20:8084/oauth2/auth?a\r\n", b"".join(iter(lambda: c.recv(65536), b"")))

    def test_carries_both_ways_and_each_end(self):
        server = reached()
        if not server:
            self.skipTest("this machine reaches itself at no private address")
        here = server.getsockname()[0]
        self.addCleanup(server.close)
        Path(self.file).write_text(f"{here}:{server.getsockname()[1]}")
        self.run_relay(port := free())
        self.assertRaises(ConnectionRefusedError, socket.create_connection, (here, port))   # the phone's own loopback alone
        sent = os.urandom(3_000_000)

        def answer():
            c, _ = server.accept()
            with c:
                got = b"".join(iter(lambda: c.recv(65536), b""))
                c.sendall(got[::-1])
        threading.Thread(target=answer, daemon=True).start()
        with socket.create_connection(("127.0.0.1", port)) as c:   # the browser's, in two parts: sent on to the server itself
            c.sendall(b"GET /oauth")
            c.sendall(b"2/auth?state=a HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n")
            said = b"".join(iter(lambda: c.recv(65536), b"")).decode()
            self.assertTrue(said.startswith("HTTP/1.1 302 "), said)
            self.assertIn(f"\r\nLocation: http://{Path(self.file).read_text()}/oauth2/auth?state=a\r\n", said)
        for end in (b"\n", b"\r", b"\0", b"\t", b"\x7f"):   # no line of the answer is the request's to write
            with socket.create_connection(("127.0.0.1", port)) as c:
                c.sendall(b"GET /oauth2/auth?state=a" + end + b"Set-Cookie:b HTTP/1.1\r\n\r\n")
                said = b"".join(iter(lambda: c.recv(65536), b"")).decode()
                self.assertIn("/oauth2/auth?state=a\r\nCache-Control: ", said)
                self.assertNotIn("Set-Cookie", said)
        with socket.create_connection(("127.0.0.1", port)) as c:
            c.sendall(sent)
            c.shutdown(socket.SHUT_WR)
            self.assertEqual(b"".join(iter(lambda: c.recv(65536), b"")), sent[::-1])
        server.close()
        with socket.create_connection(("127.0.0.1", port)) as c:   # no server: closed, never left open
            c.sendall(b"GET / HTTP/1.1\r\n\r\n")
            try:
                self.assertEqual(c.recv(1), b"")
            except ConnectionResetError:
                pass


if __name__ == "__main__":
    unittest.main()
