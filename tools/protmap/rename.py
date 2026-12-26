"""RSProt's renames between the versions two revisions map against (protmap/renames.tsv), applied in one pass.

A span carries chains (242 -> 243: OPLOCT_V1 -> V2 and V2 -> V3); applied one rename after another a name moves twice
and two prots swap, so every name is mapped from the original once: table() builds {old: new} for a span, name() and
text() look each original name up a single time. A span that maps two names to one is refused.

  protmap.py rename <from> <to> <file>...   an RSProt module's sources renamed in place (prot and class names)
"""
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
TSV = os.path.join(HERE, '..', '..', 'protmap', 'renames.tsv')


def rows(path=TSV):
    if not os.path.exists(path):
        return []
    return [line.rstrip('\n').split('\t') for line in open(path) if line.strip() and not line.startswith('#')]


def table(frm, to, path=TSV, classes=True):
    """{old: new} of the span frm -> to: prot names, and with classes the class names (a codec class is its
    own row). Raises ValueError when two names of the span map to one, or one name to two."""
    m = {}

    def put(a, b):
        if a in m and m[a] != b:
            raise ValueError('renames.tsv %s -> %s: %s maps to both %s and %s' % (frm, to, a, m[a], b))
        m[a] = b

    for r in rows(path):
        if tuple(r[:2]) != (str(frm), str(to)):
            continue
        if len(r) > 3 and r[2] != '-':
            put(r[2], r[3])
        if classes and len(r) > 5 and r[4] != '-':
            put(r[4], r[5])
    seen = {}
    for a, b in m.items():
        if b in seen:
            raise ValueError('renames.tsv %s -> %s: %s and %s both map to %s' % (frm, to, seen[b], a, b))
        seen[b] = a
    return m


def name(n, tab):
    return tab.get(n, n)


def text(s, tab):
    """Every whole-word name of tab in s replaced from the original in one pass (no name moved twice)."""
    if not tab:
        return s
    rx = re.compile(r'\b(' + '|'.join(sorted(map(re.escape, tab), key=len, reverse=True)) + r')\b')
    return rx.sub(lambda mo: tab[mo.group(1)], s)


def files(frm, to, paths, path=TSV):
    tab = table(frm, to, path)
    out = []
    for p in paths:
        s = open(p).read()
        t = text(s, tab)
        if t != s:
            open(p, 'w').write(t)
            out.append(p)
    return out
