#!/usr/bin/env python3
"""Carry one archived build's reversing to the next: function matching, protocol anchors, native offsets.

    rematch.py <re/prev build> <re/build>        (tools/protmap/re-build.sh <build> <prev> runs it)
    rematch.py --functions <re/prev> <re/build>  only match/functions.tsv (a record made before the build chain)

Writes re/<build>/match/functions.tsv: every function of the previous .so (.eh_frame_hdr starts) and its match:
same (its normalised body, relocations masked, is unique in both and equal), calls (the positional callee of a same
pair), window (port_offsets.py instruction windows), order (between two matched neighbours, as many on each side), or
none, flagged changed where the bodies differ; and the build's record protmap/<build>/:
  rematch.txt    the counts (the build-to-build diff size), the dispatcher carried, the native port's agreement
  native.tsv     every native offset of the client (native/src/*.cpp: game.cpp's Build entry, the constexpr
                 addresses, prologues and offsets, each global written inline as g_base + 0x..., and each other hex
                 literal (or decimal of four digits or more after '+ ') written in code after '+ ', '(' or ', ' as a struct offset (kind inline: ported where the old
                 build's code uses it as one, a Client one, c + 0x..., also by its neighbours); tools/agent.py) carried
                 from the build the sources are written for (found by its GNU build id among re/*) to this one: file, name, kind,
                 source value, this build's value, how, votes; '?' where nothing decides. AndroidClient.java holds
                 no offsets in code (its numbers are comments), so it has no rows. A sub-struct of the Client handed
                 to a callee by address (Client + X in an argument register) moves as one block: its new base (the
                 matched call sites' add) plus the field's place in the callee's reads gives each Client field inside
                 it, overruling the field's own votes when the struct is anchored (apply_structs). Generated only:
                 a decided row goes in protmap/<build>/native-hand.tsv (file, name, kind, value, reason), applied over
                 the tool's reading, rematch.txt naming each hand row the tool now contradicts or gives too.
  native.inc     the kBuilds entry of native/src/game.cpp for this build, from native.tsv
and protmap/<build>/anchors.json from protmap/<prev>/anchors.json (the .so and project of re/<build>, the
dispatcher by the function map, prev = <prev>, RSProt of the build's revision). client-port-<rev> applies native.inc
and the changed rows of native.tsv instead of porting by hand.
"""
import bisect
import json
import os
import re
import sys
from collections import Counter, defaultdict

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
REPO = os.path.abspath(os.path.join(HERE, '..', '..'))
import port_offsets as po  # noqa: E402

GBASE = 0x100000


def build_id(path):
    b = open(path, 'rb').read()
    i = b.find(b'GNU\0', 0, 0x2000)
    return b[i + 4:i + 24].hex() if i > 0 else None


def match_functions(old, new, idx):
    """{old entry: (new entry, how)} for every old function."""
    def bodies(elf):
        out = {}
        for f in elf.funcs:
            lo, hi = po.func_range(elf, f)
            out[f] = (lo, hi, hash(tuple(elf.norm[lo:hi])))
        return out
    ob, nb = bodies(old), bodies(new)
    oc, nc = Counter(h for _, _, h in ob.values()), Counter(h for _, _, h in nb.values())
    nby = {h: f for f, (_, _, h) in nb.items() if nc[h] == 1}
    m, taken = {}, set()
    for f, (_, _, h) in ob.items():
        if oc[h] == 1 and h in nby:
            m[f] = (nby[h], 'same')
            taken.add(nby[h])
    grow = True
    while grow:  # the i-th call of a same pair goes to the same function in both builds
        votes = defaultdict(Counter)
        for f, (g, how) in m.items():
            if how != 'same':
                continue
            lo, hi, _ = ob[f]
            nlo = nb[g][0]
            for k in range(hi - lo):
                w = old.words[lo + k]
                if (w & 0xfc000000) == 0x94000000:
                    a = po.bl_target(w, old.text_va + 4 * (lo + k))
                    b = po.bl_target(new.words[nlo + k], new.text_va + 4 * (nlo + k))
                    if a in ob and b in nb:
                        votes[a][b] += 1
        grow = False
        for a, v in votes.items():
            if a in m or len(v) != 1:
                continue
            b = next(iter(v))
            if b not in taken:
                m[a] = (b, 'calls')
                taken.add(b)
                grow = True
    for f in old.funcs:
        if f in m:
            continue
        v = Counter({c: n for c, n in po.map_code(old, new, idx, f).items() if c in nb and c not in taken})
        if v and (len(v) == 1 or v.most_common(2)[1][1] * 2 < v.most_common(1)[0][1]):
            b = v.most_common(1)[0][0]
            m[f] = (b, 'window')
            taken.add(b)
    # what is left between two matched neighbours, as many on each side: paired in order (code layout kept)
    pos = {f: i for i, f in enumerate(new.funcs)}
    run = []
    for f in old.funcs + [None]:
        if f is not None and f not in m:
            run.append(f)
            continue
        if run and f is not None:
            i0 = old.funcs.index(run[0]) - 1
            lo = pos[m[old.funcs[i0]][0]] if i0 >= 0 and old.funcs[i0] in m else None
            hi = pos[m[f][0]]
            if lo is not None and hi - lo - 1 == len(run) and all(g not in taken for g in new.funcs[lo + 1:hi]):
                for a, b in zip(run, new.funcs[lo + 1:hi]):
                    m[a] = (b, 'order')
                    taken.add(b)
        run = []
    return m, len(new.funcs) - len(taken)


