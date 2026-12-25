"""extinfo: each extended-info block of a build's player and NPC readers, into protmap/<build>/extinfo.tsv.

  protmap.py extinfo <build>     (part of `all`; the readers' Ghidra addresses are anchors.json "extinfo",
                                  carried from the previous build by rematch.py's function map)

A reader reads a flag word (1-3 bytes, each further byte announced by a bit of the one before), then one block per
set bit, in the client's fixed order. Each block is an `if ((F >> n & 1) != 0) {...}` (or the else of a `== 0` test) on the flag variable F at the
reader's top level; its fields are the straight-line reads of the block (cparse, offsets from the block's start; a
counted loop's first entry), its shapes the rest: `loop` (entries repeated by a count), `call` (a reader function
given the buffer: a string, a huffman text, the appearance; named in the last column), `copy` (a byte copy of a length read before).
Rows: kind (player | npc), order, flag (1 << n), block (the previous build's name at the same flag and layout, else the
reference module's, else '?'), size (fixed bytes, or 'var'), fields (offset:transform), shapes.
"""
import json
import os
import re
from collections import Counter

import cparse
import extract

FLAGTEST = re.compile(r'^(\s*)if \(\((\w+)(?: >> (0x[0-9a-f]+|\d+))? & 1\) (!=|==) 0\) \{', re.M)


def block_end(text, i):
    """Index after the {...} opened at text[i - 1]."""
    depth = 1
    while depth:
        depth += {'{': 1, '}': -1}.get(text[i], 0)
        i += 1
    return i


def buffer_exprs(text):
    """(base, position) of the reader's buffer: the position is the `*(long *)(X + k)` most assigned, the base the
    other `*(long *)(X + j)` of that X most read."""
    pos = Counter(re.findall(r'(\*\(long \*\)\((\w+) \+ (0x[0-9a-f]+)\)) = ', text))
    (p, obj, _), _ = pos.most_common(1)[0]
    base = Counter(m for m in re.findall(r'\*\(long \*\)\(%s \+ 0x[0-9a-f]+\)' % re.escape(obj), text) if m != p)
    return base.most_common(1)[0][0], p, obj


def blocks(text):
    """[(n, body)] of the flag blocks in text order: the flag variable is the one most tested bit by bit."""
    tests = FLAGTEST.findall(text)
    var = Counter(v for _, v, _, _ in tests).most_common(1)[0][0]
    out, last = [], 0
    for m in FLAGTEST.finditer(text):
        if m.group(2) != var or m.start() < last:
            continue  # another variable's test, or one nested in a block already taken
        end = block_end(text, m.end())
        body = text[m.end():end - 1]
        if m.group(4) == '==':  # `if (bit clear) {..} else {block}`: the block is the else
            e = re.match(r'\s*else \{', text[end:])
            if not e:
                continue
            start = end + e.end()
            end = block_end(text, start)
            body = text[start:end - 1]
        out.append((int(m.group(3) or '0', 0), body))
        last = end
    return var, out


def read_block(body, base, pos, obj, fixed=False):
    """(size or 'var', fields, shapes, readers called) of one block; fixed: a loop is the client's own logic (a zone
    payload), not a repeated entry, so the size is where the position ends."""
    b = body.replace(base, 'BUFB').replace(pos, 'BUFP')
    s = cparse.Seq({'BUFB': 'B', 'BUFP': 'P'})
    for st in cparse.statements(b):
        s.step(st)
    shapes = []
    if re.search(r'\bdo \{|\bwhile \(|\bfor \(', body):
        shapes.append('loop')
    calls = sorted(set(re.findall(r'\b(FUN_[0-9a-f]+)\(%s\b' % re.escape(obj), body)))
    if calls:
        shapes.append('call')
    if 'memcpy(' in body:
        shapes.append('copy')
    fl = cparse.fields(s)
    if 'loop' in shapes and len(fl) > 16:  # a copy loop the compiler unrolled: its bytes are one shape
        fl, shapes = fl[:2], shapes + ['unrolled']
    end = s.sym.get('BUFP', 'P')
    wired = [sh for sh in shapes if not (fixed and sh in ('loop', 'unrolled'))]
    size = int(end[1:] or 0) if not wired and end != 'B' else 'var'
    return size, fl, shapes, calls


