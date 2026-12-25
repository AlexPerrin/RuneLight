"""python3 tools/protmap/test_protmap.py: transforms and the C reader on small cases."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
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
        self.assertEqual(sorted((op, g) for op, _, g in cparse.senders(self.C, 'F')),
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
        got = {op: f for op, f, _ in cparse.senders(self.JOIN, 'F')}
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
        self.assertIsNone(rsprot.tokens('if (x) {\n    buffer.pjstr(message.s)\n}'))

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
        desk = [('p1', 'message.a'), ('p2', 'message.b'), ('p1', 'message.c')]
        client = [(0, 1, 'p1Alt1'), (1, 1, 'p1'), (2, 2, 'p2Alt2')]
        order, why = module.assign(desk, client)  # a and c share a width: never taken in the desktop's order
        self.assertIsNone(order)
        self.assertIn('1 bytes: a, c', why)
        self.assertEqual(module.assign(desk, client, ['c', 'a', 'b']), ([2, 0, 1], None))  # roles.tsv decides
        self.assertEqual(module.assign([('p1', 'message.a'), ('p2', 'message.b')], [(0, 2, 'p2'), (2, 1, 'p1Alt3')]),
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


if __name__ == '__main__':
    unittest.main()
