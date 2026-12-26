"""match: each Android opcode to a prot, cheapest evidence first, and generate the per-revision record.

  size       the only Android opcode of its size against the only desktop prot of that size
  widths     the client's field widths (in order) equal exactly one remaining desktop prot's
  carry-over the previous build's row at the same opcode (same_code: same revision and layout, or the same code),
             else the previous
             build's opcode with the most similar code (best first, same size); two candidates within MARGIN of
             each other are a near-tie, never decided by the code alone
  layout     a near-tie settled by the payload: the client's multi-byte fields (a zone stub's read in the zone
             function's case) equal exactly one of the tied prots' desktop codec's
  by hand    a row of hand.tsv (a person's decision, with its reason)
  dead       no dispatcher case / no sender, and no hand row
  open       none of the above (a near-tie with no distinguishing fact included): listed with its candidates
"""
import difflib
import json
import os
import re
from collections import defaultdict

import extinfo
import rename
import rsprot

SIDES = ('s2c', 'c2s')


def complete(fields, size):
    """The client's layout covers every byte once, in order, with known transforms."""
    if size < 0 or any(n is None for _, _, n in fields):
        return False
    fields = sorted(fields)
    return sum(w for _, w, _ in fields) == size and all(a[0] + a[1] == b[0] for a, b in zip(fields, fields[1:])) and \
        (not fields or fields[0][0] == 0)


def client_fields(e):
    if 'senders' in e:
        ok = [s['fields'] for s in e['senders'] if complete(s['fields'], e['size'])]
        return ok[0] if ok else (e['senders'][0]['fields'] if e['senders'] else [])
    return e['fields']


def fps(e):
    if 'senders' in e:
        return ['%s %s' % ('i%d' % s['idx'] if s.get('guard') is None else 'g%d' % s['guard'], s['fp'])
                for s in e['senders']]
    return [e['fp']] if e.get('fp') else []


def similarity(a, b):
    best = 0
    for x in a:
        for y in b:
            ta, tb = x.split(), y.split()
            if ta[0] != tb[0] and ta[0][0] == tb[0][0] == 'g':
                continue  # senders selected by different menu ops (cparse.guard) are different packets
            sm = difflib.SequenceMatcher(None, ta, tb, autojunk=False)
            if sm.real_quick_ratio() > best and sm.quick_ratio() > best:
                best = max(best, sm.ratio())
    return best


def same_code(e, pe, same_revision):
    """Two builds' entries of one opcode that are one prot. Builds of one revision talk to one server, so its
    opcodes are theirs: the size and the client's layout agreeing is enough (Ghidra types a changed function's
    unchanged code differently, so their fingerprints differ). Across revisions the code itself must be equal
    (fingerprints and layout): an unchanged handler or sender (twins included)."""
    if client_fields(e) != client_fields(pe) or bool(e.get('nocase')) != bool(pe.get('nocase')):
        return False
    if same_revision:
        return True
    a, b = fps(e), fps(pe)
    return bool(a) and sorted(a) == sorted(b)


def successor(prot, size, pool):
    """prot's name in pool ({name: size}) at this size: itself, else the one prot of its base name
    (RSProt versions a prot whose layout changes: OPLOC1 -> OPLOC1_V2, and adds OPLOC1_V3 beside it)."""
    if pool.get(prot) == size:
        return prot
    base = re.sub(r'_V\d+$', '', prot)
    c = [p for p, sz in pool.items() if sz == size and re.sub(r'_V\d+$', '', p) == base]
    return c[0] if len(c) == 1 else None


def read_tsv(path):
    if not os.path.exists(path):
        return []
    return [line.rstrip('\n').split('\t') for line in open(path) if line.strip() and not line.startswith('#')]


MARGIN = 0.05  # two candidates' code similarities this close are a near-tie: the code alone does not tell them apart


