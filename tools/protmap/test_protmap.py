"""python3 tools/protmap/test_protmap.py: transforms and the C reader on small cases."""
import os
import re
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import checkmod  # noqa: E402
import cparse  # noqa: E402
import match  # noqa: E402
import explain  # noqa: E402
import extinfo  # noqa: E402
import index  # noqa: E402
import module  # noqa: E402
import rsprot  # noqa: E402
import validate  # noqa: E402

T = ['p1', 'p1Alt1', 'p1Alt2', 'p1Alt3', 'p2', 'p2Alt1', 'p2Alt2', 'p2Alt3', 'p3', 'p3Alt1', 'p3Alt2', 'p3Alt3',
     'p4', 'p4Alt1', 'p4Alt2', 'p4Alt3']


class Transforms(unittest.TestCase):
    def test_inverse(self):
        for t in T:
            for v in (0, 1, 0x7f, 0x80, (1 << (8 * int(t[1]))) - 1, 0x123456 & ((1 << (8 * int(t[1]))) - 1)):
                self.assertEqual(validate.dec(t, validate.enc(t, v)), v, t)

    def test_wire(self):
        self.assertEqual(validate.enc('p2Alt2', 0x1234), [0x12, 0xb4])
        self.assertEqual(validate.enc('p4Alt3', 0x11223344), [0x22, 0x11, 0x44, 0x33])


class Reader(unittest.TestCase):
    SYM = {'B': 'B', 'P': 'P'}

    def test_read(self):
        body = '''
    lVar1 = P + 2;
    pbVar2 = (byte *)(B + P);
    P = P + 7;
    x = pbVar2[1] ^ 0x80 | (uint)*pbVar2 << 8;
    y = *(int *)(B + lVar1 + 1);
    z = -(uint)*(byte *)(B + lVar1) - 0x80 & 0xff;
'''
        self.assertEqual(cparse.read_layout(body, self.SYM),
                         [(0, 2, 'p2Alt2'), (2, 1, 'p1Alt3'), (3, 4, 'p4Alt1')])

    def test_char_literal(self):
        self.assertEqual(cparse.read_layout("    if (*(char *)(B + P) == '\\xff') {\n      x = 1;\n    }", self.SYM), [(0, 1, 'p1Alt2')])


    def test_self_assignment(self):  # 241 CAM_ROTATETO_COORDINATE_V3 byte 3
        self.assertEqual(cparse.read_layout('    c = *(char *)(B + P);\n    c = -0x80 - c;\n', self.SYM), [(0, 1, 'p1Alt3')])


class Senders(unittest.TestCase):
    # the shapes Ghidra gives a sender function that picks its packet by menu op (242 0x5cdd88, 0x66b510)
    C = """
  if (op < 3) {
    if (op == 1) {
      F(&b,0x13,x);
      goto LAB_end;
    }
    else {
      if (op != 2) goto LAB_end;
      v = 0x14;
LAB_shared:
      F(&b,v,x);
      goto LAB_end;
    }
  }
  else if (op == 3) {
    F(&b,0x3e,x);
  }
  else {
    if (op != 4) {
      if (op != 6) goto LAB_end;
      v = 0x41;
      goto LAB_shared;
    }
    F(&b,6,x);
  }
LAB_end:
  return;
"""

    def test_guards_and_register_opcodes(self):
        self.assertEqual(sorted((op, g) for op, _, g, _ in cparse.senders(self.C, "F")),
                         [(6, 4), (0x13, 1), (0x14, 2), (0x3e, 3), (0x41, 6)])

    # 243.3 0x677f08 (OPNPC*_V2) and 0x674d4c (OPLOC*_V3): branches that write the head, then join at a label
    # that writes the subop; a sibling branch reassigns the subop's variable; a flag written as one of two constants
    JOIN = """
  sub = (byte)param_2[2];
  if (op == 1) {
    F(&b,4,x);
    lVar14 = local_a0;
    P = lVar14;
    *(byte *)(B + P) = q;
    lVar14 = P;
    c = -0x80 - sub;
    goto LAB_join;
  }
  if (op == 2) {
    F(&b,0x40,x);
    P = local_a0;
    *(byte *)(B + P) = q ^ 0x80;
    sub = k | 0x80;
    u = 0x7f;
    if (ctrl == (code)0x0) {
      u = 0x80;
    }
    *(byte *)(B + P + 1) = u;
    P = P + 2;
    goto LAB_tail;
  }
  else if (op == 3) {
    F(&b,0x33,x);
    P = local_a0;
    *(byte *)(B + P) = q;
    lVar14 = P;
    c = -sub;
LAB_join:
    P = lVar14 + 4;
    *(char *)(B + lVar14 + 3) = c;
  }
LAB_tail:
  lVar14 = G(x);
  return;
"""

    def test_join_sibling_and_flag(self):
        got = {op: f for op, f, _, _ in cparse.senders(self.JOIN, "F")}
        self.assertEqual(got[4], [(0, 1, 'p1'), (3, 1, 'p1Alt3')])  # the subop written after the join
        self.assertEqual(got[0x33], [(0, 1, 'p1'), (3, 1, 'p1Alt2')])  # op 2's `sub = k | 0x80` does not reach it
        self.assertEqual(got[0x40], [(0, 1, 'p1Alt1'), (1, 1, 'p1Alt3')])  # 0x7f / 0x80 by the flag: 0x80 - flag

    def test_swap_into_stack_piece(self):  # 243.3 PROJANIM_SPECIFIC_V5 +21: swapped unless the flag says native
        body = '''
    uVar82 = *(ushort *)(B + P + 0x15);
    uStack_500._0_4_ = (uint)(uVar82 >> 8) | (uVar82 & 0xff00ff) << 8;
    if (bVar41) {
      uStack_500._0_4_ = (uint)uVar82;
    }
'''
        self.assertEqual(cparse.read_layout(body, {'B': 'B', 'P': 'P'}), [(0x15, 2, 'p2')])

    def test_successor(self):
        pool = {'OPLOC1_V2': 8, 'OPLOC1_V3': 9, 'MESSAGE_PUBLIC': -1}
        self.assertEqual(match.successor('OPLOC1', 8, pool), 'OPLOC1_V2')
        self.assertEqual(match.successor('OPLOC1', 9, pool), 'OPLOC1_V3')
        self.assertEqual(match.successor('MESSAGE_PUBLIC', -1, pool), 'MESSAGE_PUBLIC')
        self.assertIsNone(match.successor('OPOBJ1', 8, pool))


class ExtInfo(unittest.TestCase):
    # the shapes of 243.3's player reader 0x5b5dc0: a block per set bit, one as the else of a `== 0` test, a counted loop
    C = """
  bVar31 = *(byte *)(*(long *)(param_2 + 0x10) + *(long *)(param_2 + 0x18));
  if ((uVar36 >> 0xb & 1) == 0) {
    uVar42 = 0xff;
  }
  else {
    lVar35 = *(long *)(param_2 + 0x18);
    *(long *)(param_2 + 0x18) = lVar35 + 1;
    uVar42 = *(byte *)(*(long *)(param_2 + 0x10) + lVar35) ^ 0x80;
  }
  if ((uVar36 >> 4 & 1) != 0) {
    lVar46 = *(long *)(param_2 + 0x18);
    *(long *)(param_2 + 0x18) = lVar46 + 1;
    for (uVar42 = *(byte *)(*(long *)(param_2 + 0x10) + lVar46) ^ 0x80; uVar42 != 0; uVar42 = uVar42 - 1) {
      lVar46 = *(long *)(param_2 + 0x10);
      lVar35 = *(long *)(param_2 + 0x18);
      *(long *)(param_2 + 0x18) = lVar35 + 3;
      cVar10 = *(char *)(lVar46 + lVar35);
      uVar1 = *(ushort *)(lVar46 + lVar35 + 1);
      FUN_1(-cVar10, uVar1);
    }
  }
  if ((uVar36 >> 5 & 1) != 0) {
    FUN_005961d0(param_2,&local_100,0);
  }
"""

    def test_blocks(self):
        base, pos, obj = extinfo.buffer_exprs(self.C)
        var, bl = extinfo.blocks(self.C)
        got = [(n, extinfo.read_block(b, base, pos, obj)) for n, b in bl]
        self.assertEqual([(n, r[0], r[1], r[2]) for n, r in got],
                         [(0xb, 1, [(0, 1, 'p1Alt1')], []),
                          (4, 'var', [(0, 1, 'p1Alt1'), (1, 1, 'p1Alt2'), (2, 2, 'p2Alt1')], ['loop']),
                          (5, 'var', [], ['call'])])


