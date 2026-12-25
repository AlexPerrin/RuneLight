#!/usr/bin/env python3
"""Android game-protocol mapping per official build (242r and 243 are revision-named records).

  protmap.py extract <rev>   size tables, constructor, decompiled dispatcher + senders, read/write sequences
  protmap.py match <rev>     opcode -> prot: size, field widths, carry-over from the previous revision, hand
  protmap.py check <rev>     static checks and the round-trip test; nonzero exit on a failure
  protmap.py extinfo <rev>   the player and NPC extended-info blocks (anchors.json "extinfo") into extinfo.tsv
  protmap.py generate <rev>  enum rows and the docs table from mapping.tsv
  protmap.py all <rev>       the five in order (a failing check exits nonzero after generate)
  protmap.py module <build>  the generated RSProt Android module in protmap/<build>/module, compared with the reference
  protmap.py check-module <build> <module dir>   an RSProt Android module against the build's tables (checkmod.py)
  protmap.py explain <build> <side> <opcode>    one opcode's parse: code read, fields and their statements, round-trip
                                                 (explain.py; the first step when a row looks wrong)
  protmap.py compile <build> [<module dir>]      the generated module compiled against RSProt (compile.py; module runs it)
  protmap.py rename <from> <to> <file>...        RSProt sources renamed in place by protmap/renames.tsv, in one pass
                                                 (rename.py, the one applier; match.py reads a previous revision through it)

<rev> is a build (243.3) or a record (242r, 243). Inputs: protmap/<rev>/anchors.json ({so, project, program, dispatcher, rsprot,
prev, revision}; tools/protmap/re-build.sh <build> <previous build> writes it from the previous build's by function matching)
and protmap/<rev>/hand.tsv (by-hand rows). "revision" (default: the leading digits of <rev>) names RSProt's
protocol/osrs-<revision>. Bulky work (decompiled C, objdump) goes under re/protmap/<rev>/.
"""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
REPO = os.path.abspath(os.path.join(HERE, '..', '..'))

import checkmod  # noqa: E402
import compile as compile_  # noqa: E402
import explain  # noqa: E402
import extinfo  # noqa: E402
import module  # noqa: E402
import rename  # noqa: E402
import extract  # noqa: E402
import match  # noqa: E402
import rsprot  # noqa: E402
import validate  # noqa: E402


def anchors(rev):
    a = json.load(open(os.path.join(REPO, 'protmap', rev, 'anchors.json')))
    a.setdefault('revision', re.match(r'\d+', rev).group(0))
    for k in ('so', 'project', 'rsprot'):
        a[k] = os.path.expanduser(a[k])
    return a


def main(cmd, rev):
    a, failed = anchors(rev), False
    rec = os.path.join(REPO, 'protmap', rev)
    work = os.path.join(os.path.expanduser(a.get('work', '~/osrs-plugins-reverse/re/protmap')), rev)
    rs = rsprot.Rev(a['rsprot'], a['revision'])
    if cmd in ('extract', 'all'):
        x = extract.extract(work, a['so'], a['project'], a.get('program', 'osclient.so'), int(a['dispatcher'], 0),
                            list(rs.s2c.values()), list(rs.c2s.values()))
        json.dump({k: v for k, v in x.items() if k not in ('s2c', 'c2s')}, open(os.path.join(rec, 'tables.json'), 'w'),
                  indent=1, sort_keys=True)
        with open(os.path.join(rec, 'extracted.tsv'), 'w') as f:
            f.write(extract.tsv(x))
    if cmd in ('match', 'all'):
        match.run(rec, work, rs, a.get('prev'), a['revision'])
    if cmd in ('extinfo', 'all') and a.get('extinfo'):
        extinfo.run(rec, work, a['project'], a['extinfo'], a.get('reference') and os.path.expanduser(a['reference']),
                    a.get('prev'), rs.desktop)
    if cmd in ('check', 'all'):
        failed = validate.run(rec, work, rs, a['revision'])
    if cmd == 'module':
        if a.get('reference'):
            module.seed_roles(rec, rs, os.path.expanduser(a['reference']), a.get('prev'), work)
        counts = module.generate(rec, work, rs, a.get('reference') and os.path.expanduser(a['reference']))
        ok, report = compile_.run(a['rsprot'], a['revision'], work, os.path.join(rec, 'module'))
        module.record_compile(rec, report)
        print(counts, '\n'.join(report))
        if not ok:
            sys.exit(1)
    if cmd in ('generate', 'all'):
        match.generate(rec, rev)
    if failed:  # after generate: a failing check never leaves the generated files stale
        sys.exit(1)


if __name__ == '__main__':
    if len(sys.argv) == 5 and sys.argv[1] == 'explain':
        a = anchors(sys.argv[2])
        work = os.path.join(os.path.expanduser(a.get('work', '~/osrs-plugins-reverse/re/protmap')), sys.argv[2])
        print('\n'.join(explain.run(sys.argv[2], sys.argv[3], int(sys.argv[4]), os.path.join(REPO, 'protmap', sys.argv[2]),
                                     work, rsprot.Rev(a['rsprot'], a['revision']),
                                     a.get('reference') and os.path.expanduser(a['reference']))))
        sys.exit(0)
    if len(sys.argv) in (3, 4) and sys.argv[1] == 'compile':
        a = anchors(sys.argv[2])
        work = os.path.join(os.path.expanduser(a.get('work', '~/osrs-plugins-reverse/re/protmap')), sys.argv[2])
        ok, report = compile_.run(a['rsprot'], a['revision'], work, sys.argv[3] if len(sys.argv) == 4 else
                                  os.path.join(REPO, 'protmap', sys.argv[2], 'module'))
        print('\n'.join(report))
        sys.exit(0 if ok else 1)
    if len(sys.argv) > 4 and sys.argv[1] == 'rename':
        print('\n'.join('renamed ' + p for p in rename.files(sys.argv[2], sys.argv[3], sys.argv[4:])))
        sys.exit(0)
    if len(sys.argv) == 4 and sys.argv[1] == 'check-module':
        sys.exit(checkmod.main(sys.argv[2], sys.argv[3], REPO))
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
