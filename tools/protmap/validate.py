"""check: static checks, the round-trip test and the bench, written to protmap/<rev>/check.md.

static     every size-table entry equals RSProt's size for the prot it maps to; the client's field
           widths equal the desktop codec's as a multiset; every opcode named or dead (none open)
round-trip each mapped fixed-size packet: encode random values with the Android codec's transforms,
           decode the bytes with the client's read / write sequence, values equal
bench      the mapping against the hand-made reference enum (anchors.json "reference")
"""
import json
import os
import random
import re

import match
import rsprot


# each transform's wire bytes by the significance of the value's byte they carry (0 the least)
ORDER = {2: {'': [1, 0], 'Alt1': [0, 1], 'Alt2': [1, 0], 'Alt3': [0, 1]},
         3: {'': [2, 1, 0], 'Alt1': [0, 1, 2], 'Alt2': [2, 0, 1], 'Alt3': [1, 2, 0]},
         4: {'': [3, 2, 1, 0], 'Alt1': [0, 1, 2, 3], 'Alt2': [1, 0, 3, 2], 'Alt3': [2, 3, 0, 1]}}
ORDER[8] = {alt: [s + 4 for s in o] + o for alt, o in ORDER[4].items()}  # RSProt's p8Alt*: the high p4Alt*, then the low


def enc(t, v):
    """RSProt's write of value v with transform t: the wire bytes."""
    w = int(t[1])
    b = [(v >> (8 * i)) & 0xff for i in range(w)]  # b[0] least significant
    alt = t[2:]
    if w == 1:
        return [{'': b[0], 'Alt1': (b[0] + 128) & 0xff, 'Alt2': (-b[0]) & 0xff, 'Alt3': (128 - b[0]) & 0xff}[alt]]
    order = ORDER[w][alt]
    out = [b[i] for i in order]
    if w == 2 and alt in ('Alt2', 'Alt3'):  # the low byte goes +128
        j = order.index(0)
        out[j] = (out[j] + 128) & 0xff
    return out


def dec(t, data):
    """The client's read of transform t from wire bytes (the inverse the client's code performs)."""
    w = int(t[1])
    alt = t[2:]
    if w == 1:
        x = data[0]
        return {'': x, 'Alt1': (x - 128) & 0xff, 'Alt2': (-x) & 0xff, 'Alt3': (128 - x) & 0xff}[alt]
    order = ORDER[w][alt]
    data = list(data)
    if w == 2 and alt in ('Alt2', 'Alt3'):
        j = order.index(0)
        data[j] = (data[j] - 128) & 0xff
    return sum(data[i] << (8 * order[i]) for i in range(w))


def round_trip(codec, client, rnd):
    """None when every value survives codec -> wire -> client, else the first failure. The values are random, then
    each field's bytes 1, 2, ..: a random byte can read the same through two transforms (0x40 is 0x80 - 0x40)."""
    for vals in ([rnd.randrange(1 << (8 * int(t[1]))) for t in codec],
                 [sum((i + 1) << (8 * i) for i in range(int(t[1]))) for t in codec]):
        data = [x for t, v in zip(codec, vals) for x in enc(t, v)]
        if len(client) != len(vals) or len(data) != sum(w for _, w, _ in client):
            return 'shape', 'codec %s, client %s' % (' '.join(codec), ' '.join(n or '?' for _, _, n in sorted(client)))
        got = [dec(n, data[k:k + w]) for k, w, n in sorted(client)]
        for i, (a, b) in enumerate(zip(vals, got)):
            if a != b:
                return 'fail', 'field %d: codec %s, client %s' % (i, codec[i], sorted(client)[i][2])
    return None


READERS = ('str', 'smart', 'huffman')


def wire(t):
    """[(significance, byte transform)] of transform t's wire bytes: p2Alt2 is [(1, ''), (0, 'Alt1')]."""
    w, alt = int(t[1]), t[2:]
    if w == 1:
        return [(0, alt)]
    return [(s, 'Alt1' if w == 2 and s == 0 and alt in ('Alt2', 'Alt3') else '') for s in ORDER[w][alt]]


