"""module: the RSProt Android module of a build, generated from its tables, and its comparison with a hand-written one.

  protmap.py module <build> [<hand-written module dir>]

Writes protmap/<build>/module/ (package net.rsprot.protocol.android.generated):
  AndroidGameServerProt.kt, AndroidGameClientProt.kt   every opcode of mapping.tsv (a dead one as OP_<n>)
  AndroidGeneratedEncoders.kt                         an encoder per server prot whose client sequence is read
                                                      (validate.client_paths: fixed fields, strings, smarts, huffman
                                                      texts, a counted loop, each path of a branch) and whose desktop
                                                      encoder the generator reads: the desktop class with its writes in
                                                      the client's order and transforms (rewrite)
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
import validate

PKG = 'net.rsprot.protocol.android.generated'
WRITE = re.compile(r'^\s*buffer\.(p(?:1|2|3|4|8)(?:Alt[123])?|pCombinedId(?:Alt[123])?|pboolean)\((.*)\)\s*$')
READ = re.compile(r'^(\s*val (\w+)(?:: \w+)? = )buffer\.(g(?:1|2|3|4|8)s?(?:Alt[123])?|gCombinedId(?:Alt[123])?|gboolean)'
                  r'\(\)(.*)$')
# the same with the variable-length calls: a string, a smart, a huffman text (rsprot.huffman writes it as a buffer call)
ANYWRITE = re.compile(r'^\s*buffer\.(p(?:[12348]|CombinedId)(?:Alt[123])?|pboolean|pjstr2?|pSmart\w*|pHuffman)\((.*)\)\s*$')
ANYREAD = re.compile(r'^\s*val (\w+)(?:: \w+)? = buffer\.(g(?:[12348]s?|CombinedId)(?:Alt[123])?|gboolean|gjstr2?|gSmart\w*|'
                     r'gHuffman)\(\)')
FIXED = re.compile(r'\bbuffer\.([pg](?:[12348]s?|CombinedId)(?:Alt[123])?|[pg]boolean)\(')
CONST = re.compile(r'["\d]|[A-Z][A-Z0-9_]*$')  # a written constant (a literal or its name): no message property
# the lines of a branching codec around its writes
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
    """([desktop index per client part], None) or (None, why). desk: [(kind, property)] of the desktop codec's calls,
    client: the client's kinds in wire order (validate.kind: a width, str, smart, huffman, loop). A client part's
    desktop call is the one of its kind; parts sharing a kind take their identity from roles.tsv (a verified module's
    codec by wire position), never from an order: without a role such a codec is left to a person (why names them)."""
    if roles:
        keys = [k for _, k in desk]
        order = [keys.index(r) if r in keys else None for r in roles]
        if None not in order and sorted(order) == list(range(len(desk))) and len(roles) == len(client) and \
                all(desk[i][0] == c for i, c in zip(order, client)):
            return order, None
    if sorted(k for k, _ in desk) != sorted(client):
        return None, None
    tied = sorted({c for c in client if client.count(c) > 1 and len({p for k, p in desk if k == c}) > 1})
    if tied:
        return None, 'fields of one %s and no verified role in roles.tsv' % '; '.join('%s (%s)' % (
            'width, %s bytes' % c if c.isdigit() else 'kind, %s' % c, ', '.join(p for k, p in desk if k == c)) for c in tied)
    left = list(range(len(desk)))
    return [left.pop(next(j for j, i in enumerate(left) if desk[i][0] == c)) for c in client], None


def key(expr):
    """A desktop or module expression's message property: `message.coordGrid.packed` -> coordGrid, a val's name."""
    m = re.search(r'message\.(\w+)', expr)
    return m.group(1) if m else expr.strip()


def shown(paths):
    """Token sequences as text, each path's: 'p1 p2 | p1' ('nothing' for an empty one)."""
    return ' | '.join(' '.join(p) or 'nothing' for p in paths)


def call_of(line, side):
    """(kind, property) of a line that is one buffer call (a write, or a val read), else None."""
    ln = rsprot.huffman(line)
    m = ANYWRITE.match(ln) if side == 's2c' else ANYREAD.match(ln)
    if not m:
        return None
    call, prop = (m.group(1), key(m.group(2))) if side == 's2c' else (m.group(2), m.group(1))
    return validate.kind(rsprot.token(call)), prop


