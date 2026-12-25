"""module: the RSProt Android module of a build, generated from its tables, and its comparison with a hand-written one.

  protmap.py module <build> [<hand-written module dir>]

Writes protmap/<build>/module/ (package net.rsprot.protocol.android.generated):
  AndroidGameServerProt.kt, AndroidGameClientProt.kt   every opcode of mapping.tsv (a dead one as OP_<n>)
  AndroidGeneratedEncoders.kt                         an encoder per server prot whose client layout is complete and
                                                      whose desktop encoder the generator reads (straight-line, no
                                                      payload, or each when branch writing the whole layout): the desktop's writes in
                                                      the client's field order with the client's transforms
  AndroidGeneratedDecoders.kt                         the same for client prots, from the desktop decoders' reads
  AndroidZoneProts.kt                                 the zone index table (the literal each zone prot's dispatcher
                                                      case passes the zone function) and each zone payload's writer
  HAND.md                                             every prot not generated, with its reason
Fields of one width take their identity from roles.tsv, never from an order; without one the codec is a tie hand row.
With a hand-written module, compare.md: each codec both have,
the same or each difference with its kind. Extended-info bodies and var-size payloads are hand-written (extinfo.tsv
is their reference, check-module their check).
"""
import glob
import tempfile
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
WRITE = re.compile(r'^\s*buffer\.(p(?:1|2|3|4)(?:Alt[123])?|pCombinedId(?:Alt[123])?|pboolean)\((.*)\)\s*$')
READ = re.compile(r'^(\s*val (\w+)(?:: \w+)? = )buffer\.(g(?:1|2|3|4)s?(?:Alt[123])?|gCombinedId(?:Alt[123])?|gboolean)'
                  r'\(\)(.*)$')
# the lines of a branching codec around its write groups: each branch writes the client's whole layout
STRUCT = re.compile(r'^\s*(when \(.*\) \{|is [\w.]+ -> \{|else -> \{|\}|\S.* -> \{)$')


def wire(t):
    """p2Alt1 / g2sAlt1 / gCombinedIdAlt1 / pboolean -> (width, alt suffix)."""
    if t in ('pboolean', 'gboolean'):
        return 1, ''
    m = re.match(r'[pg](?:(\d)s?|CombinedId)(Alt\d)?$', t)
    return (int(m.group(1)) if m.group(1) else 4), (m.group(2) or '')


def call_name(desktop, client, side):
    """The desktop call renamed to the client's transform (pCombinedId keeps its name, a signed read its sign, a
    boolean its name when the client's byte is plain, else the byte call: see boolean_call)."""
    w, alt = wire(client)
    letter = 'p' if side == 's2c' else 'g'
    if 'CombinedId' in desktop:
        return '%sCombinedId%s' % (letter, alt)
    if 'boolean' in desktop:
        return desktop if not alt else '%s1%s' % (letter, alt)
    return '%s%d%s%s' % (letter, w, 's' if re.match(r'g\ds', desktop) else '', alt)


def write_call(desktop, arg, client):
    """One generated write: a boolean on a transformed byte is written as 1 or 0."""
    name = call_name(desktop, client, 's2c')
    if desktop == 'pboolean' and name != desktop:
        arg = 'if (%s) 1 else 0' % arg
    return 'buffer.%s(%s)' % (name, arg)


def read_call(desktop, client):
    name = call_name(desktop, client, 'c2s')
    return 'buffer.%s()%s' % (name, ' != 0' if desktop == 'gboolean' and name != desktop else '')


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