def pick(cand, used_op, margin=MARGIN):
    """Best-first over [(similarity, op, previous op, prot)] (from 0.5). The ops and prots joined by candidates
    within margin of the best one form a group, solved as an assignment (each op at most one prot, each prot at
    most one op, the highest total similarity): an op's pair is taken when the best assignment without that pair
    is worse by more than margin; otherwise the op is a near-tie, taken by none. Returns (taken, near-tie groups)."""
    cand = sorted(cand, reverse=True)
    used_op, used_prot, taken, groups = set(used_op), set(), [], []
    for sc, op, pop, prot in cand:
        if sc < 0.5 or op in used_op or prot in used_prot:
            continue
        live = [c for c in cand if c[0] >= max(0.5, sc - margin) and c[1] not in used_op and c[3] not in used_prot]
        gops, gprots, grown = {op}, {prot}, True
        while grown:
            grown = False
            for c in live:
                if (c[1] in gops or c[3] in gprots) and not (c[1] in gops and c[3] in gprots):
                    gops.add(c[1])
                    gprots.add(c[3])
                    grown = True
        best = {}
        for c in cand:
            if c[1] in gops and c[3] in gprots and c[0] >= 0.5 and c[0] > best.get((c[1], c[3]), (0,))[0]:
                best[(c[1], c[3])] = c
        score = {k: c[0] for k, c in best.items()}
        total, pairs = assign_max(score)
        tied = sorted(gops - {k[0] for k in pairs})
        for k in pairs:
            without = dict(score)
            del without[k]
            if total - assign_max(without)[0] > margin:
                taken.append(best[k])
            else:
                tied.append(k[0])
        if tied:
            groups.append([c for k, c in sorted(best.items()) if k[0] in tied])
        used_op |= gops
        used_prot |= gprots
    return taken, groups


def assign_max(score):
    """(total, [(op, prot)]): the assignment of the highest total over score ({(op, prot): similarity}), each op and
    each prot used at most once (Hungarian method on a square matrix padded with zero-score slots)."""
    ops = sorted({o for o, _ in score})
    prots = sorted({p for _, p in score})
    n = len(ops) + len(prots)
    cost = [[-score.get((ops[i], prots[j]), -1e3) if i < len(ops) and j < len(prots) else 0.0
             for j in range(n)] for i in range(n)]
    INF = float('inf')
    u, v, p, way = [0.0] * (n + 1), [0.0] * (n + 1), [0] * (n + 1), [0] * (n + 1)
    for i in range(1, n + 1):
        p[0], j0 = i, 0
        minv, used = [INF] * (n + 1), [False] * (n + 1)
        while True:
            used[j0] = True
            i0, delta, j1 = p[j0], INF, 0
            for j in range(1, n + 1):
                if not used[j]:
                    cur = cost[i0 - 1][j - 1] - u[i0] - v[j]
                    if cur < minv[j]:
                        minv[j], way[j] = cur, j0
                    if minv[j] < delta:
                        delta, j1 = minv[j], j
            for j in range(n + 1):
                if used[j]:
                    u[p[j]] += delta
                    v[j] -= delta
                else:
                    minv[j] -= delta
            j0 = j1
            if p[j0] == 0:
                break
        while j0:
            j1 = way[j0]
            p[j0] = p[j1]
            j0 = j1
    pairs = [(ops[p[j] - 1], prots[j - 1]) for j in range(1, n + 1)
             if p[j] and p[j] - 1 < len(ops) and j - 1 < len(prots) and (ops[p[j] - 1], prots[j - 1]) in score]
    return sum(score[k] for k in pairs), pairs


def wide(widths):
    return sorted(w for w in widths if w and w > 1)


def desk_wide(lay):
    """The multi-byte widths a desktop codec writes or reads (its fixed-width calls; a loop's entry counted once)."""
    return wide(rsprot.width(t[1:]) for t in lay[0] if t) if lay and lay[0] else None


def client_wide(side, op, e, zone):
    """The multi-byte widths the client reads or writes for op: a zone stub's from its zone function case."""
    fn, stubs, zlay = zone
    if side == 's2c' and op in stubs:
        return wide(w for _, w, _ in zlay.get(stubs[op], (0, []))[1])
    return wide(w for _, w, _ in client_fields(e))


def zone_cite(side, op, zone):
    fn, stubs, zlay = zone
    if side != 's2c' or op not in stubs:
        return ''
    return ' (the dispatcher passes %d to the zone function %s; its case %d reads %s)' % (
        stubs[op], fn[4:], stubs[op], ' '.join('%d:%s' % f[::2] for f in zlay.get(stubs[op], (0, []))[1]))


