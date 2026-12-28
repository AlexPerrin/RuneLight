"""RSProt sources: the desktop prots and sizes of a revision, and the field transforms each codec writes or
reads, in order (desktop encoders / decoders, and the Android module's own codecs)."""
import glob
import os
import re

VAR = {'Prot.VAR_BYTE': -1, 'Prot.VAR_SHORT': -2}
SPEC = {'p1': 'p1', 'p1a1': 'p1Alt1', 'p1a2': 'p1Alt2', 'p1a3': 'p1Alt3', 'p2': 'p2', 'p2a1': 'p2Alt1',
        'p2a2': 'p2Alt2', 'p2a3': 'p2Alt3', 'p3': 'p3', 'p3a1': 'p3Alt1', 'p3a2': 'p3Alt2', 'p3a3': 'p3Alt3',
        'p4': 'p4', 'p4a1': 'p4Alt1', 'p4a2': 'p4Alt2', 'p4a3': 'p4Alt3'}
CALL = re.compile(r'\b(?:buffer|buf|b)\.([pg](?:1|2|3|4|8|CombinedId)(?:Alt[123])?|[pg][1-4]s(?:Alt[123])?|[pg]boolean|pjstr|gjstr|'
                  r'pdata\w*)\(')
SPECSTR = re.compile(r'"((?:\w+:p\d(?:a\d)?\s*)+)"')


def width(t):
    if t.startswith('CombinedId'):
        return 4
    m = re.match(r'(\d)', t)
    return int(m.group(1)) if m else None


def norm(call):
    """g2Alt1 / p2Alt1 / pCombinedIdAlt1 -> p2Alt1 / p4Alt1; None for a non-fixed-width call."""
    t = call[1:]
    if t.startswith('CombinedId'):
        return 'p4' + t[len('CombinedId'):]
    if t == 'boolean':
        return 'p1'
    m = re.match(r'^([1-4])s(Alt[123])?$', t)
    if m:
        return 'p' + m.group(1) + (m.group(2) or '')
    return 'p' + t if re.match(r'^[1-48](Alt[123])?$', t) else None


def prots(path):
    """[(name, opcode or None, size)] of an enum file (desktop: id from GameXProtId, opcode None)."""
    out, text = [], open(path).read()
    gone = set(re.findall(r'@Deprecated\((?:[^()]|\([^()]*\))*\)\s*([A-Z][A-Z0-9_]*)\(', text))  # the client no longer sends it
    for m in re.finditer(r'^\s+([A-Z][A-Z0-9_]*)\(\s*(?:\w+\.\w+|(\d+))\s*,\s*([\w.-]+)\s*,?\s*\)', text, re.M):
        if m.group(1) in gone:
            continue
        sz = VAR.get(m.group(3), None)
        out.append((m.group(1), int(m.group(2)) if m.group(2) else None, sz if sz is not None else int(m.group(3))))
    return out


def units(text, ref):
    """Split Kotlin text at top-level declarations, Triple(...) rows and bound(...) rows (a list's codec per prot:
    `bound(P.SET_HEADING) { b -> SetHeading(b.g1()) }`); yield (prot names, text)."""
    parts = re.split(r'(?m)^(?=(?:public |internal |private )?(?:class|object|fun|val) )|(?=\bTriple\()|(?=\bbound\()', text)
    for p in parts:
        names = set(re.findall(r'\b%s\.([A-Z][A-Z0-9_]*)\b' % ref, p))
        if len(names) == 1:
            yield names.pop(), p


def layout(unit):
    """The fixed-width transforms of one codec, in order; spec strings count as reads in order."""
    specs = SPECSTR.findall(unit)
    if specs:
        return [SPEC[f.split(':')[1]] for f in specs[0].split()]
    return [norm(c) for c in CALL.findall(unit)]


TOKEN = re.compile(r'\b(?:buffer|buf|b)\.([pg](?:1|2|3|4|8|CombinedId)(?:Alt[123])?|[pg][1-4]s(?:Alt[123])?|[pg]boolean|'
                   r'[pg]jstr2?|[pg]Smart\w*|[pg]Huffman|'
                   r'[pg]VarInt\w*|[pg]data\w*|[pg]Bytes\w*)\(')
BLOCK = re.compile(r'^\s*(?:\}\s*else\b|if\s*\(|for\s*\(|while\s*\(|when\b|repeat\(|.*\.forEach\b|.*\bfor \(|else\b)')