# ---- native offsets -------------------------------------------------------------------------------------------

def strip_comments(text):
    """C++ source without its comments and strings, each line where it was."""
    return re.sub(r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\\n])*"', lambda m: ' ' + '\n' * m.group().count('\n'), text, flags=re.S)


def native_items():
    """[(file, name, kind, value, context addresses)]: kind addr (an ELF address), off (a struct offset),
    code (the first instruction words at an address item), section (an ELF section bound)."""
    items = []
    src = open(os.path.join(REPO, 'native', 'src', 'game.cpp')).read()
    body = src[src.index('struct Build {'):src.index('\n};', src.index('struct Build {'))]
    fields = []
    for line in body.split('\n'):
        m = re.match(r'\s*(uintptr_t|uint32_t)\s+([^;]+);(.*)', line)
        if m:
            ctx = [int(x, 16) for x in re.findall(r'0x[0-9a-f]{5,}', m.group(3))]
            fields += [(n.strip(), 'addr' if m.group(1) == 'uintptr_t' else 'off', ctx) for n in m.group(2).split(',')]
    table = src[src.index('constexpr Build kBuilds[] = {'):]
    entries = []
    for m in re.finditer(r'\{"([^"]+)",\s*\{([^}]*)\},([^}]*)\}', table):
        ids = ''.join('%02x' % int(x, 16) for x in m.group(2).replace(',', ' ').split())
        vals = [int(x, 16) for x in re.findall(r'0x[0-9a-fA-F]+|\b\d+\b', m.group(3))]
        entries.append((m.group(1), ids, vals))
    name, ids, vals = entries[-1]  # the newest build the sources hold
    assert len(vals) == len(fields), 'game.cpp: %d Layout fields, %d values in %s' % (len(fields), len(vals), name)
    items += [('game.cpp', n, k, v, c) for (n, k, c), v in zip(fields, vals)]
    named_at = {}  # file -> where its text declares the named items, read no second time
    for f in sorted(os.listdir(os.path.join(REPO, 'native', 'src')), key=lambda f: (f != 'game.cpp', f)):
        if not f.endswith(('.cpp', '.h')):
            continue
        text = strip_comments(open(os.path.join(REPO, 'native', 'src', f)).read())
        named_at[f] = [m.span() for m in re.finditer(r'constexpr Build kBuilds\[\] = \{.*?\n\};', text, re.S)]
        for m in re.finditer(r'\b(const|constexpr) (uintptr_t|uint32_t) ([^;()]+);', text):  # game.cpp: beside its Build entry
            at = m.start(3)
            for d in re.split(r',(?![^{]*\})', m.group(3)):
                span, at = (at, at + len(d)), at + len(d) + 1
                mm = re.match(r'\s*(\w+)\s*(\[\d*\])?\s*(?:=\s*)?(\{\s*0x[^}]*\}|\{?\s*0x[0-9a-fA-F]+[uUlL]*\s*\}?)\s*$', d)
                if not mm:
                    continue
                n, arr, v = mm.groups()
                v = v if arr else v.strip('{} \nuUlL')
                if arr:
                    words = [int(x, 16) for x in re.findall(r'0x[0-9a-fA-F]+', v)]
                    if m.group(1) != 'constexpr' and min(words) < 0x10000:  # offsets, read at their line below
                        continue
                    items.append((f, n, 'code', words, []))
                else:
                    items.append((f, n, 'addr' if m.group(2) == 'uintptr_t' else 'off', int(v, 16), []))
                named_at[f].append(span)
    known = {v for _, _, k, v, _ in items if k in ('addr', 'off')}  # an inline use of a named value: ported as it is
    for f in sorted(os.listdir(os.path.join(REPO, 'native', 'src'))):  # struct offsets written inline in code
        if not f.endswith('.cpp'):
            continue
        text = strip_comments(open(os.path.join(REPO, 'native', 'src', f)).read())
        for lo, hi in named_at[f]:
            text = text[:lo] + re.sub(r'[^\n]', ' ', text[lo:hi]) + text[hi:]
        for i, code in enumerate(text.split('\n'), 1):
            seen = set()
            # after 'x + ', ') + ', '(', ', ', '? ', ': ', '{', 'case ' or '== ' (masks and bounds are not offsets), or first on
            # its line (a table's next one): a table that is no named item is read number by number, whatever its type
            # a decimal of four digits or more only after '+ ' (holder + 2000)
            for base, x in re.findall(r'(?:\b(\w+(?:\(\))?) \+ |\) \+ |\(|, |\? |: |\{|\bcase |== |^\s*)(0x[0-9a-f]{3,8}|(?<=\+ )[1-9]\d{3,})\b', code):
                if x in seen:
                    continue
                seen.add(x)
                if int(x, 0) in known and (base in ('c', 'client()') or int(x, 0) >= 0x10000):
                    items.append(('%s:%d' % (f, i), x, 'named', int(x, 0), []))
                elif int(x, 0) in known:
                    continue
                elif base == 'g_base':  # a global of the library, written inline
                    items.append(('%s:%d' % (f, i), x, 'addr', int(x, 0), []))
                elif base in ('c', 'client()'):  # a Client offset
                    items.append(('%s:%d' % (f, i), x, 'inline', int(x, 0), ['client']))
                else:  # a struct offset, or an address of the library in a table (port_native tells them apart)
                    items.append(('%s:%d' % (f, i), x, 'lit', int(x, 0), []))
    text = open(os.path.join(REPO, 'tools', 'agent.py')).read()
    m = re.search(r'DATA_VADDR, DATA_END = (0x[0-9A-Fa-f]+), (0x[0-9A-Fa-f]+)(?: \+ (0x[0-9A-Fa-f]+))?', text)
    items.append(('agent.py', 'DATA_VADDR', 'section', int(m.group(1), 16), []))
    items.append(('agent.py', 'DATA_END', 'section', int(m.group(2), 16) + int(m.group(3) or '0', 16), []))  # apply_native writes the sum
    return name, ids, items


