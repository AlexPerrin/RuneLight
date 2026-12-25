# Android protocol mapping and native offsets: one row per official build

The archive (`~/osrs-plugins-reverse/<build>/`: base and split APKs of every official build, kept forever; `242` holds
242.3, the root 241.4) is the input and the build is the unit. `~/osrs-plugins-reverse/index.tsv` (tools/protmap/index.py,
rewritten by re-build.sh) names, per build, its revision, its .so's sha256, its predecessor, its archive directory, the
re/ directories holding that .so (re/243 is 243.2's), its protmap records, its docs/protocol page and its module. Each
build is derived from its predecessor in the archive, two commands:

1. `tools/protmap/re-build.sh <build> <previous build>` (or `--all [<build>...]`: the projects in parallel while free
   memory holds another 6G, then rematch in build order): `re/<build>/osclient.so` from the split APK, its Ghidra
   project (import with auto-analysis and `FixSwitches.java`, then auto-analysis again; each pass timed in
   `re/<build>/build.log`; kept when the .so is unchanged), then `rematch.py`: every function of the previous .so
   matched in this one (`re/<build>/match/functions.tsv`), the dispatcher carried into `protmap/<build>/anchors.json`,
   and the client's native offsets carried from the build the sources target into `protmap/<build>/native.tsv` and
   `native.inc` (the `kBuilds` entry of native/src/game.cpp), with `rematch.txt` counting the diff.
2. `tools/protmap/protmap.py all <build>` (extract, match, extinfo, check, generate) writes the rest of `protmap/<build>/`:
   `tables.json` (size tables and constructor the tool located), `extracted.tsv` (the client's own read / write
   sequence per opcode), `hand.tsv` (a person's rows, each with its reason; an open row says what is unverified),
   `mapping.tsv` (opcode, prot, size, how it was identified, client layout), `extinfo.tsv` (each extended-info block
   of the player and NPC readers: flag, order, size, fields, shapes), `check.md` (static checks, round-trip with its
   not-run rows by reason, bench), `enums.kt.txt` and `mapping.md` (generated; `generate <build>` alone when check exits nonzero). Within a
   revision a row carries at its opcode when its size and the client's layout agree (one server, one protocol);
   across revisions the previous build is read in this revision's RSProt names (`protmap/renames.tsv`) and rows carry
   by code (same opcode and same code, then similarity and menu op).

3. `tools/protmap/protmap.py module <build>`: `protmap/<build>/module/`, the RSProt Android module generated from the
   tables (prot enums; encoders and decoders from the straight-line desktop codecs in the client's field order and
   transforms; the zone index table, every index from a dispatcher case, a size, size and widths, or a hand row of
   hand.tsv (`zone <index> <prot> <reason>`), and the zone payloads). Fields of one width are never taken in an order:
   their identity is `roles.tsv` (the verified module's codec at the same wire position: its own writes, spec rows
   and delegating codecs; carried from the previous build only where the prot's wire shape is unchanged), else the
   codec is a hand row naming the tied fields. `HAND.md` names each prot left to a person and why; `compare.md`
   compares with the hand-written module, lists where the desktop order and the evidence disagree, and the ties
   left. It then compiles the module against RSProt (`protmap.py compile <build> [<module dir>]`: a worktree of the
   revision's RSProt repo at android/<revision>, `gradlew --offline compileKotlin`; an error fails), recorded in
   counts.json and module/compile.txt.
4. `tools/protmap/protmap.py check-module <build> <module dir>`: a module against the build: prots, round-trip, and
   its extended-info writers against `extinfo.tsv` (a block the client reads that the writer drops or misorders fails).
5. When a row looks wrong, first `tools/protmap/protmap.py explain <build> <side> <opcode>`: the row and how it was
   identified, the handler's case or each sender (function, Ghidra address, decompiled file, the dominating code and
   the code after the constructor call the parse used), each field with its transform and the statements it came
   from, and the round-trip against the module's codec.

match never decides on a near-tie: candidates whose code similarities are within 0.05 are solved as an assignment,
and an op whose pair does not beat every other assignment by more than that is settled by a fact (a sender carried
through the rematch function map, a case's own code, the payload's multi-byte fields, the rest of its group) or
left open naming its candidates (`rematch.py --functions` gives 242.3 and the 243 record their function maps).
s2c 50 / 99 is settled by the zone function's cases 0 and 3 (0057707c in 243.3: LOC_ADD_CHANGE_V3's p2 id at 50, V4's
p3 id at 99). The round-trip compares token sequences where a reader call cuts the handler's reads (a string reader
on the buffer object, the zone function's case for a zone stub): each fixed run round-trips and each reader is the
codec's token there.

241.4, 242.3 and 242r (242.3 in RSProt 243's names) are records of the revision-keyed process; 243 is 243.2's record made
by it from 242r (fork-revision-243), kept as the reference the derived 243.2 was checked against (equal but the clan
request pair, which run 584 found swapped there).

| Build | From | Steps | Ghidra passes | Functions changed / unmatched | S->C / C->S | size | widths | carry-over | by hand | dead | open | check failures | bench differences | native offsets (changed, undecided) | Tooling changed for the next build |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 241.4 | (none) | by hand | - | - | 151 / 102 | 15 | 4 | 0 | 221 | 13 | 0 | 1 | 0 | - | first revision through the tool: size tables found by multiset distance and the client's opcode bound, the constructor by its literal opcodes, layouts read from the decompiled C |
| 242.3 | 241.4 | by hand | - | - | 153 / 110 | 23 | 8 | 216 | 3 | 13 | 0 | 0 | 1 | by hand (port_offsets.py per address) | carry-over by menu op; prots renamed by RSProt matched by base name and size; fingerprints keep numbers below 0x100 and add each case's callees |
| 242.4 | 242.3 | 2 | 4 (2 project, 2 decompile) | 488 / 6 | 153 / 110 | 0 | 0 | 250 | 0 | 13 | 0 | 0 | 0 | 600 (142, 0) | the build is the unit: re-build.sh and rematch.py; a row carries at its opcode within a revision, so 242's hand rows (the twins, SET_WEBSITE_TOKEN) need none |
| 243.1 | 242.4 | 2 | 4 | 828 / 45 | 153 / 110 | 20 | 6 | 220 | 4 | 13 | 0 | 2 | 2 | 600 (169, 0) | a predecessor of another revision read through protmap/renames.tsv (RSProt's 242 -> 243 renames, which 242r applied by hand); the 4 hand rows are revision 243's two twin pairs, made once and carried to every later 243 build |
| 243.2 | 243.1 | 2 | 4 | 902 / 24 | 153 / 110 | 1 | 0 | 249 | 0 | 13 | 0 | 2 | 2 | 600 (239, 1) | the native offsets written inline (g_base globals, Client fields as c + 0x...) carried too, a Client field few functions vote on by its neighbours' shift |
| 243.3 | 243.2 | 2 | 4 | 420 / 4 | 153 / 110 | 0 | 0 | 246 | 4 (open rows, the carried prots) | 13 | 4 | 2 | 2 | 600 (241, 1) | none for the protocol (its tables equal 243.2's); next: the open rows decided at the live check, fingerprints with string symbols' addresses erased (they shift between builds) |

## Checks and the module per build

| Build | Round-trip pass / fail / not run | Not run by reason | Extended-info blocks (player / NPC) | Generated codecs (encoders, decoders, zone) / hand-written / ties | Against the hand-written module |
|---|---|---|---|---|---|
| 241.4 | 119 / 1 / 120 | var-size, the sender's variable part (strings, loops) not read 25, no Android codec 20, the codec branches or loops 19, client layout not fully read (a field read in pieces or through a helper) 15, client layout not fully read (no field read) 11, shapes differ 9, var-size, the handler's reads past the fixed part (no reader call found) not read 5, a reader call the extractor does not classify (FUN_00866b60) 5, a reader call the extractor does not classify (FUN_006871e0) 2, a reader call the extractor does not classify (FUN_00569778) 2, a reader call the extractor does not classify (FUN_006551dc) 1, a reader call the extractor does not classify (FUN_0056eaf8, FUN_0053c300) 1, a reader call the extractor does not classify (FUN_0056edb0) 1, a reader call the extractor does not classify (FUN_00655510) 1, codec not straight-line 1, a reader call the extractor does not classify (FUN_00669a04) 1, a segment between reader calls not read 1 | - | - | - |
| 242.3 | 127 / 2 / 121 | var-size, the sender's variable part (strings, loops) not read 25, no Android codec 23, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 13, client layout not fully read (no field read) 9, shapes differ 9, var-size, the handler's reads past the fixed part (no reader call found) not read 5, a reader call the extractor does not classify (FUN_00874b0c) 4, a reader call the extractor does not classify (FUN_00647694) 2, a reader call the extractor does not classify (FUN_0056f4c8) 2, a reader call the extractor does not classify (FUN_00574a70) 1, a reader call the extractor does not classify (FUN_005eb960) 1, a reader call the extractor does not classify (FUN_00572b04) 1, a segment between reader calls not read 1, a reader call the extractor does not classify (FUN_005b2880) 1, a reader call the extractor does not classify (FUN_005747b8, FUN_00542c50) 1, a p8 field (the round-trip compares widths 1 to 4) 1, codec not straight-line 1, a reader call the extractor does not classify (FUN_005ebc8c) 1 | - | - | - |
| 242.4 | 127 / 2 / 121 | var-size, the sender's variable part (strings, loops) not read 25, no Android codec 23, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 13, client layout not fully read (no field read) 9, shapes differ 9, var-size, the handler's reads past the fixed part (no reader call found) not read 5, a reader call the extractor does not classify (FUN_0086c2d4) 4, a reader call the extractor does not classify (FUN_006479c4) 2, a reader call the extractor does not classify (FUN_0056f6a0) 2, a reader call the extractor does not classify (FUN_00574c48) 1, a reader call the extractor does not classify (FUN_005ebc90) 1, a reader call the extractor does not classify (FUN_00572cdc) 1, a segment between reader calls not read 1, a reader call the extractor does not classify (FUN_005b2bb8) 1, a reader call the extractor does not classify (FUN_00574990, FUN_00542e28) 1, a p8 field (the round-trip compares widths 1 to 4) 1, codec not straight-line 1, a reader call the extractor does not classify (FUN_005ebfbc) 1 | - | - | - |
| 243.1 | 126 / 0 / 124 | var-size, the sender's variable part (strings, loops) not read 25, no Android codec 24, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 17, client layout not fully read (no field read) 10, shapes differ 8, a reader call the extractor does not classify (FUN_008772d8) 5, var-size, the handler's reads past the fixed part (no reader call found) not read 5, the npc extended-info reader (extinfo.tsv; check-module checks the writers) 2, a reader call the extractor does not classify (FUN_0064e29c) 2, a reader call the extractor does not classify (FUN_00573f2c) 1, a reader call the extractor does not classify (FUN_00575e98) 1, a reader call the extractor does not classify (FUN_005f14c0) 1, the player extended-info reader (extinfo.tsv; check-module checks the writers) 1, a reader call the extractor does not classify (FUN_00575be0, FUN_00543810) 1, a reader call the extractor does not classify (FUN_005f1194) 1 | 18 / 22 | - | - |
| 243.2 | 128 / 0 / 122 | var-size, the sender's variable part (strings, loops) not read 25, no Android codec 24, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 15, client layout not fully read (no field read) 10, shapes differ 8, a reader call the extractor does not classify (FUN_008796f0) 5, var-size, the handler's reads past the fixed part (no reader call found) not read 5, the npc extended-info reader (extinfo.tsv; check-module checks the writers) 2, a reader call the extractor does not classify (FUN_00650658) 2, a reader call the extractor does not classify (FUN_005750a4) 1, a reader call the extractor does not classify (FUN_00577010) 1, a reader call the extractor does not classify (FUN_005f29b0) 1, the player extended-info reader (extinfo.tsv; check-module checks the writers) 1, a reader call the extractor does not classify (FUN_00576d58, FUN_00544acc) 1, a reader call the extractor does not classify (FUN_005f2684) 1 | 18 / 22 | - | - |
| 243.3 | 128 / 0 / 122 | var-size, the sender's variable part (strings, loops) not read 25, no Android codec 24, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 15, client layout not fully read (no field read) 10, shapes differ 8, a reader call the extractor does not classify (FUN_00879808) 5, var-size, the handler's reads past the fixed part (no reader call found) not read 5, the npc extended-info reader (extinfo.tsv; check-module checks the writers) 2, a reader call the extractor does not classify (FUN_00650734) 2, a reader call the extractor does not classify (FUN_00575110) 1, a reader call the extractor does not classify (FUN_0057707c) 1, a reader call the extractor does not classify (FUN_005f2a34) 1, the player extended-info reader (extinfo.tsv; check-module checks the writers) 1, a reader call the extractor does not classify (FUN_00576dc4, FUN_00544b28) 1, a reader call the extractor does not classify (FUN_005f2708) 1 | 18 / 22 | 116 (64, 42, 10) / 143 / ties 4 (hand rows), 59 same-width codecs by roles.tsv; compile ok | 102 of 102 shared codecs equal; 4 only generated; check-module on RSProt a28df3b5 green (s2c 50 / 99 included), on 135e5490 the seven dropped blocks; zone index 16 of 16 |

The extractor's shapes read since 243.3's first record: a sender's tail followed through its gotos to where the
branches join (OPNPC*_V2's subop negated there, ELF 0x5781d8 in 243.2), a sibling branch's assignments kept out of it,
a flag written as one of two constants (0x7f / 0x80: p1Alt3), stores through a typed pointer into the buffer, a byte
swap stored into a stack variable's piece (PROJANIM_SPECIFIC_V5 +21, big-endian p2), a for loop's count. check-module
on the 243 module: RSProt 135e5490 fails on the seven blocks QA run 598 found dropped (player spotanim 0x10, say 0x20,
exact move 0x4000, tint 0x1000; NPC spotanim 0x2, exact move 0x4000, tint 0x100), a28df3b5 passes them; both fail
on s2c 50 / 99 against the mapping's open hand rows.

Cost: each build from the archive is two commands, about 13 minutes of Ghidra (project pass 1 380-436 s, pass 2
138-159 s, the two decompile passes 80-115 s together) and no by-hand row but at the first build of a revision (243.1:
4). 242's mapping took 55 runs and 6.1 M context tokens (`hd kpi`, mapping 242); the chain 242.4 -> 243.3 is one run
(client-reverse-archive-243, counted under mapping 243).

The open rows (243.1 to 243.3; in 243.3's hand.tsv with their reasons): C->S 51 OPNPC3_V2 and S->C 37
PROJANIM_SPECIFIC_V5 fail the round-trip on the extractor's reading (another branch of the sender; a conditional byte
swap) while the codec is the client's (fork-revision-243 run 584); S->C 50 / 99 LOC_ADD_CHANGE_V4 / _V3 differ from
the reference module's names, and which name goes with which wire form is unverified (fork-revision-243's list for the
live check in client-port-243).

The native offsets: 600 rows (game.cpp's Build entry, the constexpr addresses and prologues of script_hooks.cpp,
draw_hide.cpp, npc_probe.cpp and friends_probe.cpp, the struct offsets and globals written inline, tools/agent.py's
data bounds; AndroidClient.java holds no offsets in code). Every address carried through the previous build agrees
with the direct port from 242.3 (139 of 139 at each step), and the dispatcher carried from 242 to 243.2 is the one
fork-revision-243 found by hand (0x54a4f8). Undecided at 243.3: game.cpp:1030 Client +0x2f18 (read only for a log
line; its neighbours +0x2f10 and +0x2f30 vote +0x10 and +0).
