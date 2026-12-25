# tools/protmap

The per-build reversing tools of the official Android client; the process and the record of each build are in
`protmap/PROCESS.md`.

| Tool | What it does |
|---|---|
| `re-build.sh <build> <prev>` | `re/<build>/osclient.so` from the archived split APK, its Ghidra project, then `rematch.py` |
| `rematch.py <re/prev> <re/build>` | matches every function of the previous build, carries the dispatcher (`anchors.json`) and the client's native offsets (`native.tsv`, `native.inc`, `rematch.txt`) |
| `port_offsets.py` | the address and struct-offset matching `rematch.py` uses; by hand: `OLD.so NEW.so ADDR...`, `--fields FUNC...`, `--struct OFF,...` |
| `protmap.py all <build>` | extract, match, check and generate the protocol mapping of a build |
| `extract.py`, `cparse.py`, `match.py`, `validate.py`, `rsprot.py` | the steps and readers `protmap.py` runs |
| `test_protmap.py` | `python3 -m unittest discover -s tools/protmap -p 'test_*.py'` |

## Native offsets

`protmap/<build>/native.tsv` is `rematch.py`'s output and only that: every run writes it again. Each row is carried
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
# file	name	value	reason
game.cpp:1030	0x2f18	0x2f28	Ghidra: ambient ctx +8 mixer (...)
```

`rematch.py` applies each hand row over its own reading (how `hand: <reason>`, the tool's reading kept in votes) and
`rematch.txt` names each hand row the tool now contradicts (re-check it), gives too (it can go) or that names no item.