def struct_shifts(sites):
    """{old base: (new base, {old field: new field}, extent, sites)} of the sub-structs handed to callees by address.
    sites: [(old base, new base or None, old fields, new fields or None)], one per call site (fields relative to the
    base, as the callee reads them). The new base is the one most matched sites name (more than half), else None: the
    struct is undecided. A field maps to the new field its sites name: the same set read on both sides keeps every
    field, two sets of one size pair in order; a field no matched site names keeps its place."""
    by = defaultdict(list)
    for s in sites:
        by[s[0]].append(s)
    out = {}
    for b, ss in by.items():
        votes = Counter(nb for _b, nb, _o, _n in ss if nb is not None)
        ext = max((max(o) for _b, _nb, o, _n in ss if o), default=-1) + 8
        if ext <= 8 and not any(o for _b, _nb, o, _n in ss):
            continue  # nothing reads through it: no extent
        nb, c = votes.most_common(1)[0] if votes else (None, 0)
        if c * 2 <= sum(votes.values()):
            out[b] = (None, {}, ext, len(ss))
            continue
        fm = defaultdict(Counter)
        for _b, snb, o, n in ss:
            if snb != nb or n is None:
                continue
            if set(o) == set(n):
                for f in o:
                    fm[f][f] += 1
            elif len(o) == len(n):
                for f, g in zip(sorted(o), sorted(n)):
                    fm[f][g] += 1
        out[b] = (nb, {f: v.most_common(1)[0][0] for f, v in fm.items()}, ext, len(ss))
    return out