def contradicted(run, seg):
    """The first field the client reads (seg: offset, width, transform) that a codec's fixed run writes otherwise, as
    text, or None. A field may be a part of a wider codec field when its bytes carry consecutive bytes of that value
    under the same transforms. Not compared: a field past the run, one with an unread transform, and a plain p1 next
    to another (a value read in pieces: a byte may lose its transform to the arithmetic around it)."""
    at = [(i, s, x) for i, t in enumerate(run) for s, x in wire(t)]
    plain = {k for k, _, n in seg if n == 'p1'}
    for k, w, n in sorted(seg):
        if n is None or k >= len(at) or n == 'p1' and plain & {k - 1, k + 1}:
            continue
        got, want = at[k:k + w], wire(n)
        if len(got) < w or len({i for i, _, _ in got}) > 1 or [x for _, _, x in got] != [x for _, x in want] or \
                w > 1 and len({g[1] - c[0] for g, c in zip(got, want)}) > 1:
            return 'the client reads %s at byte %d, the codec writes %s' % (n, k, ' '.join(run))
    return None


def cut(codec):
    """A codec's tokens as its fixed runs and the tokens between them."""
    runs, kinds = [[]], []
    for t in codec:
        if re.match(r'p\d', t):
            runs[-1].append(t)
        else:
            kinds.append(t)
            runs.append([])
    return runs, kinds


def part_check(codec, segs, calls, size):
    """What a row not compared whole still shows: None, or why the codec contradicts the bytes the client is read to
    take. Each segment is compared while its offset in the codec is known: from the start, past each reader the codec
    has there too, and past a call that reads a fixed number of bytes. A branching codec fails when each path does."""
    if isinstance(codec, rsprot.Branches):
        whys = [part_check(p, segs, calls, None) for p in codec.paths]
        return whys[0] if whys and all(whys) else None
    if not isinstance(codec, (list, tuple)) or not codec or None in codec:
        return None
    runs, kinds = cut(codec)
    n = sum(int(t[1]) for t in runs[0])
    if size is not None and size >= 0 and not kinds and n != size:
        return 'the codec %s is %d bytes, the packet %d' % (' '.join(codec), n, size)
    i = base = 0
    for j, seg in enumerate(segs):
        why = contradicted(runs[i], [(base + k, w, t) for k, w, t in seg])
        if why:
            return why
        if j == len(calls):
            return None
        fixed = re.search(r'position P(\d+)\)$', calls[j])
        if fixed:
            seg = sorted(seg)
            if seg and (seg[0][0] != 0 or any(a[0] + a[1] != b[0] for a, b in zip(seg, seg[1:]))):
                return None
            base += sum(w for _, w, _ in seg) + int(fixed.group(1))
        elif i < len(kinds) and calls[j] in READERS and calls[j] == kinds[i]:
            i, base = i + 1, 0
        else:
            return None
    return None


def entry(call):
    """The fields of a client loop's entry ('loop:0:3:p3Alt2 3:1:p1Alt2'), or None for another call."""
    if not call.startswith('loop:'):
        return None
    return [(int(k), int(w), None if t == 'None' else t) for k, w, t in (f.split(':') for f in call[5:].split())]


def repeats(kind, call, last, rnd):
    """None when the codec's loop or rest token takes the client's loop: each entry round-trips against the loop's
    body ('loop(..)'), or the loop is the packet's last part ('rest': the codec takes the rest whole); else why not."""
    fl = entry(call)
    if kind == 'rest':
        return None if last else 'the codec takes the rest of the packet where the client writes more after its loop'
    body = kind[5:-1].split()
    if any(t is None for _, _, t in fl):
        return 'a loop entry field whose transform the extractor does not read'
    err = round_trip(body, fl, rnd)
    return None if err is None else 'loop entry: %s' % err[1]


def flat(segs, calls):
    """The client's sequence as codec tokens: each segment's transforms ('?' unread), a reader call by its name, a
    counted loop as 'loop(<its entry's transforms>)'."""
    out = []
    for i, seg in enumerate(segs):
        out += [n or '?' for _, _, n in sorted(seg)]
        if i < len(calls):
            fl = entry(calls[i])
            out.append(calls[i] if fl is None else 'loop(%s)' % ' '.join(n or '?' for _, _, n in fl))
    return out


def kind(t):
    """What a token is whatever its transform: a fixed field's width, a loop, else the token (str, smart, ..)."""
    return t[1] if re.match(r'p\d', t) else 'loop' if t.startswith('loop(') or t == 'rest' else t