def retransform(line, want, side):
    """A call's line with the client's transform (a string, smart or huffman call as it is)."""
    m = (WRITE if side == 's2c' else READ).match(line)
    if not m or not re.match(r'p\d', want):
        return line
    if side == 's2c':
        return re.match(r'\s*', line).group(0) + write_call(m.group(1), m.group(2), want)
    return m.group(1) + read_call(m.group(3), want) + m.group(4)


def parts(lines, side):
    """A codec body cut into [(type, kinds, property, lines)]: 'call' (one buffer call), 'block' (when / if / else
    whose every path makes the same kinds of calls), 'loop' (a loop's fixed reads or writes: kinds its entry's) and
    'other' (no buffer call); or a reason (str) when a block's paths differ or a call is none of these."""
    out, i = [], 0
    while i < len(lines):
        ln = lines[i]
        c = call_of(ln, side)
        if c:
            out.append(('call', [c[0]], c[1], [ln]))
            i += 1
            continue
        j = i
        if ln.rstrip().endswith('{'):
            j = rsprot.close_of(lines, i)
            while re.match(r'\}\s*else\b.*\{$', lines[j].strip()):
                j = rsprot.close_of(lines, j)
        block = lines[i:j + 1]
        if not rsprot.TOKEN.search(rsprot.huffman('\n'.join(block))):
            out.append(('other', [], None, block))
        elif j == i:
            return 'a buffer call the generator does not read (%s)' % ln.strip()[:60]
        elif rsprot.LOOP.search(ln):
            inner = [call_of(x, side) for x in block[1:-1]]
            if any(rsprot.TOKEN.search(x) and not c for x, c in zip(block, [None] + inner)):
                return 'a loop whose entry branches or is not one call a line'
            out.append(('loop', [c[0] for c in inner if c], None, block))
        else:
            ps = rsprot.paths([rsprot.huffman(x) for x in block])
            if ps is None or len({tuple(sorted(map(validate.kind, p))) for p in ps}) != 1:
                return 'branches of different layouts'
            out.append(('block', sorted(map(validate.kind, ps[0])), None, block))
        i = j + 1
    return out


def reorder(lines, client, roles, side):
    """(lines, None) with the body's calls in the client's order and transforms (client: its tokens in wire order),
    or (None, why). The lines that make no call go before an encoder's writes; before a decoder's reads only those a
    read uses."""
    ps = parts(lines, side)
    if isinstance(ps, str):
        return None, ps
    calls = [p for p in ps if p[0] != 'other']
    if len(calls) == 1 and calls[0][0] == 'block' and len(calls[0][1]) > 1:  # each branch makes the whole layout
        new, why = branch_groups(calls[0][3], client, roles, side)
        return (None, why) if new is None else ([x for p in ps for x in (new if p is calls[0] else p[3])], None)
    if any(p[0] == 'block' and len(p[1]) != 1 for p in calls):
        return None, 'a branch of several calls beside other calls'
    desk = [('loop' if t == 'loop' else k[0], prop or '(%s)' % t) for t, k, prop, _ in calls]
    order, tie = assign(desk, [validate.kind(t) for t in client], roles)
    if order is None:
        return None, 'tie: ' + tie if tie else 'the desktop %s %s, the client %s %s' % (
            ('writes', desk_text(calls), 'reads', shown([client])) if side == 's2c' else
            ('reads', desk_text(calls), 'writes', shown([client])))
    new = {}
    for k, t in zip(order, client):
        kind, _, _, block = calls[k]
        if kind == 'call':
            new[k] = [retransform(block[0], t, side)]
        elif kind == 'block':
            new[k] = [retransform(x, t, side) for x in block]
        else:
            body, why = reorder(block[1:-1], t[5:-1].split(), None, side)
            if body is None:
                return None, 'the loop\'s entry: ' + why
            new[k] = [block[0]] + body + [block[-1]]
    if len(calls) == 1:  # one call: every other line stays where it is
        return [x for p in ps for x in (new[0] if p is calls[0] else p[3])], None
    if side == 'c2s' and any(p[0] != 'call' for p in calls):
        return None, 'a read in a branch or loop beside other reads'
    other = [p[3] for p in ps if p[0] == 'other']
    if side == 's2c':
        first, last = other, []
    else:
        used = set(re.findall(r'\w+', ' '.join(x.split(' = ', 1)[1] for p in calls for x in p[3])))
        need = [o for o in other if len(o) == 1 and re.match(r'\s*val (\w+)', o[0]) and
                re.match(r'\s*val (\w+)', o[0]).group(1) in used]
        first, last = need, [o for o in other if o not in need]
    return [x for o in first for x in o] + [x for k in order for x in new[k]] + [x for o in last for x in o], None


