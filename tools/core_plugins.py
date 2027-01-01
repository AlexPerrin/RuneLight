#!/usr/bin/env python3
"""tools/core_plugins.py <apk> <RuneLite client.jar> <host/plugins/core.txt> <THIRD_PARTY_NOTICES.md>: the built-in plugins of an APK.

Each row of the list names a plugin of the client jar, has its copyright notices, and is in the APK: the plugin host's jar inside
libosrsrl.so holds this list and defines each plugin's class. And no notices are of a plugin that is not listed.
exit 0: so it is. 1: a line for each that is not. Any other exit: it could not be read."""
import re
import struct
import sys
import zipfile

from apk_secrets import HOOK, zips

PACKAGE = "net/runelite/client/plugins/"


def listed(text: str) -> list:
    return [l.split()[0] for l in text.splitlines() if l.strip() and not l.startswith("#")]


def defined(dex: bytes) -> set:
    """The classes a dex file defines, not those it names."""
    at = lambda offset, n=1: struct.unpack_from(f"<{n}I", dex, offset)
    strings, types, (count, classes) = at(0x3c)[0], at(0x44)[0], at(0x60, 2)
    out = set()
    for i in range(count):
        start = at(strings + 4 * at(types + 4 * at(classes + 32 * i)[0])[0])[0]
        while dex[start] & 0x80:   # the string's length, in front of it
            start += 1
        out.add(dex[start + 1:dex.index(b"\0", start + 1)].decode("utf-8", "replace"))
    return out


def main(apk: str, client: str, rows: str, notices: str) -> int:
    with open(rows) as f:
        text = f.read()
    with open(notices, encoding="utf-8") as f:
        credited = dict(re.findall(r"^([a-z0-9]+): (.+)\n  Copyright", f.read(), re.M))
    host = [z for z in zips(zipfile.ZipFile(apk).read(HOOK)) if "classes.dex" in z.namelist()]
    if len(host) != 1:
        raise ValueError(f"{len(host)} plugin hosts in {HOOK}")
    inside = set().union(*(defined(host[0].read(n)) for n in host[0].namelist() if re.fullmatch(r"classes\d*\.dex", n)))
    jar, wrong = zipfile.ZipFile(client), []
    held = listed(host[0].read("core-plugins.txt").decode()) if "core-plugins.txt" in host[0].namelist() else []
    for plugin in listed(text):
        path, package = PACKAGE + plugin.replace(".", "/"), plugin.split(".")[0]
        if f"{path}.class" not in jar.namelist() or f"L{PACKAGE}PluginDescriptor;".encode() not in jar.read(f"{path}.class"):
            wrong.append(f"{plugin} is no plugin of the RuneLite client tools/deps.txt pins -> host/plugins/core.txt")
        if package not in credited:
            wrong.append(f"{plugin} has no copyright notices -> THIRD_PARTY_NOTICES.md, as the headers of its sources say")
        if f"L{path};" not in inside:
            wrong.append(f"{plugin} is not in the APK's plugin host -> host/build.sh")
    wrong += [f"{p} has notices and is not built in -> THIRD_PARTY_NOTICES.md" for p in credited.keys() - {x.split(".")[0] for x in listed(text)}]
    wrong += [f"{p} is in one of the two lists, the APK's and the repo's -> host/build.sh" for p in sorted(set(held) ^ set(listed(text)))]
    if not wrong and text.encode() != host[0].read("core-plugins.txt"):
        wrong.append("the APK's list is not host/plugins/core.txt -> host/build.sh")
    print("\n".join(wrong) or f"{len(held)} built-in plugins")
    return 1 if wrong else 0


if __name__ == "__main__":
    try:
        sys.exit(main(*sys.argv[1:]))
    except Exception as e:   # not read, so nothing is known of it: never 1, which says that something is wrong
        print(f"{type(e).__name__}: {e}")
        sys.exit(2)