class Tokens(unittest.TestCase):
    def test_read_segments(self):  # 243.3 s2c 10 SET_PLAYER_OP: a byte, the string reader on the buffer object, a byte
        body = """
    cVar15 = *(char *)(lStack_1c0 + local_1b8);
    local_1b8 = local_1b8 + 1;
    FUN_005961d0(auStack_1d0,&local_620,0);
    uVar49 = local_1b8 + 1;
    pbVar84 = (byte *)(lStack_1c0 + local_1b8);
    local_1b8 = uVar49;
    if (*pbVar84 != 0) {
      FUN_005d645c(x,*pbVar84 - 1,&local_520,cVar15 != -0x80);
    }
"""
        sym = {'lStack_1c0': 'B', 'local_1b8': 'P'}
        self.assertEqual(cparse.read_tokens(body, sym, 'lStack_1c0'),
                         ([[(0, 1, 'p1Alt1')], [(0, 1, 'p1')]], ['FUN_005961d0']))

    def test_codec_tokens(self):
        self.assertEqual(rsprot.tokens('buffer.p1Alt3(message.a)\nbuffer.pjstr(message.s)\nbuffer.pSmart1or2(x)'),
                         ['p1Alt3', 'str', 'smart'])
        self.assertTrue(rsprot.tokens('if (x) {\n    buffer.pjstr(message.s)\n}').startswith('the codec branches'))

    def test_sequence(self):
        rnd = __import__('random').Random(1)
        segs = [[(0, 1, 'p1Alt1')], [(0, 1, 'p1')]]
        self.assertIsNone(validate.sequence(['p1Alt1', 'str', 'p1'], segs, ['str'], rnd))
        self.assertEqual(validate.sequence(['p1Alt3', 'str', 'p1'], segs, ['str'], rnd)[0], 'fail')
        self.assertEqual(validate.sequence(['p1', 'str'], segs, ['call FUN_1'], rnd)[0], 'skip')

    def test_condition_assignment(self):  # 243.3 SOUND_AREA_V2 byte 4: read inside a condition, used as 128 - x
        body = "    bVar9 = *(byte *)(B + P + 4);\n    if ((uVar29 = (uint)bVar9, uVar29 != 0x80)) {\n      F(-0x80 - uVar29);\n    }\n"
        self.assertEqual(cparse.read_layout(body, {'B': 'B', 'P': 'P'}), [(4, 1, 'p1Alt3')])


class Constants(unittest.TestCase):
    def test_endianness_pair(self):  # 243.3 DETECT_MODIFIED_CLIENT: K, else (not little-endian) K byte-swapped: p4
        body = """
  F(&b,0x29,x);
  uVar15 = G();
  uVar12 = 0xdd8e003f;
  if ((uVar15 & 1) == 0) {
    uVar12 = 0x3f008edd;
  }
  *(undefined4 *)(B + P) = uVar12;
  P = P + 4;
"""
        self.assertEqual(cparse.senders(body, 'F')[0][1], [(0, 4, 'p4')])
        self.assertFalse(cparse.swapped_pair('0x1221', '0x1221'))


class Module(unittest.TestCase):
    def test_assign(self):
        desk = [('1', 'a'), ('2', 'b'), ('1', 'c')]
        client = ['1', '1', '2']
        order, why = module.assign(desk, client)  # a and c share a width: never taken in the desktop's order
        self.assertIsNone(order)
        self.assertIn('1 bytes (a, c)', why)
        self.assertEqual(module.assign(desk, client, ['c', 'a', 'b']), ([2, 0, 1], None))  # roles.tsv decides
        self.assertEqual(module.assign([('1', 'a'), ('2', 'b')], ['2', '1']),
                         ([1, 0], None))  # one field per width: no tie

    def test_spec_props(self):  # a spec row's names as the desktop decoder's vals, argument by argument
        hand = 'return net.x.OpLocV3(f.getValue("id"), f.getValue("x"), f.getValue("z"), f.getValue("ctrl") == 1, op, ' \
               'CombinedId(f.getValue("sub")))'
        cls = 'class D : MessageDecoder<OpLocV3> {\n    val controlKey = buffer.g1() == 1\n    return OpLocV3(id, x, z, ' \
              'controlKey, 1, sub2)\n}'
        self.assertEqual(module.spec_props('ctrl:p1a3 x:p2a1 z:p2 id:p3 sub:p2', hand, cls),
                         ['controlKey', 'x', 'z', 'id', 'sub2'])

    def test_version(self):
        import tempfile
        import zipfile
        with tempfile.NamedTemporaryFile(suffix='.apk') as f:
            with zipfile.ZipFile(f.name, 'w') as z:
                z.writestr('AndroidManifest.xml', 'x versionName 242.3 '.encode('utf-16le'))
            self.assertEqual(index.version(f.name), '242.3')


class NearTie(unittest.TestCase):
    def test_twins_open(self):  # 242r IF_SETNPCHEAD / _ACTIVE (s2c 74 / 80) against 241's 62 / 47: 0.938 / 0.937
        cand = [(0.938, 74, 62, 'IF_SETNPCHEAD'), (0.937, 74, 47, 'IF_SETNPCHEAD_ACTIVE'),
                (0.937, 80, 62, 'IF_SETNPCHEAD'), (0.938, 80, 47, 'IF_SETNPCHEAD_ACTIVE')]
        taken, groups = match.pick(cand, set())
        self.assertEqual(taken, [])
        self.assertEqual(sorted({c[1] for c in groups[0]}), [74, 80])

    def test_assignment_decides(self):  # 243.1 FRIENDLIST_DEL / IGNORELIST_DEL: each 1.00 on its own, 0.97 crossed
        cand = [(1.0, 7, 51, 'FRIENDLIST_DEL'), (0.97, 7, 86, 'IGNORELIST_DEL'),
                (0.97, 19, 51, 'FRIENDLIST_DEL'), (1.0, 19, 86, 'IGNORELIST_DEL')]
        taken, groups = match.pick(cand, set())
        self.assertEqual(sorted((o, p) for _, o, _, p in taken), [(7, 'FRIENDLIST_DEL'), (19, 'IGNORELIST_DEL')])
        self.assertEqual(groups, [])

    def test_loc_add_change_by_layout(self):  # 243 s2c 50 / 99: 0.56 each way; the zone function's cases decide
        cand = [(0.56, 50, 43, 'LOC_ADD_CHANGE_V4'), (0.56, 50, 73, 'LOC_ADD_CHANGE_V3'),
                (0.56, 99, 43, 'LOC_ADD_CHANGE_V4'), (0.56, 99, 73, 'LOC_ADD_CHANGE_V3')]
        taken, groups = match.pick(cand, set())
        self.assertEqual((taken, len(groups)), ([], 1))
        ops = {50: {'size': -2, 'fields': [], 'fp': 'F(param_1,0,x);'}, 99: {'size': -2, 'fields': [], 'fp': 'F(param_1,3,x);'}}
        zone = ('FUN_0057707c', {50: 0, 99: 3},
                {0: ('var', [(0, 1, 'p1'), (1, 1, 'p1'), (2, 2, 'p2Alt2'), (4, 1, 'p1'), (5, 1, 'p1')]),
                 3: ('var', [(0, 1, 'p1Alt2'), (1, 1, 'p1'), (2, 1, 'p1Alt2'), (3, 1, 'p1'), (4, 3, 'p3Alt1')])})
        lay = {'LOC_ADD_CHANGE_V3': (['p1Alt3', 'p1Alt1', 'p1Alt1', None, 'p2Alt1', 'p1', 'p1'], False),
               'LOC_ADD_CHANGE_V4': (['p1Alt1', 'p1Alt3', 'p1Alt2', 'p1Alt3', None, 'p1Alt2', 'p3'], False)}
        px = {'s2c': {'43': {'fp': 'F(param_1,6,x);'}, '73': {'fp': 'F(param_1,14,x);'}}}
        free = {'LOC_ADD_CHANGE_V3': -2, 'LOC_ADD_CHANGE_V4': -2}
        got = {o: (p, how) for o, p, how, _ in match.near_tie('s2c', groups[0], ops, px, {}, free, lay, zone, None, '242r')}
        self.assertEqual(got, {50: ('LOC_ADD_CHANGE_V3', 'layout'), 99: ('LOC_ADD_CHANGE_V4', 'layout')})

    def test_no_fact_stays_open(self):
        cand = [(0.56, 50, 43, 'A'), (0.56, 50, 73, 'B'), (0.56, 99, 43, 'A'), (0.56, 99, 73, 'B')]
        ops = {50: {'size': 2, 'fields': [], 'fp': 'same'}, 99: {'size': 2, 'fields': [], 'fp': 'same'}}
        px = {'s2c': {'43': {'fp': 'same'}, '73': {'fp': 'same'}}}
        got = match.near_tie('s2c', match.pick(cand, set())[1][0], ops, px, {}, {'A': 2, 'B': 2}, {}, (None, {}, {}),
                             None, 'p')
        self.assertEqual([(o, p, how) for o, p, how, _ in got], [(50, None, 'open'), (99, None, 'open')])
        self.assertIn('A (p s2c 43, 0.56), B (p s2c 73, 0.56)', got[0][3])


class Explain(unittest.TestCase):
    def test_sources(self):  # 243.3 c2s 51 OPNPC3_V2's tail, recorded: each field with the statement it came from
        trace = []
        cparse.senders(Senders.JOIN, 'F', explain.Traced, trace)
        ops, s, dom, after = [t for t in trace if t[0][0][0] == 0x33][0]
        fl = cparse.write_fields(s)
        src = explain.sources(s, fl)
        self.assertEqual(fl, [(0, 1, 'p1'), (3, 1, 'p1Alt2')])
        self.assertEqual(src[0], ['*(byte *)(B + P) = q'])
        self.assertEqual(src[3], ['*(char *)(B + lVar14 + 3) = c'])
        self.assertIn('sub = (byte)param_2[2]', dom)  # the dominating code: the subop's source
        self.assertIn('c = -sub', after)


