# Android protocol mapping and native offsets: one row per official build

The tool's map (each module's job, inputs and outputs, the functions a change touches, the data files per build, how
to run one row) is [tools/protmap/README.md](../tools/protmap/README.md): read it first.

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
   `native.inc` (the `kBuilds` entry of native/src/game.cpp), with `rematch.txt` counting the diff. `native.tsv` is
   generated only: a row a person decides (Ghidra) goes in `protmap/<build>/native-hand.tsv` (file, name, value,
   reason), which rematch.py applies over its own reading, `rematch.txt` naming each hand row the tool now
   contradicts (to re-check) or gives too (to drop).
2. `tools/protmap/protmap.py all <build>` (extract, match, extinfo, check, generate) writes the rest of `protmap/<build>/`:
   `tables.json` (size tables and constructor the tool located), `extracted.tsv` (the client's own read / write
   sequence per opcode), `hand.tsv` (a person's rows, each with its reason; an open row says what is unverified),
   `mapping.tsv` (opcode, prot, size, how it was identified, client layout), `extinfo.tsv` (each extended-info block
   of the player and NPC readers: flag, order, size, fields, shapes), `check.md` (static checks, round-trip with its
   not-run rows by reason, bench), `enums.kt.txt` and `mapping.md` (generated; `generate <build>` alone when check exits nonzero). Within a
   revision a row carries at its opcode when its size and the client's layout agree (one server, one protocol);
   across revisions the previous build is read in this revision's RSProt names (`protmap/renames.tsv`, applied in one
   pass by tools/protmap/rename.py, which `protmap.py rename` also runs on RSProt sources; a span mapping two names to
   one is refused) and rows carry by code (same opcode and same code unless another opcode's code is as close, a
   twin; then similarity and menu op).

