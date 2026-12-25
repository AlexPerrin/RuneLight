"""module: the RSProt Android module of a build, generated from its tables, and its comparison with a hand-written one.

  protmap.py module <build> [<hand-written module dir>]

Writes protmap/<build>/module/ (package net.rsprot.protocol.android.generated):
  AndroidGameServerProt.kt, AndroidGameClientProt.kt   every opcode of mapping.tsv (a dead one as OP_<n>)
  AndroidGeneratedEncoders.kt                         an encoder per server prot whose client layout is complete and
                                                      whose desktop encoder is straight-line: the desktop's writes in
                                                      the client's field order with the client's transforms
  AndroidGeneratedDecoders.kt                         the same for client prots, from the desktop decoders' reads
  AndroidZoneProts.kt                                 the zone index table (the literal each zone prot's dispatcher
                                                      case passes the zone function) and each zone payload's writer
  HAND.md                                             every prot not generated, with its reason
Fields of one width are taken in the desktop codec's order (the client keeps it in every packet the hand-written
modules checked); such a choice is counted as a tie. With a hand-written module, compare.md: each codec both have,
the same or each difference with its kind. Extended-info bodies and var-size payloads are hand-written (extinfo.tsv
is their reference, check-module their check).
"""
import glob
import json
import os
import re
from collections import Counter

import cparse
import extinfo
import extract
import match
import rsprot

PKG = 'net.rsprot.protocol.android.generated'
WRITE = re.compile(r'^\s*buffer\.(p(?:1|2|3|4)(?:Alt[123])?|pCombinedId(?:Alt[123])?)\((.*)\)\s*$')
READ = re.compile(r'^(\s*val (\w+)(?:: \w+)? = )buffer\.(g(?:1|2|3|4)(?:Alt[123])?|gCombinedId(?:Alt[123])?)\(\)(.*)$')


def wire(t):
    """p2Alt1 / gCombinedIdAlt1 -> (width, alt suffix)."""
    m = re.match(r'[pg](?:(\d)|CombinedId)(Alt\d)?$', t)
    return (int(m.group(1)) if m.group(1) else 4), (m.group(2) or '')


def call_name(desktop, client, side):
    """The desktop call renamed to the client's transform (pCombinedId keeps its name)."""
    w, alt = wire(client)
    letter = 'p' if side == 's2c' else 'g'
    if 'CombinedId' in desktop:
        return '%sCombinedId%s' % (letter, alt)
    return '%s%d%s' % (letter, w, alt)


def desktop_units(root, enum):
    """{prot: (file text, class text)} of the desktop codecs naming exactly one prot of enum."""
    out = {}
    for f in sorted(glob.glob(os.path.join(root, '**', '*.kt'), recursive=True)):
        text = open(f).read()
        for m in re.finditer(r'(?ms)^public class (\w+).*?(?=^public |\Z)', text):
            names = set(re.findall(r'\b%s\.([A-Z][A-Z0-9_]*)\b' % enum, m.group(0)))
            if len(names) == 1:
                out.setdefault(names.pop(), (text, m.group(0)))
    return out


def body_of(cls, fun):
    m = re.search(r'override fun %s\([^)]*\)(?:: [\w<>.]+)? \{\n(.*?)\n    \}\n' % fun, cls, re.S)
    return m.group(1).split('\n') if m else None


def assign(desk, client):
    """[(desktop index)] per client field: the first unused desktop field of the same width; ties counted."""
    used, out, ties = set(), [], 0
    for _, w, _ in client:
        cands = [i for i, (t, _) in enumerate(desk) if i not in used and wire(t)[0] == w]
        if not cands:
            return None, 0
        ties += len(cands) > 1 and len({desk[i][1] for i in cands}) > 1
        used.add(cands[0])
        out.append(cands[0])
    return (out, ties) if len(used) == len(desk) else (None, 0)