class Branches(str):
    """A codec that branches or loops: the reason (a str, as before) and .paths, each path's token sequence (an if
    without else taken and not, each else / when arm one path, a loop's body once)."""
    paths = ()
    calls = ()  # every call's token in the source's order


MAXPATHS = 256


def token(t):
    return norm(t) or ('str' if 'jstr' in t else 'smart' if 'Smart' in t else 'huffman' if 'Huffman' in t else t)


def huffman(unit):
    """A huffman codec call written as a buffer call (`huffmanCodec.encode(buffer, s)` -> `buffer.pHuffman(s)`)."""
    return re.sub(r'\bhuffman\w*\.(en|de)code\(buffer\b,?\s*', lambda m: 'buffer.%sHuffman(' % (
        'p' if m.group(1) == 'en' else 'g'), unit)


def close_of(lines, i):
    """The index of the line whose '}' closes the block lines[i] opens with its last '{'."""
    depth = 1
    for j in range(i + 1, len(lines)):
        for ch in lines[j]:
            depth += {'{': 1, '}': -1}.get(ch, 0)
            if depth == 0:
                return j
    return len(lines) - 1


def paths(lines, token=token):
    """[token sequence] of every path through Kotlin lines (see Branches); None past MAXPATHS. token: a call's token."""
    res, i = [[]], 0
    while i < len(lines):
        s = lines[i].strip()
        if s.endswith('{') and not s.startswith('}'):
            j = close_of(lines, i)
            alts = []
            if re.match(r'(?:else )?if\s*\(', s):
                k, has_else = i, False
                while True:
                    alts.append(paths(lines[k + 1:j], token))
                    m = re.match(r'\}\s*else\b(.*)\{$', lines[j].strip())
                    if not m:
                        break
                    has_else = has_else or not m.group(1).strip().startswith('if')
                    k, j = j, close_of(lines, j)
                if not has_else:
                    alts.append([[]])
            elif re.match(r'when\b', s):
                body, a = lines[i + 1:j], 0
                while a < len(body):
                    t = body[a].strip()
                    if t.endswith('{') and '->' in t:
                        e = close_of(body, a)
                        alts.append(paths(body[a + 1:e], token))
                        a = e + 1
                    else:
                        if '->' in t:
                            alts.append([[token(m.group(1)) for m in TOKEN.finditer(t)]])
                        a += 1
            else:  # a loop (its body once) or any other block (a scope, a function)
                alts.append(paths(lines[i + 1:j], token))
            flat = [p for a in alts if a is not None for p in a]
            if any(a is None for a in alts) or len(res) * len(flat) > MAXPATHS:
                return None
            res = [r + p for r in res for p in flat]
            i = j + 1
            continue
        toks = [token(m.group(1)) for m in TOKEN.finditer(lines[i])]
        if len(toks) > 1 and re.search(r'\bif \(.*\belse\b', lines[i]):
            res = [r + [t] for r in res for t in toks]
        else:
            res = [r + toks for r in res]
        i += 1
    out = []
    for p in res:
        if p not in out:
            out.append(p)
    return out


REST = re.compile(r'\.buffer\.copy\(\)|\breaderIndex\([\w.]*writerIndex\(\)\)|\bskipBytes\([\w.]*readableBytes\(\)\)')
LOOP = re.compile(r'\b(?:for|while|repeat|forEach)\b')


def flat_loops(unit):
    """unit with each loop whose body is straight-line fixed reads or writes written as one line `LOOP(<tokens>)`
    (an entry the loop repeats), and the rest of the packet taken whole (`buffer.copy()`) as `REST()`."""
    lines, out, i = unit.split('\n'), [], 0
    while i < len(lines):
        ln = lines[i]
        if LOOP.search(ln) and BLOCK.match(ln) and ln.rstrip().endswith('{'):
            j = close_of(lines, i)
            body = lines[i + 1:j]
            toks = [token(m.group(1)) for b in body for m in TOKEN.finditer(b)]
            if toks and not any('{' in b or '}' in b for b in body) and all(re.match(r'p\d', t) for t in toks):
                out.append('LOOP(%s)' % ' '.join(toks))
                i = j + 1
                continue
        if not REST.search(ln):
            out.append(ln)
        elif 'REST()' not in out:
            out.append('REST()')
        i += 1
    return '\n'.join(out)


