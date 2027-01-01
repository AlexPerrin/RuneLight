#!/usr/bin/env python3
"""Makes the repacked app one of its own, which installs beside the official app and is not taken for it.

In a fully decoded base APK:
  * the package: everything the manifest names by it (the provider authorities, the app's own permission), of which Android
    lets one app alone hold each. A build whose code or resources hold the official package's name is refused: nothing
    here would rename it there. Classes keep their names, and resources.arsc takes the manifest's when apktool builds it;
  * links: the app answers none of the official app's. Every intent filter a browser can reach goes, but for the return of
    the sign-in, which takes the package's name as its scheme;
  * its name, RuneLight, and its icon, drawn from the logo: a vector for every size a launcher asks for (an adaptive icon,
    which Android 8, the oldest the app runs on, already takes), and the official images go.
With --native, in the game library: the redirect URI the sign-in asks the server for, the same scheme. It is a C string (its one
reader, ELF 0x4a65e4 in 243.3, keeps the pointer), so a shorter one ends at its NUL.

Usage: patch_package.py DECODED_BASE_DIR PACKAGE LOGO_SVG
       patch_package.py --native IN_SO OUT_SO PACKAGE
"""
import pathlib
import re
import sys
import xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

OFFICIAL = "com.jagex.oldscape.android"
SCHEME, RETURN = "com.jagex.mobilesdk.android.osrs", ":/oauth2redirect"
BACKGROUND = "#1f5f6b"
ANDROID = 'xmlns:android="http://schemas.android.com/apk/res/android"'


def once(text: str, old: str, new: str, what: str) -> str:
    if text.count(old) != 1:
        sys.exit(f"package: {what}: expected {old!r} once, found {text.count(old)}")
    return text.replace(old, new)


def manifest(path: pathlib.Path, package: str) -> None:
    text = once(path.read_text(), f' package="{OFFICIAL}"', f' package="{package}"', "the manifest's package")
    text, n = text.replace(OFFICIAL, package), text.count(OFFICIAL)
    text = once(text, 'android:label="Old School RuneScape"', 'android:label="RuneLight"', "the app's name")
    links = []

    def link(m) -> str:
        if "android.intent.category.BROWSABLE" not in m[0]:
            return m[0]
        links.append(", ".join(re.findall(r'android:scheme="([^"]*)"', m[0])))
        return once(m[0], f'android:scheme="{SCHEME}"', f'android:scheme="{package}"', "the sign-in's return") if f'"{RETURN[1:]}"' in m[0] else ""
    text = re.sub(r"[ \t]*<intent-filter\b[^>]*>.*?</intent-filter>\n", link, text, flags=re.S)
    if text.count(f'android:scheme="{package}"') != 1:
        sys.exit(f"package: expected one filter for the sign-in's return, of the links {links}")
    path.write_text(text)
    print(f"package: {package} for {OFFICIAL}, and in {n} names made of it; of the links {'; '.join(links)} the sign-in's return alone is left")


def refuse_official(root: pathlib.Path) -> None:
    held = [str(p.relative_to(root)) for d in ("smali*", "res") for p in root.glob(f"{d}/**/*")
            if p.suffix in (".smali", ".xml") and OFFICIAL in p.read_text(errors="ignore")]
    if held:
        sys.exit(f"package: {OFFICIAL} is named in {', '.join(held)}: find what reads it")


def outline(e) -> str:
    """An SVG shape as path data."""
    at = lambda k: float(e.get(k, 0))
    tag = e.tag.split("}")[1]
    if tag == "path":
        return e.get("d")
    if tag == "circle":
        x, y, r = at("cx"), at("cy"), at("r")
        return f"M{x - r:g} {y:g} a{r:g} {r:g} 0 1 0 {2 * r:g} 0 a{r:g} {r:g} 0 1 0 {-2 * r:g} 0 Z"
    if tag == "rect":
        x, y, w, h, r = (at(k) for k in ("x", "y", "width", "height", "rx"))
        return (f"M{x + r:g} {y:g} h{w - 2 * r:g} a{r:g} {r:g} 0 0 1 {r:g} {r:g} v{h - 2 * r:g} a{r:g} {r:g} 0 0 1 {-r:g} {r:g} "
                f"h{2 * r - w:g} a{r:g} {r:g} 0 0 1 {-r:g} {-r:g} v{2 * r - h:g} a{r:g} {r:g} 0 0 1 {r:g} {-r:g} Z")
    sys.exit(f"package: the logo has a <{tag}>, which this does not draw")


