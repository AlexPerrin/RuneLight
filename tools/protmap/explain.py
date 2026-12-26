"""explain: one opcode's parse on demand, the first step when a row of mapping.tsv or check.md looks wrong.

  protmap.py explain <build> <s2c|c2s> <opcode>

Prints the row (prot, size, how it was identified, its note), then the code the extractor read: a S->C opcode's
dispatcher case (function, Ghidra address, decompiled file) or each C->S sender (function, call index, menu op,
decompiled file) with the dominating code before the constructor call and the code after it that the parse used;
each field with its transform and the decompiled statements it came from; and the round-trip of the module's codec
(anchors.json reference) against the client's fields.
"""
import json
import os
import random
import re

import cparse
import extract
import match
import rsprot
import validate


class Traced(cparse.Seq):
    """A Seq that remembers, per statement, the buffer offsets it read or stored and the uses it added."""

    def __init__(self, *a, **k):
        super().__init__(*a, **k)
        self.log = []

    def step(self, st):
        loads, stores, uses = set(self.loads), set(self.stores), len(self.uses)
        super().step(st)
        new = {k for k in set(self.loads) - loads} | {k for k in set(self.stores) - stores}
        for u in self.uses[uses:]:
            new |= {int(k) for k in re.findall(r'R(\d+)w\d+', u)}
        if new:
            self.log.append((st, new))


def sources(seq, fields):
    """{offset: [statements]} of each field: the statements that touched its bytes."""
    out = {}
    for k, w, _ in fields:
        out[k] = [st for st, keys in seq.log if keys & set(range(k, k + w))]
    return out


def lines(text, sts):
    """The statements' line numbers in text (first match of each)."""
    flat = text.split('\n')
    got = []
    for st in sts:
        head = st[:40]
        n = next((i + 1 for i, ln in enumerate(flat) if head and head in ' '.join(ln.split())), None)
        got.append('%s%s' % (('line %d: ' % n) if n else '', st[:110]))
    return got


def show_fields(fl, seq, text, out):
    src = sources(seq, fl)
    for k, w, t in sorted(fl):
        out.append('    %3d  %-8s %s' % (k, t or 'w%d?' % w, ('\n' + ' ' * 18).join(lines(text, src[k][:3])) or '(no statement)'))


