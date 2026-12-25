"""Read and write sequences from Ghidra's decompiled C (the client's own packet code).

A packet buffer is a base B and a position P. Every load or store whose address is B + P + k is a wire
byte at offset k; how the code combines and transforms those bytes gives the fields: offset, width and
Jagex transform (p1 .. p4Alt3, the names RSProt's encoders use). Straight-line symbolic substitution
over the C text: no control flow, so a case that branches before a read yields a partial layout, which
validate.py reports instead of trusting.
"""
import re

CAST = re.compile(r'\((?:u?int|u?long|byte|char|u?short|undefined\d?|uint3|int3|bool|long long|ulonglong|longlong)\)')
PTRCAST = re.compile(r'\(((?:u?int|u?long|byte|char|u?short|undefined\d?|uint3|int3)) \*\)')
WIDTH = {'byte': 1, 'char': 1, 'undefined1': 1, 'undefined': 1, 'ushort': 2, 'short': 2, 'undefined2': 2,
         'uint3': 3, 'int3': 3, 'uint': 4, 'int': 4, 'undefined4': 4, 'ulong': 8, 'long': 8, 'undefined8': 8}
IDENT = re.compile(r'\b[A-Za-z_]\w*\b')


class Lin:
    """A linear form over the symbols B and P, enough to evaluate an address expression."""
    def __init__(self, c=None, k=0):
        self.c, self.k = dict(c or {}), k

    def __add__(self, o):
        o = o if isinstance(o, Lin) else Lin(k=o)
        c = dict(self.c)
        for s, v in o.c.items():
            c[s] = c.get(s, 0) + v
        return Lin({s: v for s, v in c.items() if v}, self.k + o.k)
    __radd__ = __add__

    def __sub__(self, o):
        return self + (o * -1 if isinstance(o, Lin) else -o)

    def __mul__(self, n):
        if isinstance(n, Lin):
            raise TypeError
        return Lin({s: v * n for s, v in self.c.items()}, self.k * n)
    __rmul__ = __mul__


def offset(addr, sym):
    """k when addr evaluates to B + P + k under sym (name -> 'B' / 'P' / 'P+k' text), else None."""
    e = CAST.sub('', PTRCAST.sub('', addr))
    names = {n: Lin({'B': 1}) if v == 'B' else Lin({'P': 1}, int(v[1:] or 0)) for n, v in sym.items()}
    if set(IDENT.findall(e)) - set(names):
        return None
    try:
        v = eval(e, {'__builtins__': {}}, names)
    except Exception:
        return None
    return v.k if isinstance(v, Lin) and v.c == {'B': 1, 'P': 1} else None


def statements(body):
    """The body's statements in text order, control-flow keywords dropped."""
    text = re.sub(r'/\*.*?\*/', '', body, flags=re.S)
    text = re.sub(r'\bfor\s*\(', '', text)  # a for's init, test and step as statements
    text = re.sub(r'\b(?:if|while|switch)\s*\(', '(', text)
    text = re.sub(r'(?m)^\s*\w+:(?!:)', '', text)  # labels
    text = re.sub(r'\b(0x[0-9a-f]+|\d+)U\b', r'\1', text)  # an unsigned constant (0x80U - b)
    for s in re.split(r'[;{}]', text):
        s = ' '.join(s.split())
        if s.startswith('('):  # a condition's embedded assignments (`(x = (uint)b, x != 0x80) && ..`) come first
            for m in re.finditer(r'(?<=[(,]) ?(\w+) = ((?:[^,()]|\([^()]*\))+)(?=[,)])', s):
                yield '%s = %s' % (m.group(1), m.group(2).strip())
        if s and not re.match(r'^(?:else|do|break|return|goto|case|default|LAB_|switchD|code|continue)\b', s):
            yield s


def dominating(prefix):
    """The prefix's text on the path to its end: blocks closed before the end are dropped (a sibling branch's
    assignments do not reach the code after it), the enclosing blocks' openers and statements kept."""
    stack = [[]]
    cur = ''
    for ch in re.sub(r'/\*.*?\*/', '', prefix, flags=re.S):
        if ch == '{':
            stack[-1].append(cur + '{')
            stack.append([])
            cur = ''
        elif ch == '}':
            stack[-1].append(cur)
            cur = ''
            if len(stack) > 1:
                stack.pop()
                stack[-1][-1] = stack[-1][-1][:-1] + ';'  # the dropped block's opener stays, as a statement
        else:
            cur += ch
    return ''.join(''.join(b) for b in stack) + cur


class Program(tuple):
    """program()'s (steps, labels) and .loops: [(first step, step past)] of each loop."""
    loops = ()


def program(text):
    """The C text as steps for walk(): ('do', statement), ('if', condition, step when false, step past the whole if),
    ('go', step or label) and {label: step}; or None for a switch. A loop's body runs once; a break or continue
    ends it."""
    out, labels, loops = [], {}, []
    text = re.sub(r'/\*.*?\*/', '', text, flags=re.S)

    def cond(i):
        i, depth = text.index('(', i), 0
        for j in range(i, len(text)):
            depth += {'(': 1, ')': -1}.get(text[j], 0)
            if depth == 0:
                return text[i + 1:j], j + 1
        raise ValueError('unbalanced')

    def one(i, end, leave):
        """Compile the statement at i; the index after it."""
        m = re.compile(r'\s*').match(text, i)
        i = m.end()
        if i >= end:
            return end
        if text[i] in ';}':
            return i + 1
        if text[i] == '{':
            j = _block_end(text, i)
            block(i + 1, j - 1, leave)
            return j
        m = re.compile(r'(\w+):(?!:)').match(text, i)
        if m and m.group(1) not in ('default',):
            labels[m.group(1)] = len(out)
            return m.end()
        w = re.compile(r'(if|do|while|for|switch|goto|break|continue|return)\b').match(text, i)
        if not w:
            j = text.index(';', i)
            out.append(('do', ' '.join(text[i:j].split())))
            return j + 1
        w = w.group(1)
        if w == 'switch':
            raise ValueError('switch')
        if w == 'if':
            c, j = cond(i)
            at = len(out)
            out.append(None)
            j = one(j, end, leave)
            e = re.compile(r'\s*else\b').match(text, j)
            if e:
                skip = len(out)
                out.append(None)
                no = len(out)
                j = one(e.end(), end, leave)
                out[skip] = ('go', len(out))
            else:
                no = len(out)
            out[at] = ('if', ' '.join(c.split()), no, len(out))
            return j
        if w in ('do', 'while', 'for'):
            mine, at = [], len(out)
            if w == 'do':
                j = one(i + 2, end, mine)
                _, j = cond(j)
                j = text.index(';', j) + 1
            else:
                c, j = cond(i)
                if w == 'for':
                    out.append(('do', c.split(';')[0].strip()))
                j = one(j, end, mine)
            for k in mine:
                out[k] = ('go', len(out))
            loops.append((at, len(out)))
            return j
        j = text.index(';', i) + 1
        if w == 'goto':
            out.append(('go', text[i + 4:j - 1].strip()))
        elif w == 'return':
            out.append(('go', 'return'))
        else:
            leave.append(len(out))
            out.append(None)
        return j

    def block(i, end, leave):
        while i < end:
            i = one(i, end, leave)
    try:
        top = []
        block(0, len(text), top)
    except ValueError:
        return None
    for k in top:
        out[k] = ('go', len(out))
    prog = Program((out, labels))
    prog.loops = loops
    return prog