def gen_encoder(prot, text, cls, client):
    """(kotlin class, ties) or (None, reason)."""
    lines = body_of(cls, 'encode')
    if lines is None:
        return None, 'the desktop encoder has no encode body the generator reads'
    writes = [(i, WRITE.match(ln)) for i, ln in enumerate(lines)]
    other = [ln for (i, m), ln in zip(writes, lines) if not m and ln.strip()]
    if any(not re.match(r'\s*(val \w+ = .*|//.*)$', ln) for ln in other):
        return None, 'the desktop encoder is not straight-line (%s)' % other[0].strip()[:60]
    desk = [(m.group(1), m.group(2)) for _, m in writes if m]
    order, ties = assign(desk, client)
    if order is None:
        return None, 'the desktop writes %s, the client reads %s' % (' '.join(t for t, _ in desk), extract.fmt(client))
    name = re.match(r'public class (\w+)', cls).group(1)
    head = re.match(r'public class \w+([^{]*)\{', cls)
    sig = re.search(r'override fun encode\(([^)]*)\)', cls, re.S).group(1)
    body = [ln for ln in other] + ['        buffer.%s(%s)' % (call_name(desk[i][0], n, 's2c'), desk[i][1])
                                   for i, (_, _, n) in zip(order, client)]
    return ('public class Android%s%s{\n    override val prot: ServerProt = AndroidGameServerProt.%s\n\n'
            '    override fun encode(%s) {\n%s\n    }\n}\n' % (name, head.group(1), prot, sig, '\n'.join(body))), ties


def gen_decoder(prot, text, cls, client):
    lines = body_of(cls, 'decode')
    if lines is None:
        return None, 'the desktop decoder has no decode body the generator reads'
    reads = [READ.match(ln) for ln in lines]
    n = 0
    while n < len(lines) and (reads[n] or not lines[n].strip()):
        n += 1
    if any(READ.match(ln) for ln in lines[n:]) or re.search(r'buffer\.', '\n'.join(lines[n:])):
        return None, 'the desktop decoder is not straight-line (reads after other code)'
    desk = [(m.group(3), m) for m in reads[:n] if m]
    order, ties = assign(desk, client)
    if order is None:
        return None, 'the desktop reads %s, the client writes %s' % (' '.join(t for t, _ in desk), extract.fmt(client))
    name = re.match(r'public class (\w+)', cls).group(1)
    head = re.match(r'public class \w+([^{]*)\{', cls)
    ret = re.search(r'override fun decode\(buffer: JagByteBuf\)(: [\w<>.]+)', cls).group(1)
    body = ['%sbuffer.%s()%s' % (desk[i][1].group(1), call_name(desk[i][0], c, 'c2s'), desk[i][1].group(4))
            for i, (_, _, c) in zip(order, client)] + lines[n:]
    return ('public class Android%s%s{\n    override val prot: ClientProt = AndroidGameClientProt.%s\n\n'
            '    override fun decode(buffer: JagByteBuf)%s {\n%s\n    }\n}\n' % (name, head.group(1), prot, ret,
                                                                            '\n'.join(body))), ties


def imports(texts, drop):
    out = set()
    for t in texts:
        out.update(ln for ln in t.split('\n') if ln.startswith('import ') and not re.search(drop, ln))
    return sorted(out)


def zone(work, x, rows):
    """({prot: index}, {index: (size, fields)}) from the dispatcher's zone stubs and the zone function's cases."""
    disp = open(os.path.join(work, 're', 'decomp', '%08x.c' % x['dispatcher'])).read()
    cases = cparse.cases(disp)
    stubs = {}
    for op, body in cases.items():
        m = re.match(r'\s*(FUN_[0-9a-f]+)\(param_1,(0x[0-9a-f]+|\d+),\w+\);', body)
        if m:
            stubs[op] = (m.group(1), int(m.group(2), 0))
    if not stubs:
        return {}, {}
    fn = Counter(f for f, _ in stubs.values()).most_common(1)[0][0]
    names = {int(r[1]): r[2] for r in rows if r[0] == 's2c'}
    index = {names[op]: i for op, (f, i) in stubs.items() if f == fn and op in names}
    path = os.path.join(work, 'callees', 're', 'decomp', fn[4:] + '.c')
    text = re.sub(r'/\*.*?\*/', '', open(path).read(), flags=re.S)
    base, pos, obj = extinfo.buffer_exprs(text)
    lay = {}
    for i, body in cparse.cases(text).items():
        size, fl, shapes, _ = extinfo.read_block(body.split('joined_r')[0], base, pos, obj, fixed=True)
        lay[i] = (size, fl)
    return index, lay