def sequence(codec, segs, calls, rnd):
    """A codec's token sequence against the client's segments and reader calls: None when every fixed run round-trips
    and each reader is the codec's token there, ('fail', why), or ('skip', the reason it is not compared)."""
    if codec == 'none':
        return 'skip', 'no Android codec'
    if isinstance(codec, rsprot.Branches) and codec.paths:  # the client's reads against each path of the codec
        res = [sequence(p, segs, calls, rnd) for p in codec.paths]
        if any(r is None for r in res):
            return None
        near = [r for r in res if r[0] == 'fail' and not r[1].startswith('codec ')]  # a path of the client's shape
        if near:
            return 'fail', '%s (the path of the codec\'s %d of the client\'s shape)' % (near[0][1], len(res))
        skips = [r for r in res if r[0] == 'skip']
        if skips and len(skips) == len(res):
            return skips[0]
        order = next((p for p in codec.paths if sorted(map(kind, p)) == sorted(map(kind, flat(segs, calls)))), None)
        if order is not None:  # the same parts in another order: the codec's order is wrong, not a path unread
            return 'fail', 'codec path %s, client %s' % (' '.join(order), ' '.join(flat(segs, calls)))
        return 'skip', 'the client\'s reads (%s) are no path of the branching codec (%s): the client branches too' % (
            ' '.join(flat(segs, calls)), ' | '.join(' '.join(p) for p in codec.paths[:4]))
    if codec is None or isinstance(codec, str):
        return 'skip', codec or 'the codec branches or loops'
    if any(not c.startswith(('call ', 'loop:')) and c not in READERS for c in calls):
        return 'skip', next(c for c in calls if not c.startswith(('call ', 'loop:')) and c not in READERS)
    if any(c.startswith('call ') for c in calls):
        return 'skip', 'a call given the buffer the extractor does not follow (%s)' % '; '.join(c[5:] for c in calls if c.startswith('call '))
    if codec and codec[-1] == 'rest' and not (calls and calls[-1].startswith('loop:')):
        # the codec takes what follows its last fixed run whole: the client's last segment is compared up to there
        n, last = 0, len(codec) - 2
        while last >= 0 and re.match(r'p\d', codec[last]):
            n += rsprot.width(codec[last][1:])
            last -= 1
        seg = sorted(segs[-1])
        if not any(k == n for k, _, _ in seg) and n != sum(w for _, w, _ in seg):
            return 'skip', 'the codec takes the rest of the packet from byte %d, where the client writes no field boundary' % n
        segs, codec = segs[:-1] + [[f for f in seg if f[0] < n]], codec[:-1]
    runs, kinds = cut(codec)
    reps = [i for i, k in enumerate(kinds) if k == 'rest' or k.startswith('loop(')]
    cloops = [i for i, c in enumerate(calls) if c.startswith('loop:')]
    if reps != cloops and len(reps) == len(cloops):
        return 'fail', 'codec %s, client %s' % (' '.join(codec), ' '.join(flat(segs, calls)))
    if reps != cloops:
        if not reps:
            return 'skip', 'the client loops (%s) where the codec reads no loop (%s)' % (
                ', '.join(c for c in calls if c.startswith('loop:')), ' '.join(codec))
        return 'skip', 'the codec repeats (%s) where the client\'s reads are not cut by a loop' % ', '.join(kinds[i] for i in reps)
    for i in reps:
        why = repeats(kinds[i], calls[i], i == len(calls) - 1 and not segs[i + 1], rnd)
        if why:
            return ('fail', why) if why.startswith('loop entry:') else ('skip', why)
        kinds[i] = calls[i]
    for seg in segs:
        if seg and (sorted(seg)[0][0] != 0 or any(a[0] + a[1] != b[0] for a, b in zip(sorted(seg), sorted(seg)[1:]))):
            return 'skip', 'a segment between reader calls not fully read'
    blind = [(k, w) for seg in segs for k, w, n in seg if n is None]
    size = [sum(int(t[1]) for t in run) for run in runs]
    # not run when the codec's parts have the client's order and sizes (a reader after the client's last known read
    # may be one the extractor missed)
    if blind and kinds[:len(calls)] == calls and size[:len(segs)] == [sum(w for _, w, _ in seg) for seg in segs]:
        return 'skip', 'a field whose transform the extractor does not read (%d bytes)' % blind[0][1]
    if kinds != calls or len(runs) != len(segs):
        return 'fail', 'codec %s, client %s' % (' '.join(codec), ' '.join(flat(segs, calls)))
    for run, seg in zip(runs, segs):  # an empty segment is known empty: every call around it is a reader the extractor read
        err = round_trip(run, seg, rnd)
        if err:
            return 'fail', err[1] if err[0] == 'fail' else 'codec %s, client %s' % (
                ' '.join(codec), ' '.join(flat(segs, calls)))
    return None


