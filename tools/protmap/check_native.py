#!/usr/bin/env python3
"""check_native.py <store>: every native offset the build uses is a row of the tables and inside the function it names.

Reads the library out of the split APK store.sha256 pins (<store>/<build>/split_config.arm64_v8a.apk) and checks
protmap/<build>/native.tsv and native-hand.tsv against it, then native/src and its kBuilds entry against the tables.
Prints a line for each wrong row or name, FAIL native/<rule> <what> -> <fix>, and exits 1; 75 when it could not run.

What a row is, from the tables alone (never from its value):
  native-hand.tsv    its kind column: text, data, off, code
  native.tsv         a row native-hand.tsv decides: that kind. Otherwise kind addr by how it was found: 'function ...'
                     and 'code' are text, 'data', 'data-near' and 'table' (a vtable) are data; any other is refused.
                     inline: 'as <name>' is what that row is, else off. off, code and section (agent.py's bounds) as they say
What it must be:
  text    in .text at a multiple of 4, and by its name
            k...Ret    a return address: inside a function, right after a call
            k...Body   a hooked body: inside a function, starting with the words of its k...BodyCode row
            any other  a function's entry (.eh_frame_hdr), of more than one instruction (a lone branch or ret is a
                       neighbour's thunk, nothing to call or hook)
  data    in a section of the library that is loaded and not executable
  code    the words at the address each inline_hook of native/src pairs it with
  off     nothing of the library to hold it to: only its value in the sources
"""
import hashlib
import os
import re
import struct
import sys
import zipfile

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import port_offsets as po  # noqa: E402
import rematch  # noqa: E402

LIB = 'lib/arm64-v8a/liblibs.hal.system.osclient.so'


class CannotRun(Exception):
    pass


def pinned(store):
    """(build, the library's bytes) of the APK store.sha256 pins."""
    pins = [line.split() for line in open(os.path.join(rematch.REPO, 'store.sha256')) if line.strip()]
    pin = next(((h, p) for h, p in pins if p.endswith('/split_config.arm64_v8a.apk')), None)
    if pin is None:
        raise CannotRun('store.sha256 names no split_config.arm64_v8a.apk')
    path = os.path.join(store, pin[1])
    try:
        with open(path, 'rb') as f:
            if hashlib.sha256(f.read()).hexdigest() != pin[0]:
                raise CannotRun('%s is not the APK store.sha256 pins' % path)
        return pin[1].split('/')[0], zipfile.ZipFile(path).read(LIB)
    except (OSError, KeyError, zipfile.BadZipFile) as e:
        raise CannotRun('%s: %s' % (path, e))


