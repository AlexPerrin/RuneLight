# protmap check, rev 242.4

Round-trip: 127 pass, 2 fail, 121 not run (var-size, the sender's variable part (strings, loops) not read 25, no Android codec 23, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 13, client layout not fully read (no field read) 9, shapes differ 9, var-size, the handler's reads past the fixed part (no reader call found) not read 5, a reader call the extractor does not classify (FUN_0086c2d4) 4, a reader call the extractor does not classify (FUN_006479c4) 2, a reader call the extractor does not classify (FUN_0056f6a0) 2, a reader call the extractor does not classify (FUN_00574c48) 1, a reader call the extractor does not classify (FUN_005ebc90) 1, a reader call the extractor does not classify (FUN_00572cdc) 1, a segment between reader calls not read 1, a reader call the extractor does not classify (FUN_005b2bb8) 1, a reader call the extractor does not classify (FUN_00574990, FUN_00542e28) 1, a p8 field (the round-trip compares widths 1 to 4) 1, codec not straight-line 1, a reader call the extractor does not classify (FUN_005ebfbc) 1).

## Failures (2)

- s2c 49 SET_PLAYER_OP round-trip (sequence): field 0: codec p1Alt3, client p1Alt1
- s2c 60 MAP_ANIM round-trip (sequence): field 0: codec p1, client p1Alt2

## Shapes not compared (15)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- s2c 6 CAM_TARGET_V4: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 6 CAM_TARGET_V4 round-trip not compared: codec p1Alt1 p4Alt1 p1Alt1 p4Alt1 p1Alt1 p4Alt1 p1Alt1 p4Alt1, client p1Alt1 p4Alt1
- s2c 36 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 36 SET_ACTIVE_WORLD_V2 round-trip not compared: codec p2 p1 p2 p1, client p2 p1
- s2c 77 HIDENPCOPS round-trip not compared: codec , client p1
- s2c 93 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 93 LOC_ANIM_SPECIFIC round-trip not compared: codec p2Alt2 p1Alt3 p3Alt2, client p2Alt2 p1Alt3 p1 p1 p1
- s2c 94 MAP_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 2, 2, 3]
- s2c 94 MAP_ANIM_SPECIFIC round-trip not compared: codec p2Alt2 p3Alt1 p1 p2Alt1, client p2Alt2 p1 p1 p1 p1Alt2 p2Alt1
- s2c 96 PROJANIM_SPECIFIC_V4: client widths [1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 3, 3, 4], RSProt [1, 2, 2, 2, 2, 2, 2, 3, 3, 4, 4]
- s2c 96 PROJANIM_SPECIFIC_V4 round-trip not compared: codec p2Alt2 p2Alt3 p4Alt2 p2Alt2 p1Alt2 p2Alt2 p2Alt3 p3Alt3 p3Alt2 p2 p4Alt3, client p2Alt2 p2Alt3 p1 p1 p1 p1 p2Alt2 p1Alt2 p2Alt2 p2Alt3 p3Alt3 p3Alt2 p2 p4Alt3
- s2c 107 HIDELOCOPS round-trip not compared: codec , client p1
- s2c 114 HIDEOBJOPS round-trip not compared: codec , client p1
- s2c 127 OBJ_CUSTOMISE_SPECIFIC_V1: client widths [1, 1, 1, 1, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 127 OBJ_CUSTOMISE_SPECIFIC_V1 round-trip not compared: codec p2Alt2 p2Alt1 p2Alt2 p4Alt2 p2Alt1 p2Alt1 p4Alt1 p2Alt1, client p2Alt2 p1 p1 p2Alt2 p4Alt2 p2Alt1 p1 p1 p4Alt1 p2Alt1

## Bench against the hand-made mapping (0 differences)