def generate(rec, work, rs, hand=None):
    rows = match.read_tsv(os.path.join(rec, 'mapping.tsv'))
    x = json.load(open(os.path.join(work, 'extracted.json')))
    out = os.path.join(rec, 'module')
    os.makedirs(out, exist_ok=True)
    for side, enum, kind in (('s2c', 'AndroidGameServerProt', 'ServerProt'), ('c2s', 'AndroidGameClientProt', 'ClientProt')):
        body = []
        for r in (r for r in rows if r[0] == side):
            sz = {'-1': 'Prot.VAR_BYTE', '-2': 'Prot.VAR_SHORT'}.get(r[3], r[3])
            body.append('    %s(%s, %s),%s' % ('OP_%s' % r[1] if r[4] == 'dead' else r[2], r[1], sz,
                                               ' // dead' if r[4] == 'dead' else ''))
        open(os.path.join(out, enum + '.kt'), 'w').write(
            'package %s\n\nimport net.rsprot.protocol.Prot\nimport net.rsprot.protocol.%s\n\n'
            '/** Generated by tools/protmap/module.py from protmap/%s/mapping.tsv. */\npublic enum class %s(\n'
            '    override val opcode: Int,\n    override val size: Int,\n) : %s {\n%s\n}\n' % (
                PKG, kind, os.path.basename(rec), enum, kind, '\n'.join(body)))
    enc = desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/outgoing'), 'GameServerProt')
    dec = desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/incoming'), 'GameClientProt')
    gen, hand_rows, ties, texts = {'s2c': [], 'c2s': []}, [], 0, {'s2c': [], 'c2s': []}
    zindex, zlay = zone(work, x, rows)
    for r in rows:
        side, op, prot, size, how = r[0], int(r[1]), r[2], int(r[3]), r[4]
        if how == 'dead':
            continue
        if prot in zindex:
            continue  # a zone prot: its payload writer is in AndroidZoneProts
        cf = match.client_fields(x[side][str(op)])
        units = enc if side == 's2c' else dec
        if size < 0:
            hand_rows.append((side, op, prot, 'var-size'))
            continue
        if not match.complete(cf, size):
            hand_rows.append((side, op, prot, 'the client layout is not fully read (%s)' % extract.fmt(cf)))
            continue
        if prot not in units:
            hand_rows.append((side, op, prot, 'no desktop codec'))
            continue
        text, cls = units[prot]
        k, t = (gen_encoder if side == 's2c' else gen_decoder)(prot, text, cls, sorted(cf))
        if k is None:
            hand_rows.append((side, op, prot, t))
            continue
        gen[side].append(k)
        texts[side].append(text)
        ties += t
    for side, fname, extra in (('s2c', 'AndroidGeneratedEncoders.kt', 'import net.rsprot.protocol.ServerProt'),
                               ('c2s', 'AndroidGeneratedDecoders.kt', 'import net.rsprot.protocol.ClientProt')):
        imp = imports(texts[side], r'\.prot\.Game(Server|Client)Prot$')
        open(os.path.join(out, fname), 'w').write('package %s\n\n%s\n\n// Generated by tools/protmap/module.py from '
                                                  'protmap/%s: the desktop codecs in the client\'s field order and '
                                                  'transforms.\n\n%s' % (PKG, '\n'.join(sorted(set(imp + [extra]))),
                                                                         os.path.basename(rec), '\n'.join(gen[side])))
    zgen, zhand = zone_file(out, rec, rs, zindex, zlay)
    hand_rows += zhand
    with open(os.path.join(out, 'HAND.md'), 'w') as f:
        f.write('# Not generated (%d): each hand-written, with its reason\n\n' % len(hand_rows))
        f.write('Extended-info block bodies (extinfo.tsv; check-module checks a writer against it) and the prots '
                'below.\n\n')
        f.write(''.join('- %s %d %s: %s\n' % h for h in hand_rows))
    counts = {'encoders': len(gen['s2c']), 'decoders': len(gen['c2s']), 'zone': zgen, 'hand': len(hand_rows),
              'ties': ties}
    if hand:
        counts['compare'] = compare(rec, out, rs, hand, zindex)
    json.dump(counts, open(os.path.join(out, 'counts.json'), 'w'), indent=1, sort_keys=True)
    return counts