def run(build, side, op, rec, work, rs, reference=None):
    x = json.load(open(os.path.join(work, 'extracted.json')))
    rows = {(r[0], int(r[1])): r for r in match.read_tsv(os.path.join(rec, 'mapping.tsv'))}
    r = rows.get((side, op))
    e = x[side].get(str(op))
    out = ['%s %s %d: %s' % (build, side, op, '%s, size %s, %s%s' % (r[2], r[3], r[4], ' (%s)' % r[6] if r[6] else '')
                              if r else 'no row in mapping.tsv')]
    if e is None:
        return out + ['  the extractor has no entry for it']
    decomp = os.path.join(work, 're', 'decomp')
    if side == 's2c':
        f = os.path.join(decomp, '%08x.c' % x['dispatcher'])
        text = open(f).read()
        b, p = x['buffer']
        sym = cparse.prologue_sym(text, b, p)
        body = cparse.cases(text).get(op)
        out.append('  handler: dispatcher FUN_%08x (Ghidra 0x%x) case %d, %s' % (
            x['dispatcher'], x['dispatcher'], op, f.replace(os.path.expanduser('~'), '~')))
        if body is None:
            return out + ['  no case for it']
        own = body.split('joined_r')[0]
        callees = re.findall(r'\bFUN_([0-9a-f]+)\(', own)
        if callees:
            out.append('  calls: ' + ', '.join('FUN_%s (%s)' % (c, os.path.join(work, 'callees', 're', 'decomp', c + '.c')
                                                              .replace(os.path.expanduser('~'), '~')) for c in callees))
        if own != body:
            out.append('  code after the joined_r label is shared with other cases: not read as this case\'s')
        s = Traced(sym)
        for st in cparse.statements(own):
            s.step(st)
        fl = cparse.fields(s)
        out.append('  fields (offset, transform, the statements it came from):')
        show_fields(fl, s, text, out)
        client = [tuple(f) for f in e['fields']]
    else:
        client = match.client_fields(e)
        for sn in e['senders']:
            f = os.path.join(decomp, sn['func'] + '.c')
            text = open(f).read()
            out.append('  sender: FUN_%s (Ghidra 0x%s) call %d%s, %s' % (
                sn['func'], sn['func'].lstrip('0'), sn['idx'], '' if sn.get('guard') is None else ', menu op %d' % sn['guard'],
                f.replace(os.path.expanduser('~'), '~')))
            trace = []
            cdec = os.path.join(work, 'callees', 're', 'decomp')
            cparse.senders(text, 'FUN_%08x' % x['constructor'], Traced, trace,
                           writer=lambda fn, i: extract.callee_writes(cdec, fn, i))
            calls = [t for t in trace if any(o == op for o, _ in t[0])]
            if not calls:
                out.append('    the constructor call for this opcode was not found')
                continue
            ops, s, dom, after = calls[min(sn['idx'], len(calls) - 1)] if len(calls) > 1 else calls[0]
            dsts = list(cparse.statements(dom))
            asts = list(cparse.statements(after))
            out.append('    dominating code used (%d statements before the call; last 3): %s' % (
                len(dsts), ' | '.join(d[:70] for d in dsts[-3:])))
            out.append('    code after the call used (%d statements): %s' % (len(asts), ' | '.join(a[:70] for a in asts[:6])))
            fl = cparse.write_fields(s)
            helpers = [h for h in (re.findall(r'\b(FUN_[0-9a-f]+)\([^;]*&?\b\w+_%s\b' % s.hobj, after) if s.hobj else [])
                       if not str(extract.callee_writes(cdec, h, 0)).endswith('writes no byte of the buffer')]
            if helpers:
                out.append('    write helpers given the buffer: %s' % ', '.join(
                    '%s (%s)' % (h, os.path.join(cdec, h[4:] + '.c').replace(os.path.expanduser('~'), '~')) for h in helpers))
            if s.calls:
                out.append('    the sequence is cut at: %s' % ', '.join(f for _, f in s.calls))
            out.append('    fields (offset, transform, the statements it came from):')
            show_fields(fl, s, text, out)
    out.append('  client layout used by match: %s' % (extract.fmt(sorted(client)) or '(none)'))
    if r and reference:  # the same row check as protmap check, against the codec the server uses
        rs.android = reference
        codec, toks, fb = rs.server_codecs()
        a = json.load(open(os.path.join(rec, 'anchors.json')))
        key = (side, r[2])
        res, why = validate.row_check(side, op, r[2], int(r[3]), e, codec.get(key), toks.get(key, 'none'),
                                      validate.context(work, x, a, rs), random.Random(build))
        segs = e.get('segments')
        out.append('  round-trip: %s%s; codec%s %s%s' % (
            res if res in ('pass', 'fail') else 'not run', '' if res == 'pass' else ' (%s)' % why,
            ' (%s)' % fb[key] if key in fb else '', ' '.join(t or '?' for t in codec.get(key) or []) or '(none)',
            '; tokens %s, client segments %s calls %s' % (show_tokens(toks.get(key)), [extract.fmt(sg) for sg in segs],
                                                         e.get('calls'))
            if segs is not None else ', client %s' % ' '.join(t or '?' for _, _, t in sorted(client))))
        for i, (vs, vc) in enumerate(e.get('variants') or []):
            out.append('    %s %d: segments %s calls %s' % ('sender sequence' if side == 'c2s' else 'handler path', i + 1,
                                                          [extract.fmt(sg) for sg in vs], vc))
    return out


def show_tokens(t):
    """A codec's tokens as text: the sequence, or a branching codec's reason and each of its paths."""
    if isinstance(t, rsprot.Branches):
        return '%s; paths: %s' % (t, ' | '.join(' '.join(p) for p in t.paths) or '(none read)')
    if isinstance(t, str):
        return t
    return ' '.join(map(str, t or [])) or '(none)'
