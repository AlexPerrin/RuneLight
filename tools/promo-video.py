#!/usr/bin/env python3
"""Cuts the README's video from screen recordings of the app, with ffmpeg and librsvg from pinned images (docker).

  tools/promo-video.py <directory of the recordings> <out.mp4>     also writes <out>-<n>.png, a still of each shot

What is cut is tools/promo-video.json: a list of shots, each with the seconds it lasts, its caption (title, text) and
  clip, from   a recording and the second it starts at, shown at its own speed
  crop         [x, y, width] of the part of the frame that is shown, in the recording's pixels, as wide for its height as the
               whole (default: the whole frame), so that a plugin's text is read at the README's width
  still        the second of the shot its picture is taken at (default: its middle)
  card         the title and the text stand over the darkened footage, which fills the picture, under the logo, with no band
{address} in a text is the repository's, as the README links it.
Nothing else is drawn on the footage: a caption stands in a band of its own under it. No sound is kept.
"""
import json
import os
import re
import subprocess
import sys

FFMPEG = "linuxserver/ffmpeg@sha256:aea59a11c54291ac456bb2d67000445e5a8994f70bc3d96cdc29f022fbbf89fb"   # 7.1.1
RSVG = "minidocks/librsvg@sha256:318bd2822e7b75d00c5c93c20c2fd7cb71a599e9fa86576aa4a052ae6bd43f1c"   # 2.40: the logo's svg
W, H, BAND, FPS = 1920, 864, 136, 30   # the footage at the phone's 20:9, the caption's band under it
FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans%s.ttf"   # the image's
GOLD, WHITE, BACK = "0xe8c46a", "white", "0x0f2a33"   # the logo's colours
MAX_BYTES = 10_000_000   # GitHub's limit for a video on a free plan
FADE = 0.25

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def docker(program: str, image: str, mounts: list, *args: str, **kw) -> subprocess.CompletedProcess:
    volumes = [x for host, inside in mounts for x in ("-v", f"{host}:{inside}")]
    return subprocess.run(["docker", "run", "--rm", "-i", "--network", "none", "--entrypoint", program, "-u", f"{os.getuid()}:{os.getgid()}", *volumes, image, *args], check=True, **kw)


def text(work: str, name: str, words: str, size: int, colour: str, y: str, bold: bool = True) -> str:
    """A drawtext of those words: they are in a file, so nothing in them is read as a filter."""
    with open(os.path.join(work, name), "w") as f:
        f.write(words)
    return f"drawtext=fontfile={FONT % ('-Bold' if bold else '')}:textfile=/work/{name}:expansion=none:fontsize={size}:fontcolor={colour}:x=(w-text_w)/2:y={y}"


def main(clips: str, out: str) -> None:
    clips, out = os.path.abspath(clips), os.path.abspath(out)
    with open(os.path.join(ROOT, "tools", "promo-video.json")) as f:
        shots = json.load(f)
    with open(os.path.join(ROOT, "README.md")) as f:
        address = re.search(r"github\.com/[\w-]+/RuneLight", f.read()).group()
    for s in shots:
        s["text"] = s["text"].replace("{address}", address)
    work = out.removesuffix(".mp4") + ".work"
    os.makedirs(work, exist_ok=True)
    with open(os.path.join(ROOT, "docs", "assets", "logo.svg"), "rb") as svg, open(os.path.join(work, "logo.png"), "wb") as png:
        docker("rsvg-convert", RSVG, [], "-w", "340", "-h", "340", stdin=svg, stdout=png)
    inputs, graph, at, stills = [], [], 0.0, []
    for n, s in enumerate(shots):
        inputs += ["-ss", str(s["from"]), "-t", str(s["seconds"]), "-i", f"/clips/{s['clip']}"]
        chain = f"[{n}:v]fps={FPS},"
        if s.get("card"):
            graph.append(f"{chain}scale={W}:{H + BAND}:force_original_aspect_ratio=increase:flags=lanczos,crop={W}:{H + BAND},setsar=1,lutrgb=r=val*0.38:g=val*0.38:b=val*0.38[c{n}]")
            graph.append(f"[c{n}][{len(shots)}:v]overlay=(W-w)/2:110[l{n}]")
            graph.append(f"[l{n}]{text(work, f'{n}t', s['title'], 76, GOLD, '500')},{text(work, f'{n}x', s['text'], 44, WHITE, '630', False)}:line_spacing=18:text_align=C")
        else:
            if "crop" in s:
                x, y, width = s["crop"]
                chain += f"crop={width}:{width * H // W}:{x}:{y}:exact=1,"
            graph.append(f"{chain}scale={W}:{H}:flags=lanczos,setsar=1,pad={W}:{H + BAND}:0:0:{BACK},{text(work, f'{n}t', s['title'], 46, GOLD, str(H + 20))},{text(work, f'{n}x', s['text'], 30, WHITE, str(H + 84), False)}")
        graph[-1] += f",trim=duration={s['seconds']},setpts=PTS-STARTPTS,fade=in:d={FADE},fade=out:st={s['seconds'] - FADE}:d={FADE}[v{n}]"
        stills.append(at + s.get("still", s["seconds"] / 2))
        at += s["seconds"]
    graph.append("".join(f"[v{n}]" for n in range(len(shots))) + f"concat=n={len(shots)}:v=1:a=0,format=yuv420p[out]")
    rate = int(MAX_BYTES * 8 * 0.93 / at)   # bits a second that fill what GitHub takes
    mounts = [(clips, "/clips:ro"), (work, "/work"), (os.path.dirname(out), "/out")]
    for which in (["-pass", "1", "-f", "null", "/dev/null"], ["-pass", "2", "-movflags", "+faststart", f"/out/{os.path.basename(out)}"]):
        docker("ffmpeg", FFMPEG, mounts, "-hide_banner", "-loglevel", "error", "-y", *inputs, "-i", "/work/logo.png", "-filter_complex", ";".join(graph), "-map", "[out]", "-an", "-map_metadata", "-1",
               "-c:v", "libx264", "-profile:v", "high", "-preset", "slow", "-b:v", str(rate), "-passlogfile", "/work/pass", *which)
    for n, second in enumerate(stills, 1):
        docker("ffmpeg", FFMPEG, mounts, "-hide_banner", "-loglevel", "error", "-y", "-ss", f"{second:.2f}", "-i", f"/out/{os.path.basename(out)}", "-frames:v", "1", "-update", "1",
               f"/out/{os.path.basename(out).removesuffix('.mp4')}-{n}.png")
    size = os.path.getsize(out)
    print(f"{out}: {at:.1f} s, {size} bytes, {len(shots)} shots")
    if size >= MAX_BYTES:
        sys.exit(f"over GitHub's {MAX_BYTES} bytes")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:])