class BuildToBuild(unittest.TestCase):
    """A build carried from its predecessor: unchanged code at the same opcode keeps its row (twins included),
    and a predecessor of another revision is read in this revision's RSProt names (protmap/renames.tsv)."""

    class Rs:
        s2c = {'IF_SETNPCHEAD': 4, 'IF_SETNPCHEAD_ACTIVE': 4, 'CAM_TARGET_V3': 6}
        c2s = {'EXAMINE_LOC': 2}
        enc, dec = {}, {}

    def setUp(self):
        import json
        import tempfile
        self.root = tempfile.mkdtemp()
        self.work = os.path.join(self.root, 'work')

        def s2c(fp):
            return {'size': 4, 'fields': [(0, 2, 'p2'), (2, 2, 'p2')], 'fp': fp}
        cam = {'size': 6, 'fields': [], 'fp': 'cam'}
        x = {'s2c': {'0': s2c('model 2'), '1': s2c('model 6'), '2': cam},
             'c2s': {'0': {'size': 2, 'senders': [{'func': 'f', 'idx': 0, 'fields': [], 'fp': 'ex', 'guard': None}],
                           'sites': 1}}}
        for d in ('242.9', '243.1', '243.2'):
            os.makedirs(os.path.join(self.work, d))
            os.makedirs(os.path.join(self.root, 'protmap', d))
            json.dump(x, open(os.path.join(self.work, d, 'extracted.json'), 'w'))
        with open(os.path.join(self.root, 'protmap', 'renames.tsv'), 'w') as f:
            f.write('242\t243\tCAM_TARGET_V4\tCAM_TARGET_V3\n242\t243\tOPLOC6_V1\tEXAMINE_LOC\n')
        hdr = '# side\topcode\tprot\tsize\tidentified\tlayout\tnote\n'
        open(os.path.join(self.root, 'protmap', '243.1', 'mapping.tsv'), 'w').write(
            hdr + 's2c\t0\tIF_SETNPCHEAD_ACTIVE\t4\tby hand\t\t\ns2c\t1\tIF_SETNPCHEAD\t4\tby hand\t\t\n'
                  's2c\t2\tCAM_TARGET_V3\t6\tsize\t\t\nc2s\t0\tEXAMINE_LOC\t2\tsize\t\t\n')
        open(os.path.join(self.root, 'protmap', '242.9', 'mapping.tsv'), 'w').write(
            hdr + 's2c\t2\tCAM_TARGET_V4\t6\tsize\t\t\nc2s\t0\tOPLOC6_V1\t2\tsize\t\t\n')

    def run_match(self, build, prev):
        rows = match.run(os.path.join(self.root, 'protmap', build), os.path.join(self.work, build), self.Rs, prev,
                         '243')
        return {(s, op): (r[2], r[4], r[6]) for (s, op), r in rows.items()}

    def test_twins_carried_by_same_code(self):
        rows = self.run_match('243.2', '243.1')
        self.assertEqual(rows[('s2c', 0)][:2], ('IF_SETNPCHEAD_ACTIVE', 'carry-over'))
        self.assertEqual(rows[('s2c', 1)][:2], ('IF_SETNPCHEAD', 'carry-over'))
        self.assertIn('same opcode, same revision', rows[('s2c', 1)][2])

    def test_previous_revision_renamed(self):
        rows = self.run_match('243.1', '242.9')
        self.assertEqual(rows[('s2c', 2)][0], 'CAM_TARGET_V3')
        self.assertEqual(rows[('c2s', 0)][0], 'EXAMINE_LOC')


class RenameOnePass(unittest.TestCase):
    """protmap/renames.tsv applied in one pass from the original names (tools/protmap/rename.py, the one applier):
    the 242 -> 243 chains never move a name twice, and a span mapping two names to one is refused."""

    CHAINS = ('242\t243\tOPLOCT_V1\tOPLOCT_V2\tOpLocTV1\tOpLocTV2\n242\t243\tOPLOCT_V2\tOPLOCT_V3\tOpLocTV2\tOpLocTV3\n'
              '242\t243\t-\t-\tOpLocTV1Decoder\tOpLocTV2Decoder\n'
              '242\t243\tCAM_TARGET_V3\tCAM_TARGET_V2\t-\t-\n242\t243\tCAM_TARGET_V4\tCAM_TARGET_V3\t-\t-\n'
              '242\t243\tLOC_ADD_CHANGE_V2\tLOC_ADD_CHANGE_V3\t-\t-\n242\t243\tLOC_ADD_CHANGE_V3\tLOC_ADD_CHANGE_V4\t-\t-\n')

    def tsv(self, body):
        import tempfile
        p = os.path.join(tempfile.mkdtemp(), 'renames.tsv')
        open(p, 'w').write(body)
        return p

    def test_chains_one_pass(self):
        import rename
        tab = rename.table('242', '243', self.tsv(self.CHAINS))
        names = ['OPLOCT_V1', 'OPLOCT_V2', 'CAM_TARGET_V3', 'CAM_TARGET_V4', 'LOC_ADD_CHANGE_V2', 'LOC_ADD_CHANGE_V3']
        want = ['OPLOCT_V2', 'OPLOCT_V3', 'CAM_TARGET_V2', 'CAM_TARGET_V3', 'LOC_ADD_CHANGE_V3', 'LOC_ADD_CHANGE_V4']
        self.assertEqual([rename.name(n, tab) for n in names], want)
        self.assertEqual(rename.text(' '.join(names) + ' OpLocTV1Decoder OpLocTV2', tab),
                         ' '.join(want) + ' OpLocTV2Decoder OpLocTV3')

    def test_two_names_to_one_refused(self):
        import rename
        bad = self.tsv(self.CHAINS + '242\t243\tCAM_TARGET_V1\tCAM_TARGET_V3\t-\t-\n')
        with self.assertRaises(ValueError):
            rename.table('242', '243', bad)
        with self.assertRaises(ValueError):
            rename.table('242', '243', self.tsv('242\t243\tA\tB\t-\t-\n242\t243\tA\tC\t-\t-\n'))

    def test_shipped_renames_valid(self):
        import rename
        self.assertGreater(len(rename.table('242', '243')), 30)


class Coverage(unittest.TestCase):
    """The round-trip's reach: a C->S sender's size header and inline string, a packed value stored byte-swapped,
    h - b as no transform, (b >> 2) ^ 0x20 as Alt1, and an RSProt bound(...) row as the module's codec."""

    SENDER = """void f(long *param_2) {
  F(auStack_88,0x41,x);
  lVar4 = local_70;
  *(char *)(local_70 + local_68) = cVar7;
  local_68 = local_68 + 1;
  *(char *)(local_70 + local_68) = (char)param_2[3];
  local_68 = local_68 + 1;
  lVar8 = local_68;
  if (uVar2 != 0) {
    do {
      uVar6 = FUN_00b58a2c();
      local_68 = lVar8 + 1;
      *(undefined1 *)(lVar4 + lVar8) = uVar6;
      lVar8 = local_68;
    } while (local_48 < uVar2);
  }
  *(undefined1 *)(lVar4 + local_68) = 0;
  local_68 = local_68 + 1;
  return;
}"""

    def test_header_and_string(self):
        import extract
        op, fl, g, toks = cparse.senders(self.SENDER, 'F')[0]
        self.assertEqual(toks[1], ['str'])
        segs, calls = extract.var_tokens(toks, -1)
        self.assertEqual((segs, calls), ([[(0, 1, 'p1')], []], ['str']))

    def test_packed_swap(self):
        s = cparse.Seq({'B': 'B', 'P': 'P'}, write=True)
        for st in ('uVar5 = (ushort)(uVar45 >> 7) | (ushort)((int)uVar45 << 9)', 'uVar5 = (ushort)((int)uVar45 << 1)',
                   '*(ushort *)(B + P) = uVar5'):
            s.step(st)
        self.assertEqual(cparse.write_fields(s), [(0, 2, 'p2')])

    def test_subtract_and_shifted_xor(self):
        self.assertEqual(cparse.byte_role('local_c4 - R0w1', 'R0w1'), (0, ''))
        self.assertEqual(cparse.byte_role('-R0w1', 'R0w1'), (0, 'a2'))
        self.assertEqual(cparse.byte_role('((R0w1) >> 2) ^ 0x20', 'R0w1'), (0, 'a1'))

    def test_bound_row_is_a_codec(self):
        import tempfile
        d = tempfile.mkdtemp()
        open(os.path.join(d, 'M.kt'), 'w').write(
            'internal val L = listOf(\n        bound(P.SET_HEADING) { b -> SetHeading(b.g1()) },\n'
            '        bound(P.EXAMINE_LOC) { b -> ExamineLoc(b.g2Alt1()) },\n)\n')
        self.assertEqual(rsprot.codecs(d, 'P'), {'SET_HEADING': (['p1'], False), 'EXAMINE_LOC': (['p2Alt1'], False)})


