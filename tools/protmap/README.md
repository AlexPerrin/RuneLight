# tools/protmap

The official Android client's game protocol, per build, from its own code: opcode tables, each opcode's prot, the
client's field order and transforms, the extended-info blocks, an RSProt Android module generated from them and
checks of any module against them. The process and the per-build numbers are in [protmap/PROCESS.md](../../protmap/PROCESS.md).

Read this first, then only the module a change touches.

| Tool | What it does |
|---|---|
| `re-build.sh <build> <prev>` | `re/<build>/osclient.so` from the archived split APK, its Ghidra project, then `rematch.py` |
| `rematch.py <re/prev> <re/build>` | matches every function of the previous build, carries the dispatcher (`anchors.json`) and the client's native offsets (`native.tsv`, `native.inc`, `rematch.txt`) |
| `apply_native.py <build>` | writes `native.inc` and the changed rows of `native.tsv` into native/src and tools/agent.py (client-port-<rev>) |
| `check_native.py <store>` | `./check native`: each row of `native.tsv` and `native-hand.tsv` against the pinned library, and native/src against the rows |
| `port_offsets.py` | the address and struct-offset matching `rematch.py` uses; by hand: `OLD.so NEW.so ADDR...`, `--fields FUNC...`, `--struct OFF,...` |
| `protmap.py all <build>` | extract, match, check and generate the protocol mapping of a build |
| `extract.py`, `cparse.py`, `match.py`, `validate.py`, `rsprot.py` | the steps and readers `protmap.py` runs |
| `test_protmap.py` | `python3 -m unittest discover -s tools/protmap -p 'test_*.py'` |

## Native offsets

`protmap/<build>/native.tsv` is `rematch.py`'s output and only that: every run writes it again. Its items are every
native offset of the sources: game.cpp's Build entry, the constants of every file of native/src (a Client offset
declared uint32_t, an address uintptr_t, a function's first words a uint32_t array), each literal written in code (an inline use of a named value takes that row's port), and agent.py's data bounds. Each row is carried
by its votes (functions matched instruction by instruction), a struct field with few votes by its well-voted
neighbours' shift, and a field of a Client sub-struct by the struct's own move:

- A sub-struct handed to a callee by address (an add of Client + X into an argument register that the next call
  reads) moves as one block. The matched call sites name its new base; the callee's reads through the pointer (its
  copies, and the callees it is handed on to) give its extent and each field's place in it. Every Client field inside
  it reads new base + its place, and a field's own votes never decide against it (243.3: the ambient sound context,
  Client +0x2f10 in 242.3, moved +0x10, while +0x2f30 kept two stale votes for +0).
- The callee's reads do not say whose struct it is, so a struct reads its rows only when anchored: its well-voted rows
  (2 or more votes) give its shift by more votes than any other shift. An undecided struct (its call sites name two
  bases) or an unanchored one leaves its rows to their votes.

A row a person decides (Ghidra) goes in `protmap/<build>/native-hand.tsv`, never in `native.tsv`:

```
# file	name	kind	value	reason
game.cpp:1030	0x2f18	off	0x2f28	Ghidra: ambient ctx +8 mixer (...)
```

`kind` is `text` (an address in .text), `data` (an address outside it), `off` (a struct offset) or `code` (instruction
words). It is what `./check native` holds the row to, over the kind the tool read. An address constant is named for
where it is: `k...Ret` a return address, `k...Body` a body inside a function (with its words, `k...BodyCode`), any other
a function's entry. A constant added to the sources gets its row here in the same change.

