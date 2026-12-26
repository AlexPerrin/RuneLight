"""extinfo: each extended-info block of a build's player and NPC readers, into protmap/<build>/extinfo.tsv.

  protmap.py extinfo <build>     (part of `all`; the readers' Ghidra addresses are anchors.json "extinfo",
                                  carried from the previous build by rematch.py's function map)

A reader reads a flag word (1-3 bytes, each further byte announced by a bit of the one before), then one block per
set bit, in the client's fixed order. Each block is an `if ((F >> n & 1) != 0) {...}` (or the else of a `== 0` test) on the flag variable F at the
reader's top level; its fields are the straight-line reads of the block (cparse, offsets from the block's start; a
counted loop's first entry), its shapes the rest: `loop` (entries repeated by a count), `call` (a reader function
given the buffer: a string, a huffman text, the appearance; named in the last column), `copy` (a byte copy of a length read before).
Rows: kind (player | npc), order, flag (1 << n), block (the previous build's name at the same flag and layout, else the
reference module's, else '?'), size (fixed bytes, or 'var'), fields (offset:transform; in a loop's entry smarts by
name and '?' after a conditional field, loop_text), shapes.
"""
import glob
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
    while depth and i < len(text):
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


def pos_alias(text, pos):
    """The local the reader keeps the position's address in (`plVar67 = (long *)(param_6 + 0x18)`), or None."""
    for v, a in re.findall(r'(\w+) = \(long \*\)\((\w+ \+ 0x[0-9a-f]+)\);', text):
        if pos == '*(long *)(%s)' % a:
            return v
    return None


def read_block(body, base, pos, obj, fixed=False, alias=None):
    """(size or 'var', fields, shapes, readers called) of one block; fixed: a loop is the client's own logic (a zone
    payload), not a repeated entry, so the size is where the position ends. alias: the local holding the position's
    address (`*plVar67 = *plVar67 + 3` advances the position). Shapes: loop, call, copy, unrolled, cond (fields read
    under bits of a value the block read first: the block's size is its fixed part, the rest conditional)."""
    if alias:
        body = re.sub(r'\*%s\b' % re.escape(alias), pos, body)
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
    first = None if fixed or shapes else next(
        (m for m in re.finditer(r'\bif \(.*\) \{', b) if 'BUFP' in b[m.end():block_end(b, m.end())]), None)
    if first:  # the position advanced inside a condition
        shapes.append('cond')
    fl = cparse.fields(s)
    if 'cond' in shapes:  # the fixed part: the fields before the first conditional read
        s0 = cparse.Seq({'BUFB': 'B', 'BUFP': 'P'})
        for st in cparse.statements(b[:first.start()]):
            s0.step(st)
        fl, s = cparse.fields(s0), s0
    if 'loop' in shapes and len(fl) > 16:  # a copy loop the compiler unrolled: its bytes are one shape
        fl, shapes = fl[:2], shapes + ['unrolled']
    end = s.sym.get('BUFP', 'P')
    wired = [sh for sh in shapes if not (fixed and sh in ('loop', 'unrolled'))]
    size = int(end[1:] or 0) if not wired and end != 'B' else 'var'
    if 'cond' in shapes:
        size = 'var'
    return size, fl, shapes, calls


def loop_text(body, base, pos, alias=None):
    """The fields column of a block that loops over entries (cparse.walk: a loop's entry once, along one path):
    offset:transform, the offset left out after a smart or a conditional field (the length before it varies), a smart
    by name (smart1or2, smart2or4, with null when the value is one less), '?' after a field read under a condition;
    None when the code is not followed."""
    if alias:
        body = re.sub(r'\*%s\b' % re.escape(alias), pos, body)
    fl = cparse.walk(body.replace(base, 'BUFB').replace(pos, 'BUFP'), {'BUFB': 'B', 'BUFP': 'P'})
    if not fl:
        return None
    out, fixed = [], True
    for k, w, t, cond in fl:
        out.append(('%d:' % k if fixed else '') + (t or 'w%d?' % w) + ('?' if cond and t else ''))
        fixed = fixed and not cond and not t.startswith('smart') if t else fixed
    return ' '.join(out)