class GeneratorShapes(unittest.TestCase):
    """Codecs with no payload, signed reads, booleans and branching encoders are generated, never hand rows."""

    def test_noop_encoder(self):
        cls = ('public class LogoutEncoder : NoOpMessageEncoder<Logout> {\n'
               '    override val prot: ServerProt = GameServerProt.LOGOUT\n}\n')
        k, why = module.generated('LOGOUT', cls, [[]], None, 's2c')
        self.assertIn('NoOpMessageEncoder<Logout>', k)
        self.assertIn('AndroidGameServerProt.LOGOUT', k)
        self.assertIsNone(module.generated('LOGOUT', cls, [['p1']], None, 's2c')[0])

    def test_noop_decoder_and_signed(self):
        cls = ('public class IdleDecoder : MessageDecoder<Idle> {\n    override val prot: ClientProt = GameClientProt.IDLE\n\n'
               '    override fun decode(buffer: JagByteBuf): Idle = Idle\n}\n')
        self.assertIn('): Idle = Idle', module.generated('IDLE', cls, [[]], None, 'c2s')[0])
        cls = ('public class ClanDecoder : MessageDecoder<Clan> {\n    override val prot: ClientProt = GameClientProt.C\n\n'
               '    override fun decode(buffer: JagByteBuf): Clan {\n        val clanId = buffer.g1s()\n'
               '        return Clan(clanId)\n    }\n}\n')
        self.assertIn('buffer.g1sAlt2()', module.generated('C', cls, [['p1Alt2']], None, 'c2s')[0])

    def test_boolean_and_branches(self):
        enc = ('public class HideEncoder : MessageEncoder<Hide> {\n    override val prot: ServerProt = GameServerProt.H\n\n'
               '    override fun encode(\n        streamCipher: StreamCipher,\n        buffer: JagByteBuf,\n'
               '        message: Hide,\n    ) {\n        buffer.pboolean(message.hidden)\n    }\n}\n')
        self.assertIn('buffer.p1Alt1(if (message.hidden) 1 else 0)', module.generated('H', enc, [['p1Alt1']], None, 's2c')[0])
        enc = ('public class CamEncoder : MessageEncoder<Cam> {\n    override val prot: ServerProt = GameServerProt.C\n\n'
               '    override fun encode(\n        streamCipher: StreamCipher,\n        buffer: JagByteBuf,\n'
               '        message: Cam,\n    ) {\n        when (val type = message.type) {\n            is Cam.A -> {\n'
               '                buffer.p1Alt2(0)\n                buffer.p4Alt1(type.index)\n            }\n'
               '            is Cam.B -> {\n                buffer.p1Alt2(1)\n                buffer.p4Alt1(type.packed)\n'
               '            }\n        }\n    }\n}\n')
        k, _ = module.generated('C', enc, [['p4Alt3', 'p1Alt1']], None, 's2c')
        self.assertEqual(k.count('buffer.p4Alt3('), 2)
        self.assertLess(k.index('p4Alt3(type.index)'), k.index('p1Alt1(0)'))

    @staticmethod
    def codec(side, body):
        fun = 'encode(\n        buffer: JagByteBuf,\n        message: M,\n    )' if side == 's2c' else \
            'decode(buffer: JagByteBuf): M'
        return 'public class MCodec : X<M> {\n    override fun %s {\n%s\n    }\n}\n' % (
            fun, '\n'.join('        ' + ln for ln in body.split('\n')))

    def test_string_reordered(self):  # 243.3 FRIENDCHAT_SETRANK: desktop str p1Alt1, the client p1Alt3 str
        cls = self.codec('c2s', 'val name = buffer.gjstr()\nval rank = buffer.g1Alt1()\nreturn M(name, rank)')
        k, _ = module.generated('M', cls, [['p1Alt3', 'str']], None, 'c2s')
        self.assertLess(k.index('val rank = buffer.g1Alt3()'), k.index('val name = buffer.gjstr()'))

    def test_huffman_provider_before_its_read(self):
        cls = self.codec('c2s', 'val name = buffer.gjstr()\nval huffman = p.provide()\nval text = huffman.decode(buffer)\n'
                                'return M(name, text)')
        k, _ = module.generated('M', cls, [['huffman', 'str']], None, 'c2s')
        self.assertLess(k.index('p.provide()'), k.index('huffman.decode'))
        self.assertLess(k.index('huffman.decode'), k.index('gjstr'))

    def test_strings_tie(self):  # 243.3 BUG_REPORT: two strings are told apart by roles.tsv only
        cls = self.codec('c2s', 'val a = buffer.gjstr()\nval b = buffer.gjstr()\nreturn M(a, b)')
        k, why = module.generated('M', cls, [['str', 'str']], None, 'c2s')
        self.assertIsNone(k)
        self.assertIn('kind, str (a, b)', why)
        k, _ = module.generated('M', cls, [['str', 'str']], ['b', 'a'], 'c2s')
        self.assertLess(k.index('val b'), k.index('val a'))

    def test_branch_writes_one_part(self):  # 243.3 UPDATE_REBOOT_TIMER_V2: a string per branch, then p2
        cls = self.codec('s2c', 'when (message.t) {\n    A -> {\n        buffer.pjstr("")\n    }\n    else -> {\n'
                                '        buffer.pjstr(message.s)\n    }\n}\nbuffer.p2Alt1(message.cycles)')
        k, _ = module.generated('M', cls, [['p2Alt2', 'str']], None, 's2c')
        self.assertLess(k.index('buffer.p2Alt2(message.cycles)'), k.index('when ('))

    def test_paths_in_place(self):  # 243.3 MESSAGE_GAME: a string only when the flag before it is set
        cls = self.codec('s2c', 'if (message.n != null) {\n    buffer.p1(1)\n    buffer.pjstr(message.n)\n} else {\n'
                                '    buffer.p1(0)\n}\nbuffer.p2(message.v)')
        k, _ = module.generated('M', cls, [['p1Alt1', 'str', 'p2Alt3'], ['p1Alt1', 'p2Alt3']], None, 's2c')
        self.assertIn('buffer.p1Alt1(1)', k)
        self.assertIn('buffer.p1Alt1(0)', k)
        self.assertIn('buffer.p2Alt3(message.v)', k)
        self.assertIsNone(module.generated('M', cls, [['p1Alt1', 'p2Alt3']], None, 's2c')[0])  # a path not the client's


class SegmentOrder(unittest.TestCase):
    """A segment the client leaves empty between read parts is empty: a codec that writes there fails."""
    rnd = __import__('random').Random(1)

    def test_order_around_a_string(self):  # 243.3 IF_SETTEXT: the client reads p4Alt2 str
        client = [[(0, 4, 'p4Alt2')], []], ['str']
        self.assertIsNone(validate.sequence(['p4Alt2', 'str'], *client, self.rnd))
        self.assertEqual(validate.sequence(['str', 'p4Alt2'], *client, self.rnd)[0], 'fail')

    def test_order_in_a_branching_codec(self):
        b = rsprot.Branches('the codec branches')
        b.paths = [['str', 'p2Alt2'], ['p1']]
        self.assertEqual(validate.sequence(b, [[(0, 2, 'p2Alt2')], []], ['str'], self.rnd)[0], 'fail')

    def test_unread_zone_payload_is_not_run(self):
        ctx = {'zfn': 'FUN_1', 'zstubs': {5: 2}, 'zlay': {2: (14, [])}, 'named': {}, 'zone_writers': {'Z'}}
        e = {'fields': [], 'segments': [[], []], 'calls': ['call FUN_1']}
        got = validate.row_check('s2c', 5, 'Z', 14, e, ['p8', 'p4', 'p2'], ['p8', 'p4', 'p2'], ctx, self.rnd)
        self.assertEqual(got, ('skip', 'the zone payload\'s 14 bytes not read'))


class PartRead(unittest.TestCase):
    """A row the client's code is read only in part: a codec that contradicts the read part fails, the rest is not run."""
    rnd = __import__('random').Random(1)
    ctx = {'zfn': 'none', 'zstubs': {}, 'zlay': {}, 'named': {}, 'zone_writers': set()}

    def check(self, size, codec, **e):
        fixed = codec if not isinstance(codec, rsprot.Branches) else [None]
        return validate.row_check('s2c', 1, 'X', size, dict({'fields': []}, **e), fixed, codec, self.ctx, self.rnd)[0]

    def test_field_read_in_pieces(self):  # 243.3 MAP_ANIM_SPECIFIC: the coordinate read byte by byte
        f = [(0, 2, 'p2Alt2'), (2, 2, 'p2Alt2'), (4, 1, 'p1Alt1'), (5, 1, 'p1'), (6, 1, 'p1'), (7, 1, 'p1')]
        for codec, want in (('p2Alt2 p2Alt2 p1Alt1 p3Alt3', 'shape'), ('p2Alt1 p2Alt2 p1Alt1 p3Alt3', 'fail'),
                            ('p3Alt3 p2Alt2 p2Alt2 p1Alt1', 'fail'), ('p2Alt2 p2Alt2 p1 p3Alt3', 'fail'),
                            ('p3Alt3 p1 p2 p2Alt3', 'fail')):  # the last: RSProt's desktop codec
            self.assertEqual(self.check(8, codec.split(), fields=f), want, codec)

    def test_bytes_not_read(self):  # 243.3 IF_SETSCROLLPOS, IF_SETANGLE: the component id goes through a call
        f = [(0, 2, 'p2Alt2')]
        self.assertEqual(self.check(6, ['p2Alt2', 'p4Alt1'], fields=f), 'skip')
        self.assertEqual(self.check(6, ['p4Alt1', 'p2Alt2'], fields=f), 'fail')
        self.assertEqual(self.check(6, ['p2Alt2', 'p2'], fields=f), 'fail')  # 4 bytes of 6
        f = [(0, 2, 'p2Alt2'), (2, 2, 'p2Alt3'), (8, 2, 'p2Alt3')]
        self.assertEqual(self.check(10, ['p2Alt2', 'p2Alt3', 'p4Alt1', 'p2Alt3'], fields=f), 'skip')
        self.assertEqual(self.check(10, ['p2', 'p2Alt3', 'p4Alt1', 'p2Alt3'], fields=f), 'fail')

    def test_part_of_a_wider_field(self):  # 243.3 IF_SETPLAYERHEAD: a p4Alt2 read as two shorts
        f = [(0, 2, 'p2'), (2, 2, 'p2'), (3, 1, 'p1')]
        self.assertEqual(self.check(4, ['p4Alt2'], fields=f), 'skip')
        self.assertEqual(self.check(4, ['p4Alt1'], fields=f), 'fail')

    def test_lone_byte_in_pieces(self):  # 243.3 LOC_ANIM_SPECIFIC +3: read p1, the codec p1Alt1
        f = [(0, 1, 'p1'), (1, 1, 'p1'), (2, 1, 'p1'), (3, 1, 'p1'), (4, 2, 'p2')]
        self.assertEqual(self.check(6, ['p3Alt2', 'p1Alt1', 'p2'], fields=f), 'shape')
        self.assertEqual(self.check(6, ['p3Alt2', 'p1Alt1', 'p2Alt1'], fields=f), 'fail')

    def test_past_a_fixed_call_and_a_reader(self):  # 243.3 VARP_LONG: 8 bytes in a call, then p2
        e = {'segments': [[], [(0, 2, 'p2')]], 'calls': ['call FUN_1: a fixed read the extractor does not read whole '
                                                         '(0:p1 1:p1, position P8)']}
        self.assertEqual(self.check(10, ['p4Alt3', 'p4Alt3', 'p2'], **e), 'skip')
        self.assertEqual(self.check(10, ['p8Alt2', 'p2Alt1'], **e), 'fail')
        e = {'segments': [[], [(0, 8, None), (8, 2, 'p2')]], 'calls': ['str']}  # MESSAGE_FRIENDCHANNEL
        self.assertEqual(self.check(-1, ['str', 'p8', 'p2'], **e), 'skip')
        self.assertEqual(self.check(-1, ['str', 'p8', 'p2Alt1'], **e), 'fail')
        self.assertEqual(self.check(-1, ['p8', 'str', 'p2'], **e), 'fail')

    def test_every_path_contradicted(self):
        b = rsprot.Branches('the codec branches')
        e = {'segments': [[(0, 2, 'p2')], []], 'calls': ['call FUN_1: reads the buffer in a loop']}
        b.paths = [['p2', 'p4'], ['p2Alt1', 'str']]
        self.assertEqual(self.check(-2, b, **e), 'skip')
        b.paths = [['p2Alt1', 'p4'], ['p2Alt1', 'str']]
        self.assertEqual(self.check(-2, b, **e), 'fail')

    def test_values_tell_transforms_apart(self):  # 0x40 reads the same through p1 and p1Alt3
        class Fixed:
            def randrange(self, n):
                return 0x40
        self.assertEqual(validate.round_trip(['p1Alt3'], [(0, 1, 'p1')], Fixed())[0], 'fail')


