"""extract: a revision's size tables, packet constructor, decompiled dispatcher and senders, and the
client's own read / write sequence of every opcode, into protmap/<rev>/extracted.json.

Addresses: ELF in the .so and objdump; Ghidra = ELF + 0x100000.
"""
import json
import os
import re
import struct
import subprocess
from collections import Counter

import cparse

GHIDRA = os.environ.get('GHIDRA_HEADLESS', os.path.expanduser('~/tools/ghidra_12.1.4_PUBLIC/support/analyzeHeadless'))
SCRIPTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'ghidra_scripts')
GBASE = 0x100000


def size_table(so, desktop, n):
    """(file offset, distance) of the n-entry int32 table nearest desktop's sizes as a multiset.
    n is the client's own bound (dispatcher cases / constructor opcodes). Ties go to a start some
    pointer in the file names (the GOT entry's relocation addend)."""
    data = open(so, 'rb').read()
    vals = struct.unpack_from('<%di' % (len(data) // 4), data)
    want, cands = Counter(desktop), []
    i = 0
    while i < len(vals):
        if not -2 <= vals[i] <= 255:
            i += 1
            continue
        j = i
        while j < len(vals) and -2 <= vals[j] <= 255:
            j += 1
        if j - i >= n:
            c = Counter(vals[i:i + n])
            for a in range(i, j - n + 1):
                if a > i:
                    c[vals[a - 1]] -= 1
                    c[vals[a + n - 1]] += 1
                d = sum((c - want).values()) + sum((want - c).values())
                cands.append((d, 4 * a))
        i = j
    d = min(c[0] for c in cands)
    tied = [a for e, a in cands if e == d]
    named = [a for a in tied if struct.pack('<Q', a) in data]
    return (named or tied)[0], d


def table(so, off, n):
    return list(struct.unpack_from('<%di' % n, open(so, 'rb').read(), off))


def dis(so):
    """objdump of the .so (cached beside it)."""
    out = so + '.protmap.dis'
    if not os.path.exists(out):
        with open(out, 'w') as f:
            subprocess.run(['aarch64-linux-gnu-objdump', '-d', '--no-show-raw-insn', so], stdout=f, check=True)
    return out


def call_sites(dis_path):
    """{target: [(site, w0 immediate or None)]} of every bl, the opcode found by walking back to mov w0."""
    lines = open(dis_path).read().split('\n')
    out = {}
    bl = re.compile(r'^\s*([0-9a-f]+):\s+bl\s+(?:0x)?([0-9a-f]+)\b')
    for i, line in enumerate(lines):
        m = bl.match(line)
        if not m:
            continue
        op = None
        for j in range(i - 1, max(0, i - 40), -1):
            w = re.search(r'\smov\s+w0,\s*(?:#(0x[0-9a-f]+|\d+)|wzr)', lines[j])
            if w:
                op = int(w.group(1), 0) if w.group(1) else 0
                break
            if re.search(r'\s(ret|bl|b)\s', lines[j]) or re.search(r'\s(mov|ldr|add|orr)\s+[wx]0,', lines[j]):
                break
        out.setdefault(int(m.group(2), 16), []).append((int(m.group(1), 16), op))
    return out


def constructor(sites, n):
    """The callee whose literal first arguments cover the most distinct opcodes below n."""
    def cover(t):
        return len({op for _, op in sites[t] if op is not None and op < n})
    return max(sites, key=cover)


def decompile(rev_dir, project, program, so, addrs):
    """Decompile.java over Ghidra addresses into <rev_dir>/re/decomp (read-only project)."""
    os.makedirs(rev_dir, exist_ok=True)
    cmd = [GHIDRA, os.path.dirname(project), os.path.basename(project), '-process', program, '-noanalysis',
           '-readOnly', '-scriptPath', SCRIPTS, '-postScript', 'Decompile.java'] + ['0x%x' % a for a in addrs]
    with open(os.path.join(rev_dir, 'decompile.log'), 'w') as log:
        subprocess.run(cmd, cwd=rev_dir, stdout=log, stderr=subprocess.STDOUT, check=True)


def buffer_vars(text):
    """B / P of the dispatcher: the base and position most loads use (`*(T *)(B + P)`)."""
    pairs = Counter(re.findall(r'\*\(\w+ \*\)\((\w+) \+ (\w+)\)', text))
    (b, p), _ = pairs.most_common(1)[0]
    return b, p


def fingerprint(text):
    """Code with addresses, large numbers and local names erased: the carry-over key. Numbers below 0x100
    stay (a model type, a flag's byte offset: what tells twin handlers apart); struct offsets and addresses
    shift between revisions. Comments, declarations and register shuffles (`v = v;`, CONCAT44) are dropped."""
    t = re.sub(r'/\*.*?\*/', '', text, flags=re.S)  # Ghidra's warnings
    t = re.sub(r'(FUN|DAT|PTR|LAB|switchD|caseD|code)_[0-9a-f_A-Za-z]+', 'X', t)
    t = re.sub(r'0x[0-9a-f]+|\b\d+\b', lambda m: m.group(0) if int(m.group(0), 16 if m.group(0).startswith('0x') else 10) < 0x100 else 'N', t)
    t = re.sub(r'\b[a-zA-Z]+Var\d+|\b[a-zA-Z]+Stack_[0-9a-f]+|\blocal_[0-9a-f]+|\bparam_\d+|\bp+[a-zA-Z]+\d+', 'v', t)
    t = re.sub(r'\b(?!goto\b|return\b)[a-zA-Z_]\w*\s+\**\s*\w+(?:\s*\[\w+\])?;', '', t)  # declarations
    t = ' '.join(t.split())
    return re.sub(r'v = (v|[^;]*CONCAT44\([^;]*\));\s?', '', t)


def arg_index(body, fn, off):
    """Which argument of the call to fn is the buffer object (the stack variable at offset off)."""
    m = re.search(r'\b%s\(([^;]*)\);' % fn, body)
    if not m or not off:
        return 0
    for i, a in enumerate(cparse._top_split(m.group(1))):
        if re.fullmatch(r'&?\w+_%s' % off, a.strip()):
            return i
    return 0


SMART = r"if \(\w+ < '\\0'\) \{\s*\*\(long \*\)\(%s \+ 0x18\) = \w+ \+ 2;"


def callee_reads(cdec, fn, argi, depth=0):
    """What fn, given the buffer object as argument argi, reads: 'str' (bytes scanned to the terminator), 'smart'
    (a byte, or two when its top bit is set), 'huffman' (a smart length, then bytes decoded in a loop), a list of
    fields (a fixed read, spliced into the handler's sequence), or 'call FUN_x: why' (what stops the extractor). A
    function that reads nothing itself and hands the buffer to one other function is that function."""
    if fn.startswith('INLINE_'):  # a read the handler makes inline (cparse.inline_smart)
        return fn[7:].lower()
    f = os.path.join(cdec, fn[4:] + '.c')
    if not os.path.exists(f):
        return 'call %s: not decompiled' % fn
    t = re.sub(r'/\*.*?\*/', '', open(f).read(), flags=re.S)
    body = t[t.find('{'):]
    prm = 'param_%d' % (argi + 1)
    pos = '*(long *)(%s + 0x18)' % prm
    if re.search(r"\(%s \+ 0x10\)" % prm, body) and re.search(r"[!=]= '\\0'", body) and body.count('\n') < 150 \
            and 'switch' not in body:  # a small function scanning the bytes for the terminator
        return 'str'
    if pos not in body and '*(ulong *)(%s + 0x18)' % prm not in body:
        passed = []
        for m in re.finditer(r'\b(FUN_[0-9a-f]+)\(([^;]*)\)', body):
            k = [i for i, a in enumerate(cparse._top_split(m.group(2))) if re.fullmatch(r'(?:\(\w+ \*?\))?%s' % prm, a.strip())]
            if k:
                passed.append((m.group(1), k[0]))
        if len(passed) == 1 and depth < 3:
            r = callee_reads(cdec, passed[0][0], passed[0][1], depth + 1)
            return r if not isinstance(r, str) or not r.startswith('call ') else 'call %s: through %s' % (fn, r[5:])
        return 'call %s: %s' % (fn, 'hands the buffer to %d functions (%s)' % (len(passed), ', '.join(p for p, _ in passed))
                                if passed else 'reads no byte of the buffer')
    loop = re.search(r'\bdo \{|\bwhile \(|\bfor \(', body)
    if re.search(SMART % re.escape(prm), body):
        return 'huffman' if loop else 'smart'
    if loop:
        return 'call %s: reads the buffer in a loop (entries or the rest of the packet)' % fn
    b = body.replace('*(long *)(%s + 0x10)' % prm, 'BUFB').replace(pos, 'BUFP')
    seq = cparse.Seq({'BUFB': 'B', 'BUFP': 'P'})
    for st in cparse.statements(b):
        seq.step(st)
    fl = cparse.fields(seq)
    end = seq.sym.get('BUFP', 'P')
    size = int(end[1:] or 0) if re.fullmatch(r'P\d*', end) else None
    if fl and size and match_complete(fl, size):
        return [list(x) for x in sorted(fl)]
    return 'call %s: a fixed read the extractor does not read whole (%s, position %s)' % (fn, fmt(fl) or 'no fields', end)


def callee_writes(cdec, fn, argi, depth=0):
    """What fn, given a sender's buffer object as argument argi, writes: 'str' (bytes copied then a 0), 'smart' (a
    byte, or two with the top bit set, by the value), 'huffman' (a smart length, then the encoder handed the buffer),
    (stores, size) of a fixed write ({offset: (width, value)}, its parameters by name, spliced in by Seq.helper_call),
    or 'call FUN_x: why' (what stops the extractor). A function that writes nothing itself and hands the buffer to one
    other function is that function."""
    f = os.path.join(cdec, fn[4:] + '.c')
    if not os.path.exists(f):
        return 'call %s: not decompiled' % fn
    t = re.sub(r'/\*.*?\*/', '', open(f).read(), flags=re.S)
    body = t[t.find('{'):]
    prm = 'param_%d' % (argi + 1)
    b = re.sub(r'\*\((?:long|ulong) \*\)\(%s \+ 0x10\)' % prm, 'BUFB', body)
    b = re.sub(r'\*\((?:long|ulong) \*\)\(%s \+ 0x18\)' % prm, 'BUFP', b)
    if 'BUFP' not in b:
        passed = []
        for m in re.finditer(r'\b(FUN_[0-9a-f]+)\(([^;]*)\)', body):
            k = [i for i, a in enumerate(cparse._top_split(m.group(2))) if re.fullmatch(r'(?:\(\w+ \*?\))?%s' % prm, a.strip())]
            if k:
                passed.append((m.group(1), k[0]))
        if len(passed) == 1 and depth < 3:
            r = callee_writes(cdec, passed[0][0], passed[0][1], depth + 1)
            return r if not isinstance(r, str) or not r.startswith('call ') else 'call %s: through %s' % (fn, r[5:])
        return 'call %s: %s' % (fn, 'hands the buffer to %d functions (%s)' % (len(passed), ', '.join(p for p, _ in passed))
                                if passed else 'writes no byte of the buffer')
    if re.search(r'memcpy\(\(void \*\)\(BUFB \+ BUFP\)', b) and re.search(r'\(BUFB \+ \w+\) = 0;', b):
        return 'str'
    smart = re.search(r'< 0x80\)', b) and re.search(r'\| 0x8000', b)
    if smart:
        return 'huffman' if re.search(r'\bFUN_[0-9a-f]+\([^;]*\b%s \+ 0x10\)' % prm, body) else 'smart'
    if re.search(r'\bdo \{|\bwhile \(|\bfor \(', b):
        return 'call %s: writes the buffer in a loop' % fn
    seq = cparse.Seq({'BUFB': 'B', 'BUFP': 'P'}, write=True)
    for st in cparse.statements(b):
        seq.step(st)
    end = seq.sym.get('BUFP', 'P')
    size = int(end[1:] or 0) if re.fullmatch(r'P\d*', end) else None
    cover = sorted((k, w) for k, (w, _) in seq.stores.items())
    if cover and size and cover[0][0] == 0 and sum(w for _, w in cover) == size and \
            all(a[0] + a[1] == c[0] for a, c in zip(cover, cover[1:])):
        return dict(seq.stores), size
    return 'call %s: a fixed write the extractor does not read whole (%s, position %s)' % (
        fn, ' '.join('%d:w%d' % kw for kw in cover) or 'no stores', end)


def match_complete(fields, size):
    fields = sorted(fields)
    return all(n for _, _, n in fields) and sum(w for _, w, _ in fields) == size and fields[0][0] == 0 and \
        all(a[0] + a[1] == b[0] for a, b in zip(fields, fields[1:]))


def splice(segs, got):
    """The handler's segments and calls with each fixed read a callee makes (a list of fields) joined into the
    segments around it (offsets continued); the other calls kept."""
    out, calls = [list(map(list, segs[0]))], []
    for g, seg in zip(got, segs[1:]):
        if isinstance(g, list):
            cur = out[-1]
            n = max((k + w for k, w, _ in cur), default=0)
            cur += [[k + n, w, t] for k, w, t in g]
            n = max((k + w for k, w, _ in cur), default=0)
            cur += [[k + n, w, t] for k, w, t in seg]
        else:
            calls.append(g)
            out.append(list(map(list, seg)))
    return out, calls


def extract(rev_dir, so, project, program, dispatcher, desktop_s2c, desktop_c2s, decomp=None):
    sites = call_sites(dis(so))
    ctor = constructor(sites, len(desktop_c2s) + 32)
    c_n = max(op for _, op in sites[ctor] if op is not None and op < len(desktop_c2s) + 32) + 1
    decomp = decomp or os.path.join(rev_dir, 're', 'decomp')
    disp_file = os.path.join(decomp, '%08x.c' % dispatcher)
    want = [dispatcher] + [s + GBASE for s, _ in sites[ctor]]
    if not os.path.exists(disp_file):
        decompile(rev_dir, project, program, so, want)
    text = open(disp_file).read()
    s_n = max(cparse.cases(text)) + 1
    s_off, s_d = size_table(so, desktop_s2c, s_n)
    c_off, c_d = size_table(so, desktop_c2s, c_n)
    s_sizes, c_sizes = table(so, s_off, s_n), table(so, c_off, c_n)
    b, p = buffer_vars(text)
    sym = cparse.prologue_sym(text, b, p)
    s2c, own = {}, {op: body.split('joined_r')[0] for op, body in cparse.cases(text).items() if op < s_n}
    callees = {op: re.findall(r'\bFUN_([0-9a-f]+)\(', body) for op, body in own.items()}
    cdec = os.path.join(rev_dir, 'callees', 're', 'decomp')
    need = sorted({a for c in callees.values() for a in c if not os.path.exists(os.path.join(cdec, a + '.c'))})
    if need:
        decompile(os.path.join(rev_dir, 'callees'), project, program, so, [int(a, 16) for a in need])

    def callee_fp(a):  # a stub case (`FUN_x(buf, len)`) differs from its twin only in what it calls
        f = os.path.join(cdec, a + '.c')
        return ' '.join(fingerprint(open(f).read()).split()[:300]) if os.path.exists(f) else ''
    cut = {}
    for op, body in own.items():  # the tail after a joined_r label is code shared with other cases
        s2c[op] = {'size': s_sizes[op], 'fields': cparse.read_layout(body, sym),
                   'fp': ' | '.join([fingerprint(body)] + [callee_fp(a) for a in callees[op]])}
        segs, calls = cparse.read_tokens(body, sym, b)
        if calls:
            cut[op] = (body, [(segs, calls)] + cparse.read_tokens(body, sym, b, paths=True))
    obj = cparse.buffer_object(b)
    for _ in range(4):  # the functions the buffer is handed on to, decompiled as they are found
        got = {op: [[callee_reads(cdec, a, arg_index(body, a, obj)) for a in calls] for _, calls in vs]
               for op, (body, vs) in cut.items()}
        need = sorted({m for g in got.values() for v in g for r in v if isinstance(r, str)
                       for m in re.findall(r'(FUN_[0-9a-f]+): not decompiled', r)})
        if not need:
            break
        decompile(os.path.join(rev_dir, 'callees'), project, program, so, [int(a[4:], 16) for a in need])
    for op, (body, vs) in cut.items():
        spliced = [splice(segs, g) for (segs, _), g in zip(vs, got[op])]
        s2c[op]['segments'], s2c[op]['calls'] = spliced[0]
        paths = []
        for v in spliced[1:]:
            if v not in paths:
                paths.append(v)
        if len(paths) > 1:  # the handler branches between reads: each path is compared
            s2c[op]['variants'] = paths
    for op in range(s_n):
        s2c.setdefault(op, {'size': s_sizes[op], 'fields': [], 'fp': '', 'nocase': True})
    ctor_name = 'FUN_%08x' % (ctor + GBASE)
    c2s = {op: {'size': c_sizes[op], 'senders': []} for op in range(c_n)}
    files = [f for f in sorted(os.listdir(decomp)) if f != '%08x.c' % (ctor + GBASE)]
    texts = {f: open(os.path.join(decomp, f)).read() for f in files}
    texts = {f: t for f, t in texts.items() if ctor_name + '(' in t}
    for _ in range(4):  # the write helpers senders hand the buffer to, decompiled as they are found
        need = set()

        def writer(fn, argi):
            r = callee_writes(cdec, fn, argi)
            need.update(re.findall(r'(FUN_[0-9a-f]+): not decompiled', r) if isinstance(r, str) else [])
            return r
        found = {f: cparse.senders(t, ctor_name, writer=writer) for f, t in texts.items()}
        if not need:
            break
        decompile(os.path.join(rev_dir, 'callees'), project, program, so, [int(a[4:], 16) for a in sorted(need)])
    for f, t in texts.items():
        fp = fingerprint(t)
        for i, (op, fl, g, toks) in enumerate(found[f]):
            if op < c_n:
                sd = {'func': f[:-2], 'idx': i, 'fields': fl, 'fp': fp, 'guard': g,
                      'tokens': var_tokens(toks, c_sizes[op])}
                if getattr(toks, 'variants', None) and c_sizes[op] < 0:
                    sd['paths'] = [var_tokens(t, c_sizes[op]) for t in toks.variants]
                c2s[op]['senders'].append(sd)
    for op, e in c2s.items():  # a var-size packet's token sequence, when every sender (every path of each) writes the same one
        seqs = [t for sd in e['senders'] for t in (sd.get('paths') or [sd.get('tokens')])]
        toks = [json.dumps(t) for t in seqs if t]
        if toks and len(toks) == len(seqs) and len(set(toks)) == 1:
            e['segments'], e['calls'] = json.loads(toks[0])
        elif toks and len(toks) == len(seqs):  # each sender or path its own sequence: each is compared
            e['variants'] = [json.loads(t) for t in sorted(set(toks))]
        elif e['size'] < 0 and e['senders']:
            e['why'] = 'the senders write different sequences' if len(set(toks)) > 1 else \
                'no store after the constructor call' if not any(sd['fields'] for sd in e['senders']) else \
                'the size header is not one field at the start (%s)' % fmt(e['senders'][0]['fields'][:3])
    site_ops = Counter(op for _, op in sites[ctor])
    for op in range(c_n):
        c2s[op]['sites'] = site_ops.get(op, 0)
    out = {'so': os.path.basename(so), 'size': os.path.getsize(so),
           's2c_table': [s_off, s_n, s_d], 'c2s_table': [c_off, c_n, c_d],
           'constructor': ctor + GBASE, 'dispatcher': dispatcher, 'buffer': [b, p],
           'nonliteral_sites': sum(1 for _, op in sites[ctor] if op is None), 's2c': s2c, 'c2s': c2s}
    json.dump(out, open(os.path.join(rev_dir, 'extracted.json'), 'w'), indent=1, sort_keys=True)
    return out


def var_tokens(toks, size):
    """A var-size C->S sender's (segments, calls) without its size header (the first 1 or 2 bytes the sender
    writes: the payload's length), or None for a fixed-size packet or a header not written as one field."""
    if size >= 0:
        return None
    segs, calls = toks
    h = -size
    head = [f for f in segs[0] if f[0] < h]
    if [(k, w) for k, w, _ in head] not in ([(0, h)], [(k, 1) for k in range(h)]):
        return None
    return [[(k - h, w, t) for k, w, t in segs[0] if k >= h]] + segs[1:], calls


def fmt(fields):
    return ' '.join('%d:%s' % (k, n or 'w%d?' % w) for k, w, n in fields)


def tsv(x):
    """The extracted tables, one row per opcode: side, opcode, size, the client's fields (offset:transform)."""
    rows = ['# side\topcode\tsize\tclient fields (offset:transform; w<n>? = width n, transform not read)']
    for op in sorted(x['s2c'], key=int):
        e = x['s2c'][op]
        rows.append('s2c\t%s\t%d\t%s' % (op, e['size'], 'no case' if e.get('nocase') else fmt(e['fields'])))
    for op in sorted(x['c2s'], key=int):
        e = x['c2s'][op]
        rows.append('c2s\t%s\t%d\t%s' % (op, e['size'], ' | '.join(fmt(s['fields']) for s in e['senders']) or
                                         ('no sender' if not e['sites'] else 'sender not decompiled')))
    return '\n'.join(rows) + '\n'