def assign(desk, client, roles=None):
    """([desktop index per client field], None) or (None, why). A client field's desktop field is the one of its
    width; fields sharing a width take their identity from roles.tsv (a verified module's codec by wire position),
    never from an order: without a role such a codec is left to a person (why names the tied fields)."""
    if roles:
        keys = [key(d[1]) for d in desk]
        order = [keys.index(r) if r in keys else None for r in roles]
        if None not in order and sorted(order) == list(range(len(desk))) and len(roles) == len(client) and \
                all(wire(desk[i][0])[0] == w for i, (_, w, _) in zip(order, client)):
            return order, None
    if sorted(wire(t)[0] for t, _ in desk) != sorted(w for _, w, _ in client):
        return None, None
    tied = sorted({w for _, w, _ in client if sum(1 for _, w2, _ in client if w2 == w) > 1 and
                   len({key(d[1]) for d in desk if wire(d[0])[0] == w}) > 1})
    if tied:
        return None, 'fields of one width (%s) and no verified role in roles.tsv' % '; '.join(
            '%d bytes: %s' % (w, ', '.join(key(d[1]) for d in desk if wire(d[0])[0] == w)) for w in tied)
    return [next(i for i, (t, _) in enumerate(desk) if wire(t)[0] == w) for _, w, _ in client], None


def key(expr):
    """A desktop or module expression's message property: `message.coordGrid.packed` -> coordGrid, a val's name."""
    if hasattr(expr, 'group'):
        return expr.group(2)
    m = re.search(r'message\.(\w+)', expr)
    return m.group(1) if m else expr.strip()


def gen_encoder(prot, text, cls, client, roles=None):
    """(kotlin class, ties) or (None, reason). A codec with no payload (NoOpMessageEncoder) for a client that reads
    none; a straight-line encoder; a branching one (when) whose every branch writes the client's whole layout, each
    branch's writes reordered alike."""
    name = re.match(r'public class (\w+)', cls).group(1)
    head = re.match(r'public class \w+([^{]*)\{', cls)
    if 'NoOpMessageEncoder<' in head.group(1):
        if client:
            return None, 'the desktop encoder writes nothing, the client reads %s' % extract.fmt(client)
        return ('public class Android%s%s{\n    override val prot: ServerProt = AndroidGameServerProt.%s\n}\n' % (
            name, head.group(1), prot)), None
    lines = body_of(cls, 'encode')
    if lines is None and re.search(r'override fun encode\([^)]*\) \{\s*\}', cls, re.S):
        lines = []  # an empty body: no payload
    if lines is None:
        return None, 'the desktop encoder has no encode body the generator reads'
    bad = [ln for ln in lines if ln.strip() and not WRITE.match(ln) and not STRUCT.match(ln) and
           not re.match(r'\s*(val \w+ = .*|//.*)$', ln)]
    if bad:
        return None, 'the desktop encoder reads or writes other than byte calls (%s)' % bad[0].strip()[:60]
    groups, cur = [], None  # write groups: runs of writes, vals and comments between structural lines
    for i, ln in enumerate(lines):
        if STRUCT.match(ln) or not ln.strip():
            cur = None
            continue
        if cur is None:
            cur = []
            groups.append(cur)
        cur.append(i)
    body, done = list(lines), set()
    for g in groups:
        desk = [(m.group(1), m.group(2)) for m in (WRITE.match(lines[i]) for i in g) if m]
        if not desk:
            continue
        order, tie = assign(desk, client, roles)
        if order is None:
            return None, 'tie: ' + tie if tie else 'the desktop writes %s, the client reads %s' % (
                ' '.join(t for t, _ in desk), extract.fmt(client))
        ind = re.match(r'\s*', lines[next(i for i in g if WRITE.match(lines[i]))]).group(0)
        new = [lines[i] for i in g if not WRITE.match(lines[i])] + [
            ind + write_call(desk[k][0], desk[k][1], n) for k, (_, _, n) in zip(order, client)]
        for i, t in zip(g, new):
            body[i] = t
        done.add(id(g))
    if not done and client:
        return None, 'the desktop encoder writes nothing, the client reads %s' % extract.fmt(client)
    sig = re.search(r'override fun encode\(([^)]*)\)', cls, re.S).group(1)
    return ('public class Android%s%s{\n    override val prot: ServerProt = AndroidGameServerProt.%s\n\n'
            '    override fun encode(%s) {\n%s\n    }\n}\n' % (name, head.group(1), prot, sig,
                                                       '\n'.join(ln for ln in body if ln.strip()))), None