class Bindings(unittest.TestCase):
    """The prots a module's repository binds: a codec no bind reaches is not one the server uses."""
    ENC = ('public class AndroidLogoutEncoder : MessageEncoder<Logout> {\n'
           '    override val prot: ServerProt = AndroidGameServerProt.LOGOUT\n}\n\n'
           'public fun androidVarpSyncEncoder(): MessageEncoder<VarpSync> =\n'
           '    AndroidDelegatingEncoder(AndroidGameServerProt.VARP_SYNC, VarpSyncEncoder())\n')
    DEC = ('public fun androidCustomDecoders(): List<BoundDecoder> =\n    listOf(\n'
           '        bound(P.SET_HEADING) { b -> SetHeading(b.g1()) },\n    )\n')
    REPO = ('public object AndroidGameMessageEncoderRepository {\n    public fun build() =\n'
            '        MessageEncoderRepositoryBuilder(ProtRepository.of<AndroidGameServerProt>()).apply {\n'
            '            bind(AndroidLogoutEncoder())\n            %s\n        }.build()\n}\n\n'
            'public object AndroidGameMessageDecoderRepository {\n'
            '    private val IDENTIFIED = setOf(AndroidGameClientProt.NO_TIMEOUT)\n    public fun build() =\n'
            '        MessageDecoderRepositoryBuilder(ProtRepository.of<AndroidGameClientProt>()).apply {\n'
            '            for (b in androidCustomDecoders()) bindBound(b)\n        }.build()\n}\n')

    def rev(self, d, repo):
        for name, text in (('Encoders', self.ENC), ('Decoders', self.DEC), ('Repositories', repo)):
            with open(os.path.join(d, name + '.kt'), 'w') as f:
                f.write(text)
        rs = rsprot.Rev.__new__(rsprot.Rev)
        rs.android = rs.desktop = d
        rs.enc = {'LOGOUT': ([], False), 'VARP_SYNC': ([], False)}
        rs.dec = {}
        rs.s2c, rs.c2s = {'LOGOUT': 0, 'VARP_SYNC': 0, 'LOC_MERGE': 0}, {'SET_HEADING': 1, 'NO_TIMEOUT': 0}
        return rs

    def test_only_what_a_bind_reaches(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            rs = self.rev(d, self.REPO % 'bind(androidVarpSyncEncoder())')
            self.assertEqual((rs.bound('s2c'), rs.bound('c2s')), ({'LOGOUT', 'VARP_SYNC'}, {'SET_HEADING'}))
            self.assertEqual(rs.server_codecs()[2], {('s2c', 'VARP_SYNC'): 'delegates to desktop VarpSyncEncoder'})
            rs = self.rev(d, self.REPO % '// bind(androidVarpSyncEncoder())')
            self.assertEqual(rs.bound('s2c'), {'LOGOUT'})
            self.assertNotIn(('s2c', 'VARP_SYNC'), rs.server_codecs()[0])
            self.assertIsNone(self.rev(d, '').bound('s2c'))

    def test_check_module(self):  # 243.3 PACKET_GROUP_START: unbound, the message was lost and the app crashed
        import json
        import tempfile
        from unittest import mock
        rows = [('s2c', 1, 'LOGOUT', 0), ('s2c', 2, 'VARP_SYNC', 0), ('s2c', 3, 'LOC_MERGE', 0),
                ('c2s', 1, 'SET_HEADING', 1), ('c2s', 2, 'NO_TIMEOUT', 0)]
        def entry(size):
            fields = [(0, 1, 'p1')] if size else []
            return {'fields': fields, 'segments': [fields], 'calls': []}
        with tempfile.TemporaryDirectory() as d:
            rec = os.path.join(d, 'protmap', '1')
            os.makedirs(rec)
            for name, text in (('anchors.json', json.dumps({'rsprot': d, 'work': d})),
                               ('mapping.tsv', ''.join('%s\t%d\t%s\t%d\tsize\t\t\n' % r for r in rows)),
                               ('extinfo.tsv', 'player\t0\t0x1\t?\tvar\t\n')):
                with open(os.path.join(rec, name), 'w') as f:
                    f.write(text)
            os.mkdir(os.path.join(d, '1'))
            with open(os.path.join(d, '1', 'extracted.json'), 'w') as f:
                json.dump({s: {str(o): entry(z) for t, o, _, z in rows if t == s} for s in ('s2c', 'c2s')}, f)
            for bind, want in (('bind(androidVarpSyncEncoder())', []),
                               ('', ['bindings s2c 2 VARP_SYNC: not bound, the server throws on the message and it is lost'])):
                rs = self.rev(os.path.join(d, '1'), self.REPO % bind)
                rs.android_prots = lambda: [[(n, o, z) for t, o, n, z in rows if t == s] for s in ('s2c', 'c2s')]
                with mock.patch.object(rsprot, 'Rev', lambda *_: rs), mock.patch.object(validate, 'context', lambda *_: PartRead.ctx):
                    fails, notes, _ = checkmod.check('1', os.path.join(d, '1'), d)
                self.assertEqual(fails, want)
                self.assertIn('bindings s2c 3 LOC_MERGE: not bound, RSProt has no encoder for it: the server never sends it', notes)
                self.assertIn('bindings c2s 2 NO_TIMEOUT: not bound, AndroidUnknownPacketDecoder decodes it', notes)


class LoopEntry(unittest.TestCase):
    """extinfo.loop_text: a loop's entry along one path, its smarts named."""
    BASE, POS = '*(long *)(o + 0x10)', '*(long *)(o + 0x18)'

    def test_headicon(self):  # 243.3 NPC 0x40000: a flag 0x80 - b, then a 2or4 and a 1or2 smart per set bit
        body = """
  p = *(long *)(o + 0x18);
  *(long *)(o + 0x18) = p + 1;
  c = *(char *)(*(long *)(o + 0x10) + p);
  if (c == -0x80) {
    clear();
  }
  else {
    q = *(long *)(o + 0x18);
    b = *(long *)(o + 0x10);
    i = 0;
    do {
      if (((byte)(0x80U - c) >> (ulong)((uint)i & 0x1f) & 1) == 0) {
        v = -1;
      }
      else {
        d = *(char *)(b + q);
        if (d < '\\0') {
          r = q + 4;
          *(long *)(o + 0x18) = r;
          u = *(uint *)(b + q);
          d = *(char *)(b + r);
        }
        else {
          r = q + 2;
          *(long *)(o + 0x18) = r;
          s = *(ushort *)(b + q);
          w = (uint)(s >> 8) | (s & 0xff00ff) << 8;
          if (w == 0x7fff) {
            w = 0xffffffff;
          }
          d = *(char *)(b + r);
        }
        if (d < '\\0') {
          q = r + 2;
          *(long *)(o + 0x18) = q;
          t = *(ushort *)(b + r);
        }
        else {
          q = r + 1;
          *(long *)(o + 0x18) = q;
          v = (int)(short)(*(byte *)(b + r) - 1);
        }
      }
      i = i + 1;
    } while (i != 8);
  }
"""
        self.assertEqual(extinfo.loop_text(body, self.BASE, self.POS), '0:p1Alt3 1:smart2or4null? smart1or2null?')

    def test_shared_tails_and_sentinel(self):  # 243.3 headbars: smarts joined by gotos, 0x7fff ends the entry
        body = """
  p = *(long *)(o + 0x18);
  *(long *)(o + 0x18) = p + 1;
  n = *(byte *)(*(long *)(o + 0x10) + p) ^ 0x80;
  if (n != 0) {
    do {
      b = *(long *)(o + 0x10);
      q = *(long *)(o + 0x18);
      if (*(char *)(b + q) < '\\0') {
        r = q + 2;
        *(long *)(o + 0x18) = r;
        d = *(char *)(b + r);
        if (-1 < d) goto LAB_1;
LAB_2:
        q = r + 2;
        *(long *)(o + 0x18) = q;
        e = *(ushort *)(b + r) ^ 0x8000;
        if (e == 0x7fff) goto LAB_3;
      }
      else {
        r = q + 1;
        *(long *)(o + 0x18) = r;
        d = *(char *)(b + r);
        if (d < '\\0') goto LAB_2;
LAB_1:
        q = r + 1;
        *(long *)(o + 0x18) = q;
        e = (uint)d;
      }
      *(long *)(o + 0x18) = q + 1;
      f = -*(char *)(b + q);
LAB_3:
      n = n - 1;
    } while (n != 0);
  }
"""
        self.assertEqual(extinfo.loop_text(body, self.BASE, self.POS), '0:p1Alt1 1:smart1or2 smart1or2 p1Alt2?')

    def test_count_written_last(self):
        import checkmod
        enc = ('val m = buffer.writerIndex()\nbuffer.skipWrite(1)\nfor (h in hits) {\n    buffer.pSmart1or2(h.type)\n}\n'
               'val w = buffer.writerIndex()\nbuffer.writerIndex(m)\nbuffer.p1Alt2(count)\nbuffer.writerIndex(w)\n')
        self.assertEqual(checkmod.enc_layout(enc), ['p1Alt2', 'smart1or2'])


class ExtInfoNames(unittest.TestCase):
    def test_alias_skip_and_cond(self):
        pos, base = '*(long *)(param_6 + 0x18)', '*(long *)(param_6 + 0x10)'
        size, fl, shapes, _ = extinfo.read_block('\n  *plVar67 = *plVar67 + 3;\n', base, pos, 'param_6', alias='plVar67')
        self.assertEqual((size, fl, shapes), (3, [], []))
        row = ['npc', '0', '0x10000', '?', '3', '', '', '', '']
        self.assertIn('advances the position 3 byte', extinfo.unnamed_reason(row, 0, []))

    def test_by_desktop(self):
        desk = {'freeze': ([2, 2, 1], 0, False, None), 'transparency': ([2, 2, 1, 1, 1], 0, False, None),
                'say': ([], 1, False, None), 'name_change': ([], 1, False, None)}
        row = ['npc', '0', '0x20', '?', '5', '0:p2Alt2 2:p2 4:p1', '', '', '']
        self.assertEqual(extinfo.by_desktop(row, 0, desk, ['say'])[0], 'freeze')
        row = ['npc', '0', '0x400', '?', 'var', '', 'call', 'FUN_1', '']
        self.assertEqual(extinfo.by_desktop(row, 1, desk, ['say'])[0], 'name_change')
        self.assertIsNone(extinfo.by_desktop(row, 1, desk, []))  # say and name_change: two candidates, no name


class BranchPaths(unittest.TestCase):
    def test_paths_and_sequence(self):
        u = ('    override fun encode(a) {\n        buffer.pSmart1or2(message.type)\n        if (name != null) {\n'
             '            buffer.p1(1)\n            buffer.pjstr(name)\n        } else {\n            buffer.p1(0)\n'
             '        }\n        huffmanCodec.encode(buffer, message.text)\n    }')
        t = rsprot.tokens(u)
        self.assertIsInstance(t, rsprot.Branches)
        self.assertEqual(t.paths, [['smart', 'p1', 'str', 'huffman'], ['smart', 'p1', 'huffman']])
        rnd = __import__('random').Random(1)
        self.assertIsNone(validate.sequence(t, [[], [(0, 1, 'p1')], []], ['smart', 'str', 'huffman'][:1] + ['huffman'], rnd))
        self.assertEqual(validate.sequence(t, [[], [(0, 1, 'p1Alt1')], [], []], ['smart', 'str', 'huffman'], rnd)[0], 'fail')

    def test_splice(self):
        import extract
        segs, calls = extract.splice([[[0, 1, 'p1']], [[0, 2, 'p2']]], [[[0, 4, 'p4Alt1']]])
        self.assertEqual((segs, calls), ([[[0, 1, 'p1'], [1, 4, 'p4Alt1'], [5, 2, 'p2']]], []))
        segs, calls = extract.splice([[[0, 1, 'p1']], []], ['str'])
        self.assertEqual(calls, ['str'])
class WriteHelpers(unittest.TestCase):
    """C->S senders that write through helpers given the buffer object, loops, the rest of a packet, handler paths."""

    def helpers(self, files):
        import tempfile
        import extract
        d = tempfile.mkdtemp()
        for name, text in files.items():
            with open(os.path.join(d, name + '.c'), 'w') as f:
                f.write(text)
        return lambda fn, i: extract.callee_writes(d, fn, i)

    P4 = """void FUN_00000010(long param_1,uint param_2)
{
  uVar2 = FUN_00b5cb34();
  uVar1 = (param_2 & 0xff00ff00) >> 8 | (param_2 & 0xff00ff) << 8;
  uVar1 = uVar1 >> 0x10 | uVar1 << 0x10;
  if ((uVar2 & 1) == 0) {
    uVar1 = param_2;
  }
  *(uint *)(*(long *)(param_1 + 0x10) + *(long *)(param_1 + 0x18)) = uVar1;
  *(long *)(param_1 + 0x18) = *(long *)(param_1 + 0x18) + 4;
  return;
}"""
    P8 = """void FUN_00000020(long param_1,ulong param_2)
{
  uVar2 = FUN_00b5cb34();
  uVar1 = (param_2 & 0xff00ff00ff00ff00) >> 8 | (param_2 & 0xff00ff00ff00ff) << 8;
  uVar1 = (uVar1 & 0xffff0000ffff0000) >> 0x10 | (uVar1 & 0xffff0000ffff) << 0x10;
  uVar1 = uVar1 >> 0x20 | uVar1 << 0x20;
  if ((uVar2 & 1) == 0) {
    uVar1 = param_2;
  }
  *(ulong *)(*(long *)(param_1 + 0x10) + *(long *)(param_1 + 0x18)) = uVar1;
  *(long *)(param_1 + 0x18) = *(long *)(param_1 + 0x18) + 8;
  return;
}"""
    STR = """void FUN_00000030(long param_1,undefined8 *param_2)
{
  memcpy((void *)(*(long *)(param_1 + 0x10) + *(long *)(param_1 + 0x18)),__src,__n);
  lVar1 = *(long *)(param_1 + 0x18) + __n;
  *(long *)(param_1 + 0x18) = lVar1 + 1;
  *(undefined1 *)(*(long *)(param_1 + 0x10) + lVar1) = 0;
  return;
}"""
    DTOR = """void FUN_00000040(long param_1)
{
  FUN_00b0fff0(*(long *)(param_1 + 8));
  return;
}"""
    # 243.3 FUN_0069a524: RESUME_P_COUNTDIALOG (0x17, a p4 helper), RESUME_P_LONGDIALOG (9, a p8 helper),
    # RESUME_P_STRINGDIALOG (0x62: the size byte, then a string helper), each sent, then the buffer freed
    SENDER = """void FUN_0069a524(long param_1)
{
  switch(x) {
  case 1:
    F(&local_1d8,0x17,lVar16 + 0x9b0);
    FUN_00000010(&ppppppuStack_1d0,(ulong)local_98 & 0xffffffff);
    FUN_0061bebc(plVar22[0x617],&local_1d8);
    FUN_00000040(&ppppppuStack_1d0);
    break;
  case 2:
    F(&local_1d8,9,lVar16 + 0x9b0);
    FUN_00000020(&ppppppuStack_1d0,lVar21);
    FUN_0061bebc(plVar22[0x617],&local_1d8);
    break;
  case 3:
    F(&local_1d8,0x62,lVar16 + 0x9b0);
    *(byte *)((long)local_1b8 + local_1c0) = 0x18 - local_69;
    local_1b8 = (byte ******)((long)local_1b8 + 1);
    FUN_00000030(&ppppppuStack_1d0,&local_80);
    FUN_0061bebc(plVar22[0x617],&local_1d8);
    break;
  }
}"""

    def test_fixed_and_string_helpers(self):
        import extract
        w = self.helpers({'00000010': self.P4, '00000020': self.P8, '00000030': self.STR, '00000040': self.DTOR})
        got = {op: (fl, toks) for op, fl, _, toks in cparse.senders(self.SENDER, 'F', writer=w)}
        self.assertEqual(got[0x17][0], [(0, 4, 'p4')])
        self.assertEqual(got[9][0], [(0, 8, 'p8')])
        self.assertEqual(extract.var_tokens(got[0x62][1], -1), ([[], []], ['str']))
        rnd = __import__('random').Random(1)
        self.assertIsNone(validate.round_trip(['p8'], [(0, 8, 'p8')], rnd))

    def test_loop_entries_and_rest(self):  # 243.3 EVENT_KEYBOARD loops over entries; MOVE_MINIMAPCLICK skips the rest
        u = ('    bound(P.EVENT_KEYBOARD) { b ->\n        val count = b.readableBytes() / 4\n'
             '        for (i in 0..<count) {\n            val delta = b.g3Alt2()\n            keys[i] = b.g1Alt2().toByte()\n'
             '        }\n        EventKeyboard(last, keys)\n    }')
        self.assertEqual(rsprot.tokens(u), ['loop(p3Alt2 p1Alt2)'])
        rnd = __import__('random').Random(1)
        self.assertIsNone(validate.sequence(['loop(p3Alt2 p1Alt2)'], [[], []], ['loop:0:3:p3Alt2 3:1:p1Alt2'], rnd))
        self.assertEqual(validate.sequence(['loop(p3Alt2 p1Alt2)'], [[], []], ['loop:0:3:p3Alt1 3:1:p1Alt2'], rnd)[0],
                         'fail')
        r = ('    bound(P.MOVE_MINIMAPCLICK) { b ->\n        val x = b.g2()\n        val key = b.g1Alt3()\n'
             '        b.buffer.skipBytes(b.readableBytes())\n    }')
        self.assertEqual(rsprot.tokens(r), ['p2', 'p1Alt3', 'rest'])
        self.assertIsNone(validate.sequence(rsprot.tokens(r), [[(0, 2, 'p2'), (2, 1, 'p1Alt3'), (3, 2, 'p2')]], [], rnd))

    def test_loop_store_entry(self):  # 243.3 EVENT_KEYBOARD's sender: one loop's stores are one entry
        text = """void G(void)
{
  F(&local_1f8,0x45,x);
  *(undefined2 *)(lStack_1e0 + local_1d8) = 0;
  lVar70 = local_1d8 + 2;
  do {
    puVar4 = (undefined1 *)(lStack_1e0 + lVar70);
    puVar4[3] = -(char)iVar23;
    lVar70 = lVar70 + 4;
    puVar4[1] = (char)lVar53;
    puVar4[2] = (char)((ulong)lVar53 >> 8);
    *puVar4 = (char)((ulong)lVar53 >> 0x10);
  } while (uVar62 < uVar45);
  local_1d8 = lVar70;
}"""
        op, fl, g, toks = cparse.senders(text, 'F')[0]
        self.assertEqual(tuple(toks), ([[(0, 2, 'p2Alt1')], []], ['loop:0:3:p3Alt2 3:1:p1Alt2']))

    def test_constant_set(self):  # 243.3 MOVE_MINIMAPCLICK's key: 0x80, 0x7e or 0x7f, a byte under Alt3
        self.assertEqual(cparse.select_set({0x80, 0x7e, 0x7f}), '0x80 - %s')
        self.assertEqual(cparse.select_set({0, 1}), '%s')

    def test_handler_paths_and_smart(self):  # 243.3 s2c 26 MESSAGE_GAME: a smart inline, a flag, one or two strings
        body = r"""
    uVar82 = (ushort)*(char *)(lStack_1c0 + local_1b8);
    if (*(char *)(lStack_1c0 + local_1b8) < '\0') {
      lVar50 = local_1b8 + 2;
      uVar99 = *(ushort *)(lStack_1c0 + local_1b8);
      local_1b8 = lVar50;
    }
    else {
      lVar50 = local_1b8 + 1;
    }
    local_1b8 = lVar50 + 1;
    cVar15 = *(char *)(lStack_1c0 + lVar50);
    if (cVar15 == '\x01') {
      FUN_005961d0(auStack_1d0,&local_520,0);
      FUN_005961d0(auStack_1d0,&local_520,0);
    }
    else {
      FUN_005961d0(auStack_1d0,&local_520,0);
    }
"""
        sym = {'lStack_1c0': 'B', 'local_1b8': 'P'}
        paths = cparse.read_tokens(body, sym, 'lStack_1c0', paths=True)
        self.assertEqual([c for _, c in paths], [['INLINE_SMART', 'FUN_005961d0', 'FUN_005961d0'],
                                                 ['INLINE_SMART', 'FUN_005961d0']])
        self.assertEqual(paths[0][0][1], [(0, 1, 'p1')])
        # a test of the client's own state is no path of the packet
        own = body.replace('(cVar15 ==', '(local_99 ==')
        self.assertEqual(len(cparse.read_tokens(own, sym, 'lStack_1c0', paths=True)), 1)

    def test_explain_branch_tokens(self):
        b = rsprot.Branches('the codec branches (x)')
        b.paths = [['smart', 'p1', 'str'], ['smart', 'p1']]
        self.assertEqual(explain.show_tokens(b), 'the codec branches (x); paths: smart p1 str | smart p1')


class NativeStructs(unittest.TestCase):
    """A sub-struct of the Client handed to a callee by address moves as one block (243.3: the ambient sound
    context, Client +0x2f10 in 242.3, moved +0x10), and a person's decided rows live in native-hand.tsv."""

    class Elf:  # caller: mov w8,#0x2f10; add x0,x19,x8; bl callee  /  callee: mov x19,x0; ldr x1,[x19,#8];
        text_va = 0x1000  # ldrb w2,[x0,#0x20]; bl other; ldr x3,[x19,#0x10]  /  other: ldr x4,[x0,#0x28]
        words = (0x5285e208, 0x8b080260, 0x94000002, 0xd65f03c0,
                 0xaa0003f3, 0xf9400661, 0x39408002, 0x94000003, 0xf9400a63, 0xd65f03c0,
                 0xf9401404, 0xd65f03c0)
        funcs = [0x1000, 0x1010, 0x1028]

    def test_passed_by_address(self):
        import port_offsets as po
        e = self.Elf()
        self.assertEqual(po.passed_structs(e, 0, 4), [(1, 0x2f10, 0, 2)])
        # the callee's reads through the pointer and its copy, and those of the callee it hands it on to
        self.assertEqual(po.arg_fields(e, 0x1010, 0), {0x8, 0x10, 0x20, 0x28})

    ROWS = [('game.cpp:1011', '0x2f10', 'inline', 0x2f10, 0x2f20, 'fields', '0x2f20:4'),
            ('game.cpp:1012', '0x2f30', 'inline', 0x2f30, 0x2f30, 'fields', '0x2f30:2'),  # stale field votes
            ('game.cpp:1030', '0x2f18', 'inline', 0x2f18, None, 'neighbours disagree (+0x0 +0x10)', ''),
            ('game.cpp:1006', '0x2fa0', 'inline', 0x2fa0, 0x2fa0, 'fields', '0x2fa0:3')]  # past the struct

    def structs(self, n=5):
        import rematch
        f = frozenset({0, 8, 0x20})
        return rematch.struct_shifts([(0x2f10, 0x2f20, f, f)] * n + [(0x2f10, None, f, None)])

    def test_moved_substruct_overrules_stale_votes(self):
        import rematch
        s = self.structs()
        self.assertEqual(s[0x2f10][:3], (0x2f20, {0: 0, 8: 8, 0x20: 0x20}, 0x28))
        rows = rematch.apply_structs(self.ROWS, s, lambda r: True)
        self.assertEqual([r[4] for r in rows], [0x2f20, 0x2f40, 0x2f28, 0x2fa0])
        self.assertIn('fields overruled', rows[1][5])
        self.assertEqual(rows[3], self.ROWS[3])

    def test_unanchored_struct_reads_nothing(self):
        import rematch
        rows = [r if r[1] != '0x2f10' else r[:4] + (0x2f10, 'fields', '0x2f10:4') for r in self.ROWS]
        self.assertEqual(rematch.apply_structs(rows, self.structs(), lambda r: True), rows)
        split = rematch.struct_shifts([(0x2f10, 0x2f20, {0}, {0}), (0x2f10, 0x2f30, {0}, {0})])
        self.assertIsNone(split[0x2f10][0])
        self.assertEqual(rematch.apply_structs(self.ROWS, split, lambda r: True), self.ROWS)

    def test_hand_rows_applied_and_checked(self):
        import rematch
        hand = [('game.cpp:1030', '0x2f18', 'off', 0x2f28, 'Ghidra'), ('game.cpp:1012', '0x2f30', 'off', 0x2f40, 'Ghidra'),
                ('game.cpp:9', '0x1', 'off', 0x1, 'gone')]
        rows, notes = rematch.apply_hand(self.ROWS, hand)
        self.assertEqual((rows[2][4], rows[2][5]), (0x2f28, 'hand: Ghidra'))
        self.assertEqual(rows[1][4], 0x2f40)
        self.assertIn('1 the tool contradicts: game.cpp:1012 0x2f30 hand 0x2f40, tool 0x2f30 fields', notes[0])
        self.assertIn('naming no item: game.cpp:9 0x1', notes[0])


class NativeItems(unittest.TestCase):
    """Every native offset of the sources is an item: game.cpp's constexprs beside its Build entry (a Client offset
    declared uint32_t is an 'off', an address 'addr', a prologue 'code') and an inline use of a named value."""

    def test_game_constexprs_and_named_uses(self):
        import rematch
        _name, _ids, items = rematch.native_items()
        kinds = {(f, n): k for f, n, k, _v, _c in items}
        self.assertEqual(kinds[('game.cpp', 'kSceneLoad')], 'addr')
        self.assertEqual(kinds[('game.cpp', 'kSceneLoadCode')], 'code')
        self.assertEqual(kinds[('game.cpp', 'kDragged')], 'off')
        self.assertEqual(kinds[('game.cpp', 'kTouchState')], 'off')  # the declaration's continuation line
        self.assertEqual(kinds[('jni_bridge.cpp', 'kGameNew')], 'addr')
        named = [n for f, n, k, _v, _c in items if k == 'named']
        self.assertTrue(named)  # c + <a Build field's value> written inline

    def test_decimal_offset_is_an_item(self):
        import re as _re
        import shutil
        import tempfile
        import rematch
        with tempfile.TemporaryDirectory() as d:
            shutil.copytree(os.path.join(rematch.REPO, 'native', 'src'), os.path.join(d, 'native', 'src'))
            os.makedirs(os.path.join(d, 'tools'))
            shutil.copy(os.path.join(rematch.REPO, 'tools', 'agent.py'), os.path.join(d, 'tools'))
            p = os.path.join(d, 'native', 'src', 'game.cpp')
            s = open(p).read()
            open(p, 'w').write(_re.sub(r'holder \+ 0x810 \+ i', 'holder + 2064 + i', s, count=1))
            repo, rematch.REPO = rematch.REPO, d
            try:
                _name, _ids, items = rematch.native_items()
            finally:
                rematch.REPO = repo
        self.assertEqual([v for _f, n, _k, v, _c in items if n == '2064'], [0x810])


class NativeCheck(unittest.TestCase):
    """./check native refuses, a line each, a row, a name or a value that is wrong. On the pinned library: skipped
    without the store (OSRS_RE, or the main checkout's re/)."""

    @classmethod
    def setUpClass(cls):
        import subprocess
        import check_native
        git = subprocess.run(['git', '-C', check_native.rematch.REPO, 'rev-parse', '--path-format=absolute', '--git-common-dir'],
                             capture_output=True, text=True).stdout.strip()
        try:
            cls.build, blob = check_native.pinned(os.environ.get('OSRS_RE') or os.path.join(os.path.dirname(git), 're'))
        except check_native.CannotRun as e:
            raise unittest.SkipTest(str(e))
        cls.lib = check_native.Library(blob)

    def run_on(self, *edits):
        """The FAIL lines of a copy of the tree with each (file, old, new) replaced once; file: a table's or a source's name."""
        import shutil
        import tempfile
        import check_native
        import rematch
        repo = rematch.REPO
        with tempfile.TemporaryDirectory() as d:
            shutil.copytree(os.path.join(repo, 'native', 'src'), os.path.join(d, 'native', 'src'))
            rec = os.path.join(d, 'protmap', self.build)
            os.makedirs(rec)
            os.makedirs(os.path.join(d, 'tools'))
            shutil.copy(os.path.join(repo, 'tools', 'agent.py'), os.path.join(d, 'tools'))
            for t in ('native.tsv', 'native-hand.tsv'):
                shutil.copy(os.path.join(repo, 'protmap', self.build, t), rec)
            for f, old, new in edits:
                p = os.path.join(rec if f.endswith('.tsv') else os.path.join(d, 'native', 'src'), f)
                text = open(p).read()
                self.assertIn(old, text)
                open(p, 'w').write(text.replace(old, new, 1))
            rematch.REPO = d
            try:
                return check_native.check(self.lib, self.build, rec)
            finally:
                rematch.REPO = repo

    def row(self, name, value, table='native.tsv'):
        """The edit that gives a named row the value."""
        import rematch
        for line in open(os.path.join(rematch.REPO, 'protmap', self.build, table)):
            r = line.split('\t')
            if len(r) > 4 and r[1] == name:
                i = 4 if table == 'native.tsv' else 3
                return table, line, '\t'.join(r[:i] + ['%#x' % value] + r[i + 1:])
        self.fail('no row ' + name)

    def test_the_tree_passes(self):
        self.assertEqual(self.run_on(), [])

    def test_every_code_row_moved_by_4(self):
        import check_native
        import rematch
        rows, by_name = check_native.read_tables(os.path.join(rematch.REPO, 'protmap', self.build))
        code = [r for r in rows if r.kind == 'text']
        self.assertGreater(len(code), 100)
        for r in code:
            self.assertIsNone(check_native.misplaced(self.lib, r, by_name), str(r))
            for by in (4, -4):
                moved = check_native.Row(r.table, r.file, r.name, r.kind, r.value + by)
                self.assertIsNotNone(check_native.misplaced(self.lib, moved, by_name), str(moved))

    def test_moved_in_the_table_and_the_source(self):
        for name, a, src in (('kRunScriptEvent', 0x5916c4, 'script_hooks.cpp'), ('do_cycle', 0x41a5bc, 'game.cpp'),
                             ('kDrawRet', 0x749314, 'draw_hide.cpp'), ('kSoundQueueBody', 0x4bc474, 'game.cpp')):
            for by in (4, -4, 2):
                row = self.row(name, a + by)
                for edits in ([row], [row, (src, '%#x' % a, '%#x' % (a + by))]):
                    lines = [line for line in self.run_on(*edits) if ' %s %#x ' % (name, a + by) in line]
                    self.assertEqual(len(lines), 1, (name, by, lines))

    def test_code_outside_text(self):
        for a in (0xaa8c88, 0x1298aa0):  # .data, .bss
            lines = self.run_on(self.row('kRunScriptEvent', a), self.row('kGameNew', a, 'native-hand.tsv'))
            self.assertEqual([line.split()[0] for line in lines], ['text', 'text'], lines)

    def test_a_code_row_called_an_offset(self):
        line = next(x for x in open(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'protmap', self.build,
                                                 'native-hand.tsv')) if '\tkMenuBuilt\t' in x)
        for kind in ('off', 'data', 'addr'):
            lines = self.run_on(('native-hand.tsv', line, line.replace('\ttext\t', '\t%s\t' % kind)))
            self.assertEqual(len(lines), 1, lines)
            self.assertIn('kMenuBuilt', lines[0])

    def test_names_the_tables_lack(self):
        for f, after, name in (('game.cpp', 'kLoginUser = 0xaeb740, ', 'kX'), ('game.cpp', 'kDragged = 0x413b28, ', 'kX'),
                               ('jni_bridge.cpp', 'kGameNew = 0xa10050', 'kX'), ('npc_probe.cpp', 'kNpcInfoReader = 0x471864', 'kX'),
                               ('friends_probe.cpp', 'kState = 0x150', 'kX')):
            sep = '' if after.endswith(', ') else ', '
            new = after + sep + 'kX = 0x5916c4' + (', ' if not sep else '')
            lines = self.run_on((f, after, new))
            self.assertTrue(any(line.startswith('unknown %s uses kX ' % f) for line in lines), (f, lines))
        lines = self.run_on(('overlay.cpp', '\nnamespace', '\nconstexpr uintptr_t kX = 0x5916c4;\nnamespace'))
        self.assertTrue(lines[0].startswith('unknown overlay.cpp uses kX '), lines)
        row = self.row('kInterfacePass', 0, 'native-hand.tsv')
        self.assertTrue(any('uses kInterfacePass ' in line for line in self.run_on((row[0], row[1], ''))))

    def test_the_source_has_another_value(self):
        for f, old, new, name in (('script_hooks.cpp', 'kSwapLocals = 0x591edc', 'kSwapLocals = 0x591ee0', 'kSwapLocals'),
                                  ('game.cpp', '0x5e7d7c, 0xc9a0', '0x5e7d80, 0xc9a0', 'get_varbit'),
                                  ('game.cpp', '0x5e7d7c, 0xc9a0', '0x5e7d7c, 0xc9a8', 'f_world_view'),
                                  ('game.cpp', '{0xd101c3ff, 0xa9037bfd', '{0xd101c3fe, 0xa9037bfd', 'kSoundQueueBodyCode')):
            lines = self.run_on((f, old, new))
            self.assertEqual(len(lines), 1, lines)
            self.assertIn(' %s ' % name, lines[0])
        self.assertIn('0x3f9200', self.run_on(('game.cpp', 'g_base + 0x3f91fc', 'g_base + 0x3f9200'))[0])

    def test_a_table_of_any_type(self):
        """The js5 archives' slots in Client, as 242.3 had them, in a table no constant names: a port left it behind and
        each archive was read as another."""
        slots = """    static constexpr int16_t kSlot[26] = {0x2368, 0x2378, 0x2380, 0x2390, 0x2398, 0x23a0, 0x23a8, 0x23b0, 0x23c0,
        0x23c8, 0x23d0, 0x23d8, 0x23e0, 0x23e8, 0x23f0, 0x23f8, 0, 0x2418, 0x2408, 0x2400, 0x2410, 0x2420,
        0x2370, 0x2428, 0, 0x23b8};
"""
        at = 'uintptr_t archive_at(int id) {\n'
        said = [line.split(' -> ')[0] for line in self.run_on(('game.cpp', at, at + slots))]
        for v in set(re.findall('0x[0-9a-f]+', slots)) - {'0x23f0'}:  # which is a field of 243.3 too
            self.assertEqual(sum(' uses %s, which the tables do not hold' % v in line for line in said), 1, (v, said))
        self.assertEqual(len(said), 23)


