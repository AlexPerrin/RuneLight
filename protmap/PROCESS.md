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
   generated only: a row a person decides (Ghidra) goes in `protmap/<build>/native-hand.tsv` (file, name, kind, value,
   reason), which rematch.py applies over its own reading, `rematch.txt` naming each hand row the tool now
   contradicts (to re-check) or gives too (to drop).
2. `tools/protmap/protmap.py all <build>` (extract, match, extinfo, check, generate) writes the rest of `protmap/<build>/`:
   `tables.json` (size tables and constructor the tool located), `extracted.tsv` (the client's own read / write
   sequence per opcode), `hand.tsv` (a person's rows, each with its reason; an open row says what is unverified),
   `mapping.tsv` (opcode, prot, size, how it was identified, client layout), `extinfo.tsv` (each extended-info block
   of the player and NPC readers: flag, order, size, fields, shapes (loop, call, copy, cond: fields under bits of a
   value the block read first), and what named it: a hand.tsv row `player|npc <flag> <name> <reason>`, the previous
   build at the same flag and layout, the reference module's writer constant, or the one RSProt desktop encoder of
   that layout (widths, strings, a flag then a field per bit); a block none names stays '?' with the reason read
   from the client: bytes it skips, or a layout no desktop block writes), `check.md` (static checks, round-trip with its
   not-run rows by reason, bench), `enums.kt.txt` and `mapping.md` (generated, also when check fails: `all` exits nonzero after them). Within a
   revision a row carries at its opcode when its size and the client's layout agree (one server, one protocol);
   across revisions the previous build is read in this revision's RSProt names (`protmap/renames.tsv`, applied in one
   pass by tools/protmap/rename.py, which `protmap.py rename` also runs on RSProt sources; a span mapping two names to
   one is refused) and rows carry by code (same opcode and same code unless another opcode's code is as close, a
   twin; then similarity and menu op).

3. `tools/protmap/protmap.py module <build>`: `protmap/<build>/module/`, the RSProt Android module generated from the
   tables (prot enums; encoders and decoders: the desktop class with its calls in the client's order and transforms,
   whatever the packet's size: fixed fields, strings, smarts, huffman texts, a counted loop's entry, the rest of the
   packet taken whole, codecs with no payload, a branch per message type that writes one part or the whole layout, and
   a codec whose branches differ when each is a path of the client's; the zone index table, every index from a dispatcher case, a size, size and widths, or a hand row of
   hand.tsv (`zone <index> <prot> <reason>`), and the zone payloads). Fields of one width (or two strings) are never taken in an order:
   their identity is `roles.tsv` (the verified module's codec at the same wire position: its own writes, spec rows
   and delegating codecs; carried from the previous build only where the prot's wire shape is unchanged), else the
   codec is a hand row naming the tied fields. `HAND.md` names each prot left to a person and why (what of
   the client's sequence is not read, the tied fields, or the desktop codec's shape the generator does not write); `compare.md`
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
round-trips and each reader or string is the codec's token there (pjstr / gjstr: str, pSmart*: smart, a huffman
codec call: huffman). A function the handler gives the buffer is followed (extract.callee_reads, decompiling what it
hands the buffer on to): a string, a smart, a huffman text (a smart length then a decoding loop), or a fixed read
spliced into the handler's sequence; else the reason it stops (it loops over entries or the rest of the packet, it
reads no byte, it hands the buffer to several functions). A codec that branches or loops is compared path by path
(rsprot.Branches: an if taken and not, each else and when arm, a loop's body once): the row passes when the client's
reads are one path, and fails when they are a path's parts in another order; a fixed layout must equal every path. A C->S sender's call given the packet's buffer object (8
below the constructor's argument on the stack) is a write helper (extract.callee_writes): its fixed writes (a p2, p4
or p8 helper) are spliced in at the position, a string copy, a smart or a huffman text cuts the sequence like a reader
call, a call given the packet object itself is the send. A handler reads a smart inline as one (a byte, two when its
sign is set: cparse.inline_smart). A loop's stores are one entry ('loop:' its fields), compared with a codec loop
over fixed entries (rsprot 'loop(..)') entry against body, or taken by a codec that keeps the rest of the packet whole
('rest': `buffer.copy()`, `skipBytes(readableBytes())`) when it is the packet's last part. Where a handler's if / else
tests a value read from the packet, or a sender's if / else writes, each path is its own sequence (cparse.branches;
extracted.json `variants`) and every one must be a path of the codec; a test of the client's own state (a lookup by a
read value) is no packet path. A byte set to one of a few constants takes the transform under which they are small
values (0x80 0x7f 0x7e: Alt3). Between read
parts a segment the client leaves empty is empty: a codec that writes there fails (a field on the wrong side of a
string). A row the client's code is read only in part (bytes taken in pieces or through a call not followed) still fails
when the codec contradicts the part read: each field read at a known offset (from the packet's start, past a reader
the codec has there too, past a call of a fixed size) must take the codec's bytes there, in their order and under
their transforms, a branching codec failing when every path does, and a fixed packet's codec must fill its size; not
compared are a field whose transform is not read and a plain p1 next to another (one value read in pieces). A row not
run has no such contradiction and names its reason in check.md's 'Not run' list.