3. `tools/protmap/protmap.py module <build>`: `protmap/<build>/module/`, the RSProt Android module generated from the
   tables (prot enums; encoders and decoders from the straight-line desktop codecs in the client's field order and
   transforms; the zone index table, every index from a dispatcher case, a size, size and widths, or a hand row of
   hand.tsv (`zone <index> <prot> <reason>`), and the zone payloads). Fields of one width are never taken in an order:
   their identity is `roles.tsv` (the verified module's codec at the same wire position: its own writes, spec rows
   and delegating codecs; carried from the previous build only where the prot's wire shape is unchanged), else the
   codec is a hand row naming the tied fields. `HAND.md` names each prot left to a person and why; `compare.md`
   compares with the hand-written module, splitting each codec's fields into those decided from the client's own
   code (a width unique in its layout: order, width and transform from the .so) and those taken from roles.tsv (equal
   by construction, each naming its roles.tsv row), and reports equality over the first only; it lists where the
   desktop order and the evidence disagree, and the ties left. counts.json also counts the ties a build without a
   verified module would leave (the module generated once more with roles.tsv withheld). It then compiles the module against RSProt (`protmap.py compile <build> [<module dir>]`: a worktree of the
   revision's RSProt repo at android/<revision>, `gradlew --offline compileKotlin`; an error fails), recorded in
   counts.json and module/compile.txt.
4. `tools/protmap/protmap.py check-module <build> <module dir>`: a module against the build: prots; the round-trip of
   every mapped prot against the codec the server uses (the module's own, else RSProt's desktop codec it delegates or
   falls back to: 'falls back to desktop <Codec>: <desktop fields>, client <fields>', a failure when they differ; the
   same row check as `check`), each pass listed with its codec, what is not run counted by reason; and its
   extended-info writers against `extinfo.tsv` (a block the client reads that the writer drops or misorders fails).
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
on the buffer object, the zone function's case for a zone stub) and where a C->S sender writes a string inline (a byte
stored in a loop, then a 0) after its size header (the first 1 or 2 bytes, the payload's length): each fixed run
round-trips and each reader or string is the codec's token there (pjstr / gjstr: str, pSmart*: smart). A row not run
names its reason in check.md's 'Not run' list (the bytes not read, the codec's branch or loop line, the unclassified
reader, why a sender's writes are not one sequence).

241.4, 242.3 and 242r (242.3 in RSProt 243's names) are records of the revision-keyed process; 243 is 243.2's record made
by it from 242r (fork-revision-243), kept as the reference the derived 243.2 was checked against (now equal: the clan
request pair, twins whose same opcode is no evidence across revisions, is settled by the rematch function map).

| Build | From | Steps | Ghidra passes | Functions changed / unmatched | S->C / C->S | size | widths | carry-over | by hand | dead | open | check failures | bench differences | native offsets (changed, undecided) | Tooling changed for the next build |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 241.4 | (none) | by hand | - | - | 151 / 102 | 15 | 4 | 0 | 221 | 13 | 0 | 3 | 0 | - | first revision through the tool: size tables found by multiset distance and the client's opcode bound, the constructor by its literal opcodes, layouts read from the decompiled C |
| 242.3 | 241.4 | by hand | - | - | 153 / 110 | 22 | 14 | 191 (and 17 by code, 3 by layout) | 3 | 13 | 0 | 1 | 0 | by hand (port_offsets.py per address) | carry-over by menu op; prots renamed by RSProt matched by base name and size; fingerprints keep numbers below 0x100 and add each case's callees |
| 242.4 | 242.3 | 2 | 4 (2 project, 2 decompile) | 488 / 6 | 153 / 110 | 0 | 0 | 250 | 0 | 13 | 0 | 1 | 0 | 600 (142, 0) | the build is the unit: re-build.sh and rematch.py; a row carries at its opcode within a revision, so 242's hand rows (the twins, SET_WEBSITE_TOKEN) need none |
| 243.1 | 242.4 | 2 | 4 | 828 / 45 | 153 / 110 | 19 | 13 | 198 (and 14 by code, 2 by layout) | 4 | 13 | 0 | 0 | 0 | 600 (169, 0) | a predecessor of another revision read through protmap/renames.tsv (RSProt's 242 -> 243 renames, which 242r applied by hand); the 4 hand rows are revision 243's two twin pairs, made once and carried to every later 243 build |
| 243.2 | 243.1 | 2 | 4 | 902 / 24 | 153 / 110 | 2 | 0 | 248 | 0 | 13 | 0 | 0 | 0 | 600 (239, 1) | the native offsets written inline (g_base globals, Client fields as c + 0x...) carried too, a Client field few functions vote on by its neighbours' shift |
| 243.3 | 243.2 | 2 | 4 | 420 / 4 | 153 / 110 | 0 | 0 | 250 | 0 | 13 | 0 | 0 | 0 | 661 (309, 0) | none for the protocol (its tables equal 243.2's); native offsets: game.cpp's own constexprs and every inline use of a named value carried too, a sub-struct passed by address moves as one block, decided rows in native-hand.tsv; next: the open rows decided at the live check, fingerprints with string symbols' addresses erased (they shift between builds) |

## Checks per build

| Build | Round-trip pass / fail / not run | Not run by kind (check.md lists each row's reason) |
|---|---|---|
| 241.4 | 145 / 3 / 92 | layout not fully read (bytes named per row) 26, codec branches 17, reader calls not classified 16, other (shapes differ, a segment not read, p8, a transform unread) 14, codec loops 7, C->S writes not cut (header, senders differ, no store) 6, S->C reads past the fixed part 5, no codec on either side 1 |
| 242.3 | 161 / 1 / 88 | layout not fully read (bytes named per row) 19, codec branches 17, reader calls not classified 16, other (shapes differ, a segment not read, p8, a transform unread) 15, codec loops 8, C->S writes not cut (header, senders differ, no store) 6, S->C reads past the fixed part 6, no codec on either side 1 |
| 242.4 | 161 / 1 / 88 | layout not fully read (bytes named per row) 19, codec branches 17, reader calls not classified 16, other (shapes differ, a segment not read, p8, a transform unread) 15, codec loops 8, C->S writes not cut (header, senders differ, no store) 6, S->C reads past the fixed part 6, no codec on either side 1 |
| 243.1 | 156 / 0 / 94 | layout not fully read (bytes named per row) 26, codec branches 17, reader calls not classified 14, other (shapes differ, a segment not read, p8, a transform unread) 12, codec loops 8, C->S writes not cut (header, senders differ, no store) 6, S->C reads past the fixed part 6, extended-info readers (check-module) 3, no codec on either side 2 |
| 243.2 | 158 / 0 / 92 | layout not fully read (bytes named per row) 24, codec branches 17, reader calls not classified 14, other (shapes differ, a segment not read, p8, a transform unread) 12, codec loops 8, C->S writes not cut (header, senders differ, no store) 6, S->C reads past the fixed part 6, extended-info readers (check-module) 3, no codec on either side 2 |
| 243.3 | 158 / 0 / 92 | layout not fully read (bytes named per row) 24, codec branches 17, reader calls not classified 14, other (shapes differ, a segment not read, p8, a transform unread) 12, codec loops 8, C->S writes not cut (header, senders differ, no store) 6, S->C reads past the fixed part 6, extended-info readers (check-module) 3, no codec on either side 2 |

243.3's extended-info blocks: 18 player, 22 NPC (extinfo.tsv). Its generated module: 126 codecs (64 encoders, 52
decoders, 10 zone payloads), 133 prots hand-written (HAND.md, each with its reason), 1 tie (EVENT_NATIVE_MOUSE_CLICK_V2:
the verified module unpacks one field into two properties), 68 same-width codecs by roles.tsv; 69 ties with roles.tsv
withheld (a build with no verified module); compile ok. Against the hand-written module: 81 codecs equal over the 117
fields decided from the client's code, 35 codecs whose fields all come from roles.tsv (256 fields, equal by
construction). check-module 243.3 on RSProt a28df3b5: green (158 pass, 0 fail, 92 not run; s2c 50 / 99 by the
module's codecs; c2s 34, 41 and 80 delegate to desktop decoders of the client's layout, 13, 24, 40 and 45 are the
module's own); on 135e5490 the seven dropped blocks; on the generated module alone, 4 fallbacks to desktop codecs of
another layout (MOVE_GAMECLICK, EVENT_NATIVE_MOUSE_CLICK_V2, SET_PLAYER_OP, IF_SETTEXT: var-size or tied prots it
leaves to the hand-written module). Zone index 16 of 16.

The check failures of 241.4 (c2s 8 IF_SCRIPT_TRIGGER, 31 MOVE_GAMECLICK, 38 OPLOC6) and 242.3 / 242.4 (c2s 76 OPPLAYERT
field 3: the sender stores the high byte then the low byte ^ 0x80, p2Alt2, the 242 module reads p2Alt3) are those
revisions' reference modules against the client's code; no server runs 241 or 242.

The extractor's shapes read since 243.3's first record: a sender's tail followed through its gotos to where the
branches join (OPNPC*_V2's subop negated there, ELF 0x5781d8 in 243.2), a sibling branch's assignments kept out of it,
a flag written as one of two constants (0x7f / 0x80: p1Alt3), stores through a typed pointer into the buffer, a byte
swap stored into a stack variable's piece (PROJANIM_SPECIFIC_V5 +21, big-endian p2), a for loop's count. Since: a store
through a cast array (`((char *)(B + P))[2] = v`), a position Ghidra splits into stack pieces (CONCAT71: the 12 C->S
senders that read as empty), `(long)p + n` as n bytes, a packed value stored byte-swapped (`x >> 7 | x << 9`: p2), a
subtraction (`h - b`) as no transform, `(b >> 2) ^ 0x20` as Alt1, a test against a constant weaker than a use that
computes with the byte, and RSProt's `bound(P.X) { b -> .. }` rows read as the module's codecs.

Cost: each build from the archive is two commands, about 13 minutes of Ghidra (project pass 1 380-436 s, pass 2
138-159 s, the two decompile passes 80-115 s together) and no by-hand row but at the first build of a revision (243.1:
4). 242's mapping took 55 runs and 6.1 M context tokens (`hd kpi`, mapping 242); the chain 242.4 -> 243.3 is one run
(client-reverse-archive-243, counted under mapping 243).

The native offsets: 600 rows (game.cpp's Build entry, the constexpr addresses and prologues of script_hooks.cpp,
draw_hide.cpp, npc_probe.cpp and friends_probe.cpp, the struct offsets and globals written inline, tools/agent.py's
data bounds; AndroidClient.java holds no offsets in code). Every address carried through the previous build agrees
with the direct port from 242.3 (139 of 139 at each step), and the dispatcher carried from 242 to 243.2 is the one
fork-revision-243 found by hand (0x54a4f8). A sub-struct of the Client handed to a callee by address (Client + X
in an argument register at a call) moves as one block: the matched call sites' new base plus each field's place in the
callees' reads (through the pointer, its copies and the callees it is handed on to) gives every Client field inside it,
and a field's own votes never decide against it. The struct reads its rows only when anchored (its well-voted rows,
2 or more votes, give its shift by more votes than another), since the same offset of another type is handed to calls
too. At 243.3 the ambient sound context (Client +0x2f10 in 242.3, 7 call sites) moved +0x10: game.cpp:1012 +0x2f30
(field votes 0x2f30:2, stale) and :1030 +0x2f18 (undecided by its neighbours) read +0x2f40 and +0x2f28, as the Ghidra
reading in native-hand.tsv says, and :1934 the world's first port +0x30f0 reads +0x3108 (the host string before it,
Client +0x30d8, moved +0x18; the field votes 0x30f0:18 named the moved string's own place). Undecided at 243.3: none.