def context(work, x, a, rs):
    """What row_check needs beyond the row: the zone function and its stubs' payload layouts, the extended-info
    readers by call, the prots the module writes through a zone payload writer."""
    zfn, zstubs, zlay = match.zone_of(work, x)
    named = {'call FUN_%08x' % int(v, 16): 'the %s extended-info reader (extinfo.tsv; check-module checks the writers)' % k
             for k, v in a.get('extinfo', {}).items()}
    return {'zfn': zfn or 'none', 'zstubs': zstubs, 'zlay': zlay, 'named': named,
            'zone_writers': getattr(rs, 'zone_writers', set())}


def unread(side, cf, size):
    """Why a fixed-size row's fields are not the client's whole layout."""
    got = {k + i for k, w, _ in cf for i in range(w)}
    gone = [k for k in range(size) if k not in got]
    if not cf:
        return 'client layout not fully read: the %s reads no byte the extractor follows' % (
            'sender' if side == 'c2s' else 'case')
    if not gone:
        blind = [k for k, w, n in cf if n is None]
        return 'client layout not fully read: %s' % (
            'a field whose transform the extractor does not read' if blind else
            'fields that overlap (one byte read as part of two fields)')
    return 'client layout not fully read: byte%s %s of %d not read (read in pieces, or through a call)' % (
        's' if len(gone) > 1 else '', ', '.join(map(str, gone)), size)


def uncut(side, e):
    """Why a var-size row has no sequence."""
    return 'var-size, %s' % (('the sender\'s writes not cut into a sequence: ' + e.get('why', 'no sender'))
                             if side == 'c2s' else 'the handler\'s reads past the fixed part not read (no '
                             'reader call given the buffer)')


def client_paths(side, size, e, ctx=None):
    """([token sequence], None): the client's whole sequence of a row, one per path when its handler or senders
    branch, every part read (a transform, str, smart, huffman, 'loop(<entry>)'); or (None, why)."""
    cf = match.client_fields(e)
    if size >= 0 and match.complete(cf, size):
        return [[n for _, _, n in sorted(cf)]], None
    seqs = e.get('variants') or ([(e['segments'], e['calls'])] if e.get('segments') is not None else [])
    if not seqs:
        return None, uncut(side, e) if size < 0 else unread(side, cf, size)
    out = []
    for segs, calls in seqs:
        named = [((ctx or {}).get('named', {})).get(c.split(':')[0], c) for c in calls]
        bad = next((c for c in named if c not in READERS and not c.startswith('loop:')), None)
        if bad:
            return None, bad if not bad.startswith('call ') else \
                'a call given the buffer the extractor does not follow (%s)' % bad[5:]
        for seg in [sorted(x) for x in segs] + [entry(c) for c in calls if entry(c) is not None]:
            if any(n is None for _, _, n in seg):
                return None, 'a field whose transform the extractor does not read'
            if seg and (seg[0][0] != 0 or any(a[0] + a[1] != b[0] for a, b in zip(seg, seg[1:]))):
                return None, 'a segment between reader calls not fully read'
        if size >= 0 and not calls and sum(w for s in segs for _, w, _ in s) != size:
            return None, unread(side, cf, size)
        toks = flat(segs, calls)
        if toks not in out:
            out.append(toks)
    return out, None


def zone_payload(side, op, e, ctx):
    """A zone stub's payload as the zone function reads it: (size or 'var', fields), or None for another row."""
    if side == 's2c' and op in ctx['zstubs'] and not any(e.get('segments') or []) and \
            [c.split(':')[0] for c in e.get('calls') or []] == ['call ' + ctx['zfn']]:
        return ctx['zlay'].get(ctx['zstubs'][op], ('var', []))
    return None


def row_check(side, op, prot, size, e, c, tok, ctx, rnd):
    """One mapped row's round-trip against codec layout c / tokens tok (the server's codec: the module's, else the
    desktop one it falls back to): ('pass', None), ('fail', why), ('shape', why) or ('skip', the specific reason).
    A row not compared whole still fails when the codec contradicts the part the client is read to take."""
    res, why = whole_check(side, op, prot, size, e, c, tok, ctx, rnd)
    if res not in ('skip', 'shape'):
        return res, why
    zone = zone_payload(side, op, e, ctx)
    if zone:
        seqs = [([zone[1]], [])]
    elif e.get('variants') or e.get('segments') is not None:
        seqs = e.get('variants') or [(e['segments'], e['calls'])]
    elif 'senders' in e:  # a var-size sender's fields start at its size header, not at the payload
        seqs = [([s['fields']], []) for s in e['senders']] if size >= 0 else []
    else:
        seqs = [([e['fields']], [])]
    codec = tok if isinstance(tok, (list, rsprot.Branches)) and tok else c
    bad = next((w for w in (part_check(codec, segs, calls, size) for segs, calls in seqs) if w), None)
    return ('fail', '(part) ' + bad) if bad else (res, why)


