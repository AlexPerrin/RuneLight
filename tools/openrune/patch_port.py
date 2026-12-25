#!/usr/bin/env python3
"""OpenRune spike: changes the Android client's LIVE game port (43594) in liblibs.hal.system.osclient.so.

The client picks its game port with `mov w11, #0xaa4a` (43594) when jav_config param 15 (build
type) is LIVE, else 40000 + world id (242.3: file 0x439180, 243.3: 0x43b09c); the default
(43594, 443) pair the client starts with is a .rodata word pair (242.3: file 0xa11c0, 243.3:
0xa1ba8). Both are found by their bytes, each required exactly once, and patched. (param 15 = 2
also moves the port to 40000 + world, but that run hit the cache crash later traced to OpenRune's
custom scripts, so it is untested on its own.)
Usage: patch_port.py IN.so OUT.so PORT
"""
import struct, sys

MOV = 0x52800000 | (43594 << 5) | 11  # movz w11, #43594
src, dst, port = sys.argv[1], sys.argv[2], int(sys.argv[3])
data = bytearray(open(src, "rb").read())

movs = [i for i in range(0, len(data) - 3, 4) if struct.unpack_from("<I", data, i)[0] == MOV]
if len(movs) != 1:
    sys.exit(f"mov w11, #43594: expected exactly one, found {len(movs)} (different client build?)")
fo = movs[0]
struct.pack_into("<I", data, fo, 0x52800000 | (port << 5) | 11)

pair = struct.pack("<II", 43594, 443)
pairs = [i for i in range(0, len(data) - 7, 4) if data[i:i + 8] == pair]
if len(pairs) != 1:
    sys.exit(f"default port pair (43594, 443): expected exactly one, found {len(pairs)} (different client build?)")
struct.pack_into("<I", data, pairs[0], port)
open(dst, "wb").write(data)
print(f"patched game port 43594 -> {port} at file offsets {fo:#x}, {pairs[0]:#x}")