class Library(po.Elf):
    def __init__(self, blob):
        super().__init__(blob)
        shoff, = struct.unpack_from('<Q', blob, 0x28)
        size, n, _ = struct.unpack_from('<HHH', blob, 0x3a)
        self.data = []  # the loaded sections that are not executable: SHF_ALLOC without SHF_EXECINSTR
        for i in range(n):
            _name, _type, flags, va, _off, length = struct.unpack_from('<IIQQQQ', blob, shoff + i * size)
            if flags & 2 and not flags & 4:
                self.data.append((va, va + length))
        va, off, _ = self.sec['.note.gnu.build-id']
        self.build_id = blob[off + 16:off + 36].hex()
        va, off, _ = self.sec['.eh_frame_hdr']  # each function's end: its FDE's length (pc-relative sdata4)
        eva, eoff, _ = self.sec['.eh_frame']
        self.size = {}
        for i in range(struct.unpack_from('<I', blob, off + 8)[0]):
            start, fde = struct.unpack_from('<ii', blob, off + 12 + 8 * i)
            self.size[va + start], = struct.unpack_from('<I', blob, va + fde - eva + eoff + 12)

    def word(self, a):
        return self.words[(a - self.text_va) // 4]

    def words_at(self, a, n):
        return [self.word(a + 4 * i) for i in range(n) if self.in_text(a + 4 * i)]

    def inside(self, a):
        """a is in a function, past its entry."""
        i = po.bisect.bisect_left(self.funcs, a) - 1
        return a not in self.funcset and i >= 0 and a < self.funcs[i] + self.size[self.funcs[i]]

    def after_call(self, a):
        w = self.word(a - 4)
        return w >> 26 == 0x25 or w & 0xfffffc1f == 0xd63f0000  # BL, BLR


class Row:
    def __init__(self, table, file, name, kind, value):
        self.table, self.file, self.name, self.kind, self.value = table, file, name, kind, value

    def __str__(self):
        return '%s: %s %s %s' % (self.table, self.file, self.name, rematch.fmt(self.value))


def value(s, words):
    x = [int(v, 16) for v in re.findall(r'0x[0-9a-fA-F]+', s)]
    return x if words else x[0] if x else None


def kind_of(kind, how, name_kinds):
    if kind != 'addr' and not (kind == 'inline' and how.startswith('as ')):
        return 'off' if kind == 'inline' else kind
    if kind == 'inline':
        kinds = {name_kinds.get(n) for n in how[3:].split('/')}
        return kinds.pop() if len(kinds) == 1 else None
    if how == 'code' or how.startswith('function '):
        return 'text'
    return 'data' if how in ('data', 'data-near', 'table') else None


def read_tables(rec):
    """(the rows of both tables, {(file, name): the row that decides it}); a kind of None is a row nothing places."""
    hand = [Row('native-hand.tsv', f, n, k if k in ('text', 'data', 'off', 'code') else None, v)
            for f, n, k, v, _reason in rematch.read_hand(os.path.join(rec, 'native-hand.tsv'))]
    decided = {(r.file, r.name): r for r in hand}
    raw = [line.rstrip('\n').split('\t') for line in open(os.path.join(rec, 'native.tsv')) if line[0] != '#']
    kinds = {}  # of the named rows, for the inline uses of their values
    for f, n, kind, _old, _new, how, *_ in raw:
        if ':' not in f:
            kinds[n] = decided[(f, n)].kind if (f, n) in decided else kind_of(kind, how, {})
    rows = []
    for f, n, kind, _old, new, how, *_ in raw:
        k = decided[(f, n)].kind if (f, n) in decided else kind_of(kind, how, kinds)
        rows.append(Row('native.tsv', f, n, k, value(new, kind == 'code')))
    return rows + hand, {**{(r.file, r.name): r for r in rows}, **decided}


def misplaced(lib, row, by_name):
    """(rule, why, fix) when the row's value is not what its kind says, else None."""
    a = row.value
    if row.kind is None or a is None:
        return 'unplaced', 'nothing says what it is', 'decide it in native-hand.tsv, with its kind'
    if row.kind == 'data':
        if not any(lo <= a < hi for lo, hi in lib.data):
            return 'data', 'is in no data section', 'the address of the global or vtable'
    if row.kind != 'text':
        return None
    if not lib.in_text(a):
        return 'text', 'is outside .text (%#x to %#x)' % (lib.text_va, lib.text_va + 4 * len(lib.words)), 'the address of the code it names'
    if a % 4:
        return 'boundary', 'is not at an instruction boundary', 'the address of the code it names'
    if row.name.endswith('Ret'):
        if not (lib.inside(a) and lib.after_call(a)):
            return 'return', 'is not a return address (the instruction before it is no call)', 'the address after the call it names'
    elif row.name.endswith('Body'):
        code = by_name.get((row.file, row.name + 'Code'))
        if not lib.inside(a) or code is None or not code.value or lib.words_at(a, len(code.value)) != code.value:
            return 'body', 'is not inside a function at the words of %sCode' % row.name, 'the address of the body it names'
    elif lib.size.get(a, 0) <= 4:
        return 'entry', "is no function's entry", 'the entry of the function it names'
    return None


def check(lib, build, rec):
    """The FAIL lines, each without its 'FAIL native/'."""
    out = []
    rows, by_name = read_tables(rec)
    bad = set()  # (file, name) already refused: one line a row
    table_fix = 'protmap/%s: ' % build

    def refuse(key, rule, what, fix):
        if key not in bad:
            bad.add(key)
            out.append('%s %s -> %s' % (rule, what, fix))

    for r in rows:
        wrong = misplaced(lib, r, by_name)
        d = by_name[(r.file, r.name)]
        if wrong:
            refuse((r.file, r.name), wrong[0], '%s %s' % (r, wrong[1]), table_fix + wrong[2])
        elif d.value != r.value:
            refuse((r.file, r.name), 'tables', '%s is %s in %s' % (r, rematch.fmt(d.value), d.table), table_fix + 'one value')

    name, build_id, items = rematch.native_items()
    if (name, build_id) != (build, lib.build_id):
        refuse('kBuilds', 'build', "game.cpp's kBuilds is for %s %s, the pinned library is %s %s" % (name, build_id, build, lib.build_id),
               'port the sources to the pinned build')
    held, addresses = {}, {}  # by file: the values its rows hold, and those that are addresses
    for r in by_name.values():
        f = r.file.split(':')[0]
        if r.kind != 'code':
            held.setdefault(f, set()).add(r.value)
            if r.kind in ('text', 'data'):
                addresses.setdefault(f, set()).add(r.value)
    declared = {}
    reported = set()  # (file, value) of a refused name, not told again as a literal
    for f, n, kind, v, _ctx in items:
        if ':' in f or kind == 'section':
            continue
        declared[(f, n)] = (kind, v)
        r = by_name.get((f, n))
        if r is None:
            refuse((f, n), 'unknown', '%s uses %s = %s, which the tables do not hold' % (f, n, rematch.fmt(v)),
                   table_fix + 'a row in native-hand.tsv, or the name the tables give it')
        elif r.value != v:
            refuse((f, n), 'value', '%s has %s = %s, the row says %s' % (f, n, rematch.fmt(v), rematch.fmt(r.value)),
                   'native/src/%s or protmap/%s, whichever is wrong' % (f, build))
        elif {'addr': 'address', 'off': 'offset', 'code': 'words'}[kind] != {'text': 'address', 'data': 'address', 'off': 'offset'}.get(r.kind, 'words'):
            refuse((f, n), 'kind', '%s declares %s an %s, its row is %s' % (f, n, 'address (uintptr_t)' if kind == 'addr' else 'offset (uint32_t)', r.kind),
                   'uintptr_t for an address, uint32_t for an offset, and the kind it is')
        if (f, n) in bad and not isinstance(v, list):
            reported.add((f, v))
    check_literals(lib, items, held, addresses, reported, refuse, table_fix)
    check_hooks(lib, declared, by_name, bad, refuse, table_fix)
    return out


def sources():
    src = os.path.join(rematch.REPO, 'native', 'src')
    for f in sorted(os.listdir(src)):
        if f.endswith(('.cpp', '.h', '.S')):
            yield f, rematch.strip_comments(open(os.path.join(src, f)).read())


def check_literals(lib, items, held, addresses, reported, refuse, table_fix):
    """A value written inline is one the file's rows hold: each offset the item reader finds, and any number as large as
    an address of the library (a colour mask is no address)."""
    used = [(f.split(':')[0], int(f.split(':')[1]), v, kind == 'addr') for f, _n, kind, v, _c in items if ':' in f]
    for f, text in sources():
        for m in re.finditer(r"\b0[xX][0-9a-fA-F']+|\b[1-9][\d']{6,}", text):
            v = int(m.group().replace("'", ''), 0)
            if v != 0xffffff and (lib.in_text(v) or any(lo <= v < hi for lo, hi in lib.data if lo >= lib.text_va)):
                used.append((f, text.count('\n', 0, m.start()) + 1, v, False))
        for m in re.finditer(r'\bconstexpr (?:std::)?uintptr_t ([^;()]+);', text):  # an address computed from others
            for d in re.split(r',(?![^{]*\})', m.group(1)):
                n, _, init = d.partition('=')
                if init and not re.match(r'\s*\{?\s*0x[0-9a-fA-F]+[uUlL]*\s*(\}|$)', init) and not re.match(r'\s*\{', init):
                    refuse((f, n.strip()), 'unknown', '%s computes %s = %s' % (f, n.strip(), ' '.join(init.split())), 'write its address, with a row')
    for f, line, v, address in used:
        if (f, v) in reported:
            continue
        if v not in held.get(f, ()):
            refuse((f, v), 'unknown', '%s:%d uses %#x, which the tables do not hold for that file' % (f, line, v), table_fix + 'the value of its row, or a row in native-hand.tsv')
        elif address and v not in addresses.get(f, ()):
            refuse((f, v), 'kind', '%s:%d uses %#x as an address, its row is an offset' % (f, line, v), table_fix + 'the kind it is')


def check_hooks(lib, declared, by_name, bad, refuse, table_fix):
    """inline_hook(base + <address>, <words>, ...): the library has those words there, else the hook is not installed."""
    for f, text in sources():
        for m in re.finditer(r'\binline_hook\((?!uintptr_t)([^;]*)', text):
            mm = re.match(r'\s*\w+ \+ (?:g_build->)?(\w+),\s*(\w+),', m.group(1))
            keys = [(f, n) for n in mm.groups()] if mm else []
            if not keys or any(k not in declared for k in keys):
                refuse((f, m.start()), 'hook', '%s:%d hooks what the check cannot read' % (f, text.count('\n', 0, m.start()) + 1),
                       'inline_hook(g_base + <its address constant>, <its words constant>, ...)')
                continue
            if any(k in bad or k not in by_name for k in keys):
                continue
            a, code = (by_name[k] for k in keys)
            if lib.words_at(a.value, len(code.value)) != code.value:
                refuse(keys[1], 'words', '%s are not the words at %s %#x' % (code, a.name, a.value), table_fix + 'the words of the pinned library')


def main(argv):
    if len(argv) != 1:
        sys.exit(__doc__)
    try:
        build, blob = pinned(argv[0])
        rec = os.path.join(rematch.REPO, 'protmap', build)
        fails = check(Library(blob), build, rec)
    except CannotRun as e:
        print('could not run: %s' % e)
        return 75
    for line in fails:
        print('FAIL native/' + line)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