def drawn(e, inherited: dict):
    """The <path>s of a vector for an SVG element and what is in it. A shape with no fill is a line here."""
    style = {**inherited, **{k: e.get(k) for k in ("fill", "stroke", "stroke-width", "stroke-linecap", "opacity") if e.get(k)}}
    tag = e.tag.split("}")[1]
    if tag == "title":
        return
    if tag in ("svg", "g"):
        for x in e:
            yield from drawn(x, style)
        return
    a = {"pathData": outline(e)}
    for paint in ("fill", "stroke"):
        if style.get(paint):
            a |= {f"{paint}Color": style[paint], f"{paint}Alpha": style.get("opacity", "1")}
    if style.get("stroke"):
        a |= {"strokeWidth": style.get("stroke-width", "1"), "strokeLineCap": style.get("stroke-linecap", "butt")}
    yield "        <path " + " ".join(f"android:{k}={quoteattr(v)}" for k, v in a.items()) + "/>\n"


def icon(res: pathlib.Path, logo: str) -> None:
    images = [p for p in res.glob("mipmap-*/ic_launcher*") if p.suffix != ".xml"]
    adaptive = res / "mipmap-anydpi/ic_launcher.xml"
    if not images or not adaptive.exists() or not all(f"@mipmap/ic_launcher_{x}" in adaptive.read_text() for x in ("background", "foreground")):
        sys.exit("package: the launcher icon is not an adaptive one of ic_launcher_background and ic_launcher_foreground")
    for p in images:
        p.unlink()
    svg = ET.parse(logo).getroot()
    x, y, w, h = map(float, svg.get("viewBox").split())
    # a launcher cuts the icon's 108 dp to a shape of its own, which always holds the circle of 66 dp in the middle: the logo's place
    vw, vh = w * 108 / 66, h * 108 / 66
    (res / "mipmap-anydpi/ic_launcher_background.xml").write_text(f'<?xml version="1.0" encoding="utf-8"?>\n<color {ANDROID} android:color="{BACKGROUND}"/>\n')
    (res / "mipmap-anydpi/ic_launcher_foreground.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n<vector {ANDROID} android:width="108dp" android:height="108dp" android:viewportWidth="{vw:g}" android:viewportHeight="{vh:g}">\n'
        f'    <group android:translateX="{(vw - w) / 2 - x:g}" android:translateY="{(vh - h) / 2 - y:g}">\n{"".join(drawn(svg, {}))}    </group>\n</vector>\n')
    print(f"package: the icon drawn from {pathlib.Path(logo).name}, {len(images)} official images removed")


def native(src: str, dst: str, package: str) -> None:
    old, new = (f"{s}{RETURN}".encode() for s in (SCHEME, package))
    data = pathlib.Path(src).read_bytes()
    if data.count(b"\0" + old + b"\0") != 1 or len(new) > len(old):
        sys.exit(f"package: {old.decode()}: expected once in {src} and no shorter than {new.decode()}")
    pathlib.Path(dst).write_bytes(data.replace(b"\0" + old + b"\0", b"\0" + new.ljust(len(old) + 1, b"\0")))
    print(f"package: the sign-in returns to {new.decode()}")


def main(argv: list) -> None:
    if argv[0] == "--native":
        return native(*argv[1:])
    root, package, logo = pathlib.Path(argv[0]), argv[1], argv[2]
    manifest(root / "AndroidManifest.xml", package)
    strings = root / "res/values/strings.xml"
    strings.write_text(once(strings.read_text(), SCHEME + RETURN, package + RETURN, "the sign-in's redirect URI"))
    refuse_official(root)
    icon(root / "res", logo)


if __name__ == "__main__":
    main(sys.argv[1:])