def desk_text(calls):
    return ' '.join('loop(%s)' % ' '.join(p[1]) if p[0] == 'loop' else ' '.join(
        rsprot.token(m) for x in p[3] for m in rsprot.TOKEN.findall(rsprot.huffman(x))) for p in calls) or 'nothing'


def branch_groups(lines, client, roles, side):
    """A block whose every branch makes the client's whole layout: each branch's calls reordered alike."""
    out, group, why = [], [], None

    def flush():
        nonlocal why
        if any(call_of(x, side) for x in group):
            new, w = reorder(group, client, roles, side)
            why = why or w
            out.extend(new or group)
        else:
            out.extend(group)
        group.clear()
    for ln in lines:
        if STRUCT.match(ln):
            flush()
            out.append(ln)
        else:
            group.append(ln)
    flush()
    return (None, why) if why else (out, None)


def uncomment(text):
    return re.sub(r'//[^\n]*|/\*.*?\*/', '', text, flags=re.S)


def stray(lines):
    """The lines that use the buffer other than by a call, its size, or taking the rest of the packet whole."""
    return [ln for ln in lines if re.search(r'\bbuffer\b', re.sub(r'\bbuffer\.(?:isReadable\b|readableBytes\(\))', '',
            rsprot.TOKEN.sub('', rsprot.huffman(uncomment(ln))))) and not rsprot.REST.search(ln)]


def in_place(lines, paths, roles, side):
    """(lines, None) of a codec whose branches make different layouts, each a path of the client's of the same kinds
    in the same order: the calls stay where they are, each fixed one given the client's transform at its place on
    every path through it; or (None, why)."""
    text = rsprot.huffman('\n'.join(lines))
    loop = next((ln.strip()[:60] for ln in uncomment(text).split('\n') if rsprot.LOOP.search(ln)), None)
    if loop:
        return None, 'the desktop codec loops over entries beside or in its branches (%s), the client\'s sequence is %s' % (
            loop, shown(paths))
    if 'buffer.skipWrite(' in text:
        return None, 'the desktop encoder writes a layout per branch (%s), padded to the packet\'s size by skipWrite; of ' \
            'the client one sequence is read (%s), its reader\'s branches not split' % (
                shown(rsprot.paths(text.split('\n')) or []), shown(paths))
    odd = stray(lines)
    if odd:
        return None, 'the desktop codec uses the buffer other than by calls (%s)' % odd[0].strip()[:60]
    n = [0]

    def numbered(t):
        n[0] += 1
        return n[0] - 1, rsprot.token(t)
    desk = rsprot.paths(text.split('\n'), numbered)
    if desk is None or n[0] != len(rsprot.TOKEN.findall(text)):
        return None, 'the desktop codec\'s branches the generator does not follow'
    want, met = {}, set()
    for d in desk:
        kinds = [validate.kind(t) for _, t in d]
        c = [p for p in paths if [validate.kind(t) for t in p] == kinds]
        if len(c) != 1:
            return None, 'the desktop codec branches (%s), the client\'s sequence is %s' % (
                shown([[t for _, t in p] for p in desk]), shown(paths))
        met.add(tuple(c[0]))
        for (i, _), t in zip(d, c[0]):
            if want.setdefault(i, t) != t:
                return None, 'one call of the desktop codec has two transforms on the client\'s paths (%s)' % shown(paths)
    if met != set(map(tuple, paths)):
        return None, 'the client has a path the desktop codec does not write (%s)' % shown(paths)
    keys = desk_props(text, side)
    if any(len({validate.kind(t) for t in p}) < len(p) for p in paths) and list(roles or []) != keys:
        return None, 'tie: parts of one kind on a path (%s) and no verified role in roles.tsv' % shown(paths)
    i, out = 0, []
    for ln in lines:
        def one(m):
            nonlocal i
            i += 1
            t = want.get(i - 1)
            f = FIXED.match(m.group(0))
            return 'buffer.%s(' % call_name(f.group(1), t, side) if f and t and 'boolean' not in f.group(1) else m.group(0)
        out.append(re.sub(r'\bbuffer\.\w+\(|\bhuffman\w*\.(?:en|de)code\(buffer\b', one, ln))
    return out, None


