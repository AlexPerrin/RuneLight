#!/usr/bin/env python3
"""Points the OSRS Android game library at a private test server.

Rewrites, in place and at equal length:
  * the login RSA modulus (256 hex digits, parsed by a static initializer at load time),
  * the jav_config.ws and slr.ws URLs (copied into std::strings with a hard-coded length, so each
    replacement is padded to its original's length with a dummy query parameter). The padding
    contains "jagex.com" because the client only trusts a live config (param 15 = 0) whose URL
    contains jagex.com or runescape.com (checked by a substring search).

Usage: patch_server.py IN.so OUT.so --server HOST:PORT --modulus HEX
"""
import argparse
import sys

ORIG_MODULI = {  # Jagex's login modulus per official build (the one present is replaced)
    "242.3": (
        b"bd19de446b73406a240bba065c8ed63398f499cbf59187c68acb6fa31647bebebd83d893ac132a602f1eb45d66ec377c"
        b"c005da7480fd6bec8ca737712d2c5e83ee13dcf5cbcf7de64e57794043eb11fb57efde72b910b66e6350c0f7c5a056ee"
        b"c6358d239f15e54ed15687877b3daea4edaeed128c8ac1bac23eb9e45b4438e1"
    ),
    "243.3": (
        b"87441fc03bc6f7224e90866e606a2b5617a6873290492e490b51f8c0e301d29585bf5f77e434e697bd74377d74a3d4b3"
        b"c535cccebbd4332f2345f52f4df16451ca9c42f9814ef435e46b565ad6f51aa3c4c191d57ef72abd1639480aa23284c0"
        b"30c86fea2a184647f1c644b963bfe62af94341aa35251d8f8e0d624d07703adf"
    ),
}
MODULUS_LEN = 256
URLS = {  # path -> the official URLs it replaces (one per build family; the one present is replaced)
    "/jav_config.ws?m=0": [b"https://oldschool.config.runescape.com/jav_config.ws?m=0"],
    # the world list, under OpenRune's name for it: once a world was picked (LastWorldId saved) the next start asks for it
    # and waits at "Loaded world map" until it has it
    "/worldslist.ws?m=0": [
        b"https://oldschool.config.runescape.com/slr.ws?order=LPWM",  # 242.3
        b"http://www.runescape.com/g=oldscape/slr.ws?order=LPWM",  # 243.3
    ],
}


def padded_url(server: str, path: str, length: int) -> bytes:
    url = f"http://{server}{path}&p=jagex.com"
    if len(url) > length:
        sys.exit(f"server address too long: {url!r} exceeds {length} chars")
    return (url + "x" * (length - len(url))).encode()


def replace_once(data: bytearray, old: bytes, new: bytes, what: str) -> None:
    assert len(old) == len(new), what
    count = data.count(old)
    if count != 1:
        sys.exit(f"{what}: expected exactly one occurrence, found {count} (different client build?)")
    i = data.find(old)
    data[i:i + len(old)] = new
    print(f"patched {what} at file offset {i:#x}")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("input")
    ap.add_argument("output")
    ap.add_argument("--server", required=True, help="HOST:PORT of the test server's HTTP endpoint")
    ap.add_argument("--modulus", required=True, help="server RSA modulus, hex")
    args = ap.parse_args()

    modulus = args.modulus.strip().lower().encode()
    if len(modulus) != MODULUS_LEN or any(c not in b"0123456789abcdef" for c in modulus):
        sys.exit(f"modulus must be {MODULUS_LEN} hex digits (1024-bit key)")

    data = bytearray(open(args.input, "rb").read())
    found = [b for b, m in ORIG_MODULI.items() if m in data]
    if len(found) != 1:
        sys.exit(f"RSA modulus: expected one known official modulus, found {found or 'none'} (different client build?)")
    replace_once(data, ORIG_MODULI[found[0]], modulus, "RSA modulus")
    for path, olds in URLS.items():
        what = path.split("?")[0]
        found = [old for old in olds if old + b"\0" in data]
        if len(found) != 1:
            sys.exit(f"{what}: expected one known official URL, found {len(found)} (different client build?)")
        old = found[0]
        replace_once(data, old + b"\0", padded_url(args.server, path, len(old)) + b"\0", what)
    open(args.output, "wb").write(data)


if __name__ == "__main__":
    main()
