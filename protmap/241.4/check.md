# protmap check, rev 241.4

Round-trip: 119 pass, 1 fail, 120 not run (var-size, the sender's variable part (strings, loops) not read 25, no Android codec 20, the codec branches or loops 19, client layout not fully read (a field read in pieces or through a helper) 15, client layout not fully read (no field read) 11, shapes differ 9, var-size, the handler's reads past the fixed part (no reader call found) not read 5, a reader call the extractor does not classify (FUN_00866b60) 5, a reader call the extractor does not classify (FUN_006871e0) 2, a reader call the extractor does not classify (FUN_00569778) 2, a reader call the extractor does not classify (FUN_006551dc) 1, a reader call the extractor does not classify (FUN_0056eaf8, FUN_0053c300) 1, a reader call the extractor does not classify (FUN_0056edb0) 1, a reader call the extractor does not classify (FUN_00655510) 1, codec not straight-line 1, a reader call the extractor does not classify (FUN_00669a04) 1, a segment between reader calls not read 1).

## Failures (1)

- s2c 17 LOC_ANIM round-trip (sequence): field 0: codec p1Alt1, client p1

## Shapes not compared (16)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- c2s 29 CLICKWORLDMAP: client widths [1, 1, 1, 1], RSProt [4]
- s2c 12 OBJ_CUSTOMISE_SPECIFIC_V1: client widths [1, 1, 2, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 12 OBJ_CUSTOMISE_SPECIFIC_V1 round-trip not compared: codec p2 p2 p4 p2Alt2 p2Alt1 p2Alt2 p2Alt2 p4, client p2 p2 p4 p2Alt2 p1 p1 p2Alt2 p2Alt2 p4
- s2c 20 HIDELOCOPS round-trip not compared: codec , client p1
- s2c 79 IF_SETPLAYERHEAD: client widths [1, 1, 2], RSProt [4]
- s2c 79 IF_SETPLAYERHEAD round-trip not compared: codec p4Alt3, client p1 p1 p2Alt1
- s2c 99 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 99 SET_ACTIVE_WORLD_V2 round-trip not compared: codec p2 p1 p2 p1, client p2 p1
- s2c 104 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 104 LOC_ANIM_SPECIFIC round-trip not compared: codec p1Alt3 p2Alt1 p3Alt3, client p1Alt3 p2Alt1 p1 p1 p1
- s2c 108 CAM_TARGET_V4: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 108 CAM_TARGET_V4 round-trip not compared: codec p4 p1Alt2 p4 p1Alt2 p4 p1Alt2 p4 p1Alt2, client p4 p1Alt3
- s2c 111 MAP_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 2, 2, 3]
- s2c 111 MAP_ANIM_SPECIFIC round-trip not compared: codec p2Alt3 p1Alt3 p3Alt3 p2Alt3, client p2Alt3 p1Alt3 p1 p1 p1 p2Alt3
- s2c 113 HIDENPCOPS round-trip not compared: codec , client p1
- s2c 115 HIDEOBJOPS round-trip not compared: codec , client p1

## Bench against the hand-made mapping (0 differences)