def field_names(col):
    """The transforms of a fields column, without offsets and the conditional marks."""
    return [f.split(':')[-1] if re.search(r'w\d\?$', f) else f.split(':')[-1].rstrip('?') for f in col.split()]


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
                text = open(os.path.join(root, f)).read()
                flags = set(re.findall(r'clientFlag and (\w+)', text))  # the block flags, not a block's own subflags
                for n, v in re.findall(r'const val (\w+)(?::\s*Int)? = (0x[0-9a-fA-F]+|\d+)', text):
                    if not n.startswith('EXTENDED') and (n in flags or not flags):
                        out.setdefault(int(v, 0), re.sub(r'^android_', '', n.lower()))
    return out


def read_tsv(path):
    if not os.path.exists(path):
        return []
    return [ln.rstrip('\n').split('\t') for ln in open(path) if ln.strip() and not ln.startswith('#')]


def snake(name):
    return re.sub(r'(?<!^)(?=[A-Z])', '_', name).lower()


def desktop_blocks(desktop, kind):
    """{block: (widths, strings, conditional, first width)} of RSProt's desktop extended-info encoders of kind: the
    byte writes' widths in order, the strings written, whether anything is written under a condition or a loop."""
    out = {}
    if not desktop:
        return out
    d = os.path.join(desktop, 'net', 'rsprot', 'protocol', 'game', 'outgoing', 'codec', kind + 'info', 'extendedinfo')
    for f in sorted(glob.glob(os.path.join(d, '*Encoder.kt'))):
        m = re.match(r'(?:Npc|Player)(\w+)Encoder\.kt$', os.path.basename(f))
        text = open(f).read()
        body = text[text.find('override fun'):]
        widths = [int(c) for c in re.findall(r'\b(?:buffer|intermediate)\.p([1-4])(?:Alt[123])?\(', body)]
        cond = bool(re.search(r'(?m)^\s*(if|for|while) \(|pSmart|pFlag|pModel|skipWrite|pdata', body))
        out[snake(m.group(1))] = (widths, len(re.findall(r'\.pjstr\(', body)), cond,
                                  re.search(r'p([1-4])(?:Alt[123])?\(\w+\)\s*\n\s*if \(flag and 0x1 ', body))
    return out


def flat(name):
    return name.replace('_', '')


def by_desktop(row, string_calls, desk, taken):
    """(name, how) of a block whose layout exactly one desktop encoder not already taken has, else None."""
    size, fl, shapes = row[4], row[5], row[6].split()
    widths = [int(t[1]) if t[1].isdigit() else 4 for t in field_names(fl)]
    free = {n: v for n, v in desk.items() if not any(flat(n) == flat(t) or flat(n).endswith(flat(t)) for t in taken)}
    if not shapes and size != 'var' and widths:
        c = [n for n, (w, st, cond, _) in free.items() if not cond and not st and w == widths]
        how = 'the desktop %s encoder writes the same widths (%s), the only one of the %s blocks not named'
    elif shapes == ['call'] and string_calls and not fl:
        c = [n for n, (w, st, cond, _) in free.items() if not w and not cond and st == string_calls]
        how = 'the desktop %s encoder writes %s string(s) and nothing else, the only one of the %s blocks not named'
        widths = string_calls
    elif shapes == ['cond'] and len(widths) == 1:
        c = [n for n, (w, st, cond, first) in free.items() if first and int(first.group(1)) == widths[0]]
        how = ('the desktop %s encoder writes a %s-byte flag, then a field per set bit (the client: the fields under '
               'bits of its first value), the only one of the %s blocks not named')
        widths = widths[0]
    else:
        return None
    if len(c) != 1:
        return None
    return c[0], how % (c[0], ' '.join(map(str, widths)) if isinstance(widths, list) else widths, row[0])


def unnamed_reason(row, string_calls, calls):
    """Why a block no source names stays unnamed, from what the client does with it."""
    size, fl, shapes = row[4], row[5], row[6].split()
    if not fl and not shapes and size not in ('var', '0'):
        return 'the client advances the position %s byte(s) and stores nothing: read and discarded' % size
    if shapes == ['call'] and string_calls and not fl:
        return ('%d strings (%s) and nothing else; no RSProt desktop %s block writes %d strings' % (
            string_calls, ' '.join(calls), row[0], string_calls))
    return 'no RSProt desktop %s block has this layout (%s%s)' % (row[0], fl or 'no fields', ', ' + row[6] if row[6] else '')