def tokens(unit):
    """A codec's wire tokens in order: a fixed-width transform (p2Alt1), str, smart (pSmart*), 'loop(<tokens>)' (a
    loop of fixed entries), 'rest' (the rest of the packet taken whole), or another variable call by name; when a
    call sits in a branch or another loop, a Branches reason ('the codec branches (..)' / 'the codec loops (..)')
    carrying each path's tokens."""
    out, depth, opened, kinds = [], 0, [], []
    unit = flat_loops(huffman(unit))
    for line in unit.split('\n'):
        m = re.fullmatch(r'LOOP\((.*)\)', line)
        if m or line == 'REST()':
            out.append('loop(%s)' % m.group(1) if m else 'rest')
            continue
        if BLOCK.match(line) and '{' in line:
            opened.append(depth)
            kinds.append('loops' if re.search(r'\b(?:for|while|repeat|forEach)\b', line) else 'branches')
        for m in TOKEN.finditer(line):
            if opened:
                b = Branches('the codec %s (%s %s)' % (kinds[-1], 'a write in' if 'outgoing' in unit or 'buffer.p' in unit
                                                       else 'a read in', line.strip()[:50]))
                b.paths = paths(unit.split('\n')) or ()
                b.calls = [token(t) for t in TOKEN.findall(unit)]
                return b
            out.append(token(m.group(1)))
        depth += line.count('{') - line.count('}')
        while opened and depth <= opened[-1]:
            opened.pop()
            kinds.pop()
    return out


def codecs(root, ref):
    """{prot: (layout, delegates)} of every codec under root that names exactly one prot of `ref`."""
    out = {}
    for f in sorted(glob.glob(os.path.join(root, '**', '*.kt'), recursive=True)):
        text = open(f).read()
        for prot in re.findall(r'AndroidDelegating(?:En|De)coder\(\s*%s\.([A-Z][A-Z0-9_]*)' % ref, text):
            out.setdefault(prot, ([], True))  # one row of a list of delegating codecs
        for prot, u in units(text, ref):
            dele = re.search(r'AndroidDelegating(?:En|De)coder\(', u) is not None or 'readFields' in u and not SPECSTR.search(u)
            lay = layout(u)
            if prot in out and out[prot][0] and not lay:
                continue
            out[prot] = (lay, dele and not lay)
    return out


