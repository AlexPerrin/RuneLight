#!/usr/bin/env python3
"""Android game-protocol mapping per official build (242r and 243 are revision-named records).

  protmap.py extract <rev>   size tables, constructor, decompiled dispatcher + senders, read/write sequences
  protmap.py match <rev>     opcode -> prot: size, field widths, carry-over from the previous revision, hand
  protmap.py check <rev>     static checks and the round-trip test; nonzero exit on a failure
  protmap.py extinfo <rev>   the player and NPC extended-info blocks (anchors.json "extinfo") into extinfo.tsv
  protmap.py generate <rev>  enum rows and the docs table from mapping.tsv
  protmap.py all <rev>       the five in order
  protmap.py module <build>  the generated RSProt Android module in protmap/<build>/module, compared with the reference
  protmap.py check-module <build> <module dir>   an RSProt Android module against the build's tables (checkmod.py)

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
import extinfo  # noqa: E402
import module  # noqa: E402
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
    a = anchors(rev)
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
                    a.get('prev'))
    if cmd in ('check', 'all'):
        if validate.run(rec, work, rs, a['revision']):
            sys.exit(1)
    if cmd == 'module':
        if a.get('reference'):
            module.seed_roles(rec, rs, os.path.expanduser(a['reference']), a.get('prev'), work)
        print(module.generate(rec, work, rs, a.get('reference') and os.path.expanduser(a['reference'])))
    if cmd in ('generate', 'all'):
        match.generate(rec, rev)


if __name__ == '__main__':
    if len(sys.argv) == 4 and sys.argv[1] == 'check-module':
        sys.exit(checkmod.main(sys.argv[2], sys.argv[3], REPO))
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