def settle(client, desk):
    """{op: prot} where an op's multi-byte widths equal exactly one prot's and no other op's equal that prot's."""
    fit = {}
    for o, cw in client.items():
        c = [p for p, dw in desk.items() if cw and dw is not None and dw == cw]
        if len(c) == 1 and sum(1 for o2, cw2 in client.items() if cw2 == cw) == 1:
            fit[o] = c[0]
    return fit


def own_code(side, e, fmap=None):
    """What an op's code says of it alone: a handler's case text (the dispatcher case before its callees), or a
    sender's functions and call indices (a previous build's carried into this one through fmap)."""
    if side == 's2c':
        return e.get('fp', '').split(' | ')[0] or None
    snd = tuple(sorted(('%08x' % fmap[int(sn['func'], 16)] if fmap is not None and int(sn['func'], 16) in fmap else
                        (None if fmap is not None else sn['func']), sn['idx']) for sn in e.get('senders', [])))
    return snd if snd and all(f for f, _ in snd) else None


def functions(rec, prev):
    """{previous build's function: this build's} (Ghidra addresses) from rematch.py's functions.tsv, or None."""
    try:
        so = json.load(open(os.path.join(rec, 'anchors.json')))['so']
        path = os.path.join(os.path.dirname(os.path.expanduser(so)), 'match', 'functions.tsv')
        lines = open(path).read().split('\n')
    except (OSError, KeyError, ValueError):
        return None
    pa = os.path.join(rec, '..', prev or '', 'anchors.json')
    pso = json.load(open(pa)).get('so') if prev and os.path.exists(pa) else None
    if not prev or lines[0].split(' ')[1:2] not in ([prev], [os.path.basename(os.path.dirname(pso or ''))]):
        return None
    out = {}
    for ln in lines[1:]:
        f = ln.split('\t')
        if len(f) >= 2 and f[1].startswith('0x'):
            out[int(f[0], 16) + 0x100000] = int(f[1], 16) + 0x100000
    return out


