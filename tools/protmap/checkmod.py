"""check-module: an RSProt Android module against a build's tables.

  protmap.py check-module <build> <module dir>    report on stdout; exit 1 on any failure

The module dir is an osrs-<rev>-android module (its src/main/kotlin, or the directory holding the .kt files).
Checked, each failure named:
  prots       every prot of AndroidGameServerProt / AndroidGameClientProt at the opcode and size mapping.tsv gives it
              (a module keeping a prot's older RSProt name counts as that prot); every mapped prot present
  bindings    every mapped prot bound by the module's repository. A server prot that is not fails: RSProt's encoder
              repository throws on the message and it is lost (one RSProt has no encoder for is never sent: a note); a
              client prot that is not is a note: AndroidUnknownPacketDecoder decodes it
  round-trip  every bound prot against the codec the server uses (rsprot.Rev.server_codecs): the module's, or the
              RSProt desktop codec it delegates to ('delegates to desktop <Codec>: <desktop fields>, client <fields>',
              a failure when they differ); the same row check as protmap check (validate.row_check: fixed fields
              field by field, reader-call segments as token sequences); a row the client's code is read only in part
              still fails when the codec contradicts the part read ('(part) the client reads ..': validate.part_check);
              what is not run is counted by its reason
  extinfo     the player and NPC writers against extinfo.tsv: each named block the client reads written (none dropped),
              each block written at a flag the client reads, in the
              client's order, its encoder's transforms the block's fields (a fixed block: equal and filling its size;
              a counted loop: the count and one entry equal, smarts by name); blocks read through a called reader are named, not compared
"""
import json
import os
import random
import re

import extinfo
import match
import module
import rsprot
import validate

CALL = re.compile(r'\b(?:buffer|buf|b|it)\.(p(?:1|2|3|4)(?:Alt[123])?|pCombinedId(?:Alt[123])?|pSmart\w+)\(')
# a count written after its entries, at the byte skipped for it: `val m = buffer.writerIndex(); buffer.skipWrite(1)`
# .. `buffer.writerIndex(m); buffer.p1Alt2(count)`
COUNT = re.compile(r'val (\w+) = buffer\.writerIndex\(\)\s*buffer\.skipWrite\(\d\)(.*?)buffer\.writerIndex\(\1\)\s*'
                   r'(buffer\.p\w+\([^\n]*)', re.S)


def kotlin_root(module):
    k = os.path.join(module, 'src', 'main', 'kotlin')
    return k if os.path.isdir(k) else module


def classes(root):
    """{class name: body text} of every top-level class in the module."""
    out = {}
    for d, _, files in os.walk(root):
        for f in files:
            if f.endswith('.kt'):
                text = open(os.path.join(d, f)).read()
                parts = re.split(r'(?m)^(?=(?:public |internal |private )?(?:class|object) )', text)
                for p in parts:
                    m = re.match(r'(?:public |internal |private )?(?:class|object) (\w+)', p)
                    if m:
                        out[m.group(1)] = p
    return out


def enc_layout(body):
    """An encoder's writes in wire order: a fixed one by its transform, a smart by its name (smart1or2)."""
    body = COUNT.sub(r'\3\n\2', body)
    return [c[1].lower() + c[2:] if c.startswith('pSmart') else rsprot.norm('p' + c[1:]) if not c.startswith('pCombinedId') else rsprot.norm(c) for c in CALL.findall(body)]


def writers(root, cls):
    """{kind: [(flag, block field, encoder class or None)]} in the writers' write order."""
    out = {}
    for kind, pat in (('player', r'^Player\w*AndroidWriter$'), ('npc', r'^Npc\w*AndroidWriter$')):
        name = next((c for c in cls if re.match(pat, c)), None)
        if not name:
            continue
        text = cls[name]
        consts = {n: int(v, 0) for n, v in re.findall(r'const val (\w+)(?::\s*Int)? = (0x[0-9a-fA-F]+|\d+)', text)}
        encs = re.findall(r'\b([A-Z]\w*Encoder)\(\)', text)
        rows = []
        for n, field in re.findall(r'if \(clientFlag and (\w+) != 0\) p\w*Data\(buffer,(?: \w+,)? blocks\.(\w+)', text):
            key = re.sub(r'(List|s)$', '', field).lower()
            enc = None
            for k in range(len(key), 2, -1):
                enc = next((e for e in encs if key[:k] in e.lower()), None)
                if enc:
                    break
            rows.append((consts.get(n), field, enc))
        out[kind] = rows
    return out