`rematch.py` applies each hand row over its own reading (how `hand: <reason>`, the tool's reading kept in votes) and
`rematch.txt` names each hand row the tool now contradicts (re-check it), gives too (it can go) or that names no item.

## A row looks wrong: start here

    python3 tools/protmap/protmap.py explain <build> <s2c|c2s> <opcode>

prints the row, the code read (the dispatcher case or each sender: function, Ghidra address, decompiled file), the
dominating code and the code after the call that the parse used, each field with its transform and source lines, and
the round-trip against the codec. Then fix the module below that produced the wrong step and regenerate.

## Commands (protmap.py)

    all <build>                    extract, match, extinfo, check, generate, in that order
    module <build>                 the generated module in protmap/<build>/module, compared and compiled
    check-module <build> <dir>     any RSProt Android module against the build's tables
    compile <build> [<dir>]        the generated module compiled against RSProt (a worktree of android/<revision>)
    rename <from> <to> <file>...   RSProt sources renamed by protmap/renames.tsv in one pass
    explain <build> <side> <op>    one row's parse

`<build>` is an official build (243.3) or a revision record (242r, 243). Bulky work (decompiled C, objdump, the
extracted JSON) lives under `re/protmap/<build>/`.

## Modules

| module | job | in -> out | functions a change usually touches |
|---|---|---|---|
| extract.py | size tables, packet constructor, decompiled dispatcher, senders and callees | .so, Ghidra project -> re/protmap/<b>/extracted.json, protmap/<b>/extracted.tsv, tables.json | `extract` (the dispatcher cases and senders), `callee_reads` (a function given the buffer: str, smart, huffman, a fixed read spliced in by `splice`, or why it stops), `callee_writes` (a C->S write helper given the buffer object: a fixed write spliced in, a string, smart or huffman, or why it stops), `var_tokens` (a C->S size header), `decompile` |
| cparse.py | read and write sequences from decompiled C | C text -> fields (offset, width, transform) and token segments | `Seq.step` (one statement), `fields` / `byte_role` / `name` (reads), `write_fields` (writes), `read_tokens` / `write_tokens` (cut at reader calls, strings, loop entries), `inline_smart`, `branches` (the paths of if / else blocks that read a packet value or write), `Seq.helper_call` and `packet_vars` (a sender's write helpers, its send), `select_set`, `mark_loops`, `dominating`, `path_after` (the code after a call), `senders`, `program` / `walk` (a loop block's entry along one path, gotos followed, smarts named) |
| match.py | opcode -> prot | extracted.json, the previous build's mapping, hand.tsv -> mapping.tsv, mapping.md, enums.kt.txt | `run` (size, widths, carry-over, code similarity), `same_code` and the twin check, `pick` / `assign_max` (`MARGIN`, near-ties as an assignment), `near_tie` / `settle` (facts: the rematch function map, a case's own code, the zone payload), `zone_of`, `generate` |
| validate.py | the check: static, round-trip, bench | mapping, extracted, the reference module -> check.md | `row_check` (one row against the codec the server uses: `whole_check`, then `part_check` / `contradicted` on a row read only in part: each field read at a known offset against the codec's bytes there), `round_trip`, `client_paths` (the client's whole sequence per path, or why it is not read: what module generates from), `sequence` (token segments; a branching codec path by path; a loop's entries, the rest of a packet: `repeats`), `row_check` on `variants` (each sender or handler path), `context`, `run` |
| extinfo.py | the player and NPC extended-info blocks, each named or its reason; the zone function's payloads | anchors.json extinfo addresses, hand.tsv, RSProt desktop encoders -> extinfo.tsv | `run`, `blocks`, `read_block`, `loop_text` / `field_names` (a loop's fields column), `by_desktop`, `unnamed_reason`, `zone_layouts` |
| module.py | the generated RSProt module and its comparison | mapping, roles.tsv, RSProt desktop codecs -> protmap/<b>/module/ | `generate` (`withhold`: without roles.tsv), `assign` (no order fallback), `generated` (one codec), `parts` / `reorder` (its calls in the client's order), `in_place` (branches of different layouts), `seed_roles` / `read_roles`, `zone_file`, `compare` (fields decided from the client vs taken from roles.tsv), `record_compile` |
| checkmod.py | check-module | a module dir -> report, exit 1 on a failure | `check` (prots, the round-trip of every mapped prot against the codec the module binds, its own or the desktop one it delegates to; a server prot it does not bind fails), `check_extinfo` / `writers`, `enc_layout` (an encoder's writes in wire order) |
| compile.py | the generated sources compiled in an RSProt worktree | module dir -> compile result | `run` |
| rsprot.py | RSProt sources: desktop prots, sizes, codec layouts and tokens; the Android module's | an RSProt tree -> dicts | `Rev` (`server_codecs`, `bound` (the prots the module's repository binds), `android_codecs`, `android_tokens`), `units` (declarations, Triple and bound rows), `layout`, `tokens` and `paths` (`Branches`: each path of a branching or looping codec; `flat_loops`: a loop of fixed entries as `loop(..)`, the rest taken whole as `rest`), `codecs` |
| rename.py | renames.tsv applied in one pass, the one applier | renames.tsv -> {old: new} | `table` (refuses two names to one), `name`, `text`, `files` |
| explain.py | one row's parse | a row -> text | `run`, `show_fields`, `show_tokens` |
| rematch.py | one build's reversing carried to the next | re/<prev>, re/<build> -> re/<build>/match/functions.tsv, anchors.json, native.tsv, rematch.txt | `match_functions`, `native_items`, `port_native` |
| port_offsets.py | ELF addresses and struct offsets of one .so mapped to another | two .so -> address pairs | `port`, `field_map`, `struct_map` |
| index.py | the archive's index | archive dirs -> ~/osrs-plugins-reverse/index.tsv | `rows`, `write` |
| re-build.sh | archived builds to Ghidra projects, in parallel as memory allows, then rematch in build order | archive -> re/<build>/ | `--all` |

## Data files per build (protmap/<build>/)

- anchors.json: .so, Ghidra project, dispatcher, RSProt tree, revision, previous build, reference module, extinfo readers
- tables.json, extracted.tsv: the size tables and the client's fields per opcode
- mapping.tsv, mapping.md, enums.kt.txt: the prot per opcode, how identified, the docs table, the enum rows
  A layout is `<offset>:<name>` per field, named as RSProt's writes: `p1` to `p4` big-endian by width; `p1Alt1` is v + 128,
  `p1Alt2` -v, `p1Alt3` 128 - v; `p2Alt1` little-endian, `p2Alt2` and `p2Alt3` big- and little-endian with 128 added to the low
  byte; `p4Alt1` little-endian; the other 3- and 4-byte Alts are mixed byte orders. `w<n>?` is a width whose transform is not read
- hand.tsv: a person's rows, each with its reason (a twin, a zone index)
- roles.tsv: the message property of each part of a codec (fields of one width, strings), from the verified module at the same wire position
- extinfo.tsv: the extended-info blocks (flag, block, fields, transforms)
- native.tsv, native.inc, rematch.txt: native offsets and struct fields carried by rematch
- check.md: static failures, round-trip (pass, fail, not run by reason, each not-run row), bench
- module/: the generated Kotlin, HAND.md (not generated, with reasons; the zone index table), compare.md, counts.json, compile.txt
- protmap/renames.tsv (all builds): RSProt prot and class renames between the versions two revisions map against