def near_tie(side, group, ops, px, got, free, lay, zone, fmap, prev):
    """Settle a near-tie group [(similarity, op, previous op, prot)] by facts of the code, never by the scores:
      code     a sender carried through the function map (fmap) is the previous build's sender of exactly one prot;
      sibling  a C->S op whose sender function sends only identified ops of one other family is not of the group;
               a S->C case's own code (before its callees) is closer to one prot's than to any other by MARGIN
      layout   the client's multi-byte fields equal exactly one of the family's prots' desktop codec's
      rest     the one op and prot of the group left once the others are settled
    Yields (op, prot or None, how, note); an op of no fact is open naming its candidates; an op left with no
    candidate of the group is released to the other rules."""
    gprots = sorted({c[3] for c in group})
    family = {re.sub(r'_V\d+$', '', p) for p in gprots}
    gops = sorted({c[1] for c in group})
    done, out = {}, []

    def named(o):
        return ', '.join('%s (%s %s %d, %.2f)' % (p, prev, side, pop, sc) for sc, o2, pop, p in group if o2 == o)

    if side == 'c2s':
        if fmap is not None:
            for o in gops:
                mine = own_code(side, ops[o])
                c = sorted({c[3] for c in group if mine and own_code(side, px[side][str(c[2])], fmap) == mine})
                if len(c) == 1:
                    done[o] = (c[0], 'code', 'its sender (function %s, call %d) is the previous build\'s %s sender '
                               '(rematch function map)' % (ops[o]['senders'][0]['func'], ops[o]['senders'][0]['idx'], c[0]))
        sent = defaultdict(set)
        for o, (p, how, _) in got.items():
            if how not in ('open', 'dead'):
                for sn in ops[o]['senders']:
                    sent[sn['func']].add(re.sub(r'_V\d+$', '', p))
        for o in [o for o in gops if o not in done]:
            fams = [sent[sn['func']] for sn in ops[o]['senders']]
            if any(len(f) == 1 and not f & family for f in fams):  # a function of one other family's senders
                gops.remove(o)
                group = [c for c in group if c[1] != o]
    else:
        score, why = {}, {}
        for sc, o, pop, p in group:
            a, b = own_code(side, ops[o]) or '', own_code(side, px[side][str(pop)]) or ''
            r = difflib.SequenceMatcher(None, a.split(), b.split(), autojunk=False).ratio() if a and b else 0
            if r > score.get((o, p), -1):
                score[(o, p)], why[(o, p)] = r, a
        total, pairs = assign_max(score)
        for k in pairs:
            rest = dict(score)
            del rest[k]
            if total - assign_max(rest)[0] > MARGIN:
                done[k[0]] = (k[1], 'code', 'its case code (%s) is %s\'s (%.2f; any other assignment %.2f less)' % (
                    why[k], k[1], score[k], total - assign_max(rest)[0]))
    if len(set(p for p, _, _ in done.values())) < len(done):
        done = {}
    pool = sorted(p for p in free if re.sub(r'_V\d+$', '', p) in family and any(free[p] == ops[o]['size'] for o in gops))
    fit = settle({o: client_wide(side, o, ops[o], zone) for o in gops if o not in done},
                 {p: desk_wide(lay.get(p)) for p in pool if p not in {d[0] for d in done.values()}})
    for o, p in fit.items():
        done[o] = (p, 'layout', 'its multi-byte fields %s are %s\'s alone%s' % (
            ' '.join('p%d' % w for w in client_wide(side, o, ops[o], zone)), p, zone_cite(side, o, zone)))
    rest = [o for o in gops if o not in done]
    left = [p for p in gprots if p not in {d[0] for d in done.values()}]
    if len(rest) == 1 and len(left) == 1 and len(gops) == len(gprots) and any(c[1] == rest[0] and c[3] == left[0] for c in group):
        done[rest[0]] = (left[0], 'code', 'the rest of its group, the others settled by their own code or layout')
    taken = {d[0] for d in done.values()}
    for o in gops:
        if o in done:
            p, how, why = done[o]
            out.append((o, p, how, 'near-tie (%s); %s' % (named(o), why)))
        elif any(c[1] == o and c[3] not in taken for c in group):
            out.append((o, None, 'open', 'near-tie, no distinguishing fact read: %s' % named(o)))
    return out


def zone_of(work, x):
    try:
        return extinfo.zone_layouts(work, x['dispatcher'])
    except (OSError, KeyError, ValueError, IndexError):
        return None, {}, {}