SIGN = re.compile(r'^[\s()]*(?:-1\s*<\s*[\s()]*(R\d+)w\d+|(R\d+)w\d+[\s()]*<\s*(?:0|0x0))[\s()]*$')


def walk(text, sym, long=None, final=False):
    """[(offset, width, transform, conditional)] of a block that loops over entries, read along one path: each loop
    once, each smart at its short form (a byte tested for its sign: named smart1or2 / smart2or4, with null when the
    value read is one less), a test of anything else taken on the side that reads. conditional: read under such a
    test (a flag's bit, a value read; not the count the loop runs by), or not read when a smart holds 0x7fff. long:
    the offset of the smart taken at its long form with that value. None when the two sides of one test both read, or
    the code is not followed."""
    prog = program(text)
    if prog is None:
        return None
    steps, labels = prog
    reads = re.compile(r'\bBUF[BP]\b')

    def touches(a, b):  # the steps a..b read the packet, or jump to code outside them (which does)
        return any(st[0] == 'do' and reads.search(st[1]) or st[0] == 'if' and reads.search(st[1]) or
                   st[0] == 'go' and isinstance(st[1], str) and st[1] != 'return' for st in steps[a:b])
    s, i, seen, smart, cond, until = Seq(sym), 0, set(), set(), set(), []
    n = 0
    while i < len(steps):
        n += 1
        if n > 5000:
            return None
        st = steps[i]
        while until and i >= until[-1][0]:
            cond |= set(s.loads) - until.pop()[1]
        if st[0] == 'do':
            for x in statements(st[1] + ';'):
                s.step(x)
            i += 1
        elif st[0] == 'go':
            to = labels.get(st[1]) if isinstance(st[1], str) else st[1]
            to = next((b for a, b in prog.loops if a == to and to <= i < b), to)  # the next entry: a loop runs once
            if to is None or to in seen and to <= i:
                break
            if to <= i:
                seen.add(to)
            i = to
        else:
            for x in statements('(%s);' % st[1]):  # a condition's embedded assignments, its loads
                s.step(x)
            v = CAST.sub('', chr_ints(s.subst(st[1])))
            m = SIGN.match(v)
            if m:
                k = int((m.group(1) or m.group(2))[1:])
                smart.add(k)
                i = i + 1 if bool(m.group(1)) != (k == long) else st[2]
                continue
            if long is not None and re.search(r'== 0x7fff\W*$', st[1]) and long in smart:
                i, long = i + 1, None
                continue
            else_end = st[3]
            yes, no = touches(i + 1, st[2] if st[2] == else_end else st[2] - 1), touches(st[2], else_end)
            if yes and no:
                return None
            count = re.search(r'^[^&]*[!=]=[^&]*$', st[1]) and any(a > i and b <= else_end for a, b in prog.loops)
            if (yes or no) and not count:
                until.append((else_end, set(s.loads)))
            i = i + 1 if yes else st[2]
    for _, had in until:
        cond |= set(s.loads) - had
    out = []
    for k, w, t in fields(s):
        if k in smart:
            w = max([w] + [int(x) for u in s.uses for x in re.findall(r'\bR%dw(\d+)\b' % k, u)])
            less = any(re.search(r'\bR%dw\d+\b[\s()]*-\s*(?:1|0x1)\b' % k, u) for u in s.uses)
            t = {1: 'smart1or2', 2: 'smart2or4'}.get(w, '?') + ('null' if less or w == 2 and re.search(
                r'== 0x7fff\)\s*\{\s*\w+ = 0xffffffff;', text) else '')
        out.append((k, w, t, k in cond))
    if long is None and smart and '== 0x7fff' in text and not final:
        for k in sorted(smart):  # the value 0x7fff of a smart that ends the entry: what follows is conditional
            short = walk(text, sym, long=k, final=True)
            if short and len(short) < len(out):
                out = out[:len(short)] + [f[:3] + (True,) for f in out[len(short):]]
                break
    return out


def _block_end(text, i):
    """The index after the balanced {...} block (or single statement) starting at or after i."""
    j = i
    while j < len(text) and text[j] in ' \t\n':
        j += 1
    if text.startswith('if', j):  # else if (...) {..}: skip the condition
        depth, j = 0, text.index('(', j)
        while True:
            depth += text[j] == '(' and 1 or text[j] == ')' and -1 or 0
            j += 1
            if depth == 0:
                break
        while text[j] in ' \t\n':
            j += 1
    if text[j] != '{':
        return text.index(';', j) + 1
    depth = 0
    while j < len(text):
        depth += text[j] == '{' and 1 or text[j] == '}' and -1 or 0
        j += 1
        if depth == 0:
            return j
    return j


def path_after(part, stop=None, i=0):
    """The code a call's tail runs, in order, up to `stop` (the next call of the constructor): a forward `goto L;`
    continues at `L:` (the branches join there), and where the block holding the call closes, its `else` siblings
    are skipped."""
    out, depth, seen = [], 0, set()
    pat = re.compile(r'goto (\w+);|[{}]' + ('|' + stop if stop else ''))
    while i < len(part):
        m = pat.search(part, i)
        if not m:
            out.append(part[i:])
            break
        out.append(part[i:m.start()])
        if m.group(0) not in ('{', '}') and not m.group(0).startswith('goto '):
            break
        if m.group(1):
            lab = re.compile(r'^%s:' % re.escape(m.group(1)), re.M).search(part)
            if lab and m.group(1) not in seen:
                seen.add(m.group(1))
                i, depth = lab.end(), 0  # the label's depth is taken as the new base
                continue
            out.append(m.group(0))
            i = m.end()
            continue
        out.append(m.group(0))
        i = m.end()
        depth += 1 if m.group(0) == '{' else -1
        if depth < 0:
            depth = 0
            while re.match(r'\s*else\b', part[i:]):
                i = _block_end(part, part.index('else', i) + 4)
    return ''.join(out)


def unparen(s):
    """s without parentheses enclosing all of it."""
    while s.startswith('(') and s.endswith(')'):
        depth = 0
        for i, ch in enumerate(s):
            depth += ch == '(' and 1 or ch == ')' and -1 or 0
            if depth == 0 and i < len(s) - 1:
                return s
        s = s[1:-1]
    return s


def _top_split(s, sep=','):
    out, depth, cur = [], 0, ''
    for ch in s:
        depth += ch in '([' and 1 or ch in ')]' and -1 or 0
        if ch == sep and depth == 0:
            out.append(cur)
            cur = ''
        else:
            cur += ch
    return out + [cur]