def gen_decoder(prot, text, cls, client, roles=None):
    """(kotlin class, ties) or (None, reason). A decoder with no payload (`decode(...): X = X`) for a client that
    writes none; else the desktop's leading reads in the client's order and transforms."""
    name = re.match(r'public class (\w+)', cls).group(1)
    head = re.match(r'public class \w+([^{]*)\{', cls)
    noop = re.search(r'override fun decode\(buffer: JagByteBuf\): ([\w<>.]+) = (\w[\w.()]*)\n', cls)
    if noop:
        if client:
            return None, 'the desktop decoder reads nothing, the client writes %s' % extract.fmt(client)
        return ('public class Android%s%s{\n    override val prot: ClientProt = AndroidGameClientProt.%s\n\n'
                '    override fun decode(buffer: JagByteBuf): %s = %s\n}\n' % (name, head.group(1), prot,
                                                                            noop.group(1), noop.group(2))), None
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
    order, tie = assign(desk, client, roles)
    if order is None:
        return None, 'tie: ' + tie if tie else 'the desktop reads %s, the client writes %s' % (
            ' '.join(t for t, _ in desk), extract.fmt(client))
    ret = re.search(r'override fun decode\(buffer: JagByteBuf\)(: [\w<>.]+)', cls).group(1)
    body = ['%s%s%s' % (desk[i][1].group(1), read_call(desk[i][0], c), desk[i][1].group(4))
            for i, (_, _, c) in zip(order, client)] + lines[n:]
    return ('public class Android%s%s{\n    override val prot: ClientProt = AndroidGameClientProt.%s\n\n'
            '    override fun decode(buffer: JagByteBuf)%s {\n%s\n    }\n}\n' % (name, head.group(1), prot, ret,
                                                                            '\n'.join(body))), None


def role_sources(rec):
    return {(r[0], r[1]): r[3] if len(r) > 3 else '' for r in match.read_tsv(os.path.join(rec, 'roles.tsv'))}


def read_roles(rec):
    """{(side, prot): [property per client field, in wire order]} of roles.tsv (seeded by `module --roles`)."""
    out = {}
    for r in match.read_tsv(os.path.join(rec, 'roles.tsv')):
        out[(r[0], r[1])] = r[2].split()
    return out