241.4, 242.3 and 242r (242.3 in RSProt 243's names) are records of the revision-keyed process; 243 is 243.2's record made
by it from 242r (fork-revision-243), kept as the reference the derived 243.2 was checked against (now equal: the clan
request pair, twins whose same opcode is no evidence across revisions, is settled by the rematch function map).

| Build | From | Steps | Ghidra passes | Functions changed / unmatched | S->C / C->S | size | widths | carry-over | by hand | dead | open | check failures | bench differences | native offsets (changed, undecided) | Tooling changed for the next build |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 241.4 | (none) | by hand | - | - | 151 / 102 | 15 | 4 | 0 | 221 | 13 | 0 | 3 | 0 | - | first revision through the tool: size tables found by multiset distance and the client's opcode bound, the constructor by its literal opcodes, layouts read from the decompiled C |
| 242.3 | 241.4 | by hand | - | - | 153 / 110 | 22 | 14 | 191 (and 17 by code, 3 by layout) | 3 | 13 | 0 | 2 | 0 | by hand (port_offsets.py per address) | carry-over by menu op; prots renamed by RSProt matched by base name and size; fingerprints keep numbers below 0x100 and add each case's callees |
| 242.4 | 242.3 | 2 | 4 (2 project, 2 decompile) | 488 / 6 | 153 / 110 | 0 | 0 | 250 | 0 | 13 | 0 | 2 | 0 | 600 (142, 0) | the build is the unit: re-build.sh and rematch.py; a row carries at its opcode within a revision, so 242's hand rows (the twins, SET_WEBSITE_TOKEN) need none |
| 243.1 | 242.4 | 2 | 4 | 828 / 45 | 153 / 110 | 19 | 13 | 198 (and 14 by code, 2 by layout) | 4 | 13 | 0 | 0 | 0 | 600 (169, 0) | a predecessor of another revision read through protmap/renames.tsv (RSProt's 242 -> 243 renames, which 242r applied by hand); the 4 hand rows are revision 243's two twin pairs, made once and carried to every later 243 build |
| 243.2 | 243.1 | 2 | 4 | 902 / 24 | 153 / 110 | 2 | 0 | 248 | 0 | 13 | 0 | 0 | 0 | 600 (239, 1) | the native offsets written inline (g_base globals, Client fields as c + 0x...) carried too, a Client field few functions vote on by its neighbours' shift |
| 243.3 | 243.2 | 2 | 4 | 420 / 4 | 153 / 110 | 0 | 0 | 250 | 0 | 13 | 0 | 0 | 0 | 756 (345, 0) | none for the protocol (its tables equal 243.2's); native offsets: game.cpp's own constexprs, every literal in code (a function start or data address as an address) and every inline use of a named value carried too, a sub-struct passed by address moves as one block, decided rows in native-hand.tsv; next: the open rows decided at the live check, fingerprints with string symbols' addresses erased (they shift between builds) |

## Checks per build

| Build | Round-trip pass / fail / not run | Not run by kind (check.md lists each row's reason) |
|---|---|---|
| 241.4 | 176 / 3 / 61 | a call given the buffer not followed 23, layout not fully read 15, other 11, the client branches where the codec does 6, var-size (the fixed part only) 6 |
| 242.3 | 189 / 2 / 59 | a call given the buffer not followed 24, other 12, layout not fully read 10, var-size (the fixed part only) 7, the client branches where the codec does 6 |
| 242.4 | 190 / 2 / 58 | a call given the buffer not followed 24, other 12, layout not fully read 10, the client branches where the codec does 6, var-size (the fixed part only) 6 |
| 243.1 | 190 / 0 / 60 | a call given the buffer not followed 21, layout not fully read 13, other 10, var-size (the fixed part only) 7, the client branches where the codec does 6, extended-info readers 3 |
| 243.2 | 191 / 0 / 59 | a call given the buffer not followed 21, layout not fully read 13, other 10, the client branches where the codec does 6, var-size (the fixed part only) 6, extended-info readers 3 |
| 243.3 | 191 / 0 / 59 | a call given the buffer not followed 21, layout not fully read 13, other 10, the client branches where the codec does 6, var-size (the fixed part only) 6, extended-info readers 3 |

A call not followed names what stops it (it loops over entries or the rest of the packet, reads no byte, hands the
buffer to several functions); other is shapes differ, a segment not read, p8, a transform unread, a loop entry, no
codec, a var-size zone payload; each row's own reason is in check.md.

A loop block's fields in extinfo.tsv are its count and one entry, read along one path (cparse.walk): a smart by name
(smart1or2, smart2or4, null when the value read is one less), `?` after a field read under a condition, no offset once
the length before it varies; check-module compares them with the encoder's writes, smarts included.

243.3's extended-info blocks: 18 player, 22 NPC (extinfo.tsv), 32 named (by the reference module's writer constants,
the previous build, the one desktop encoder of the layout, or a hand row with its evidence), 8 '?' each with its
reason from the client: 5 blocks the client skips (player 0x8, 0x100000: 1 byte; NPC 0x10000, 0x4: 3 bytes, 0x800000:
1 byte), player 0x40 (4 bytes skipped, a counted copy discarded), player 0x200 (three strings, no RSProt block), NPC
0x1000000 (the body customisation reader without the recolour-all short, no RSProt block). Its generated module: 193
codecs (92 encoders, 91 decoders, 10 zone payloads), 66 prots hand-written (HAND.md, each with its reason), 3 of them
ties (EVENT_NATIVE_MOUSE_CLICK_V2: the verified module unpacks one field into two properties; MOVE_MINIMAPCLICK and
CONNECTION_TELEMETRY: it discards fields without naming them), 84 codecs with parts of one width or kind by
roles.tsv; 87 ties with roles.tsv withheld (a build with no verified module); compile ok. Against the hand-written
module: 125 codecs equal over the 197 fields decided from the client's code, 41 codecs whose fields all come from
roles.tsv (305 fields from it in all, equal by construction), 1 it has no codec for (SET_WEBSITE_TOKEN). check-module 243.3 on RSProt 7dafe0ab: green (191 pass, 0 fail, 59 not
run, every extended-info block the client names written); on a28df3b5 the 10 blocks it drops (player freeze,
transparency; NPC transparency, head, head icon and body customisation, base animation set, freeze, level change,
name change: 7dafe0ab writes them); on 135e5490 the 17 blocks it drops (those 10, the player's
tinting, spotanim, say and exact move and the NPC's exact move, spotanim and tinting); on the generated module alone
(184 pass, 21 fail, 45 not run), 21 fallbacks to desktop codecs of another layout, which the hand-written module's
codecs replace. 2 the client's whole layout contradicts: the ties MOVE_MINIMAPCLICK, EVENT_NATIVE_MOUSE_CLICK_V2. 19
the part read does: 15 rows of HAND.md (MIDI_JINGLE, IF_SETSCROLLPOS, VARP_LONG, IF_SETNPCHEAD, IF_SETANGLE,
UPDATE_ZONE_PARTIAL_ENCLOSED_V2, MAP_ANIM_SPECIFIC, IF_SETCOLOUR, UPDATE_INV_FULL, PLAYER_SPOTANIM_SPECIFIC_V2,
LOC_ANIM_SPECIFIC, OBJ_CUSTOMISE_SPECIFIC, OBJ_CUSTOMISE_SPECIFIC_V2, LOC_ADD_CHANGE_V3, LOC_ADD_CHANGE_V4) and 4 zone
prots (LOC_DEL, LOC_ANIM, SOUND_AREA_V2, MAP_ANIM) whose payload writer is generated (AndroidZoneProts.kt) and whose
encoder as a packet of its own, a call of that writer, is not. Zone index 16 of 16.

The check failures of 241.4 (c2s 31 MOVE_GAMECLICK, 38 OPLOC6, s2c 108 CAM_TARGET_V4: the 241 module's branching
encoder writes the selector p1Alt2, the client reads p1Alt3) and 242.3 / 242.4 (c2s 76 OPPLAYERT field 3: the sender
stores the high byte then the low byte ^ 0x80, p2Alt2, the 242 module reads p2Alt3; c2s 28 SEND_PING_REPLY's last
byte: the sender, read through its p4 helpers, stores the constant 0x80 where the 242 module reads g1Alt1) are those
revisions' reference modules against the client's code; no server runs 241 or 242.

The extractor's shapes read since 243.3's first record: a sender's tail followed through its gotos to where the
branches join (OPNPC*_V2's subop negated there, ELF 0x5781d8 in 243.2), a sibling branch's assignments kept out of it,
a flag written as one of two constants (0x7f / 0x80: p1Alt3), stores through a typed pointer into the buffer, a byte
swap stored into a stack variable's piece (PROJANIM_SPECIFIC_V5 +21, big-endian p2), a for loop's count. Since: a store
through a cast array (`((char *)(B + P))[2] = v`), a position Ghidra splits into stack pieces (CONCAT71: the 12 C->S
senders that read as empty), `(long)p + n` as n bytes, a packed value stored byte-swapped (`x >> 7 | x << 9`: p2), a
subtraction (`h - b`) as no transform, `(b >> 2) ^ 0x20` as Alt1, a test against a constant weaker than a use that
computes with the byte, and RSProt's `bound(P.X) { b -> .. }` rows read as the module's codecs.

index.tsv's 243.3 row: revision 243, .so sha256 d4dea196fcfab6c77dea42dbdbc9c22b7de35678d1efeeec57cac3a5f2c55f94,
predecessor 243.2, archive 243.3/, re/243.3, protmap/243.3, docs/protocol/243.3.md, modules protmap/243.3/module and
~/src/rsprot-243 osrs-243-android.

Cost: `re-build.sh --all 243.2 243.3` from nothing (a scratch RE) took 19 min 49 s wall (25 min user): with 11.9 GB
free and 6G per project the second project waits for the first (243.2 passes 451 s + 174 s, 243.3 414 s + 144 s),
so on this host --all runs one project at a time; with 18 GB free two run together. Each build from the archive is
two commands, about 13 minutes of Ghidra (project pass 1 380-436 s, pass 2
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