class Seq:
    """One packet's accesses: sym tracks B / P aliases, ptr tracks pointers into the buffer, reads the
    byte tokens R<k>w<n>; uses collects every expression that consumes a token (or is stored at k)."""

    SEG = 1000  # offsets after the n-th reader call are n * SEG + k: the reader's length is the packet's, not known

    def __init__(self, sym, write=False, obj=None):
        self.sym, self.ptr, self.val, self.write = dict(sym), {}, {}, write
        self.uses, self.stores, self.loads = [], {}, {}
        self.obj, self.calls = obj, []  # obj: the buffer object's name; calls: [(segment, function)]
        # the depth of loops marked by mark_loops; {offset stored inside one: the outermost loop's number}
        self.loop, self.loopstores, self.loops = 0, {}, 0
        # a sender's packet object (pobj: the constructor's argument, its stack offset), the buffer object write
        # helpers are given (hobj, 8 below it), the position variable, and writer(fn, argi): what a helper writes
        self.pobj = self.hobj = self.writer = None
        self.posvar, self.sent = '_POS', False

    def reader_call(self, s):
        """A call given the buffer object (`FUN_x(auStack_1d0,..)`): it reads on from the position, so what follows
        is a new segment whose offsets count from where the call leaves the position."""
        m = re.match(r'^(?:\w+ = )?(FUN_[0-9a-f]+|INLINE_\w+)\((.*)\)$', s)
        if not m or not self.obj or not any(a.strip().lstrip('&') == self.obj for a in _top_split(m.group(2))):
            return False
        self.calls.append((len(self.calls) + 1, m.group(1)))
        base = len(self.calls) * self.SEG
        for n, v in list(self.sym.items()):
            if v != 'B':
                self.sym[n] = 'P%d' % base
        return True

    def helper_call(self, s):
        """A sender's call given the buffer object (`FUN_x(&ppStack_1d0, v)`): a write helper. Its fixed writes are
        stored at the position (its parameters replaced by the call's arguments) and the position moves past them; a
        string, smart or huffman write, or one the extractor does not read, cuts the sequence like a reader call. A call
        given the packet object itself is the send: what follows is not this packet's."""
        m = re.match(r'^(?:\w+ = )?(FUN_[0-9a-f]+)\((.*)\)$', s)
        if not m or not self.hobj:
            return False
        args = [a.strip() for a in _top_split(m.group(2))]
        if any(re.fullmatch(r'&?\w+_%s' % self.pobj, a) for a in args):
            self.sent = True
            return True
        i = next((i for i, a in enumerate(args) if re.fullmatch(r'&?\w+_%s' % self.hobj, a)), None)
        if i is None:
            return False
        r = self.writer(m.group(1), i) if self.writer else 'call %s: not decompiled' % m.group(1)
        if isinstance(r, str) and r.endswith('writes no byte of the buffer'):
            return True  # the buffer object's own upkeep (its destructor, a capacity check)
        cur = self.sym.get(self.posvar)
        if isinstance(r, tuple) and cur and re.fullmatch(r'P\d*', cur):
            stores, size = r
            k0 = int(cur[1:] or 0)
            for k, (w, v) in stores.items():
                v = re.sub(r'\bparam_(\d+)\b', lambda p: '(%s)' % args[int(p.group(1)) - 1]
                           if int(p.group(1)) <= len(args) else p.group(0), v)
                if self.loop and k0 + k not in self.stores:
                    self.loopstores[k0 + k] = self.loops
                self.stores.setdefault(k0 + k, (w, self.subst(v)))
            self.sym[self.posvar] = 'P%d' % (k0 + size)
            return True
        if isinstance(r, tuple):
            r = 'call %s: the position before it is not known' % m.group(1)
        self.calls.append((len(self.calls) + 1, r))
        base = len(self.calls) * self.SEG
        for n, v in list(self.sym.items()):
            if v != 'B':
                self.sym[n] = 'P%d' % base
        self.sym[self.posvar] = 'P%d' % base
        return True

    def _access(self, m_type, addr):
        k = offset(addr, self.sym)
        if k is None:
            m = re.fullmatch(r'\s*(\w+)\s*(?:\+\s*(0x[0-9a-f]+|\d+))?\s*', CAST.sub('', addr))
            if m and m.group(1) in self.ptr:  # a typed pointer into the buffer, plus n of its elements
                base, w = self.ptr[m.group(1)]
                if re.match(r'\s*\((?:long|ulong)\)\s*%s\b' % m.group(1), addr):
                    w = 1  # (long)p + n: n bytes
                return base + int(m.group(2) or '0', 0) * w, WIDTH.get(m_type, 1)
            return None
        return k, WIDTH.get(m_type, 1)

    def subst(self, e):
        """e with buffer loads replaced by tokens and known values substituted."""
        def load(m):
            acc = self._access(m.group(1), m.group(2))
            if acc is None:
                return m.group(0)
            self.loads.setdefault(acc[0], acc[1])
            return ' R%dw%d ' % acc
        for _ in range(3):
            e = re.sub(r'\*\((\w+) \*\)\(([^()]*(?:\([^()]*\)[^()]*)*)\)', load, e)
        def pidx(m):
            n, i = m.group(1), int(m.group(2), 0) if m.re.groups > 1 else 0
            if n not in self.ptr:
                return m.group(0)
            k, w = self.ptr[n]
            self.loads.setdefault(k + i * w, w)
            return ' R%dw%d ' % (k + i * w, w)
        def inl(m):
            acc = self._access(m.group(1), m.group(2))
            if acc is None:
                return m.group(0)
            k = acc[0] + int(m.group(3), 0) * acc[1]
            self.loads.setdefault(k, acc[1])
            return ' R%dw%d ' % (k, acc[1])
        e = re.sub(r'\(\((\w+) \*\)\(([^()]*)\)\)\[(0x[0-9a-f]+|\d+)\]', inl, e)
        e = re.sub(r'\b(\w+)\[(0x[0-9a-f]+|\d+)\]', pidx, e)
        e = re.sub(r'\*(\w+)\b', lambda m: pidx(m) if m.group(1) in self.ptr else m.group(0), e)
        return IDENT.sub(lambda m: '(%s)' % self.val[m.group(0)] if m.group(0) in self.val else m.group(0), e)

    def step(self, s):
        if self.sent:
            return
        if s in (LOOP_BEGIN, LOOP_END):
            self.loop += 1 if s == LOOP_BEGIN else -1
            self.loops += s == LOOP_BEGIN and self.loop == 1
            return
        if self.write and self.helper_call(s):
            return
        if self.reader_call(s):
            return
        cond, self.cond = getattr(self, 'cond', None), None
        m = re.match(r'^(.*?[^=!<>])=([^=].*)$', s)
        c = re.fullmatch(r'\(*(\w+) (==|!=) (?:\(\w+\))?(?:0x0|0)\)*', s)
        if c:  # a test on a flag: a constant assigned next is the flag's other value
            self.cond = (c.group(1), c.group(2))
            return
        if not m:
            for a in _top_split(re.sub(r'^\w+\((.*)\)$', r'\1', s)):
                self._use(self.subst(a))
            return
        lhs, rhs = m.group(1).strip(), re.sub(r'^(\(\w+ \*\)) \(', r'\1(', m.group(2).strip())
        if lhs.endswith(('+', '-', '*', '|', '&', '^')):
            return
        mt = re.match(r'^\*\((\w+) \*\)\((.*)\)$', lhs) or re.match(r'^\*\((\w+) \*\)(\w+)$', lhs)
        if mt or re.match(r'^\w+\[', lhs) or lhs.startswith('*') or (self.write and lhs.startswith('((')):
            acc = None
            if mt:
                acc = self._access(mt.group(1), mt.group(2))
                if acc is None and self.write and mt.group(2) in self.sym:
                    acc = (int(self.sym[mt.group(2)][1:] or 0), WIDTH.get(mt.group(1), 1)) if self.sym[mt.group(2)] != 'B' else None
            mi = re.match(r'^\(\((\w+) \*\)\((.*)\)\)\[(0x[0-9a-f]+|\d+)\]$', lhs)  # ((T *)(B + P))[n] = v
            if mi and self._access(mi.group(1), mi.group(2)):
                k, w = self._access(mi.group(1), mi.group(2))
                acc = (k + int(mi.group(3), 0) * w, w)
            mp = re.match(r'^(\w+)\[(0x[0-9a-f]+|\d+)\]$', lhs) or re.match(r'^\*(\w+)$', lhs)
            if mp and mp.group(1) in self.ptr:
                k, w = self.ptr[mp.group(1)]
                i = int(mp.group(2), 0) if mp.lastindex == 2 else 0
                acc = (k + i * w, w)
            v = self.subst(rhs)
            ks = getattr(self, 'consts', {}).get(CAST.sub('', rhs).strip())
            if acc and self.write and acc[1] == 1 and ks and len(ks) > 1 and select_set(ks):
                v = select_set(ks) % CAST.sub('', rhs).strip()  # a byte set to one of a few constants: their transform
            if acc and self.write:
                if self.loop and acc[0] not in self.stores:
                    self.loopstores[acc[0]] = self.loops
                self.stores.setdefault(acc[0], (acc[1], v))
            else:
                self._use(v)
            return
        lhs = re.sub(r'^\w[\w ]*\s+\**(?=\w+$)', '', lhs)
        if re.match(r'^\w+\.\w+$', lhs) and not self.write:  # a piece of a stack variable (uStack_500._0_4_)
            v = self.subst(rhs)
            if re.search(r'R\d+w\d+', v) and not re.fullmatch(r'[\s()]*R\d+w\d+[\s()]*', CAST.sub('', v)):
                self._use(v)  # the byte swap, then the native-order branch: the use is the swap
            return
        if not re.match(r'^\w+$', lhs):
            return
        if self.write:  # the constants a variable is set to on the code's paths (`k = 0x80; .. k = 0x7e; .. k = 0x7f;`)
            self.consts = getattr(self, 'consts', {})
            n = re.fullmatch(r'-?(?:0x[0-9a-f]+|\d+)', chr_ints(CAST.sub('', rhs)).strip())
            if n:
                self.consts.setdefault(lhs, set()).add(int(n.group(0), 0) & 0xff)
            else:
                self.consts.pop(lhs, None)
        prevval = self.val.get(lhs, '')
        if prevval and re.search(r'\b%s\b' % lhs, rhs) and (not self.write or re.search(r'>>[^|]*\|[^|]*<<', rhs) or re.fullmatch(
                r'(?:%s\s*(?:\^|\+|-|\|)\s*(?:0x80|0xffffff80)|-\s*%s|0x80\s*-\s*%s)' % ((re.escape(lhs),) * 3), CAST.sub('', rhs).strip())):
            # x = -0x80 - x (a read), x = x >> 0x20 | x << 0x20 (a write's byte swap in steps), x = x ^ 0x80 (a write's
            # transform): x's old value
            rhs = re.sub(r'\b%s\b' % lhs, lambda _: '(%s)' % prevval, rhs)
        self.ptr.pop(lhs, None)
        self.val.pop(lhs, None)
        mp = re.match(r'^\((\w+) \*\)\((.*)\)$', rhs) or re.match(r'^\((\w+) \*\)(\w+)$', rhs)
        if mp and offset(mp.group(2), self.sym) is not None:
            self.ptr[lhs] = (offset(mp.group(2), self.sym), WIDTH.get(mp.group(1), 1))
            self.sym.pop(lhs, None)
            return
        if self.write and self.sym.get(lhs) == 'B':
            return
        if self.write and lhs in self.sym and self._pos(rhs) is None:
            if self.stores:  # the packet is written: a later reuse of the variable is not its position
                self.sym.pop(lhs)
                return
            self.sym[lhs] = 'P0'
            self.stores.clear()
            return
        if lhs in self.sym or self._symbolic(rhs):
            k = offset(rhs, self.sym)
            pos = self._pos(rhs)
            self.sym.pop(lhs, None)
            if pos is not None:
                self.sym[lhs] = 'P%d' % pos
                return
            if k is None and rhs.strip() in self.sym and self.sym[rhs.strip()] == 'B':
                self.sym[lhs] = 'B'
                return
        v = self.subst(rhs)
        if self.write and cond and select(cond, prevval, chr_ints(rhs)):
            self.val[lhs] = select(cond, prevval, chr_ints(rhs))
            return
        if self.write and swapped_pair(prevval, rhs):  # K1, else (the endianness check) K2 = K1 byte-swapped
            self.val[lhs] = '(%s >> 8 | %s << 8)' % (prevval, prevval)  # a big-endian constant: the swap's shape
            return
        if self.write:
            prev = prevval
            rot = any(int(a, 0) + int(b, 0) in (16, 32, 64) for a in re.findall(r'>>\s*(0x[0-9a-f]+|\d+)', prev)
                      for b in re.findall(r'<<\s*(0x[0-9a-f]+|\d+)', prev))  # x >> 8 - s | x << 8 + s: swapped
            if (re.search(r'<<\s*8\b|\*\s*0x100\b', prev) and re.search(r'>>\s*8\b|\|', prev) or rot) and len(v) < len(prev):
                self.val[lhs] = prev
                return  # the endianness check's swap branch, then its no-swap branch: the wire is the swap
            if len(v) < 1500:
                self.val[lhs] = v.strip()
            return
        if 'R' in v and re.search(r'R\d+w\d+', v):
            if re.fullmatch(r'[\s()]*R\d+w\d+[\s()]*', CAST.sub('', v)):
                self.val[lhs] = v.strip()
            else:
                self.val[lhs] = v.strip()
                self._use(v)

    def _symbolic(self, rhs):
        return any(n in self.sym for n in IDENT.findall(rhs))

    def _pos(self, rhs):
        e = CAST.sub('', rhs)
        names = {n: Lin({'P': 1}, int(v[1:] or 0)) for n, v in self.sym.items() if v != 'B'}
        if set(IDENT.findall(e)) - set(names) or not names:
            return None
        try:
            v = eval(e, {'__builtins__': {}}, names)
        except Exception:
            return None
        return v.k if isinstance(v, Lin) and v.c == {'P': 1} else None

    def _use(self, v):
        v = chr_ints(v)
        if re.search(r'R\d+w\d+', v):
            self.uses.append(CAST.sub('', v))