def run(rec, work, rs, prev, revision=None):
    x = json.load(open(os.path.join(work, 'extracted.json')))
    hand = {(r[0], int(r[1], 0)): (r[2], r[3] if len(r) > 3 else '') for r in read_tsv(os.path.join(rec, 'hand.tsv'))}
    pmap, px = {}, None
    if prev:
        pmap = {(r[0], int(r[1])): r for r in read_tsv(os.path.join(rec, '..', prev, 'mapping.tsv'))}
        pa = os.path.join(rec, '..', prev, 'anchors.json')  # the RSProt names the previous record is in
        span = (re.match(r'\d+', prev).group(0), revision or re.match(r'\d+', os.path.basename(rec)).group(0))
        names = ((json.load(open(pa)).get('revision') if os.path.exists(pa) else None) or span[0], span[1])
        ren = rename.table(names[0], names[1], os.path.join(rec, '..', 'renames.tsv'), classes=False)
        for r in pmap.values():  # a previous build of another revision: its prots in this revision's RSProt names
            r[2] = rename.name(r[2], ren)
        px = json.load(open(os.path.join(work, '..', prev, 'extracted.json')))
    rows = {}
    for side in SIDES:
        desk = rs.s2c if side == 's2c' else rs.c2s
        lay = rs.enc if side == 's2c' else rs.dec
        ops = {int(k): v for k, v in x[side].items()}
        free = dict(desk)
        zone = zone_of(work, x) if side == 's2c' else (None, {}, {})
        fmap = functions(rec, prev) if side == 'c2s' else None
        released = set()
        got = {}

        def take(op, prot, how, note=''):
            got[op] = (prot, how, note)
            free.pop(prot, None)

        for op in ops:  # a hand row wins: applied first, its prot leaves the pool
            if (side, op) in hand:
                prot, note = hand[(side, op)]
                prot = successor(prot, ops[op]['size'], desk) or prot
                take(op, prot if prot != 'dead' else 'OP_%d' % op, 'by hand' if prot != 'dead' else 'dead', note)
        for op, e in sorted(ops.items()) if px else ():  # the previous build's row where the code is unchanged
            r, pe = pmap.get((side, op)), px[side].get(str(op))
            prot = r and r[4] not in ('dead', 'open') and successor(r[2], e['size'], free)
            # opcodes move across revisions: when another opcode's code is as close to the previous entry (a twin,
            # as the two 1-byte clan full-request senders), the same opcode is no evidence
            twin = span[0] != span[1] and pe and any(
                o != op and x2['size'] == e['size'] and client_fields(x2) == client_fields(e) and
                similarity(fps(x2), fps(pe)) >= 1 - MARGIN for o, x2 in ops.items())
            if op not in got and prot and pe and pe['size'] == e['size'] and \
                    not twin and same_code(e, pe, span[0] == span[1]):
                take(op, prot, 'carry-over', 'from %s %s %d (same opcode, %s)' % (
                    prev, side, op, 'same revision, same layout' if span[0] == span[1] else 'same code'))
        changed = True
        while changed:
            changed = False
            by_size, dsz = defaultdict(list), defaultdict(list)
            for op, e in ops.items():
                if op not in got and not e.get('nocase') and not ('senders' in e and not e['senders'] and not e['sites']):
                    by_size[e['size']].append(op)  # an opcode the client never handles / sends stays dead
            for prot, sz in free.items():
                dsz[sz].append(prot)
            for sz, a in by_size.items():
                if len(a) == 1 and len(dsz.get(sz, [])) == 1:
                    take(a[0], dsz[sz][0], 'size')
                    changed = True
            if changed:
                continue
            for op in sorted(ops):
                e = ops[op]
                if op in got or op not in by_size[e['size']] or not complete(client_fields(e), e['size']):
                    continue
                w = sorted(f[1] for f in client_fields(e))
                c = [p for p in dsz.get(e['size'], []) if lay.get(p) and None not in lay[p][0] and
                     sorted(int(t[1]) for t in lay[p][0]) == w]
                rivals = [o for o in by_size[e['size']] if o != op and complete(client_fields(ops[o]), ops[o]['size'])
                          and sorted(f[1] for f in client_fields(ops[o])) == w]
                if len(c) == 1 and not rivals:
                    take(op, c[0], 'widths')
                    changed = True
            if px and not changed and side == 'c2s':
                # carry-over by menu op: a function that picks its sender by menu op (cparse.guard) is the
                # previous revision's function whose prots, at the same menu ops, all have a free successor
                pfun, cur = defaultdict(dict), defaultdict(list)
                for pop, pe in px[side].items():
                    r = pmap.get((side, int(pop)))
                    for snd in pe['senders']:
                        if r and snd.get('guard') is not None:
                            pfun[snd['func']][snd['guard']] = (r[2], int(pop))
                for op, e in ops.items():
                    for snd in e['senders'] if op not in got else []:
                        if snd.get('guard') is not None:
                            cur[snd['func']].append((snd['guard'], op))
                for f, sel in sorted(cur.items()):
                    if len({g for g, _ in sel}) < 2:
                        continue
                    fits = []
                    for pf, gp in pfun.items():
                        names = [successor(gp[g][0], ops[op]['size'], free) if g in gp else None for g, op in sel]
                        if all(names) and len(set(names)) == len(names):
                            fits.append((pf, names))
                    if len(fits) == 1:
                        pf, names = fits[0]
                        for (g, op), prot in zip(sel, names):
                            take(op, prot, 'carry-over', 'from %s %s %d (menu op %d)' % (prev, side, pfun[pf][g][1], g))
                        changed = True
                        break
            if px and not changed:  # a prot both revisions handle outside the dispatcher (PACKET_GROUP_START)
                for pop, pe in sorted(px[side].items()):
                    r = pmap.get((side, int(pop)))
                    if not pe.get('nocase') or not r or r[4] == 'dead':
                        continue
                    c = [op for op, e in ops.items() if op not in got and e.get('nocase') and
                         successor(r[2], e['size'], free)]
                    if len(c) == 1:
                        take(c[0], successor(r[2], ops[c[0]]['size'], free), 'carry-over',
                             'from %s %s %s (no dispatcher case in either)' % (prev, side, pop))
                        changed = True
            if px and not changed:
                pops = {int(k): v for k, v in px[side].items()}
                cand = []
                for op in ops:
                    if op in got or op in released or not fps(ops[op]):
                        continue
                    for pop, pe in pops.items():
                        r = pmap.get((side, pop))
                        prot = r and successor(r[2], ops[op]['size'], free)
                        if not prot or not fps(pe):
                            continue
                        cand.append((similarity(fps(ops[op]), fps(pe)), op, pop, prot))
                taken, groups = pick(cand, set(got))
                for sc, op, pop, prot in taken:
                    take(op, prot, 'carry-over', 'from %s %s %d (%.2f)' % (prev, side, pop, sc))
                    changed = True
                for group in groups:
                    for o, prot, how, note in near_tie(side, group, ops, px, got, free, lay, zone, fmap, prev):
                        if prot:
                            take(o, prot, how, note)
                        else:
                            got[o] = ('OP_%d' % o, 'open', note)
                        changed = True
                    released.update(c[1] for c in group if c[1] not in got)  # left to the other rules
        for op, e in ops.items():
            if op in got:
                continue
            if e.get('nocase') or ('senders' in e and not e['senders'] and not e['sites']):
                got[op] = ('OP_%d' % op, 'dead', 'no dispatcher case' if side == 's2c' else 'no sender')
            else:
                c = sorted(p for p, sz in free.items() if sz == e['size'])
                got[op] = ('OP_%d' % op, 'open', 'candidates: ' + (' '.join(c) or 'none'))
        for op, (prot, how, note) in got.items():
            f = sorted(client_fields(ops[op]))
            rows[(side, op)] = [side, str(op), prot, str(ops[op]['size']), how,
                                ' '.join('%d:%s' % (k, n or 'w%d?' % w) for k, w, n in f), note]
    with open(os.path.join(rec, 'mapping.tsv'), 'w') as out:
        out.write('# side\topcode\tprot\tsize\tidentified\tclient layout (offset:transform)\tnote\n')
        for k in sorted(rows):
            out.write('\t'.join(rows[k]) + '\n')
    return rows