def whole_check(side, op, prot, size, e, c, tok, ctx, rnd):
    """row_check's comparison of the whole row."""
    cf = match.client_fields(e)
    why = 'var-size' if size < 0 else 'no codec on either side (Android module or desktop)' if c is None else \
        'codec not straight-line' if None in c else 'client layout not fully read' if not match.complete(cf, size) \
        else None
    if why and c is not None and e.get('variants'):  # senders or handler paths of different sequences: each a path of the codec
        res = [sequence(tok, segs, calls, rnd) for segs, calls in e['variants']]
        who = 'senders\' sequences' if side == 'c2s' else 'handler\'s paths'
        bad = [r for r in res if r is not None]
        if not bad:
            return 'pass', None
        fail = next((r for r in bad if r[0] == 'fail'), None)
        return ('fail', '(%s) ' % who + fail[1]) if fail else ('skip', 'the %s differ: ' % who + bad[0][1])
    if why and c is not None and e.get('segments') is not None:  # a reader call cuts the layout
        segs, calls = e['segments'], list(e['calls'])
        zs, zl = ctx['zstubs'], ctx['zlay']
        calls = [ctx['named'].get(k.split(':')[0], k.split(':')[0] if k.split(':')[0] == 'call ' + ctx['zfn'] else k)
                 for k in calls]  # a known reader: the zone function, an extended-info reader
        if side == 's2c' and op in zs and calls == ['call ' + ctx['zfn']] and not any(segs):  # a zone stub
            segs, calls = [zl.get(zs[op], (0, []))[1]], []
            zsize = zl.get(zs[op], ('var',))[0]
            if zsize == 'var':
                segs, calls = [[]], ['the zone payload is var-size']
            elif zsize and not segs[0]:
                segs, calls = [[]], ['the zone payload\'s %s bytes not read' % zsize]
            elif prot not in ctx['zone_writers']:
                segs, calls = [[]], ['the module writes it with no zone payload writer to compare']
        err = sequence(tok, segs, calls, rnd)
        if err is None:
            return 'pass', None
        return ('fail', '(sequence) ' + err[1]) if err[0] == 'fail' else ('skip', err[1])
    if why == 'var-size':
        return 'skip', uncut(side, e)
    if why == 'client layout not fully read':
        return 'skip', unread(side, cf, size)
    if why:
        return 'skip', why
    if isinstance(tok, rsprot.Branches) and tok.paths:  # a fixed layout against each path of a branching codec
        err = sequence(tok, [cf], [], rnd)
        return ('pass', None) if err is None else ('fail', '(paths) ' + err[1]) if err[0] == 'fail' else ('skip', err[1])
    err = round_trip(c, cf, rnd)
    if err:
        return err
    return 'pass', None


def reference(anchor, work, rev):
    """The hand-made Android module: a directory, or a .patch whose new android files are unpacked."""
    path = os.path.expanduser(anchor)
    if os.path.isdir(path):
        return path
    out = os.path.join(work, 'reference')
    text = open(path).read()
    for m in re.finditer(r'^\+\+\+ b/(\S*-android/\S+\.kt)\n@@[^\n]*\n((?:[+ ][^\n]*\n?)*)', text, re.M):
        f = os.path.join(out, m.group(1))
        os.makedirs(os.path.dirname(f), exist_ok=True)
        open(f, 'w').write(''.join(line[1:] + '\n' for line in m.group(2).split('\n') if line))
    return os.path.join(out, 'protocol', 'osrs-%s' % rev, 'osrs-%s-android' % rev)