def apply_structs(rows, structs, member):
    """The rows (file, name, kind, old, new, how, votes) for which member(row) holds (the Client's fields) read
    through the innermost sub-struct covering them: the struct's new base plus the field's new place in it. The
    callee's reads do not say whose sub-struct it is (the same offset of another type is handed to calls too), so a
    struct reads its rows only when anchored: its well-voted rows (2 or more votes) give its shift by more votes than
    they give another. In an anchored struct every row takes the struct's reading (a stale field vote is overruled,
    never deciding against its struct); an undecided or unanchored struct leaves its rows as they are."""
    def read(v):
        bs = [b for b, s in structs.items() if b <= v < b + s[2]]
        if not bs:
            return None
        b = max(bs)
        nb, fm, ext, n = structs[b]
        if nb is None:
            return None
        moved = [g - f for f, g in fm.items() if g != f]
        if v - b not in fm and moved:
            return None  # its place is not read and the struct changed inside
        return b, nb + fm.get(v - b, v - b), n

    def well(r):
        return r[4] is not None and r[6] and ':' in r[6] and int(r[6].split()[0].split(':')[1]) >= 2
    reads = {i: read(r[3]) for i, r in enumerate(rows) if member(r)}
    weight = defaultdict(Counter)  # struct -> agree / disagree -> votes
    for i, rd in reads.items():
        if rd and well(rows[i]):
            weight[rd[0]][rows[i][4] == rd[1]] += int(rows[i][6].split()[0].split(':')[1])
    out = list(rows)
    for i, rd in reads.items():
        if not rd or weight[rd[0]][True] <= weight[rd[0]][False]:
            continue
        r = rows[i]
        b, val, n = rd
        tag = 'struct Client%+#x %+#x' % (b, val - r[3])
        if r[4] == val and r[6]:
            out[i] = r[:5] + ('%s, %s' % (r[5], tag), r[6])
        else:
            out[i] = r[:4] + (val, '%s (%d sites, anchored %d:%d)%s' % (
                tag, n, weight[b][True], weight[b][False], ', fields overruled' if r[6] and ':' in r[6] else ''), r[6])
    return out


