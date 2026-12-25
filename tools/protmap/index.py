#!/usr/bin/env python3
"""The archive's index: one row per official build, what exists for it.

  tools/protmap/index.py [<archive>]      writes <archive>/index.tsv (default ~/osrs-plugins-reverse) and prints it

A build is an archive directory holding base.apk (named by the base's versionName, whatever the directory is
called: 242/ holds 242.3) or the archive root's own base.apk (241.4), or a protmap/<build> record whose anchors name
an .so. Columns: build, revision (the versionName's major: the server revision it talks to), the arm64 .so's
sha256, predecessor (the previous build archived), archive (its directory), re (every re/ directory holding that
.so, by sha256: re/243 is 243.2's), protmap (protmap/<build> in this checkout, and the revision-named records whose
anchors name that .so), docs (docs/protocol/<build>.md of the harness, $HD_ROOT or ~/RuneHarness), module (the
generated protmap/<build>/module, and RSProt's osrs-<revision>-android module where the anchors' rsprot holds one).
re-build.sh rewrites it after each build; official.py's archive step reads it.
"""
import glob
import hashlib
import json
import os
import re
import sys
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, '..', '..'))
SO = 'lib/arm64-v8a/liblibs.hal.system.osclient.so'
COLS = ('build', 'revision', 'so_sha256', 'predecessor', 'archive', 're', 'protmap', 'docs', 'module')


def version(apk):
    """The versionName <major>.<minor> of an APK's binary manifest (official.py's reading)."""
    d = zipfile.ZipFile(apk).read('AndroidManifest.xml')
    return next((m for e in ('utf-16le', 'utf-8')
                 for m in re.findall(r'(?<![\d.])(\d{3}\.\d+)(?![\d.])', d.decode(e, 'replace'))), '')


def sha_of(path, cache):
    """sha256 of a file, kept beside it in <path>.sha256 when the file is no newer than that record."""
    rec = path + '.sha256'
    if os.path.exists(rec) and os.path.getmtime(rec) >= os.path.getmtime(path):
        return open(rec).read().split()[0]
    if path in cache:
        return cache[path]
    h = hashlib.sha256(open(path, 'rb').read()).hexdigest()
    cache[path] = h
    return h


def split_sha(d):
    split = os.path.join(d, 'split_config.arm64_v8a.apk')
    if not os.path.exists(split):
        return ''
    with zipfile.ZipFile(split) as z:
        return hashlib.sha256(z.read(SO)).hexdigest()


def key(build):
    return tuple(int(x) for x in build.split('.'))


def rows(archive, repo=REPO, harness=None):
    harness = harness or os.environ.get('HD_ROOT', os.path.expanduser('~/RuneHarness'))
    cache, builds = {}, {}
    for base in sorted(glob.glob(os.path.join(archive, '*', 'base.apk')) + [os.path.join(archive, 'base.apk')]):
        if not os.path.isfile(base) or os.path.islink(base):
            continue
        d = os.path.dirname(base)
        b = version(base)
        if b and b not in builds:
            builds[b] = {'archive': os.path.relpath(d, archive) if d != archive else '.', 'so_sha256': split_sha(d)}
    res = {}
    for so in glob.glob(os.path.join(archive, 're', 'osclient.so')) + glob.glob(os.path.join(archive, 're', '*', 'osclient.so')):
        res.setdefault(sha_of(so, cache), []).append(os.path.relpath(os.path.dirname(so), archive) or 're')
    recs = {}
    for a in glob.glob(os.path.join(repo, 'protmap', '*', 'anchors.json')):
        name = os.path.basename(os.path.dirname(a))
        so = os.path.expanduser(json.load(open(a)).get('so', ''))
        s = sha_of(so, cache) if os.path.isfile(so) else ''
        recs[name] = (s, json.load(open(a)))
        if re.fullmatch(r'\d+\.\d+', name) and name not in builds:
            builds[name] = {'archive': '-', 'so_sha256': s}
    out, prev = [], '-'
    for b in sorted(builds, key=key):
        e = builds[b]
        s = e['so_sha256']
        pm = ['protmap/' + n for n in sorted(recs) if n == b or (s and recs[n][0] == s and not re.fullmatch(r'\d+\.\d+', n))]
        rev = b.split('.')[0]
        mod = []
        if os.path.isdir(os.path.join(repo, 'protmap', b, 'module')):
            mod.append('protmap/%s/module' % b)
        rs = recs.get(b, (None, {}))[1].get('rsprot')
        if rs and os.path.isdir(os.path.join(os.path.expanduser(rs), 'protocol', 'osrs-%s' % rev, 'osrs-%s-android' % rev)):
            mod.append('%s osrs-%s-android' % (rs, rev))
        doc = os.path.join(harness, 'docs', 'protocol', '%s.md' % b)
        out.append({'build': b, 'revision': rev, 'so_sha256': s or '-', 'predecessor': prev, 'archive': e['archive'],
                    're': ' '.join(sorted(res.get(s, []))) or '-', 'protmap': ' '.join(pm) or '-',
                    'docs': 'docs/protocol/%s.md' % b if os.path.exists(doc) else '-', 'module': '; '.join(mod) or '-'})
        prev = b
    return out


def write(archive, repo=REPO, harness=None):
    text = '\t'.join(COLS) + '\n' + ''.join('\t'.join(r[c] for c in COLS) + '\n' for r in rows(archive, repo, harness))
    tmp = os.path.join(archive, 'index.tsv.tmp')
    open(tmp, 'w').write(text)
    os.replace(tmp, os.path.join(archive, 'index.tsv'))
    return text


if __name__ == '__main__':
    sys.stdout.write(write(os.path.expanduser(sys.argv[1] if len(sys.argv) > 1 else '~/osrs-plugins-reverse')))
