"""python3 tools/protmap/test_protmap.py: transforms and the C reader on small cases."""
import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import cparse  # noqa: E402
import match  # noqa: E402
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

    def test_successor(self):
        pool = {'OPLOC1_V2': 8, 'OPLOC1_V3': 9, 'MESSAGE_PUBLIC': -1}
        self.assertEqual(match.successor('OPLOC1', 8, pool), 'OPLOC1_V2')
        self.assertEqual(match.successor('OPLOC1', 9, pool), 'OPLOC1_V3')
        self.assertEqual(match.successor('MESSAGE_PUBLIC', -1, pool), 'MESSAGE_PUBLIC')
        self.assertIsNone(match.successor('OPOBJ1', 8, pool))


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
        hand = [('game.cpp:1030', '0x2f18', 0x2f28, 'Ghidra'), ('game.cpp:1012', '0x2f30', 0x2f40, 'Ghidra'),
                ('game.cpp:9', '0x1', 0x1, 'gone')]
        rows, notes = rematch.apply_hand(self.ROWS, hand)
        self.assertEqual((rows[2][4], rows[2][5]), (0x2f28, 'hand: Ghidra'))
        self.assertEqual(rows[1][4], 0x2f40)
        self.assertIn('1 the tool contradicts: game.cpp:1012 0x2f30 hand 0x2f40, tool 0x2f30 fields', notes[0])
        self.assertIn('naming no item: game.cpp:9 0x1', notes[0])


if __name__ == '__main__':
    unittest.main()