def port_native(old, new, idx, lidx, fmap, items):
    """[(file, name, kind, old, new, how, votes)]."""
    data = [(va, va + size) for name, (va, _o, size) in old.sec.items() if name in ('.data', '.bss', '.data.rel.ro')]
    # a literal outside 'g_base + ' is an address when it is a function start or in a data section, else a struct offset
    items = [(f, n, ('addr' if v in old.funcset or any(a <= v < b for a, b in data) else 'inline') if k == 'lit' else k, v, c)
             for f, n, k, v, c in items]
    addr = {n: v for _, n, k, v, _ in items if k == 'addr'}
    rows, newaddr = [], {}
    for f, n, k, v, ctx in items:
        if k != 'addr':
            continue
        if v in fmap:
            rows.append((f, n, k, v, fmap[v][0], 'function ' + fmap[v][1], ''))
        else:
            votes, how = po.port(old, new, idx, v)
            if votes:
                best, c = votes.most_common(1)[0]
                rows.append((f, n, k, v, best if c * 2 > sum(votes.values()) else None, how,
                             ' '.join('%#x:%d' % kv for kv in votes.most_common(3))))
            else:
                rows.append((f, n, k, v, None, how, 'none'))
        newaddr[n] = rows[-1][4]
    cache = {}

    def uses():  # offset -> [(old function, how many offsets it uses)]
        if not cache:
            for g in old.funcs:
                lo, hi = po.func_range(old, g)
                offs = set(po.offsets(old, lo, hi).values())
                for o in offs:
                    cache.setdefault(o, []).append((g, len(offs)))
        return cache
    files_code = defaultdict(list)
    for f, n, k, v, ctx in items:
        if k == 'addr' and old.in_text(v):
            files_code[f].append(v)
    fm = {}

    def fields_of(g):
        if g not in fm:
            fm[g] = po.field_map(old, new, lidx, g)[1]
        return fm[g]
    for f, n, k, v, ctx in items:
        if k == 'inline':  # an offset written in code: the old functions using it vote (none: not a struct offset)
            votes = Counter()
            for g, _n in sorted(uses().get(v, []), key=lambda g: g[1])[:8]:
                for (a, b), c in fields_of(g).items():
                    if a == v:
                        votes[b] += c
            best, c = votes.most_common(1)[0] if votes else (v, 0)
            rows.append((f, n, k, v, best if not votes or c * 2 > sum(votes.values()) else None,
                         'fields' if votes else 'no struct access', ' '.join('%#x:%d' % kv for kv in votes.most_common(3))))
        elif k == 'off':  # votes of the functions its comment names, else of its file's code (field_map alignment)
            votes = Counter()
            for g in [c for c in ctx if old.in_text(c)] or files_code[f]:
                for (a, b), c in fields_of(g).items():
                    if a == v:
                        votes[b] += c
            if not votes:  # else of the functions that use it (up to 8, those using fewest offsets first)
                users = sorted(uses().get(v, []), key=lambda g: g[1])[:8]
                for g, _n in users:
                    for (a, b), c in fields_of(g).items():
                        if a == v:
                            votes[b] += c
            if votes:
                best, c = votes.most_common(1)[0]
                rows.append((f, n, k, v, best if c * 2 > sum(votes.values()) else None, 'fields',
                             ' '.join('%#x:%d' % kv for kv in votes.most_common(3))))
            else:
                rows.append((f, n, k, v, None if v >= 0x100 else v, 'fields', 'none' + (' (small: kept)' if v < 0x100 else '')))
        elif k == 'code':
            base = addr.get(n[:-4]) if n.endswith('Code') else None
            a = newaddr.get(n[:-4]) if base is not None else None
            if a is not None:
                j = (a - new.text_va) // 4
                rows.append((f, n, k, v, list(new.words[j:j + len(v)]), 'read at %#x' % a, ''))
            else:  # a prologue shared by several functions: kept when every address of the file still starts with it
                users = [(n2, w) for f2, n2, k2, w, _c in items if k2 == 'addr' and f2 == f and old.in_text(w)
                         and list(old.words[(w - old.text_va) // 4:][:len(v)]) == v]
                ok = bool(users) and all(newaddr.get(n2) is not None and
                                         list(new.words[(newaddr[n2] - new.text_va) // 4:][:len(v)]) == v for n2, _w in users)
                rows.append((f, n, k, v, v if ok else None, 'shared prologue ' + ('checked' if ok else 'differs'), ''))
        elif k == 'section':
            hit = None
            for s, (va, _, size) in old.sec.items():
                if va == v:
                    hit = (s, 0)
                elif va + size == v:
                    hit = (s, 1)
            if hit:
                va, _, size = new.sec[hit[0]]
                rows.append((f, n, k, v, va + size * hit[1], 'section %s %s' % (hit[0], 'end' if hit[1] else 'start'), ''))
            else:
                rows.append((f, n, k, v, None, 'section ?', ''))
    client = {(f, n) for f, n, k, v, ctx in items if k == 'inline' and ctx == ['client']}

    def group(r):  # the struct of an offset row, or None (a large kName offset is a Client one)
        if r[2] == 'off' and r[0] == 'game.cpp':
            return 'f' if r[1].startswith('k') and r[3] >= 0x10000 else r[1].split('_')[0]
        return 'f' if (r[0], r[1]) in client else None
    # a sub-struct of the Client handed to a callee by address moves as one block: its fields read through it
    targets = sorted(r[3] for r in rows if group(r) == 'f')
    sites, ncache, fcache = [], {}, {}

    def fields(elf, f, reg):
        if (id(elf), f, reg) not in fcache:
            fcache[(id(elf), f, reg)] = frozenset(po.arg_fields(elf, f, reg))
        return fcache[(id(elf), f, reg)]
    for g in old.funcs:
        lo, hi = po.func_range(old, g)
        near = [s for s in po.passed_structs(old, lo, hi)
                if bisect.bisect_left(targets, s[1]) < len(targets) and targets[bisect.bisect_left(targets, s[1])] - s[1] < 0x400]
        if not near:
            continue
        al = po.align(old, new, lidx, g)
        for i, b, reg, k in near:
            of = fields(old, po.bl_target(old.words[k], old.text_va + 4 * k), reg)
            j, nb, nf = al.get(i), None, None
            if j is not None and j + k - i < len(new.words) and (new.words[j + k - i] & 0xfc000000) == 0x94000000:
                nlo, nhi = po.func_range(new, new.text_va + 4 * j)
                if nlo not in ncache:
                    ncache[nlo] = po.offsets(new, nlo, nhi)
                nb = ncache[nlo].get(j)
                nf = fields(new, po.bl_target(new.words[j + k - i], new.text_va + 4 * (j + k - i)), reg)
            sites.append((b, nb, of, nf if nb is not None else None))
    rows = apply_structs(rows, struct_shifts(sites), lambda r: group(r) == 'f')
    # a struct moves in blocks: a field with fewer than 2 votes takes the shift of its nearest well-voted
    # neighbours in the same struct (game.cpp's prefix: f_ Client, wv_ WorldView, w_ Widget, ...): the one shift
    # they agree on (or the only side there is), or of two, the one its own votes name
    strong = defaultdict(list)
    for r in rows:
        if group(r) and r[4] is not None and ('struct' in r[5] or r[6] and int(r[6].split()[0].split(':')[1]) >= 2):
            strong[group(r)].append((r[3], r[4] - r[3]))
    for i, r in enumerate(rows):
        if not group(r) or 'struct' in r[5] or r[4] is not None and r[6] and int(r[6].split()[0].split(':')[1]) >= 2:
            continue
        xs = sorted(strong[group(r)])
        lo = [d for o, d in xs if o < r[3]][-1:]
        hi = [d for o, d in xs if o > r[3]][:1]
        shifts = set(lo + hi)
        voted = [int(t.split(':')[0], 16) - r[3] for t in r[6].split() if ':' in t]
        pick = shifts if len(shifts) == 1 else shifts & set(voted) if len(shifts & set(voted)) == 1 else ()
        for d in pick:
            rows[i] = r[:4] + (r[3] + d, 'neighbours %+#x' % d, r[6])
        if not pick and len(shifts) > 1 and r[4] is not None and not voted:  # nothing decides: say so
            rows[i] = r[:4] + (None, 'neighbours disagree (%s)' % ' '.join('%+#x' % d for d in sorted(shifts)), r[6])
    named = {}  # an inline use of a named value takes the named row's port (a Client offset or a large value)
    for r in rows:
        if r[2] in ('addr', 'off'):
            named.setdefault(r[3], set()).add((r[1], r[4]))
    for f, n, k, v, ctx in items:
        if k == 'named':
            ports = named.get(v, set())
            news = {w for _n, w in ports}
            rows.append((f, n, 'inline', v, news.pop() if len(news) == 1 else None,
                         'as ' + '/'.join(sorted(m for m, _w in ports)), ''))
    order = {(f, n): i for i, (f, n, *_rest) in enumerate(items)}
    return sorted(rows, key=lambda r: order[(r[0], r[1])])


def read_hand(path):
    """[(file, name, kind, value, reason)] of protmap/<build>/native-hand.tsv (absent: none); kind: text (an address in
    .text), data (one outside it), off (a struct offset), code (instruction words)."""
    if not os.path.exists(path):
        return []
    out = []
    for line in open(path):
        if line.startswith('#') or not line.strip():
            continue
        f, n, k, v, reason = line.rstrip('\n').split('\t', 4)
        out.append((f, n, k, [int(x, 16) for x in re.findall(r'0x[0-9a-f]+', v)] if k == 'code' else int(v, 16), reason))
    return out


def apply_hand(rows, hand):
    """The rows with each decided-by-hand row applied over the tool's own reading (how 'hand: <reason>', the tool's
    reading kept in votes), and the notes for rematch.txt: a hand row the evidence now contradicts (the tool decides
    another value), one it now gives too (the hand row can go), one naming no item."""
    at = {(r[0], r[1]): i for i, r in enumerate(rows)}
    out, contra, agree, missing = list(rows), [], [], []
    for f, n, _kind, v, reason in hand:
        i = at.get((f, n))
        if i is None:
            missing.append('%s %s' % (f, n))
            continue
        r = rows[i]
        tool = '%s %s' % (fmt(r[4]), r[5])
        if r[4] is not None and r[4] != v:
            contra.append('%s %s hand %s, tool %s' % (f, n, fmt(v), tool))
        elif r[4] == v:
            agree.append('%s %s' % (f, n))
        out[i] = r[:4] + (v, 'hand: ' + reason, ('tool: ' + tool + (' ' + r[6] if r[6] else '')))
    notes = []
    if hand:
        notes.append('native-hand.tsv: %d rows applied, %d the tool now gives too%s, %d the tool contradicts%s%s' % (
            len(hand) - len(missing), len(agree), (' (' + ', '.join(agree) + ')') if agree else '', len(contra),
            (': ' + '; '.join(contra)) if contra else '',
            ('; naming no item: ' + ', '.join(missing)) if missing else ''))
    return out, notes


def fmt(v):
    if v is None:
        return '?'
    if isinstance(v, list):
        return '{' + ', '.join('%#010x' % w for w in v) + '}'
    return '%#x' % v


def main(prev_dir, cur_dir, functions_only=False):
    old, new = po.Elf(os.path.join(prev_dir, 'osclient.so')), po.Elf(os.path.join(cur_dir, 'osclient.so'))
    prev, build = os.path.basename(prev_dir.rstrip('/')), os.path.basename(cur_dir.rstrip('/'))
    out, rec = os.path.join(cur_dir, 'match'), os.path.join(REPO, 'protmap', build)
    os.makedirs(out, exist_ok=True)
    idx = [po.Index(new, n) for n in (16, 32, 64)]
    fmap, added = match_functions(old, new, idx)
    hows = Counter(h for _, h in fmap.values())
    def body(elf, a):
        lo, hi = po.func_range(elf, a)
        return elf.norm[lo:hi]
    changed = [a for a, (b, h) in fmap.items() if body(old, a) != body(new, b)]
    changed_set = set(changed)
    with open(os.path.join(out, 'functions.tsv'), 'w') as f:
        f.write('# %s (ELF)\t%s (ELF)\thow\n' % (prev, build))
        for a in old.funcs:
            b, how = fmap.get(a, (None, 'none'))
            f.write('%#x\t%s\t%s\n' % (a, fmt(b), how + (' changed' if a in changed_set else '')))
    if functions_only:  # a record made before the build chain (242.3, 243): its function map alone, for match.py
        return
    os.makedirs(rec, exist_ok=True)
    summary = ['functions %s -> %s: %d old, %d new; matched %d (same %d, calls %d, window %d, order %d), of which '
               'code changed %d; unmatched old %d, new without a match %d' % (
                   prev, build, len(old.funcs), len(new.funcs), len(fmap), hows['same'], hows['calls'],
                   hows['window'], hows['order'], len(changed), len(old.funcs) - len(fmap), added)]

    pa = os.path.join(REPO, 'protmap', prev, 'anchors.json')
    if os.path.exists(pa):
        a = json.load(open(pa))
        def carry(ghidra):  # a function of the previous build (Ghidra address) in this one, or None
            d = int(ghidra, 0) - GBASE
            nd = fmap.get(d, (None,))[0]
            if nd is None:
                v = po.map_code(old, new, idx, d)
                nd = v.most_common(1)[0][0] if v else None
            return nd
        nd = carry(a['dispatcher'])
        rev = re.match(r'\d+', build).group(0)
        prev_rev = a.get('revision', re.match(r'\d+', prev).group(0))
        root = a['rsprot'] if rev == prev_rev else '~/src/rsprot-%s' % rev
        ref = '%s/protocol/osrs-%s/osrs-%s-android' % (root, rev, rev)
        na = {'so': cur_dir.replace(os.path.expanduser('~'), '~') + '/osclient.so',
              'project': cur_dir.replace(os.path.expanduser('~'), '~') + '/ghidra/osclient',
              'dispatcher': fmt(nd + GBASE) if nd is not None else '?', 'rsprot': root, 'prev': prev,
              'revision': rev}
        if a.get('extinfo'):  # the player and NPC extended-info readers
            na['extinfo'] = {k: fmt(carry(v) + GBASE) if carry(v) is not None else '?' for k, v in a['extinfo'].items()}
        if os.path.isdir(os.path.expanduser(ref)):
            na['reference'] = ref
        os.makedirs(os.path.join(REPO, 'protmap', build), exist_ok=True)
        json.dump(na, open(os.path.join(REPO, 'protmap', build, 'anchors.json'), 'w'), indent=1)
        summary.append('dispatcher %s -> %s (Ghidra), protmap/%s/anchors.json' % (a['dispatcher'], na['dispatcher'], build))

    sname, sid, items = native_items()
    sdir = next((os.path.join(os.path.dirname(cur_dir.rstrip('/')), e) for e in sorted(os.listdir(os.path.dirname(cur_dir.rstrip('/'))))
                 if os.path.exists(os.path.join(os.path.dirname(cur_dir.rstrip('/')), e, 'osclient.so')) and
                 build_id(os.path.join(os.path.dirname(cur_dir.rstrip('/')), e, 'osclient.so')) == sid), None)
    if sdir:
        src = po.Elf(os.path.join(sdir, 'osclient.so'))
        sfmap = fmap if sdir == prev_dir else match_functions(src, new, idx)[0]
        rows = port_native(src, new, idx, po.LooseIndex(new), sfmap, items)
        rows, notes = apply_hand(rows, read_hand(os.path.join(rec, 'native-hand.tsv')))
        summary += notes
        with open(os.path.join(rec, 'native.tsv'), 'w') as f:
            f.write('# native offsets %s (re/%s, build id %s) -> %s (build id %s)\n' % (sname, os.path.basename(sdir), sid,
                                                                                       build, build_id(os.path.join(cur_dir, 'osclient.so'))))
            f.write('# file\tname\tkind\t%s\t%s\thow\tvotes\n' % (sname, build))
            for r in rows:
                f.write('\t'.join([r[0], r[1], r[2], fmt(r[3]), fmt(r[4]), r[5], r[6]]) + '\n')
        gm = [r for r in rows if r[0] == 'game.cpp' and not r[1].startswith('k')]  # the Build fields
        bid = build_id(os.path.join(cur_dir, 'osclient.so'))
        vals = ', '.join(fmt(r[4]) if r[4] is not None else '/*?%s*/0' % r[1] for r in gm)
        with open(os.path.join(rec, 'native.inc'), 'w') as f:
            f.write('    {"%s",\n     {%s},\n     %s},\n' % (build, ', '.join('0x%s' % bid[i:i + 2] for i in range(0, 40, 2)), vals))
        pn = os.path.join(REPO, 'protmap', prev, 'native.tsv')
        if sdir != prev_dir and os.path.exists(pn):  # the same items carried through the previous build must agree
            pv = {(r[0], r[1]): r[4] for r in (line.rstrip('\n').split('\t') for line in open(pn) if line[0] != '#')}
            agree, differ = 0, []
            for r in rows:
                v = pv.get((r[0], r[1]))
                if r[2] != 'addr' or not v or v == '?' or r[4] is None:
                    continue
                v = int(v, 16)
                if v in fmap:
                    w = fmap[v][0]
                else:
                    votes, _h = po.port(old, new, idx, v)
                    w = votes.most_common(1)[0][0] if votes else None
                if w == r[4]:
                    agree += 1
                else:
                    differ.append(r[1])
            summary.append('native addresses carried through %s: %d agree with the direct port, %d differ%s' % (
                prev, agree, len(differ), (': ' + ' '.join(differ)) if differ else ''))
        unk = [r[1] for r in rows if r[4] is None]
        chg = sum(1 for r in rows if r[4] is not None and r[4] != r[3])
        summary.append('native offsets %s -> %s: %d items, %d changed, %d unchanged, %d undecided%s' % (
            sname, build, len(rows), chg, len(rows) - chg - len(unk), len(unk), (': ' + ' '.join(unk)) if unk else ''))
    open(os.path.join(rec, 'rematch.txt'), 'w').write('\n'.join(summary) + '\n')
    print('\n'.join(summary))


if __name__ == '__main__':
    if len(sys.argv) == 4 and sys.argv[1] == '--functions':
        sys.exit(main(sys.argv[2], sys.argv[3], True))
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