def swapped_pair(a, b):
    """Two integer constants of 2 or 4 bytes that are each other's byte swap (not palindromes)."""
    num = lambda t: int(t, 0) if re.fullmatch(r'(?:0x[0-9a-f]+|\d+)', (t or '').strip()) else None
    x, y = num(a), num(b)
    if x is None or y is None or x == y:
        return False
    return any(x < (1 << 8 * n) and y < (1 << 8 * n) and x.to_bytes(n, 'big') == y.to_bytes(n, 'little')
               for n in (2, 4))


SELECT = {(0x80, 0x7f): '0x80 - %s', (0x80, 0x81): '%s ^ 0x80', (0, 0xff): '-%s', (0, 1): '%s'}


def select(cond, before, after):
    """A flag written as one of two constants (`x = 0x7f; if (f == 0) x = 0x80;`): the transform's expression of
    the flag (0x80 - f, f ^ 0x80, -f, f) when the pair is one transform's image of 0 and 1, else None."""
    num = lambda t: int(t, 0) & 0xff if re.fullmatch(r'-?(?:0x[0-9a-f]+|\d+)', (t or '').strip()) else None
    a, b = num(chr_ints(before or '')), num(after)
    if a is None or b is None:
        return None
    flag, op = cond
    zero, one = (b, a) if op == '==' else (a, b)
    form = SELECT.get((zero, one))
    return form % flag if form else None