def generated(prot, cls, client_paths, roles, side):
    """(kotlin class, None) or (None, reason): the desktop class with its codec's calls in the client's order and
    transforms. client_paths: the client's token sequences (validate.client_paths), one unless it branches."""
    fun = 'encode' if side == 's2c' else 'decode'
    enum = 'GameServerProt' if side == 's2c' else 'GameClientProt'
    cls = cls[:cls.index('\n}\n') + 3] if '\n}\n' in cls else cls
    does, other = ('writes', 'reads') if side == 's2c' else ('reads', 'writes')
    what = 'the desktop %sr' % fun
    lines = body_of(cls, fun)
    out = cls
    if lines is None:
        empty = 'NoOpMessageEncoder<' in cls or re.search(r'override fun encode\([^)]*\) \{\s*\}', cls, re.S) or \
            re.search(r'override fun decode\(buffer: JagByteBuf\): [\w<>.]+ = \w[\w.()]*\n', cls)
        if not empty:
            return None, '%s has no %s body the generator reads' % (what, fun)
        if client_paths != [[]]:
            return None, '%s %s nothing, the client %s %s' % (what, does, other, shown(client_paths))
    else:
        rest = side == 'c2s' and rsprot.REST.search('\n'.join(lines))
        paths = client_paths
        if rest:
            if any(not p or not p[-1].startswith('loop(') for p in paths):
                return None, '%s takes the rest of the packet whole, the client writes %s' % (what, shown(paths))
            paths = [p[:-1] for p in paths]
        new, why = None, None
        if len(paths) == 1 and not stray(lines):
            new, why = reorder(lines, paths[0], roles, side)
        if new is None and (why is None or why.startswith('branches')):
            new, why = in_place(lines, paths, roles, side)
        if new is None:
            return None, why if why.startswith(('tie', 'the desktop')) else '%s: %s' % (what, why)
        out = cls.replace('\n'.join(lines), '\n'.join(ln for ln in new if ln.strip()), 1)
    out = re.sub(r'^public class (\w+)', r'public class Android\1', out)
    return re.sub(r'(?<!Android)\b%s\.' % enum, 'Android%s.' % enum, out), None


def role_sources(rec):
    return {(r[0], r[1]): r[3] if len(r) > 3 else '' for r in match.read_tsv(os.path.join(rec, 'roles.tsv'))}


def read_roles(rec):
    """{(side, prot): [property per client field, in wire order]} of roles.tsv (seeded by `module --roles`)."""
    out = {}
    for r in match.read_tsv(os.path.join(rec, 'roles.tsv')):
        out[(r[0], r[1])] = r[2].split()
    return out


def same_paths(work, prev, a, b):
    """Whether the client's token sequences of mapping row a equal the previous build's row b's (both read)."""
    if not work:
        return False
    got = []
    for d, r in ((work, a), (os.path.join(work, '..', prev), b)):
        f = os.path.join(d, 'extracted.json')
        if not os.path.exists(f):
            return False
        got.append(validate.client_paths(r[0], int(r[3]), json.load(open(f))[r[0]][r[1]])[0])
    return got[0] is not None and got[0] == got[1]


def fields_of(tokens):
    """A token sequence with a loop's entry written out and the rest taken whole left out: one token per property."""
    return [t for tok in tokens if tok != 'rest' for t in (tok[5:-1].split() if tok.startswith('loop(') else [tok])]