def zone_file(out, rec, rs, zindex, zlay):
    enc = desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/outgoing'), 'GameServerProt')
    funs, hand, texts = [], [], []
    for prot, i in sorted(zindex.items(), key=lambda p: p[1]):
        size, fl = zlay.get(i, ('var', []))
        if prot not in enc:
            hand.append(('s2c', i, prot, 'zone index %d: no desktop encoder' % i))
            continue
        if size == 'var' or not match.complete(fl, size):
            hand.append(('s2c', i, prot, 'zone index %d: the client layout is not fully read (%s)' % (i, extract.fmt(fl))))
            continue
        text, cls = enc[prot]
        k, t = gen_encoder(prot, text, cls, sorted(fl))
        if k is None:
            hand.append(('s2c', i, prot, 'zone index %d: %s' % (i, t)))
            continue
        msg = re.search(r'ZoneProtEncoder<(\w+)>|MessageEncoder<(\w+)>', cls)
        body = re.search(r'override fun encode\([^)]*\) \{\n(.*?)\n    \}\n', k, re.S).group(1)
        funs.append('    /** %s, zone index %d. */\n    public fun write%s(buffer: JagByteBuf, message: %s) {\n%s\n    }\n'
                    % (prot, i, prot.title().replace('_', ''), msg.group(1) or msg.group(2),
                       body.replace('\n        ', '\n        ').replace('        ', '        ', 1)))
        texts.append(text)
    consts = '\n'.join('    public const val %s: Int = %d' % (p, i) for p, i in sorted(zindex.items(), key=lambda p: p[1]))
    imp = imports(texts, r'\.prot\.GameServerProt$|codec\.')
    open(os.path.join(out, 'AndroidZoneProts.kt'), 'w').write(
        'package %s\n\nimport net.rsprot.buffer.JagByteBuf\n%s\n\n/** Zone prots of protmap/%s: the index the dispatcher '
        'passes the zone function (also the sub-opcode in UPDATE_ZONE_PARTIAL_ENCLOSED) and each payload in the zone '
        'function\'s order and transforms. */\npublic object AndroidZoneProts {\n%s\n\n%s}\n' % (
            PKG, '\n'.join(i for i in imp if 'JagByteBuf' not in i), os.path.basename(rec), consts, '\n'.join(funs)))
    return len(funs), hand


_PROPS = {}


def props(root, side, prot, older=False):
    """The message properties a codec writes (encoder: `message.x`) or reads into (decoder: `val x =`), in order."""
    key = (root, side)
    if key not in _PROPS:
        enum = 'AndroidGameServerProt' if side == 's2c' else 'AndroidGameClientProt'
        found = {}
        for f in glob.glob(os.path.join(root, '**', '*.kt'), recursive=True):
            for p, u in rsprot.units(open(f).read(), enum):
                pat = r'buffer\.p\w+\(message\.(\w+)' if side == 's2c' else r'val (\w+)(?:: \w+)? = buffer\.g\w+\('
                found.setdefault(p, re.findall(pat, u))
        _PROPS[key] = found
    got = _PROPS[key].get(prot)
    if got is None and older:
        base = re.sub(r'_V\d+$', '', prot)
        got = next((v for k, v in _PROPS[key].items() if re.sub(r'_V\d+$', '', k) == base), None)
    return got or []


def compare(rec, out, rs, hand, zindex):
    """compare.md: the generated codecs against the hand-written module's; returns the counts."""
    rs.android = hand
    hp = rs.android_prots()
    hc = rs.android_codecs()
    rs.android = out
    gp = rs.android_prots()
    gc = rs.android_codecs()
    lines, c = [], Counter()
    for side, h, g in zip(('s2c', 'c2s'), hp, gp):
        desk = rs.s2c if side == 's2c' else rs.c2s
        hmap = {o: match.successor(n, sz, desk) or n for n, o, sz in h}
        for n, o, sz in g:
            if hmap.get(o) not in (None, n) and not n.startswith('OP_'):
                lines.append('- %s %d: generated %s, hand-written %s' % (side, o, n, hmap.get(o)))
                c['prot differs'] += 1
        for n, o, sz in g:
            gk, hk = gc.get((side, n)), None
            for hn, ho, _ in h:
                if ho == o:
                    hk = hc.get((side, hn))
            if not gk:
                continue
            if hk is None:
                c['generated only'] += 1
                lines.append('- %s %d %s: generated (%s); the hand-written module has no codec' % (side, o, n, ' '.join(gk)))
            elif hk == gk and props(out, side, n) and props(hand, side, n, True) and \
                    props(out, side, n) != props(hand, side, n, True):
                c['fields assigned differently'] += 1
                lines.append('- %s %d %s: same transforms, fields in another order: generated %s, hand-written %s' % (
                    side, o, n, ' '.join(props(out, side, n)), ' '.join(props(hand, side, n, True))))
            elif hk == gk:
                c['same'] += 1
            else:
                c['transforms differ'] += 1
                lines.append('- %s %d %s: generated %s, hand-written %s' % (side, o, n, ' '.join(gk), ' '.join(hk)))
    with open(os.path.join(out, 'compare.md'), 'w') as f:
        f.write('# The generated module against %s\n\n%s\n\n%s\n' % (
            hand.replace(os.path.expanduser('~'), '~'), ', '.join('%s %d' % kv for kv in sorted(c.items())),
            '\n'.join(lines)))
    return dict(c)