def check_extinfo(rec, root, cls):
    fails, notes = [], []
    rows = extinfo.read_tsv(os.path.join(rec, 'extinfo.tsv'))
    if not rows:
        return ['extinfo: no extinfo.tsv for %s' % os.path.basename(rec)], notes
    for kind, wr in writers(root, cls).items():
        client = [r for r in rows if r[0] == kind]
        at = {int(r[2], 16): r for r in client}
        order = [int(r[2], 16) for r in client]
        written = [f for f, _, _ in wr if f is not None]
        for flag, field, enc in wr:
            r = at.get(flag)
            if r is None:
                fails.append('extinfo %s %s: flag 0x%x is no block the client reads' % (kind, field, flag or 0))
                continue
            shapes = r[6].split() if len(r) > 6 else []
            want = extinfo.field_names(r[5])
            if enc is None or enc not in cls:
                notes.append('extinfo %s %s (0x%x): desktop encoder %s, not compared' % (kind, field, flag, enc))
                continue
            got = enc_layout(cls[enc])
            if {'call', 'copy', 'unrolled'} & set(shapes):
                notes.append('extinfo %s %s (0x%x): the client reads it through %s, not compared' % (
                    kind, field, flag, ' '.join(shapes)))
            elif 'loop' in shapes and len(got) != len(want) and not any(t.startswith('smart') for t in want):
                notes.append('extinfo %s %s (0x%x): a loop of another shape (encoder %s, client %s), not compared' % (
                    kind, field, flag, ' '.join(got), ' '.join(want)))
            elif got != want or (r[4] != 'var' and sum(int(t[1]) for t in got) != int(r[4])):
                fails.append('extinfo %s %s (0x%x): encoder %s, client %s (size %s)' % (
                    kind, field, flag, ' '.join(got), ' '.join(want), r[4]))
        for r in client:  # a block the client reads by name that the writer drops: the server's update is lost
            if r[3] != '?' and int(r[2], 16) not in written:
                fails.append('extinfo %s %s (%s): the client reads it, the writer drops it' % (kind, r[3], r[2]))
        if [f for f in order if f in written] != written:
            fails.append('extinfo %s order: writer %s, client %s' % (
                kind, ' '.join('0x%x' % f for f in written), ' '.join('0x%x' % f for f in order if f in written)))
    return fails, notes


def codec_text(layout, toks):
    """A codec's tokens as text (each path's when it branches), else its fixed layout."""
    if isinstance(toks, rsprot.Branches):
        return module.shown(toks.paths) if toks.paths else str(toks)
    return ' '.join(toks) if toks else ' '.join(t or '?' for t in layout or []) or 'nothing'