def run(rec, work, project, readers, module=None, prev=None, desktop=None):
    """Decompile the readers ({kind: Ghidra address}), write rec/extinfo.tsv; returns its rows. Each block is named
    by, in order: hand.tsv (a person's row: kind, flag, name, reason), the previous build's row at the same flag and
    layout, the reference module's writer constant, the one desktop encoder of the same layout; else it stays '?'
    with the reason read from the client."""
    d = os.path.join(work, 'extinfo')
    want = {k: int(a, 0) for k, a in readers.items()}
    if not all(os.path.exists(os.path.join(d, 're', 'decomp', '%08x.c' % a)) for a in want.values()):
        extract.decompile(d, project, 'osclient.so', None, list(want.values()))
    before = {(r[0], r[2]): r for r in read_tsv(os.path.join(rec, '..', prev, 'extinfo.tsv'))} if prev else {}
    hand = {(r[0], '0x%x' % int(r[1], 16)): r for r in read_tsv(os.path.join(rec, 'hand.tsv')) if r[0] in want}
    cdec = os.path.join(work, 'callees', 're', 'decomp')
    rows = []
    for kind in ('player', 'npc'):
        if kind not in want:
            continue
        text = re.sub(r'/\*.*?\*/', '', open(os.path.join(d, 're', 'decomp', '%08x.c' % want[kind])).read(), flags=re.S)
        base, pos, obj = buffer_exprs(text)
        alias = pos_alias(text, pos)
        names = module_names(module, kind)
        desk = desktop_blocks(desktop, kind)
        var, bl = blocks(text)
        krows, strings = [], []
        for order, (n, body) in enumerate(bl):
            size, fl, shapes, calls = read_block(body, base, pos, obj, alias=alias)
            flag = '0x%x' % (1 << n)
            lay = extract.fmt(fl)
            if shapes == ['loop']:
                lay = loop_text(body, base, pos, alias) or lay
            strs = sum(len(re.findall(r'\b%s\(%s\b' % (c, re.escape(obj)), body)) for c in calls if is_string(cdec, c))
            row = [kind, str(order), flag, '?', str(size), lay, ' '.join(shapes), ' '.join(calls), '']
            h, p = hand.get((kind, flag)), before.get((kind, flag))
            if h:
                row[3], row[8] = h[2], 'by hand: ' + h[3]
            elif p and p[5] == lay and (p[3] != '?' or (len(p) > 8 and p[8].startswith('by hand'))):
                row[3], row[8] = p[3], p[8] if len(p) > 8 and p[8] else 'the previous build %s, same flag and layout' % prev
            elif names.get(1 << n):
                row[3], row[8] = names[1 << n], 'the reference module\'s writer constant'
            krows.append(row)
            strings.append(strs)
        for row, strs in zip(krows, strings):
            if row[3] == '?' and not row[8]:
                got = by_desktop(row, strs, desk, [r[3] for r in krows if r[3] != '?'])
                if got:
                    row[3], row[8] = got
        for row, strs in zip(krows, strings):
            if row[3] == '?' and not row[8]:
                row[8] = unnamed_reason(row, strs, row[7].split())
        rows += krows
    with open(os.path.join(rec, 'extinfo.tsv'), 'w') as f:
        f.write('# kind\torder\tflag\tblock\tsize\tfields (offset:transform; ? = under a condition, no offset after a smart or one)\tshapes\treaders called (Ghidra)\t'
                'named by (or why unnamed)\n')
        f.write(''.join('\t'.join(r) + '\n' for r in rows))
    return rows


def is_string(cdec, fn):
    """A reader given the buffer that scans its bytes for the terminator: the string reader."""
    f = os.path.join(cdec, fn[4:] + '.c')
    t = open(f).read() if os.path.exists(f) else ''
    return bool(re.search(r"\(param_1 \+ 0x10\)", t) and re.search(r"[!=]= '\\0'", t))