def seed_roles(rec, rs, hand, prev=None, work=None):
    """roles.tsv: the previous build's rows (one revision, one server), then for every codec of the verified
    hand-written module whose transforms are the client's, the properties it writes in wire order."""
    mapping = {(r[0], r[2]): r for r in match.read_tsv(os.path.join(rec, 'mapping.tsv'))}
    pmap = {(r[0], r[2]): r for r in match.read_tsv(os.path.join(rec, '..', prev, 'mapping.tsv'))} if prev else {}
    rows = {}
    for r in (match.read_tsv(os.path.join(rec, '..', prev, 'roles.tsv')) if prev else []):
        a, b = mapping.get((r[0], r[1])), pmap.get((r[0], r[1]))
        if a and b and a[5] == b[5] and (a[5] and int(a[3]) >= 0 or same_paths(work, prev, a, b)):  # the prot's wire shape unchanged: the roles carry by wire position
            rows[(r[0], r[1])] = r[:3] + [r[3] if r[3].startswith('carried') else 'carried from %s (%s)' % (prev, r[3])]
    rs.android = hand
    hc, ht = rs.android_codecs(), rs.android_tokens()
    x = json.load(open(os.path.join(work, 'extracted.json'))) if work else {}
    desks = {'s2c': desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/outgoing'), 'GameServerProt'),
             'c2s': desktop_units(os.path.join(rs.desktop, 'net/rsprot/protocol/game/incoming'), 'GameClientProt')}
    said = 'the verified module %s at the same wire position (its transforms equal the client\'s)' % \
        hand.replace(os.path.expanduser('~'), '~')
    for (side, prot), tok in sorted((k, t) for k, t in ht.items() if work and k in mapping and k not in rows):
        r = mapping[(side, prot)]  # a sequence with strings or other readers, or several paths: by its tokens
        paths, _ = validate.client_paths(side, int(r[3]), x[side][r[1]])
        if paths is None or tok is None or (int(r[3]) >= 0 and len(paths) == 1 and not any(
                validate.kind(t).isalpha() for t in paths[0])):
            continue
        p = props(hand, side, prot, True, desks[side])
        mine = [list(t) for t in tok.paths] if isinstance(tok, rsprot.Branches) else [tok]
        if len(paths) == 1:
            ok = len(mine) == 1 and (mine[0] == paths[0] or mine[0][:-1] + ['rest'] == mine[0] and
                                     mine[0][:-1] == paths[0][:-1] and paths[0][-1].startswith('loop('))
            ok = ok and p and len(p) == len(fields_of(mine[0]))
        else:
            ok = p and sorted(mine) == sorted(paths)
        if ok:
            rows[(side, prot)] = [side, prot, ' '.join(p), said if len(paths) == 1 else
                                  said.replace('at the same wire position', 'call by call, its paths the client\'s')]
    for (side, prot), lay in sorted(hc.items()):
        r = mapping.get((side, prot))
        p = props(hand, side, prot, True, desks[side])
        if not r or not p or None in lay or len(p) != len(lay) or ' '.join(f.split(':')[1] for f in r[5].split()) != ' '.join(lay):
            continue
        rows.setdefault((side, prot), [side, prot, ' '.join(p), said])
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
    ctx = validate.context(work, x, json.load(open(os.path.join(rec, 'anchors.json'))), rs)
    zindex, zlay = zone(work, x, rows)
    zhow = zone_by_widths(zindex, zlay, rs, rec)
    for r in rows:
        side, op, prot, size, how = r[0], int(r[1]), r[2], int(r[3]), r[4]
        if how == 'dead':
            continue
        if prot in zindex:
            continue  # a zone prot: its payload writer is in AndroidZoneProts
        units = enc if side == 's2c' else dec
        paths, why = validate.client_paths(side, size, x[side][str(op)], ctx)
        if paths is None:
            hand_rows.append((side, op, prot, 'the client\'s sequence is not read: ' + why))
            continue
        if prot not in units:
            hand_rows.append((side, op, prot, 'no desktop codec'))
            continue
        text, cls = units[prot]
        k, t = generated(prot, cls, paths, roles.get((side, prot)), side)
        if k is None:
            named = props(hand, side, prot, True, units) if hand and t.startswith('tie') else []
            hand_rows.append((side, op, prot, t + ('; the verified module names only %s of the %d' % (
                ' '.join(named), len(fields_of(paths[0]))) if named and len(paths) == 1 else '')))
            continue
        gen[side].append(k)
        texts[side].append(text)
        if any(len(set(map(validate.kind, p))) < len(p) for p in paths):
            settled.append((side, op, prot, ' '.join(roles.get((side, prot), [])), sources.get((side, prot), ''),
                            ' '.join(order_guess(cls, side, paths))))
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
        k, t = generated(prot, cls, [[n for _, _, n in sorted(fl)]], (roles or {}).get(('s2c', prot)), 's2c')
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
    cls = rsprot.huffman(cls)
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
    if not ret or not calls or calls[-1][0] != ret.group(1):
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
    inline = [d for h, d in zip(hargs, dargs) if re.search(r'\bb\.g\w+\(', h)]  # read as the message is built
    out = [name.get(v) for v in vals] + inline
    return out if out and None not in out else []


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