def check(build, moddir, repo):
    rec = os.path.join(repo, 'protmap', build)
    a = json.load(open(os.path.join(rec, 'anchors.json')))
    rev = a.get('revision', re.match(r'\d+', build).group(0))
    work = os.path.join(os.path.expanduser(a.get('work', '~/osrs-plugins-reverse/re/protmap')), build)
    rs = rsprot.Rev(os.path.expanduser(a['rsprot']), rev)
    root = kotlin_root(os.path.expanduser(moddir))
    rs.android = root
    enums = rs.android_prots()
    fails, notes = [], []
    if not enums:
        return ['prots: no AndroidGameServerProt / AndroidGameClientProt under %s' % root], notes, {}
    codec, toks, fb = rs.server_codecs()
    for side, kind in (('s2c', 'En'), ('c2s', 'De')):
        if rs.bound(side) is None:
            fails.append('bindings %s: the module has no Message%scoderRepositoryBuilder block: every codec it holds is '
                         'taken as bound' % (side, kind))
    rows = match.read_tsv(os.path.join(rec, 'mapping.tsv'))
    x = json.load(open(os.path.join(work, 'extracted.json')))
    for side, enum in zip(('s2c', 'c2s'), enums):
        desk = rs.s2c if side == 's2c' else rs.c2s
        mine = {int(r[1]): r for r in rows if r[0] == side}
        seen = set()
        for n, op, sz in enum:
            name = match.successor(n, sz, desk) or n
            for m in (codec, toks, fb):
                if name != n and (side, n) in m:
                    m[(side, name)] = m.pop((side, n))
            r = mine.get(op)
            seen.add(op)
            if r is None:
                fails.append('prots %s %s: opcode %s is not in the client\'s tables' % (side, n, op))
            elif r[2] != name and not (r[4] == 'dead' and n.startswith('OP_')):
                fails.append('prots %s %d: module %s, build %s (%s)' % (side, op, n, r[2], r[4]))
            elif int(r[3]) != sz:
                fails.append('prots %s %d %s: module size %d, client %s' % (side, op, n, sz, r[3]))
        missing = [r for o, r in sorted(mine.items()) if o not in seen and r[4] != 'dead']
        if missing:
            notes.append('prots %s: %d mapped prots the module does not register: %s' % (
                side, len(missing), ' '.join(r[2] for r in missing)))
    rnd = random.Random(build)
    rt, notrun = {'pass': 0, 'fail': 0, 'not run': 0}, {}
    ctx = validate.context(work, x, a, rs)
    for r in rows:
        side, op, prot, size, how = r[0], int(r[1]), r[2], int(r[3]), r[4]
        if how == 'dead':
            continue
        key = (side, prot)
        if key not in codec:
            line = 'bindings %s %d %s: not bound, ' % (side, op, prot)
            if side == 'c2s':
                notes.append(line + 'AndroidUnknownPacketDecoder decodes it')
            elif prot in rs.enc:
                fails.append(line + 'the server throws on the message and it is lost')
            else:
                notes.append(line + 'RSProt has no encoder for it: the server never sends it')
            rt['not run'] += 1
            notrun['not bound'] = notrun.get('not bound', 0) + 1
            continue
        res, why = validate.row_check(side, op, prot, size, x[side][str(op)], codec.get(key), toks.get(key, 'none'),
                                      ctx, rnd)
        if key in fb:
            desk_f = codec_text(codec.get(key), toks.get(key))
            e = x[side][str(op)]
            client = module.shown(validate.client_paths(side, size, e, ctx)[0] or [
                [n or '?' for _, _, n in sorted(match.client_fields(e))] or ['(none read)']])
            line = 'round-trip %s %d %s: %s: %s, client %s' % (side, op, prot, fb[key], desk_f,
                                                                                    client)
        else:
            line = 'round-trip %s %d %s' % (side, op, prot)
        if res == 'pass':
            rt['pass'] += 1
            rt.setdefault('passes', []).append(line if key in fb else line + ': the module\'s codec %s' % codec_text(
                codec.get(key), toks.get(key)))
        elif res == 'fail':
            rt['fail'] += 1
            fails.append(line + ('' if key in fb else ': ' + why) + ('' if key not in fb else ' (%s)' % why))
        else:
            rt['not run'] += 1
            reason = 'shapes differ' if res == 'shape' else why
            notrun[reason] = notrun.get(reason, 0) + 1
            notes.append('%s: not run, %s' % (line, why))
    rt['by reason'] = notrun
    ef, en = check_extinfo(rec, root, classes(root))
    return fails + ef, notes + en, rt


def main(build, moddir, repo):
    fails, notes, rt = check(build, moddir, repo)
    print('check-module %s %s' % (build, moddir))
    if rt:
        print('round-trip: %(pass)d pass, %(fail)d fail, %(not run)d not run' % rt)
        print('not run by reason:')
        for k, v in sorted(rt['by reason'].items(), key=lambda kv: (-kv[1], kv[0])):
            print('  %d  %s' % (v, k))
    print('failures (%d)' % len(fails))
    for f in fails:
        print('  ' + f)
    print('notes (%d)' % len(notes))
    for n in notes:
        print('  ' + n)
    print('passed (%d): each prot and the codec the server uses' % len(rt.get('passes', [])))
    for n in rt.get('passes', []):
        print('  ' + n)
    return 1 if fails else 0
