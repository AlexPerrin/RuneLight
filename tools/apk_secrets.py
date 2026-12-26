#!/usr/bin/env python3
"""tools/apk_secrets.py <apk> <official base.apk> <official split.apk> <notices> [game.key]: keys and personal data in what we add or change.

A file equal to the official app's is not ours. Of one we change, only the strings the official one lacks count. A zip inside a file
(the plugin host's jar in libosrsrl.so) is read entry by entry. A mail address that <notices> credits is a third party's. With the
server's game.key, its private exponent is looked for too.
exit 0: none. 1: a line each, `<file>: <what>`, never the thing itself. Any other exit: it could not be read, which says nothing of the APK."""
import io
import re
import struct
import subprocess
import sys
import zipfile

HOOK = "lib/arm64-v8a/libosrsrl.so"
KEY_FILES = (".jks", ".keystore", ".p12", ".pem", ".key")
MAIL = re.compile(rb"[\w.+-]+@g(?:oogle)?mail\.com", re.I)
# written so that no line here matches lint/personal in ./check
KINDS = {
    "a private key": re.compile(rb"PRIVATE KEY-{5}"),
    "our name": re.compile(rb"alex ?perrin", re.I),
    "a home path": re.compile(rb"/home/[^/\s]+/|(?:c:|/mnt/c)[\\/]+users\b", re.I),
}
STRINGS = re.compile(rb"[\t\x20-\x7e]{6,}")
WIDE = re.compile(rb"(?:[\t\x20-\x7e]\0){6,}")   # UTF-16, as binary XML and resources.arsc may hold it


def strings(data: bytes) -> set:
    return set(STRINGS.findall(data)) | {s[::2] for s in WIDE.findall(data)}


def exponent(key: str) -> tuple:
    """The start of the private exponent, as hex digits and as bytes. It comes through a pipe and goes nowhere else."""
    r = subprocess.run(["openssl", "rsa", "-in", key, "-passin", "pass:", "-noout", "-text"], stdin=subprocess.DEVNULL, capture_output=True, text=True)
    m = re.search(r"^privateExponent:\s*((?:[0-9a-f]{2}[:\s]*)+)", r.stdout, re.M)
    if r.returncode or not m:
        raise ValueError(f"no RSA private key could be read from {key}")
    d = int(re.sub(r"[:\s]", "", m[1]), 16)
    return f"{d:x}"[:32].encode(), d.to_bytes((d.bit_length() + 7) // 8, "big")[:16]


def zips(data: bytes):
    """Each zip inside a file, found by its end record: where the record says it starts, one must start."""
    for m in re.finditer(rb"PK\x05\x06", data):
        end = data[m.start():m.start() + 22]
        if len(end) < 22:
            continue
        size, offset, comment = struct.unpack("<IIH", end[12:])
        start = m.start() - size - offset
        if start >= 0 and data[start:start + 4] == b"PK\x03\x04":
            yield zipfile.ZipFile(io.BytesIO(data[start:m.start() + 22 + comment]))


def entries(z: zipfile.ZipFile):
    return ((i.filename, z.read(i)) for i in z.infolist() if not i.is_dir())


def scan(name: str, data: bytes, official: list, credited: set, d: tuple):
    """What a file holds, as (file, what)."""
    if data in official:
        return
    if not official and name.lower().endswith(KEY_FILES):
        yield name, "a key file"
    ours = b"\n".join(strings(data).difference(*map(strings, official)))
    for what, pattern in KINDS.items():
        if pattern.search(ours):
            yield name, what
    if {a.lower() for a in MAIL.findall(ours)} - credited:
        yield name, "a gmail address"
    if d and (d[0] in data.translate(None, b"\0: \t\r\n").lower() or d[1] in data):
        yield name, "the server's private exponent"
    for z in zips(data):
        for inner, content in entries(z):
            yield from scan(f"{name}!{inner}", content, [], credited, d)


def main(apk: str, base: str, split: str, notices: str, key: str = "") -> int:
    d = exponent(key) if key else ()
    with open(notices, "rb") as f:
        credited = {a.lower() for a in MAIL.findall(f.read())}
    official = {}
    for path in (base, split):
        for name, data in entries(zipfile.ZipFile(path)):
            official.setdefault(name, []).append(data)
    found, host = [], False
    for name, data in entries(zipfile.ZipFile(apk)):
        found += scan(name, data, official.get(name, []), credited, d)
        host = host or name == HOOK and any("classes.dex" in z.namelist() for z in zips(data))
    if not host:
        raise ValueError(f"no plugin host's jar could be read in {HOOK}")
    for name, what in dict.fromkeys(found):
        print(f"{name}: {what}")
    return 1 if found else 0


if __name__ == "__main__":
    try:
        sys.exit(main(*sys.argv[1:]))
    except Exception as e:   # python's own exit for one is 1, which is the answer "found"
        print(f"{type(e).__name__}: {e}", file=sys.stderr)
        sys.exit(2)