def select_set(consts):
    """The transform's expression (SELECT's forms) under which the constants a byte is set to are all small values
    (0 .. 15: a flag or a few choices, 0x80 0x7f 0x7e -> 0 1 2 under Alt3), when exactly one transform does so."""
    dec = {'%s': lambda c: c, '%s ^ 0x80': lambda c: (c - 0x80) & 0xff, '-%s': lambda c: -c & 0xff,
           '0x80 - %s': lambda c: (0x80 - c) & 0xff}
    fit = [f for f, d in dec.items() if max(d(c) for c in consts) < 16]
    return fit[0] if len(fit) == 1 else None


def chr_ints(v):
    """Ghidra prints byte constants as char literals ('\\x7f', '\\0', 'a'): as ints."""
    def one(m):
        t = m.group(1)
        if t.startswith('\\x'):
            n = int(t[2:], 16)
        elif t == '\\0':
            n = 0
        elif t.startswith('\\'):
            n = {'n': 10, 't': 9, 'r': 13, "'": 39, '\\': 92}.get(t[1], 0)
        else:
            n = ord(t)
        return str(n - 256 if n > 127 else n) if n != 0x7f else '0x7f'
    return re.sub(r"'(\\x[0-9a-f]{1,2}|\\.|[^'\\])'", one, v)


def byte_role(expr, tok):
    """(shift, xform) of one byte token inside a combining expression."""
    t = re.escape(tok)
    expr = re.sub(r'\^\s*0xffffff80\b', '^ 0x80', expr)  # a signed byte xor-ed sign-extended
    expr = re.sub(r'\*\s*0x100\b', '<< 8', re.sub(r'\*\s*0x10000\b', '<< 0x10', re.sub(r'\*\s*0x1000000\b', '<< 0x18', expr)))
    sh = re.search(r'%s\s*\)*\s*<<\s*(0x[0-9a-f]+|\d+)' % t, expr)
    shift = int(sh.group(1), 0) // 8 if sh else 0
    neg = r'(?:^|[^\w)\]\s])\s*-\s*\(*\s*%s' % t  # a unary minus (h - b subtracts: no transform)
    hx = re.search(r'%s\s*\)*\s*>>\s*(0x[0-9a-f]+|\d+)\s*\)*\s*\^\s*(0x[0-9a-f]+|\d+)\b' % t, expr)
    if hx and int(hx.group(2), 0) == 0x80 >> int(hx.group(1), 0):  # (b >> 2) ^ 0x20: the xor of 0x80, shifted
        x = 'a1'
    elif re.search(r'%s\s*\)*\s*\^\s*0x80\b|%s\s*\)*\s*[+-]\s*0x80\b' % (t, t), expr) and not re.search(neg, expr):
        x = 'a1'
    elif re.search(r'0x80\s*-\s*\(*\s*%s|%s\s*\)*\s*-\s*0x80' % (t, neg), expr):
        x = 'a3'
    elif re.search(neg, expr):
        x = 'a2'
    else:
        x = ''
        c = re.search(r'%s\s*\)*\s*[!=]=\s*(-?(?:0x[0-9a-f]+|\d+))' % t, expr)
        if c:
            x = {-1: 'a2', -0x80: 'a1', -0x7f: 'a1', 0x7f: 'a3'}.get(int(c.group(1), 0), '')
    return shift, x


def name(width, wire):
    """The Jagex transform of a field from its wire bytes, each (significance, xform), in wire order."""
    sig = [s for s, _ in wire]
    xf = [x for _, x in wire]
    if width == 1:
        return 'p1' + {'': '', 'a1': 'Alt1', 'a2': 'Alt2', 'a3': 'Alt3'}[xf[0]]
    pats = {2: {(1, 0, '', ''): 'p2', (0, 1, '', ''): 'p2Alt1', (1, 0, '', 'a1'): 'p2Alt2', (0, 1, 'a1', ''): 'p2Alt3'},
            3: {(2, 1, 0): 'p3', (0, 1, 2): 'p3Alt1', (2, 0, 1): 'p3Alt2', (1, 2, 0): 'p3Alt3'},
            4: {(3, 2, 1, 0): 'p4', (0, 1, 2, 3): 'p4Alt1', (1, 0, 3, 2): 'p4Alt2', (2, 3, 0, 1): 'p4Alt3'}}
    key = tuple(sig) + (tuple(xf) if width == 2 else ())
    if width != 2 and any(xf):
        return None
    return pats.get(width, {}).get(key)


def fields(seq):
    """Fields of a read sequence, in wire order: (offset, width, transform or None). A test of a byte against a
    constant tells less of its transform than a use that computes with it, so those come first."""
    done, out = set(), []
    zero = re.compile(r'[\s()]*R\d+w\d+[\s()]*[!=]=\s*0[\s()]*')
    test = re.compile(r'[\s()]*R\d+w\d+[\s()]*[!=]=\s*-?(?:0x[0-9a-f]+|\d+)[\s()]*')
    # a test against a constant only says which value is special (b != -0x80 holds for Alt1 and Alt3 alike):
    # the uses that compute with the byte come first, then such tests, then tests against zero
    # and an intermediate value ((b) >> 2) after the expression that goes on to transform it (((b) >> 2) ^ 0x20)
    inner = {u for u in seq.uses for v in seq.uses if u != v and u.strip() in v and '^' in v[v.index(u.strip()):]}
    seq.uses.sort(key=lambda u: (2 if zero.fullmatch(u) else 1 if test.fullmatch(u) else 0, u in inner))
    norm = lambda u: re.sub(r'\*\s*0x100\b', '<< 8', re.sub(r'\*\s*0x10000\b', '<< 0x10', re.sub(r'\*\s*0x1000000\b', '<< 0x18', u)))
    comb = []
    for u in map(norm, seq.uses):
        b = sorted({int(k) for k in re.findall(r'R(\d+)w1\b', u)})
        for i in range(len(b)):
            for j in range(min(len(b), i + 4), i + 1, -1):
                run = b[i:j]
                if run == list(range(run[0], run[0] + len(run))) and len(run) > 1 and '<<' in u:
                    roles = [byte_role(u, 'R%dw1' % k) for k in run]
                    if len({r[0] for r in roles}) == len(run) and max(r[0] for r in roles) == len(run) - 1:
                        comb.append((len(run), run, roles))
    for n, run, roles in sorted(comb, key=lambda c: -c[0]):
        if not done & set(run):
            out.append((run[0], n, name(n, roles)))
            done.update(run)
    for u in map(norm, seq.uses):
        toks = sorted(set(re.findall(r'R(\d+)w(\d+)', u)), key=lambda t: int(t[0]))
        toks = [(int(k), int(w)) for k, w in toks if int(k) not in done]
        if not toks:
            continue
        multi = [t for t in toks if t[1] > 1]
        for k, w in multi:
            swapped = bool(re.search(r'0xff00ff00|0xff00ff\b|>> 8\b', u))
            nm = {2: 'p2' if swapped else 'p2Alt1', 4: 'p4' if swapped else 'p4Alt1'}.get(w)
            if w == 3:
                nm = 'p3Alt1'
            out.append((k, w, nm))
            done.add(k)
        bytes_ = [k for k, w in toks if w == 1]
        if not bytes_:
            continue
        roles = {k: byte_role(u, 'R%dw1' % k) for k in bytes_}
        # a combining expression: shifts tie consecutive bytes into one field
        if len(bytes_) > 1 and any(r[0] for r in roles.values()) and re.search(r'<<', u):
            run = sorted(bytes_)
            if run == list(range(run[0], run[0] + len(run))) and len(run) in (2, 3, 4):
                out.append((run[0], len(run), name(len(run), [roles[k] for k in run])))
                done.update(run)
                continue
        for k in bytes_:
            out.append((k, 1, name(1, [roles[k]])))
            done.add(k)
    for k, w in seq.loads.items():
        if k not in done:
            out.append((k, w, {1: 'p1', 2: 'p2Alt1', 4: 'p4Alt1'}.get(w)))
    return sorted(out)


