#!/usr/bin/env python3
"""apply_native.py <build>: port the client's native sources to <build> from protmap/<build>/native.tsv and native.inc.

native.tsv names every native offset of the sources (rematch.py): a named row (file, constant name) or a row at a
source line (file:line, the literal it reads), with its value in the build the sources target and in <build>. This
writes <build>'s values into the sources:
  game.cpp's kBuilds         replaced by native.inc (the Build entry of <build>)
  game.cpp  kNAME  ...        a constexpr beside it, as in every other file
  file  NAME   addr/off/code  `NAME = <old>` -> `NAME = <new>` in native/src/<file> (agent.py: tools/agent.py)
  file:line    inline/addr    the literal <old> on that line -> <new>
Refuses (nothing written) when a row's old value is not where native.tsv says, or a row is undecided ('?'), unless
--decide NAME=VALUE (a source line row: file:line=VALUE) gives it, decided against Ghidra by the porter.
"""
import os
import re
import sys

REPO = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))


def path_of(f):
    return os.path.join(REPO, 'tools', f) if f.endswith('.py') else os.path.join(REPO, 'native', 'src', f)


def main(argv):
    if not argv or argv[0].startswith('-'):
        sys.exit(__doc__)
    build, decide = argv[0], {}
    for a in argv[1:]:
        if a.startswith('--decide='):
            k, v = a[len('--decide='):].rsplit('=', 1)
            decide[k] = v
        else:
            sys.exit('unknown argument %s' % a)
    rec = os.path.join(REPO, 'protmap', build)
    rows = [l.rstrip('\n').split('\t') for l in open(os.path.join(rec, 'native.tsv')) if not l.startswith('#')]
    files, errors, changed = {}, [], 0
    at_line = {}  # file:line -> {its literal: the new one}, written in one pass: a table's new value is its neighbour's old one

    def text(f):
        if f not in files:
            files[f] = open(path_of(f)).read().split('\n')
        return files[f]

    for r in rows:
        where, name, kind, old, new = r[:5]
        if new == '?':
            new = decide.get(where if ':' in where else name) or decide.get('%s=%s' % (where, old))
            if new is None:
                errors.append('%s %s undecided (--decide=%s=VALUE)' % (where, old, where if ':' in where else name))
                continue
        if old == new or (where == 'game.cpp' and not name.startswith('k')):
            continue  # unchanged, or a Build field (native.inc); game.cpp's kNames are its constexprs
        if ':' in where:
            at_line.setdefault(where, {})[name.lower()] = new
            continue
        lines = text(where)
        if kind == 'section':  # agent.py's data bounds: DATA_VADDR, DATA_END = <start>, <end expression>
            idx = next((i for i, l in enumerate(lines) if re.match(r'DATA_VADDR, DATA_END = ', l)), None)
            if idx is None:
                errors.append('%s: no DATA_VADDR, DATA_END line' % where)
                continue
            start, end = re.match(r'DATA_VADDR, DATA_END = (.*?), (.*)$', lines[idx]).groups()
            vals = {'DATA_VADDR': start, 'DATA_END': end}
            if eval(vals[name], {}) != int(old, 16):
                errors.append('%s %s: %s is not %s' % (where, name, vals[name], old))
                continue
            vals[name] = new
            lines[idx] = 'DATA_VADDR, DATA_END = %s, %s' % (vals['DATA_VADDR'], vals['DATA_END'])
            changed += 1
            continue
        pat = re.compile(r'(\b%s(?:\[\d*\])?\s*=\s*)%s' % (re.escape(name), re.escape(old)), re.I)
        hits = [i for i, l in enumerate(lines) if pat.search(l)]
        if len(hits) != 1:
            errors.append('%s %s = %s: %d places' % (where, name, old, len(hits)))
            continue
        lines[hits[0]] = pat.sub(lambda m: m.group(1) + new, lines[hits[0]])
        changed += 1
    for where, new in at_line.items():
        f, line = where.split(':')
        lines, i = text(f), int(line) - 1
        put = set()
        def literal(m):
            x = m.group().lower()
            if x in new:
                put.add(x)
            return new.get(x, m.group())
        line = re.sub(r'(?<![0-9A-Za-z_])(?:0[xX][0-9a-fA-F]+|\d+)(?![0-9A-Za-z_])', literal, lines[i])
        for x in new.keys() - put:
            errors.append('%s: %s not on the line: %s' % (where, x, lines[i].strip()))
        lines[i] = line
        changed += len(put)
    g = text('game.cpp')
    s = next((i for i, l in enumerate(g) if l.startswith('constexpr Build kBuilds[] = {')), None)
    e = next((i for i in range(s or 0, len(g)) if g[i] == '};'), None) if s is not None else None
    if s is None or e is None:
        errors.append('game.cpp: no kBuilds table')
    else:
        g[s + 1:e] = open(os.path.join(rec, 'native.inc')).read().rstrip('\n').split('\n')
    if errors:
        sys.exit('nothing written:\n  ' + '\n  '.join(errors))
    for f, lines in files.items():
        with open(path_of(f), 'w') as out:
            out.write('\n'.join(lines))
    print('%s: %d values written, kBuilds = native.inc' % (build, changed))


if __name__ == '__main__':
    main(sys.argv[1:])