class ApplyNative(unittest.TestCase):
    def test_a_line_whose_new_value_is_its_neighbours_old_one(self):
        import contextlib
        import io
        import tempfile
        import apply_native
        with tempfile.TemporaryDirectory() as d:
            src, rec = os.path.join(d, 'native', 'src'), os.path.join(d, 'protmap', 'new')
            os.makedirs(src)
            os.makedirs(rec)
            open(os.path.join(src, 'game.cpp'), 'w').write('int kSlot[] = {0x2380, 0x2398, 0x10};\nconstexpr Build kBuilds[] = {\n    old\n};\n')
            open(os.path.join(rec, 'native.inc'), 'w').write('    new\n')
            row = 'game.cpp:1\t%s\tinline\t%s\t%s\tfields\t\n'
            rows = [('0x2380', '0x2398'), ('0x2398', '0x23b0')]
            def apply(rows):
                open(os.path.join(rec, 'native.tsv'), 'w').write(''.join(row % (a, a, b) for a, b in rows))
                repo, apply_native.REPO = apply_native.REPO, d
                try:
                    with contextlib.redirect_stdout(io.StringIO()):
                        apply_native.main(['new'])
                finally:
                    apply_native.REPO = repo
                return open(os.path.join(src, 'game.cpp')).read()
            self.assertEqual(apply(rows).split('\n')[:3], ['int kSlot[] = {0x2398, 0x23b0, 0x10};', 'constexpr Build kBuilds[] = {', '    new'])
            with self.assertRaisesRegex(SystemExit, 'game.cpp:1: 0x999 not on the line'):
                apply([('0x999', '0x9a0')])


if __name__ == '__main__':
    unittest.main()