class Rev:
    """One revision's RSProt protocol tree (protocol/osrs-<rev>)."""

    def __init__(self, root, rev):
        self.base = os.path.join(root, 'protocol', 'osrs-%s' % rev)
        d = os.path.join(self.base, 'osrs-%s-desktop' % rev, 'src', 'main', 'kotlin')
        self.desktop = d
        self.s2c = {n: sz for n, _, sz in prots(glob.glob(d + '/**/outgoing/prot/GameServerProt.kt', recursive=True)[0])}
        self.c2s = {n: sz for n, _, sz in prots(glob.glob(d + '/**/incoming/prot/GameClientProt.kt', recursive=True)[0])}
        self.enc = codecs(os.path.join(d, 'net/rsprot/protocol/game/outgoing'), 'GameServerProt')
        self.dec = codecs(os.path.join(d, 'net/rsprot/protocol/game/incoming'), 'GameClientProt')
        self.android = os.path.join(self.base, 'osrs-%s-android' % rev, 'src', 'main', 'kotlin')

    def android_prots(self):
        f = glob.glob(self.android + '/**/AndroidGameServerProt.kt', recursive=True)
        g = glob.glob(self.android + '/**/AndroidGameClientProt.kt', recursive=True)
        if not f or not g:
            return None
        return prots(f[0]), prots(g[0])

    def android_tokens(self):
        """{('s2c'|'c2s', prot): tokens or None} of the module's codecs (a delegating one: the desktop codec's)."""
        out, self.zone_writers = {}, set()
        for side, ref, droot, dref in (('s2c', 'AndroidGameServerProt', 'outgoing', 'GameServerProt'),
                                       ('c2s', 'AndroidGameClientProt', 'incoming', 'GameClientProt')):
            desk = {}
            for f in sorted(glob.glob(os.path.join(self.desktop, 'net/rsprot/protocol/game', droot, '**', '*.kt'),
                                      recursive=True)):
                for prot, u in units(open(f).read(), dref):
                    desk.setdefault(prot, tokens(u))
            alltext = '\n'.join(open(f).read() for f in glob.glob(os.path.join(self.android, '**', '*.kt'), recursive=True))
            writers = {m.group(1): m.group(2) for m in re.finditer(
                r'fun (write\w+)\(buffer: JagByteBuf, message: \w+\) \{\n(.*?)\n    \}\n', alltext, re.S)}
            for f in sorted(glob.glob(os.path.join(self.android, '**', '*.kt'), recursive=True)):
                text = open(f).read()
                for prot, u in units(text, ref):  # an encoder that calls a zone payload writer: the writer's tokens
                    w = re.search(r'\b(write\w+)\(buffer, message\)', u)
                    if w and w.group(1) in writers and not TOKEN.search(u):
                        out[(side, prot)] = tokens(writers[w.group(1)])
                        self.zone_writers.add(prot)
                for prot in re.findall(r'AndroidDelegating(?:En|De)coder\(\s*(?:%s|P)\.([A-Z][A-Z0-9_]*)' % ref, text):
                    out.setdefault((side, prot), desk.get(prot))
                for r in (ref, 'P') if side == 'c2s' else (ref,):  # P: the module's alias of AndroidGameClientProt
                    for prot, u in units(text, r):
                        t = tokens(u)
                        if t or (side, prot) not in out:
                            out.setdefault((side, prot), t) if not t else out.__setitem__((side, prot), t)
        return out

    def android_codecs(self):
        """{('s2c'|'c2s', prot): layout} of the Android module; delegating codecs take desktop's."""
        out = {}
        for side, ref, desk in (('s2c', 'AndroidGameServerProt', self.enc), ('c2s', 'AndroidGameClientProt', self.dec)):
            for r in (ref, 'P') if side == 'c2s' else (ref,):  # P: the module's alias of AndroidGameClientProt
                for prot, (lay, dele) in codecs(self.android, r).items():
                    if dele and prot in desk:
                        out[(side, prot)] = desk[prot][0]  # the desktop codec, its layout the client's
                    elif lay or (side, prot) not in out:
                        out[(side, prot)] = lay
        return out

    def bound(self, side):
        """The prots the module's repository binds a codec for: those named by the declarations its builder block reaches
        (`bind(AndroidLogoutEncoder())`, `for (b in androidCustomDecoders()) bindBound(b)`); None when the module has no
        repository. A codec no bind reaches is not one the server uses."""
        text = '\n'.join(open(f).read() for f in sorted(glob.glob(os.path.join(self.android, '**', '*.kt'), recursive=True)))
        text = re.sub(r'/\*[\s\S]*?\*/|(?<!:)//.*', '', text)
        block = re.search(r'\bMessage%scoderRepositoryBuilder\((.*?)\.build\(\)' % ('En' if side == 's2c' else 'De'), text, re.S)
        if not block:
            return None
        decls = {}
        for part in re.split(r'(?m)^(?=[a-z])', text):
            m = re.match(r'(?:[a-z]+ )*(?:class|object|fun|val) (?:<[^>]*> )?(?:[\w<>]+\.)?(\w+)', part)
            if m:
                decls[m.group(1)] = decls.get(m.group(1), '') + part
        ref = 'AndroidGameServerProt' if side == 's2c' else '(?:AndroidGameClientProt|P)'
        out, seen, todo = set(), set(), [block.group(1)]
        while todo:
            for name in set(re.findall(r'\w+', todo.pop())) & set(decls) - seen:
                seen.add(name)
                todo.append(decls[name])
                out |= set(re.findall(r'\b%s\.([A-Z][A-Z0-9_]*)\b' % ref, decls[name]))
        return out

    def server_codecs(self):
        """The codecs the server uses with this Android module: ({key: layout}, {key: tokens}, {key: 'delegates to desktop
        <Codec>'}) keyed ('s2c'|'c2s', prot), the third for the module's AndroidDelegating codecs. A prot the module does not
        bind has none: RSProt's encoder repository throws on such a message, which is lost, and the module binds
        AndroidUnknownPacketDecoder to such a client packet. A module with no repository: every codec it holds."""
        codec, toks, delegates = self.android_codecs(), self.android_tokens(), {}
        for f in glob.glob(os.path.join(self.android, '**', '*.kt'), recursive=True):
            for kind, prot, c in re.findall(r'AndroidDelegating(En|De)coder\(\s*\w+\.([A-Z][A-Z0-9_]*),\s*(\w+)\(',
                                            open(f).read()):
                delegates[('s2c' if kind == 'En' else 'c2s', prot)] = 'delegates to desktop ' + c
        bound = {side: self.bound(side) for side in ('s2c', 'c2s')}
        return tuple({k: v for k, v in m.items() if bound[k[0]] is None or k[1] in bound[k[0]]}
                     for m in (codec, toks, delegates))