def order_guess(cls, side, paths):
    """The properties the client's parts would get in the desktop codec's order (the first unused call of each
    kind): what an order fallback would generate, kept only to show where it differs from the evidence."""
    lines = body_of(cls, 'encode' if side == 's2c' else 'decode') or []
    if len(paths) > 1:
        return desk_props('\n'.join(lines), side)
    desk = [c for c in (call_of(ln, side) for ln in lines) if c]
    used, out = set(), []
    for c in map(validate.kind, paths[0]):
        if c == 'loop':
            continue
        i = next((i for i, (k, _) in enumerate(desk) if i not in used and k == c), None)
        if i is None:
            return []
        used.add(i)
        out.append(desk[i][1])
    return out


def codec_fields(layouts, toks, k):
    """One token per property of a module's codec: its fixed layout, else its tokens (a branching codec's calls in
    the source's order); None when the module has none."""
    lay, tok = layouts.get(k), toks.get(k)
    if k not in layouts and k not in toks:
        return None
    if lay and None not in lay and not (isinstance(tok, list) and len(fields_of(tok)) != len(lay)):
        return lay
    return fields_of(tok.calls if isinstance(tok, rsprot.Branches) else tok or lay or [])


def compare(rec, out, rs, hand, zindex, settled=(), tied=()):
    """compare.md: the generated codecs against the hand-written module's; returns the counts."""
    rs.android = hand
    hp = rs.android_prots()
    hc, ht = rs.android_codecs(), rs.android_tokens()
    rs.android = out
    gp = rs.android_prots()
    gc, gt = rs.android_codecs(), rs.android_tokens()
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
            gk, hk = codec_fields(gc, gt, (side, n)), None
            for hn, ho, _ in h:
                if ho == o:
                    hk = codec_fields(hc, ht, (side, hn))
            if not gk:
                continue
            # each field: decided from the client's own code (its width is unique in the client's layout, so order,
            # width and transform are the .so's), or taken from the reference (one of several fields of its width:
            # its property is the roles.tsv row's)
            r = mapping.get((side, n))
            ws = [f.split(':')[1][1] for f in r[5].split()] if r and r[5] and int(r[3]) >= 0 else \
                list(map(validate.kind, gk))
            ref = [ws.count(w) > 1 for w in ws] if len(ws) == len(gk) else [False] * len(gk)
            tok = gt.get((side, n))
            if isinstance(tok, rsprot.Branches) and not any(len({validate.kind(t) for t in p}) < len(p) for p in tok.paths):
                ref = [False] * len(gk)  # one call of each kind on every path: the branches repeat it, nothing is tied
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
                same = i < len(hk) and gk[i] == hk[i] and (
                    not gp_ or not hp_ or len(gp_) != len(hp_) or gp_[i] == hp_[i] or
                    bool(CONST.match(gp_[i]) and CONST.match(hp_[i])))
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
                'client\'s own code (a field whose width or kind is unique in the client\'s sequence: order, width and transform '
                'read from the .so) or taken from the reference (one of several fields of a width or kind: its property is '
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