def zone_layouts(work, dispatcher):
    """(zone function, {opcode: index}, {index: (size, fields)}): the dispatcher's zone stubs (a case that only calls
    one function with a literal: the zone function and the zone prot's index) and each case of the zone function read
    as a fixed payload."""
    disp = open(os.path.join(work, 're', 'decomp', '%08x.c' % dispatcher)).read()
    stubs = {}
    for op, body in cparse.cases(disp).items():
        m = re.match(r'\s*(FUN_[0-9a-f]+)\(param_1,(0x[0-9a-f]+|\d+),\w+\);', body)
        if m:
            stubs[op] = (m.group(1), int(m.group(2), 0))
    if not stubs:
        return None, {}, {}
    fn = Counter(f for f, _ in stubs.values()).most_common(1)[0][0]
    path = os.path.join(work, 'callees', 're', 'decomp', fn[4:] + '.c')
    text = re.sub(r'/\*.*?\*/', '', open(path).read(), flags=re.S)
    base, pos, obj = buffer_exprs(text)
    lay = {}
    for i, body in cparse.cases(text).items():
        size, fl, _, _ = read_block(body.split('joined_r')[0], base, pos, obj, fixed=True)
        lay[i] = (size, fl)
    return fn, {op: i for op, (f, i) in stubs.items() if f == fn}, lay


def module_names(module, kind):
    """{flag: block name} from a module's extended-info writer constants (`private const val SPOTANIM = 0x10`)."""
    out = {}
    if not module:
        return out
    for root, _, files in os.walk(module):
        for f in files:
            if f.endswith('.kt') and f.lower().startswith(kind) and 'Writer' in f:
                for n, v in re.findall(r'const val (\w+)(?::\s*Int)? = (0x[0-9a-fA-F]+|\d+)', open(os.path.join(root, f)).read()):
                    if not n.startswith('EXTENDED'):
                        out.setdefault(int(v, 0), re.sub(r'^android_', '', n.lower()))
    return out


def read_tsv(path):
    if not os.path.exists(path):
        return []
    return [ln.rstrip('\n').split('\t') for ln in open(path) if ln.strip() and not ln.startswith('#')]


def run(rec, work, project, readers, module=None, prev=None):
    """Decompile the readers ({kind: Ghidra address}), write rec/extinfo.tsv; returns its rows."""
    d = os.path.join(work, 'extinfo')
    want = {k: int(a, 0) for k, a in readers.items()}
    if not all(os.path.exists(os.path.join(d, 're', 'decomp', '%08x.c' % a)) for a in want.values()):
        extract.decompile(d, project, 'osclient.so', None, list(want.values()))
    before = {(r[0], r[2]): r for r in read_tsv(os.path.join(rec, '..', prev, 'extinfo.tsv'))} if prev else {}
    rows = []
    for kind in ('player', 'npc'):
        if kind not in want:
            continue
        text = re.sub(r'/\*.*?\*/', '', open(os.path.join(d, 're', 'decomp', '%08x.c' % want[kind])).read(), flags=re.S)
        base, pos, obj = buffer_exprs(text)
        names = module_names(module, kind)
        var, bl = blocks(text)
        for order, (n, body) in enumerate(bl):
            size, fl, shapes, calls = read_block(body, base, pos, obj)
            flag = '0x%x' % (1 << n)
            lay = extract.fmt(fl)
            p = before.get((kind, flag))
            name = p[3] if p and p[3] != '?' and p[5] == lay else names.get(1 << n, '?')
            rows.append([kind, str(order), flag, name, str(size), lay, ' '.join(shapes), ' '.join(calls)])
    with open(os.path.join(rec, 'extinfo.tsv'), 'w') as f:
        f.write('# kind\torder\tflag\tblock\tsize\tfields (offset:transform)\tshapes\treaders called (Ghidra)\n')
        f.write(''.join('\t'.join(r) + '\n' for r in rows))
    return rows