def seed_roles(rec, rs, hand, prev=None, work=None):
    """roles.tsv: the previous build's rows (one revision, one server), then for every codec of the verified
    hand-written module whose transforms are the client's, the properties it writes in wire order."""
    mapping = {(r[0], r[2]): r for r in match.read_tsv(os.path.join(rec, 'mapping.tsv'))}
    pmap = {(r[0], r[2]): r for r in match.read_tsv(os.path.join(rec, '..', prev, 'mapping.tsv'))} if prev else {}
    rows = {}
    for r in (match.read_tsv(os.path.join(rec, '..', prev, 'roles.tsv')) if prev else []):
        a, b = mapping.get((r[0], r[1])), pmap.get((r[0], r[1]))
        if a and b and a[5] and a[5] == b[5]:  # the prot's wire shape unchanged: the roles carry by wire position
            rows[(r[0], r[1])] = r[:3] + [r[3] if r[3].startswith('carried') else 'carried from %s (%s)' % (prev, r[3])]
    rs.android = hand
    hc = rs.android_codecs()
    desks = {'s2c': desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/outgoing'), 'GameServerProt'),
             'c2s': desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/incoming'), 'GameClientProt')}
    for (side, prot), lay in sorted(hc.items()):
        r = mapping.get((side, prot))
        p = props(hand, side, prot, True, desks[side])
        if not r or not p or None in lay or len(p) != len(lay) or ' '.join(f.split(':')[1] for f in r[5].split()) != ' '.join(lay):
            continue
        rows.setdefault((side, prot), [side, prot, ' '.join(p), 'the verified module %s at the same wire position (its transforms equal the client\'s)' % hand.replace(os.path.expanduser('~'), '~')])
    if work:  # the zone payloads: the module's zone writers (`write...(buffer, message: MapAnim)`) by message class
        x = json.load(open(os.path.join(work, 'extracted.json')))
        index, zlay = zone(work, x, match.read_tsv(os.path.join(rec, 'mapping.tsv')))
        zone_by_widths(index, zlay, rs, rec)
        cls = {}
        for p_, (_, c) in desks['s2c'].items():
            m = re.search(r'ZoneProtEncoder<(\w+)>', c)
            if m:
                cls[m.group(1)] = p_
        for f in sorted(glob.glob(os.path.join(hand, '**', '*.kt'), recursive=True)):
            for m in re.finditer(r'fun write\w+\(buffer: JagByteBuf, message: (\w+)\) \{\n(.*?)\n    \}\n',
                                 open(f).read(), re.S):
                prot = cls.get(m.group(1))
                if prot not in index:
                    continue
                lay = [rsprot.norm(c) for c in rsprot.CALL.findall(m.group(2))]
                p = [key(e) for e in re.findall(r'buffer\.p\w+\((.*)\)\s*$', m.group(2), re.M)]
                client = [t for _, _, t in sorted(zlay.get(index[prot], (0, []))[1])]
                if p and None not in lay and lay == client and len(p) == len(lay):
                    rows.setdefault(('s2c', prot), ['s2c', prot, ' '.join(p), 'the verified module %s, its zone '
                                    'writer at the same wire position (its transforms equal the zone function\'s)' %
                                    hand.replace(os.path.expanduser('~'), '~')])
    with open(os.path.join(rec, 'roles.tsv'), 'w') as f:
        f.write('# side\tprot\tmessage property per client field (wire order)\tsource\n')
        f.write(''.join('\t'.join(v) + '\n' for _, v in sorted(rows.items())))
    return len(rows)


def imports(texts, drop):
    out = set()
    for t in texts:
        out.update(ln for ln in t.split('\n') if ln.startswith('import ') and not re.search(drop, ln))
    return sorted(out)


def zone(work, x, rows):
    """({prot: index}, {index: (size, fields)}) from the dispatcher's zone stubs and the zone function's cases."""
    fn, stubs, lay = extinfo.zone_layouts(work, x['dispatcher'])
    names = {int(r[1]): r[2] for r in rows if r[0] == 's2c' and r[4] != 'open'}
    index = {names[op]: i for op, i in stubs.items() if op in names}
    return index, lay


def zone_by_widths(index, lay, rs, rec=None):
    """The zone indices no dispatcher case names (prots sent only inside UPDATE_ZONE_PARTIAL_ENCLOSED): the one
    desktop zone prot left of the same size and field widths."""
    enc = desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/outgoing'), 'GameServerProt')
    zone = {p: [t for t, _ in (WRITE.match(ln).groups() for ln in (body_of(c, 'encode') or []) if WRITE.match(ln))]
            for p, (_, c) in enc.items() if 'ZoneProtEncoder' in c}
    free = {p: l for p, l in zone.items() if p not in index}
    how = {}
    for i, (size, fl) in sorted(lay.items()):
        if i in index.values() or size == 'var' or not match.complete(fl, size):
            continue
        widths = sorted(w for _, w, _ in fl)
        c = [p for p, l in free.items() if sorted(wire(t)[0] for t in l) == widths and sum(wire(t)[0] for t in l) == size]
        if len(c) == 1:
            index[c[0]] = i
            how[c[0]] = 'size and widths'
            del free[c[0]]
    size = {p: sum(wire(t)[0] for t in l) if all(l) else None for p, l in free.items()}
    for i, (sz, fl) in sorted(lay.items()):  # the one free index of its size and the one free prot of that size
        if i in index.values() or sz == 'var':
            continue
        c = [p for p in free if size[p] == sz]
        if len(c) == 1 and sum(1 for j, (s2, _) in lay.items() if s2 == sz and j not in index.values()) == 1:
            index[c[0]] = i
            how[c[0]] = 'size'
            del free[c[0]]
    for r in match.read_tsv(os.path.join(rec, 'hand.tsv')) if rec else []:  # a person's zone row, with its reason
        if r[0] == 'zone' and r[2] in free and int(r[1]) not in index.values():
            index[r[2]] = int(r[1])
            how[r[2]] = 'by hand: ' + r[3]
            del free[r[2]]
    return how


def generate(rec, work, rs, hand=None, out=None, withhold=False):
    """The module into out (default protmap/<build>/module); withhold: without roles.tsv, as a build with no
    verified module would be (how many ties stay open), no comparison."""
    rows = match.read_tsv(os.path.join(rec, 'mapping.tsv'))
    x = json.load(open(os.path.join(work, 'extracted.json')))
    out = out or os.path.join(rec, 'module')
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
    gen, hand_rows, texts = {'s2c': [], 'c2s': []}, [], {'s2c': [], 'c2s': []}
    roles, sources = ({}, {}) if withhold else (read_roles(rec), role_sources(rec))
    settled = []
    zindex, zlay = zone(work, x, rows)
    zhow = zone_by_widths(zindex, zlay, rs, rec)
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
        k, t = (gen_encoder if side == 's2c' else gen_decoder)(prot, text, cls, sorted(cf), roles.get((side, prot)))
        if k is None:
            hand_rows.append((side, op, prot, t))
            continue
        gen[side].append(k)
        texts[side].append(text)
        if len({w for _, w, _ in cf}) < len(cf):
            settled.append((side, op, prot, ' '.join(roles.get((side, prot), [])), sources.get((side, prot), ''),
                            ' '.join(order_guess(cls, side, sorted(cf)))))
    for side, fname, extra in (('s2c', 'AndroidGeneratedEncoders.kt', 'import net.rsprot.protocol.ServerProt'),
                               ('c2s', 'AndroidGeneratedDecoders.kt', 'import net.rsprot.protocol.ClientProt')):
        imp = imports(texts[side], r'\.prot\.Game(Server|Client)Prot$')
        imp += ['import net.rsprot.protocol.util.%s' % f for f in set(re.findall(r'buffer\.([gp]CombinedId\w*)\(',
                                                                                   '\n'.join(gen[side])))]
        open(os.path.join(out, fname), 'w').write('package %s\n\n%s\n\n// Generated by tools/protmap/module.py from '
                                                  'protmap/%s: the desktop codecs in the client\'s field order and '
                                                  'transforms.\n\n%s' % (PKG, '\n'.join(sorted(set(imp + [extra]))),
                                                                         os.path.basename(rec), '\n'.join(gen[side])))
    zgen, zhand = zone_file(out, rec, rs, zindex, zlay, roles)
    hand_rows += zhand
    hand_rows += [('s2c', i, '(zone)', 'zone index %d: no prot identified (no dispatcher case names it; size %s, '
                   '%s: no single desktop zone prot of that size and widths)' % (i, s, extract.fmt(f) or 'no fields read'))
                  for i, (s, f) in sorted(zlay.items()) if i not in zindex.values()]
    zline = ', '.join('%s %d (%s)' % (p, i, zhow.get(p, 'dispatcher case')) for p, i in sorted(zindex.items(), key=lambda p: p[1]))
    with open(os.path.join(out, 'HAND.md'), 'w') as f:
        f.write('Zone index table (%d of %d indices): %s\n\n' % (len(zindex), len(zlay), zline))
        f.write('# Not generated (%d): each hand-written, with its reason\n\n' % len(hand_rows))
        f.write('Extended-info block bodies (extinfo.tsv; check-module checks a writer against it) and the prots '
                'below.\n\n')
        f.write(''.join('- %s %d %s: %s\n' % h for h in hand_rows))
        f.write('\n# Fields of one width, each identified by roles.tsv (%d codecs)\n\nThe property of each client '
                'field in wire order and where it comes from: the previous build\'s verified module at the same wire '
                'position (its transforms equal the client\'s), carried within a revision.\n\n' % len(settled) +
                ''.join('- %s %d %s: %s (%s)\n' % t[:5] for t in settled))
    tied = [h for h in hand_rows if h[3].startswith('tie')]
    counts = {'encoders': len(gen['s2c']), 'decoders': len(gen['c2s']), 'zone': zgen, 'hand': len(hand_rows),
              'ties (hand rows)': len(tied), 'same-width codecs settled by roles.tsv': len(settled)}
    if hand and not withhold:
        counts['compare'] = compare(rec, out, rs, hand, zindex, settled, tied)
    if withhold:
        return counts
    counts['ties with roles.tsv withheld'] = generate(rec, work, rs, out=tempfile.mkdtemp(), withhold=True)[
        'ties (hand rows)']
    json.dump(counts, open(os.path.join(out, 'counts.json'), 'w'), indent=1, sort_keys=True)
    return counts


def record_compile(rec, report):
    """counts.json's compile line and module/compile.txt (the compiler's errors)."""
    out = os.path.join(rec, 'module')
    counts = json.load(open(os.path.join(out, 'counts.json')))
    counts['compile'] = report[0].split(' (')[0].split(': ')[1]
    json.dump(counts, open(os.path.join(out, 'counts.json'), 'w'), indent=1, sort_keys=True)
    open(os.path.join(out, 'compile.txt'), 'w').write('\n'.join(report) + '\n')


def zone_file(out, rec, rs, zindex, zlay, roles=None):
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
        k, t = gen_encoder(prot, text, cls, sorted(fl), (roles or {}).get(('s2c', prot)))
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


def args(text):
    """The top-level arguments of a call's argument text."""
    out, depth, cur = [], 0, ''
    for ch in text:
        depth += {'(': 1, ')': -1}.get(ch, 0)
        if ch == ',' and depth == 0:
            out.append(cur.strip())
            cur = ''
        else:
            cur += ch
    return [a for a in out + [cur.strip()] if a]


def desk_props(cls, side):
    """A desktop codec's properties in its own wire order."""
    if side == 's2c':
        return [key(e) for e in re.findall(r'buffer\.p\w+\((.*)\)\s*$', cls, re.M)]
    return re.findall(r'val (\w+)(?:: \w+)? = (?:buffer|b)\.g\w+\(', cls)


def spec_props(spec, hand_text, cls):
    """A spec row's ("x:p2a1 ctrl:p1 ...") fields as the desktop decoder's properties: the hand-written module builds
    the message from the spec names (`Msg(f.getValue("id"), ...)`), the desktop decoder from its vals, argument by
    argument."""
    msg = re.search(r'MessageDecoder<(\w+)>', cls)
    ret = re.search(r'return (\w+)\(((?:[^()]|\([^()]*\))*)\)', cls)
    if not msg or not ret:
        return []
    dargs = [re.match(r'(\w+)', a).group(1) if re.match(r'\w+', a) else None for a in args(ret.group(2))]
    for m in re.finditer(r'\b%s\(' % msg.group(1), hand_text):
        depth, i = 1, m.end()
        while depth and i < len(hand_text):
            depth += {'(': 1, ')': -1}.get(hand_text[i], 0)
            i += 1
        hargs = [re.search(r'getValue\("(\w+)"\)', a) for a in args(hand_text[m.end():i - 1])]
        if any(hargs) and len(hargs) == len(dargs):
            name = {h.group(1): d for h, d in zip(hargs, dargs) if h}
            return [name.get(f.split(':')[0]) for f in spec.split()]
    return []


def bound_props(unit, cls):
    """A bound(...) row's reads (`val sel = b.g4Alt3()`) as the desktop decoder's properties: the row builds the
    message from its vals (`OpPlayerTV2(index, ctrl, CombinedId(sel), ...)`), the desktop decoder from its own, argument
    by argument."""
    vals = re.findall(r'val (\w+)(?:: \w+)? = b\.g\w+\(', unit)
    ret = re.search(r'return (\w+)\(((?:[^()]|\([^()]*\))*)\)', cls)
    calls = re.findall(r'(\w+)\(((?:[^()]|\([^()]*\))*)\)\s*\n\s*\}', unit)
    if not vals or not ret or not calls or calls[-1][0] != ret.group(1):
        return []
    dargs = [re.match(r'(\w+)', a).group(1) if re.match(r'\w+', a) else None for a in args(ret.group(2))]
    hargs = args(calls[-1][1])
    if len(hargs) != len(dargs):
        return []
    name = {}
    for h, d in zip(hargs, dargs):
        for v in vals:
            if re.search(r'\b%s\b' % v, h):
                name[v] = d
    out = [name.get(v) for v in vals]
    return out if None not in out else []


def props(root, side, prot, older=False, desk=None):
    """The message properties a codec writes (encoder: `message.x`) or reads into (decoder: `val x =`), in order:
    a delegating codec's are the desktop codec's, a spec row's ("id:p3 x:p2a1 ...") the desktop decoder's
    properties its names stand for (desk: {prot: (file text, class text)} of the desktop codecs)."""
    k = (root, side)
    if k not in _PROPS:
        enum = 'AndroidGameServerProt' if side == 's2c' else 'AndroidGameClientProt'
        found = {}
        texts = [open(f).read() for f in sorted(glob.glob(os.path.join(root, '**', '*.kt'), recursive=True))]
        alltext = '\n'.join(texts)
        for t in texts:
            for p in re.findall(r'AndroidDelegating(?:En|De)coder\(\s*(?:%s|P)\.([A-Z][A-Z0-9_]*)' % enum, t):
                if desk and p in desk and desk_props(desk[p][1], side):
                    found.setdefault(p, desk_props(desk[p][1], side))
            for ref in (enum, 'P'):
                for p, u in rsprot.units(t, ref):
                    spec = rsprot.SPECSTR.search(u)
                    if re.search(r'AndroidDelegating(?:En|De)coder\(', u) and desk and p in desk:
                        v = desk_props(desk[p][1], side)
                    elif spec and desk and p in desk:
                        v = spec_props(spec.group(1).strip(), alltext, desk[p][1])
                    elif u.lstrip().startswith('bound(') and desk and p in desk:
                        v = bound_props(u, desk[p][1])
                    else:
                        v = desk_props(u, side)
                    if v and None not in v:
                        found.setdefault(p, v)
        _PROPS[k] = found
    got = _PROPS[k].get(prot)
    if got is None and older:
        base = re.sub(r'_V\d+$', '', prot)
        got = next((v for n, v in _PROPS[k].items() if re.sub(r'_V\d+$', '', n) == base), None)
    return got or []


def order_guess(cls, side, client):
    """The properties the client's fields would get in the desktop codec's order (the first unused field of each
    width): what an order fallback would generate, kept only to show where it differs from the evidence."""
    rx = WRITE if side == 's2c' else READ
    desk = [(m.group(1), key(m.group(2))) if side == 's2c' else (m.group(3), m.group(2))
            for m in (rx.match(ln) for ln in (body_of(cls, 'encode' if side == 's2c' else 'decode') or [])) if m]
    used, out = set(), []
    for _, w, _ in client:
        i = next((i for i, (t, _) in enumerate(desk) if i not in used and wire(t)[0] == w), None)
        if i is None:
            return []
        used.add(i)
        out.append(desk[i][1])
    return out


def compare(rec, out, rs, hand, zindex, settled=(), tied=()):
    """compare.md: the generated codecs against the hand-written module's; returns the counts."""
    rs.android = hand
    hp = rs.android_prots()
    hc = rs.android_codecs()
    rs.android = out
    gp = rs.android_prots()
    gc = rs.android_codecs()
    lines, c, fields, refrows = [], Counter(), Counter(), []
    mapping = {(r[0], r[2]): r for r in match.read_tsv(os.path.join(rec, 'mapping.tsv'))}
    src = role_sources(rec)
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
            # each field: decided from the client's own code (its width is unique in the client's layout, so order,
            # width and transform are the .so's), or taken from the reference (one of several fields of its width:
            # its property is the roles.tsv row's)
            r = mapping.get((side, n))
            ws = [int(f.split(':')[1][1]) for f in r[5].split()] if r and r[5] else [int(t[1]) for t in gk]
            ref = [ws.count(w) > 1 for w in ws] if len(ws) == len(gk) else [False] * len(gk)
            if any(ref):
                fields['taken from the reference (roles.tsv)'] += sum(ref)
                refrows.append('- %s %d %s: %s from roles.tsv (%s)' % (
                    side, o, n, ' '.join(p for p, x in zip(props(out, side, n) or ['?'] * len(ref), ref) if x),
                    src.get((side, n)) or 'no roles.tsv row'))
            if hk is None:
                c['generated only'] += 1
                fields['decided from the client, no hand-written codec'] += ref.count(False)
                lines.append('- %s %d %s: generated (%s); the hand-written module has no codec' % (side, o, n, ' '.join(gk)))
                continue
            gp_, hp_ = props(out, side, n), props(hand, side, n, True)
            diff = []
            for i, x in enumerate(ref):
                if x:
                    continue
                same = i < len(hk) and gk[i] == hk[i] and (not gp_ or not hp_ or len(gp_) != len(hp_) or gp_[i] == hp_[i])
                fields['decided from the client, %s' % ('equal' if same else 'different')] += 1
                if not same:
                    diff.append('field %d: generated %s %s, hand-written %s %s' % (
                        i, gp_[i] if i < len(gp_) else '?', gk[i], hp_[i] if i < len(hp_) else '?',
                        hk[i] if i < len(hk) else '-'))
            if len(gk) != len(hk) or diff:
                c['differs'] += 1
                lines.append('- %s %d %s: generated %s, hand-written %s (%s)' % (
                    side, o, n, ' '.join(gk), ' '.join(hk), '; '.join(diff) or 'another field count'))
            elif all(ref):
                c['all fields from the reference'] += 1
            else:
                c['same over the fields decided from the client'] += 1
    ev = []
    for side, op, prot, got, src, guess in settled:
        hp_ = props(hand, side, prot, True)
        if guess != got:
            ev.append('- %s %d %s: the desktop order would give %s; the evidence gives %s (%s); the hand-written module '
                      '%s' % (side, op, prot, guess, got, src, 'agrees with the evidence' if ' '.join(hp_) == got else
                              'has %s' % (' '.join(hp_) or 'no codec')))
    with open(os.path.join(out, 'compare.md'), 'w') as f:
        f.write('# The generated module against %s\n\nEach compared codec\'s fields are split: decided from the '
                'client\'s own code (a field whose width is unique in the client\'s layout: order, width and transform '
                'read from the .so) or taken from the reference (one of several fields of a width: its property is '
                'roles.tsv\'s, from the verified module, so equal by construction). Equality is reported over the '
                'first only.\n\nCodecs: %s\n\nFields: %s\n\n%s\n' % (
                    hand.replace(os.path.expanduser('~'), '~'), ', '.join('%s %d' % kv for kv in sorted(c.items())),
                    ', '.join('%s %d' % kv for kv in sorted(fields.items())), '\n'.join(lines)))
        f.write('\n## Fields taken from the reference (%d codecs): the roles.tsv row each came from\n\n%s\n' % (
            len(refrows), '\n'.join(refrows)))
        f.write('\n## Fields of one width: where the desktop order and the evidence disagree (%d)\n\n%s\n' % (
            len(ev), '\n'.join(ev)))
        f.write('\n## Ties left to a person (%d): no verified module codec at the same wire position, the client\'s '
                'destinations not read\n\n%s\n' % (len(tied), '\n'.join('- %s %d %s: %s' % t for t in tied)))
    return {'codecs': dict(c), 'fields': dict(fields)}