def run(rec, work, rs, revision=None):
    a = json.load(open(os.path.join(rec, 'anchors.json')))
    x = json.load(open(os.path.join(work, 'extracted.json')))
    rows = match.read_tsv(os.path.join(rec, 'mapping.tsv'))
    ref = reference(a['reference'], work, revision or os.path.basename(rec)) if a.get('reference') else None
    rs.android = ref or rs.android
    refp = rs.android_prots()
    codec, toks, fb = rs.server_codecs()
    ctx = context(work, x, a, rs)
    if refp:  # the hand-made module may keep a prot's older name (OPLOC1 for RSProt's OPLOC1_V2)
        for side, enum in zip(('s2c', 'c2s'), refp):
            desk = rs.s2c if side == 's2c' else rs.c2s
            ren = {n: match.successor(n, sz, desk) or n for n, _, sz in enum}
            enum[:] = [(ren[n], o, sz) for n, o, sz in enum]
            for n, d in ren.items():
                for m in (codec, toks, fb):
                    if (side, n) in m and d != n:
                        m[(side, d)] = m.pop((side, n))
    rnd = random.Random(os.path.basename(rec))  # every build seeded by its name
    fails, shapes, bench, rows_nr = [], [], [], []
    rt, notrun = {'pass': 0, 'fail': 0, 'skip': 0}, {}
    for r in rows:
        side, op, prot, size, how = r[0], int(r[1]), r[2], int(r[3]), r[4]
        desk = (rs.s2c if side == 's2c' else rs.c2s)
        e = x[side][str(op)]
        if how == 'open':
            fails.append('%s %d open (%s)' % (side, op, r[6]))
            continue
        if how == 'dead':
            continue
        if prot in desk and desk[prot] != size:
            fails.append('%s %d %s: size %d, RSProt %d' % (side, op, prot, size, desk[prot]))
        cf = match.client_fields(e)
        lay = (rs.enc if side == 's2c' else rs.dec).get(prot, ([], False))[0]
        if size >= 0 and match.complete(cf, size) and lay and None not in lay and \
                sorted(int(t[1]) for t in lay) != sorted(w for _, w, _ in cf):
            shapes.append('%s %d %s: client widths %s, RSProt %s' % (side, op, prot,
                         sorted(w for _, w, _ in cf), sorted(int(t[1]) for t in lay)))
        res, why = row_check(side, op, prot, size, e, codec.get((side, prot)), toks.get((side, prot), 'none'), ctx, rnd)
        if res == 'pass':
            rt['pass'] += 1
        elif res == 'fail':
            rt['fail'] += 1
            fails.append('%s %d %s round-trip%s: %s' % (side, op, prot, ' (%s)' % fb[(side, prot)]
                                                        if (side, prot) in fb else '', why))
        else:
            rt['skip'] += 1
            key = 'shapes differ' if res == 'shape' else re.sub(r'bytes? [\d, ]+ of \d+', 'bytes', why)
            key = re.sub(r' \(a (?:write|read) in .*\)$', '', key)
            notrun[key] = notrun.get(key, 0) + 1
            rows_nr.append('%s %d %s: %s' % (side, op, prot, why))
            if res == 'shape':
                shapes.append('%s %d %s round-trip not compared: %s' % (side, op, prot, why))
    if refp:
        for side, enum in zip(('s2c', 'c2s'), refp):
            want = {o: n for n, o, _ in enum}
            for r in (r for r in rows if r[0] == side):
                op, got = int(r[1]), r[2]
                w = want.get(op)
                if w != got and not (got.startswith('OP_') and (w or '').startswith('OP_')):
                    bench.append('%s %d: protmap %s (%s), reference %s' % (side, op, got, r[4], w))
    with open(os.path.join(rec, 'check.md'), 'w') as f:
        f.write('# protmap check, rev %s\n\n' % os.path.basename(rec))
        f.write('Round-trip: %(pass)d pass, %(fail)d fail, %(skip)d not run' % rt + ' (%s).\n\n' % ', '.join(
            '%s %d' % (k, v) for k, v in sorted(notrun.items(), key=lambda kv: -kv[1])))
        f.write('## Failures (%d)\n\n' % len(fails) + ''.join('- %s\n' % s for s in fails) + '\n')
        f.write('## Shapes not compared (%d)\n\nThe client reads a field in pieces (a packed coordinate or colour byte '
                'by byte), or the codec branches, so field-by-field comparison does not apply; the size check '
                'still does.\n\n' % len(shapes) + ''.join('- %s\n' % s for s in shapes) + '\n')
        f.write('## Bench against the hand-made mapping (%d differences)\n\n' % len(bench) +
                ''.join('- %s\n' % s for s in bench) + '\n')
        f.write('## Not run (%d): each row and its reason\n\n' % len(rows_nr) + ''.join('- %s\n' % s for s in rows_nr))
    print('rev %s: %d failures, round-trip %s, bench %d differences' % (os.path.basename(rec), len(fails), rt, len(bench)))
    return fails