def generate(rec, rev):
    """Kotlin enum rows of both prot enums and the docs table, from mapping.tsv."""
    rows = read_tsv(os.path.join(rec, 'mapping.tsv'))
    var = {'-1': 'Prot.VAR_BYTE', '-2': 'Prot.VAR_SHORT'}
    with open(os.path.join(rec, 'enums.kt.txt'), 'w') as f:
        for side, enum in (('s2c', 'AndroidGameServerProt'), ('c2s', 'AndroidGameClientProt')):
            f.write('// %s rows (rev %s), generated by tools/protmap from mapping.tsv\n' % (enum, rev))
            for r in sorted((r for r in rows if r[0] == side), key=lambda r: int(r[1])):
                tail = '' if r[4] not in ('dead', 'open') else ' // %s: %s' % (r[4], r[6])
                f.write('    %s(%s, %s),%s\n' % (r[2], r[1], var.get(r[3], r[3]), tail))
    with open(os.path.join(rec, 'mapping.md'), 'w') as f:
        f.write('# Android protocol %s (generated by tools/protmap from mapping.tsv)\n\n' % rev)
        for side, title in (('s2c', 'Server->client'), ('c2s', 'Client->server')):
            f.write('## %s\n\n| Opcode | Prot | Size | Identified | Client layout |\n|---|---|---|---|---|\n' % title)
            for r in sorted((r for r in rows if r[0] == side), key=lambda r: int(r[1])):
                f.write('| %s | %s | %s | %s | %s |\n' % (r[1], r[2], r[3], r[4], r[5] or '-'))
            f.write('\n')