def top_shift(src):
    """The match of a stored byte's own shift (`(v) >> 0x10`, under a top-level transform such as ^ 0x80), not a
    shift inside v (a value byte-swapped before it is stored), else the first shift in src."""
    e = unparen(src)
    e = unparen(re.sub(r'^(?:0x80-|-)|(?:\^0x80|[+-]0x80)$', '', e))
    depth, last = 0, None
    for i, ch in enumerate(e):
        depth += ch == '(' and 1 or ch == ')' and -1 or 0
        if depth == 0 and e.startswith('>>', i):
            last = i
    if last is not None:
        return re.fullmatch(r'>>(0x[0-9a-f]+|\d+)', e[last:])
    if depth == 0 and re.search(r'>>.*\|.*<<|<<.*\|.*>>', e):  # the stored byte is the value's low byte
        return None
    return re.search(r'>>(0x[0-9a-f]+|\d+)', src)


def write_fields(seq):
    """Fields of a write sequence: stores grouped by their source value, wire order."""
    groups = {}
    for k, (w, v) in sorted(seq.stores.items()):
        src = unparen(re.sub(r'0xffffff80\b', '0x80', re.sub(r'\s+', '', CAST.sub('', v))))  # a sign-extended byte constant
        root = re.sub(r'>>(0x[0-9a-f]+|\d+)|\^0x80|0x80-|-0x80|\+0x80|^-|[()]', '', src)
        # a byte joins the bytes of the same value; a wider store, or a 0 stored (placeholder, terminator), is its own
        groups.setdefault((root, k) if src in ('0', '0x0') or w > 1 else root, []).append((k, w, src))
    out = []
    for root, g in groups.items():
        if len(g) == 1 and g[0][1] > 1:
            k, w, src = g[0]
            flat = re.sub(r'[()]', '', src)
            sh = [(int(a, 0), int(b, 0)) for a in re.findall(r'>>(0x[0-9a-f]+|\d+)', flat)
                  for b in re.findall(r'<<(0x[0-9a-f]+|\d+)', flat)]
            # (x >> 8 - s | x << 8 + s) stored as 16 bits is x << s byte-swapped: a packed value, big-endian
            swapped = re.search(r'0xff00ff00|>>8\||<<8\||<<0x18|\*0x100\|', flat) or (w == 2 and any(a + b == 16 for a, b in sh))
            out.append((k, w, {2: 'p2', 4: 'p4', 8: 'p8'}.get(w) if swapped else {2: 'p2Alt1', 4: 'p4Alt1'}.get(w)))
            continue
        run = [k for k, _, _ in g]
        if len(g) > 1 and run == list(range(run[0], run[0] + len(run))) and len(run) in (2, 3, 4):
            wire = []
            for k, _, src in g:
                sh = top_shift(src)
                x = 'a1' if re.search(r'\^0x80|\+0x80|\|0x80|-0x80$', src) and not src.startswith('-') else \
                    'a3' if re.search(r'0x80-', src) or re.match(r'^-.*-0x80', src) else 'a2' if src.startswith('-') else ''
                wire.append(((int(sh.group(1), 0) // 8) if sh else 0, x))
            out.append((run[0], len(run), name(len(run), wire)))
            continue
        for k, w, src in g:
            x = 'a1' if re.search(r'\^0x80|\+0x80|\|0x80', src) and not src.startswith('-') else \
                'a3' if re.search(r'0x80-', src) or re.match(r'^-.*-0x80', src) else 'a2' if src.startswith('-') else ''
            out.append((k, 1, name(1, [(0, x)])))
    return sorted(out)


def cases(text):
    """{opcode: body} of the dispatcher's switch; shared bodies go to every label."""
    out, cur, body = {}, [], []
    for line in text.split('\n'):
        m = re.match(r'  case (0x[0-9a-f]+|\d+):', line)
        if m:
            if body and cur:
                for c in cur:
                    out[c] = '\n'.join(body)
                cur, body = [], []
            cur.append(int(m.group(1), 0))
            continue
        if re.match(r'  default:|^switchD|^}', line) and cur:
            for c in cur:
                out[c] = '\n'.join(body)
            cur, body = [], []
        if cur:
            body.append(line)
    return out


def prologue_sym(text, base, pos):
    """The B / P aliases assigned between the function's start and its switch."""
    sym = {base: 'B', pos: 'P'}
    head = text.split('switch(')[0]
    for m in re.finditer(r'^\s*(\w+) = (\w+);', head, re.M):
        if m.group(2) in sym and m.group(1) not in sym:
            sym[m.group(1)] = sym[m.group(2)]
    return sym


def read_layout(body, sym, seq=None):
    s = (seq or Seq)(sym)
    for st in statements(body):
        s.step(st)
    return fields(s)


def buffer_object(base):
    """The stack object holding the buffer whose base is the stack variable `base` (its +0x10): Ghidra names stack
    variables by their offset, so lStack_1c0's object is the variable at 0x1d0 (auStack_1d0)."""
    m = re.match(r'^\w*?(?:Stack|local)_([0-9a-f]+)$', base)
    return None if not m else '%x' % (int(m.group(1), 16) + 0x10)


def inline_smart(body, obj):
    """body with each smart read written inline (a byte read, a test of its sign, two bytes read when it is set and
    the position + 1 or + 2 after) as the reader call `INLINE_SMART(obj); v = P;` (v: the position after it)."""
    if not obj:
        return body
    pat = re.compile(r'(\w+) = \(ushort\)\*\(char \*\)\((\w+) \+ (\w+)\);\s*if \(\*\(char \*\)\(\2 \+ \3\) < \'\\0\'\) \{')
    out, i = [], 0
    for m in pat.finditer(body):
        if m.start() < i:
            continue
        then_end = _block_end(body, m.end() - 1)
        then = body[m.end():then_end - 1]
        e = re.match(r'\s*else \{\s*(\w+) = %s \+ 1;\s*\}' % re.escape(m.group(3)), body[then_end:])
        if not e or not re.search(r'\b%s = %s \+ 2;' % (re.escape(e.group(1)), re.escape(m.group(3))), then):
            continue
        out.append(body[i:m.start()] + 'INLINE_SMART(%s);\n    %s = %s;' % (obj, e.group(1), m.group(3)))
        i = then_end + e.end()
    return ''.join(out) + body[i:]


def branches(body, obj, wire=lambda head, cond: True, call=None):
    """The bodies of each path through body's top-level if / else blocks that hold a reader call and test a value
    read from the packet (wire(head, cond): the then block kept and the else dropped, or the else kept and the then
    dropped; a test of anything else is the client's own state, not the packet's shape); [body] when there is none.
    At most 16."""
    if not obj and not call:
        return [body]
    call = call or re.compile(r'\b(?:FUN_[0-9a-f]+|INLINE_\w+)\([^;]*&?\b%s\b' % re.escape(obj))
    ind = next((len(ln) - len(ln.lstrip(' ')) for ln in body.split('\n')[1:] if ln.strip()), 4)  # the level of the code
    for m in re.finditer(r'(?m)^ {%d}if \((?:[^()]|\([^()]*(?:\([^()]*\))*[^()]*\))*\) \{$' % ind, body):
        then_end = _block_end(body, m.end() - 1)
        e = re.match(r'\s*else \{', body[then_end:])
        if not e:
            continue
        else_end = _block_end(body, then_end + e.end() - 1)
        then, other = body[m.end():then_end - 1], body[then_end + e.end():else_end - 1]
        if not (call.search(then) or call.search(other)) or not wire(body[:m.start()], m.group(0).strip()[4:-3]):
            continue
        head, tail = body[:m.start()], body[else_end:]
        out = []
        for part in (then, other):
            for rest in branches(tail, obj, lambda h, c: wire(head + part + h, c), call):
                v = head + part + rest
                if v not in out:
                    out.append(v)
        return out[:16]
    return [body]


def read_tokens(body, sym, base, seq=None, paths=False):
    """(segments, calls): a handler's reads cut at each call given the buffer object (a string or other reader):
    segments[i] the fields of segment i (offsets from its start), calls[i] the function between i and i + 1. With
    paths, [(segments, calls)] of each path through its if / else blocks that read (branches)."""
    off = buffer_object(base)
    obj = next(iter(re.findall(r'\b(\w+_%s)\b' % off, body)), None) if off else None
    body = inline_smart(body, obj)
    if paths:
        def wire(head, cond):
            s = (seq or Seq)(sym, obj=obj)
            for st in statements(head):
                s.step(st)
            v = s.subst(cond)  # the value itself, not something the client looks up by it
            return re.search(r'R\d+w\d+', v) is not None and not re.search(r'\*\s*\(|\[', v)
        return [read_tokens(b, sym, base, seq) for b in branches(body, obj, wire)]
    s = (seq or Seq)(sym, obj=obj)
    for st in statements(body):
        s.step(st)
    fl = fields(s)
    segs = [[(k - i * Seq.SEG, w, t) for k, w, t in fl if i * Seq.SEG <= k < (i + 1) * Seq.SEG]
            for i in range(len(s.calls) + 1)]
    return segs, [f for _, f in s.calls]


NE = re.compile(r'if \((\w+) != (0x[0-9a-f]+|\d+)\) (goto|\{|return)')
EQ = re.compile(r'(?:else )?if \((\w+) == (0x[0-9a-f]+|\d+)\) \{')


def guard(prefix):
    """The constant a selector equals on the way to the code after prefix: the innermost enclosing
    `if (v == N) {` (or the `else {` of an `if (v != N) {`), or an earlier sibling at the same depth that
    leaves unless v == N (`if (v != N) goto`, or `if (v != N) { .. goto / return }`). The menu op a sender
    is selected by, stable across revisions where opcodes are not. None when no such test is found."""
    lines = [ln.strip() for ln in prefix.split('\n')[:-1]]
    depth, in_else, exits = 0, False, False
    for i in range(len(lines) - 1, -1, -1):
        ln = lines[i]
        if depth == 0:
            m = NE.match(ln)
            if m and m.group(3) == 'goto':
                return int(m.group(2), 0)
        if ln.startswith('}') and depth == 0:
            exits = i > 0 and re.match(r'(goto|return)\b', lines[i - 1]) is not None
        depth += ln.count('}') - ln.count('{')
        if depth < 0:  # the opener of the block holding the call
            m = EQ.match(ln)
            if m:
                return int(m.group(2), 0)
            in_else, depth = ln == 'else {', 0
            continue
        if depth == 0 and ln.endswith('{') and ln.startswith('if'):  # a sibling block's opener
            m = NE.match(ln)
            if m and (in_else or exits):
                return int(m.group(2), 0)
            in_else = exits = False
    return None


def opcodes(parts, k, var):
    """[(opcode, guard)] of call k whose opcode is a variable: every `var = N;` whose path reaches the call,
    by falling through to it or by its next `goto L;` where L labels the call (the compiler merges senders
    that differ only in the opcode)."""
    flat, before = ''.join(parts), len(''.join(parts[:k]))
    label = re.search(r'^(\w+):[ \t]*\n[^\n]*\Z', flat[:before], re.M)
    out = []
    for m in re.finditer(r'\b%s = (0x[0-9a-f]+|\d+);' % re.escape(var), flat):
        nxt = re.search(r'\b(goto (\w+)|return)\b', flat[m.end():])
        falls = m.end() < before and (not nxt or m.end() + nxt.start() > before)
        jumps = nxt and nxt.group(2) and label and nxt.group(2) == label.group(1)
        if falls or jumps:
            out.append((int(m.group(1), 0), guard(flat[:m.start()])))
    return out


LOOP_BEGIN, LOOP_END = 'LOOP_BEGIN', 'LOOP_END'
CONCAT = re.compile(r'\bCONCAT\d\d\((\w+),(\w+)\)')
PIECES = re.compile(r'\b(\w+) = \(undefined1\)([^;]+);\s*(\w+) = \(undefined7\)\(\(ulong\)([^;]+) >> 8\);')


def mark_loops(text):
    """text with each loop body (`do {..} while (..);`, `while (..) {..}`) opened by LOOP_BEGIN; and closed by
    LOOP_END; so a Seq knows which stores repeat."""
    out, i = [], 0
    for m in re.finditer(r'\bdo\s*\{|\bwhile\s*\((?:[^()]|\([^()]*\))*\)\s*\{', text):
        if m.start() < i:
            continue
        end = _block_end(text, m.end() - 1)
        out.append(text[i:m.end()] + ' %s;' % LOOP_BEGIN + mark_loops(text[m.end():end - 1]) + ' %s;}' % LOOP_END)
        i = end
    return ''.join(out) + text[i:]


def write_tokens(s, fl):
    """(segments, calls) of a sender's writes: a byte stored in a loop and then a 0 at the next offset is a string
    (calls 'str'; the next segment counts from after the terminator); another store in a loop is a counted loop
    ('a loop the extractor does not read entry by entry'); segments[i] the fields of segment i."""
    segs, calls, start, cut = [[]], [], 0, None
    helpers = [f for _, f in s.calls]  # write helpers that cut the sequence: segment i starts at i * SEG
    seg = 0
    for k, w, t in fl:
        while seg < len(helpers) and k >= (seg + 1) * Seq.SEG:
            calls.append(helpers[seg])
            segs.append([])
            seg += 1
            start, cut = seg * Seq.SEG, None
        if cut is not None and k < cut:
            continue
        nxt = s.stores.get(k + 1)
        if k in s.loopstores and w == 1 and nxt and re.fullmatch(r'\(?\s*(?:0x0|0)\s*\)?', nxt[1].strip()):
            calls.append('str')
            segs.append([])
            start = cut = k + 2
            continue
        if k in s.loopstores:  # one loop's stores: an entry the loop repeats ('loop:' its fields from the entry's start)
            entry = [(k2, w2, t2) for k2, w2, t2 in fl if k2 >= k and s.loopstores.get(k2) == s.loopstores[k]]
            calls.append('loop:' + ' '.join('%d:%d:%s' % (k2 - k, w2, t2) for k2, w2, t2 in entry))
            segs.append([])
            start = cut = max(k2 + w2 for k2, w2, _ in entry)
            continue
        segs[-1].append((k - start, w, t))
    for f in helpers[seg:]:
        calls.append(f)
        segs.append([])
    return segs, calls


class Toks(tuple):
    """A sender's (segments, calls) and .variants: those of each path through its if / else blocks that write, when
    there are more than one."""
    def __new__(cls, t):
        self = super().__new__(cls, t)
        self.variants = []
        return self


def packet_vars(part):
    """(packet object offset, base names, position names, helper object offset) of a constructor call's tail, from
    the stack layout of the packet the constructor fills: its argument at offset O (`&local_1d8`), the buffer object
    write helpers are given at O - 8, the buffer's base at O - 0x18 and its position at O - 0x20 (or its pieces)."""
    m = re.match(r'\s*&?\w*?_([0-9a-f]+)\s*,', part)
    if not m:
        return None
    o = int(m.group(1), 16)
    names = lambda off: sorted(set(re.findall(r'\b(\w+_%x)\b' % off, part)))
    return '%x' % o, names(o - 0x18), names(o - 0x20), '%x' % (o - 8)


def senders(text, ctor, seq=None, trace=None, writer=None):
    """[(opcode, write fields, guard, (segments, calls) of write_tokens)] for each call to the packet constructor in one function, the
    opcode a literal or a variable set to literals on the paths reaching the call (opcodes()).
    The buffer's B / P are the pair most stores use after the call (`*(T *)(B + P [+ k]) = v`) and the packet's own
    base and position variables (packet_vars); a call given the buffer object is a write helper, read by
    writer(fn, argi) (Seq.helper_call)."""
    out = []
    text = re.sub(r'\bCONCAT\d\d\((\w+)\._\d+_\d+_,\(\w+\)\1\)', r'\1', text)  # a variable rejoined from its own halves
    text = CONCAT.sub(r'\1_\2', text)  # a position Ghidra splits into stack pieces: one name
    text = PIECES.sub(lambda m: '%s_%s = %s;' % (m.group(3), m.group(1), m.group(2)) if unparen(m.group(4)) == unparen(m.group(2))
                      else m.group(0), text)  # its pieces assigned together: the one name assigned
    parts = re.split(r'\b%s\(' % ctor, text)
    for k in range(1, len(parts)):
        part, prefix = parts[k], ''.join(parts[:k])
        m = re.match(r'[^,]*,\s*(?:(0x[0-9a-f]+|\d+)|(\w+))\s*,', part) or \
            re.match(r'\s*(0x[0-9a-f]+|\d+)()\s*,', part)  # Ghidra sometimes drops the buffer argument
        if not m:
            continue
        ops = [(int(m.group(1), 0), guard(prefix))] if m.group(1) else opcodes(parts, k, m.group(2))
        pairs = {}
        for b, p in re.findall(r'\*\(\w+ \*\)\(([A-Za-z_]\w*) \+ ([A-Za-z_]\w*)\) =', part):
            pairs[(b, p)] = pairs.get((b, p), 0) + 1
        fl, toks = [], ([[]], [])
        if not pairs:  # the stores go through a typed pointer into the buffer (`p = (T *)(B + P); *p = v`)
            for b, p in re.findall(r'\w+ = \(\w+ \*\)\((\w+) \+ (\w+)\);', part):
                pairs[(b, p)] = pairs.get((b, p), 0) + 1
        pv = packet_vars(part)
        start = len(prefix) + k * (len(ctor) + 1) + (part.index(';') + 1 if ';' in part else 0)
        after = path_after(text, r'\b%s\(' % ctor, start)
        helper = pv and re.search(r'\bFUN_[0-9a-f]+\([^;]*&?\b\w+_%s\b' % pv[3], after)
        if pairs or helper:
            b, p = max(pairs, key=pairs.get) if pairs else ('_BASE', '_POS')
            s = (seq or Seq)({b: 'B', p: 'P'}, write=True)
            for st in statements(dominating(prefix)):
                s.step(st)
            s.stores.clear()
            s.sym = {b: 'B', p: 'P'}
            if pv:
                s.sym.update({n: 'B' for n in pv[1]})
                s.sym.update({n: 'P' for n in pv[2]})
                s.pobj, s.hobj, s.writer = pv[0], pv[3], writer
                s.posvar = next((n for n in pv[2] if n == p), pv[2][0] if pv[2] else '_POS')
                s.sym.setdefault(s.posvar, 'P')
            s0 = dict(s.sym)
            for st in statements(mark_loops(after)):
                s.step(st)
            fl = write_fields(s)
            toks = Toks(write_tokens(s, fl))
            if pv:  # the sender's if / else blocks that write: each path is a packet the client sends
                writes = re.compile(r'\b(?:FUN_[0-9a-f]+\([^;]*&?\b\w+_%s\b|\*\(\w+ \*\)\([^;]*\) =)' % pv[3])
                bodies = branches(after, None, call=writes)
                if len(bodies) > 1:
                    for body in bodies:
                        ps = (seq or Seq)({b: 'B', p: 'P'}, write=True)
                        for st in statements(dominating(prefix)):
                            ps.step(st)
                        ps.stores.clear()
                        ps.sym, ps.pobj, ps.hobj, ps.writer, ps.posvar = dict(s0), s.pobj, s.hobj, writer, s.posvar
                        for st in statements(mark_loops(body)):
                            ps.step(st)
                        t = write_tokens(ps, write_fields(ps))
                        if t not in toks.variants:
                            toks.variants.append(t)
            if trace is not None:
                trace.append((ops, s, dominating(prefix), after))
        out += [(op, fl, g, toks) for op, g in ops]
    return out
