# protmap check, rev 243

Round-trip: 128 pass, 0 fail, 122 not run (var-size, the sender's variable part (strings, loops) not read 25, no Android codec 24, the codec branches or loops 20, client layout not fully read (a field read in pieces or through a helper) 15, client layout not fully read (no field read) 10, shapes differ 8, a reader call the extractor does not classify (FUN_008796f0) 5, var-size, the handler's reads past the fixed part (no reader call found) not read 5, a reader call the extractor does not classify (FUN_005717f8) 2, a reader call the extractor does not classify (FUN_00650658) 2, a reader call the extractor does not classify (FUN_005750a4) 1, a reader call the extractor does not classify (FUN_00577010) 1, a reader call the extractor does not classify (FUN_005f29b0) 1, a reader call the extractor does not classify (FUN_005b5d54) 1, a reader call the extractor does not classify (FUN_00576d58, FUN_00544acc) 1, a reader call the extractor does not classify (FUN_005f2684) 1).

## Failures (0)


## Shapes not compared (14)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- c2s 93 CLICKWORLDMAP: client widths [1, 1, 1, 1], RSProt [4]
- s2c 24 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 24 SET_ACTIVE_WORLD_V2 round-trip not compared: codec p2 p1 p2 p1, client p2 p1
- s2c 55 HIDENPCOPS round-trip not compared: codec , client p1
- s2c 56 CAM_TARGET_V3: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 56 CAM_TARGET_V3 round-trip not compared: codec p1Alt1 p4Alt3 p1Alt1 p4Alt3 p1Alt1 p4Alt3 p1Alt1 p4Alt3, client p1Alt1 p4Alt3
- s2c 70 MAP_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 2, 2, 3]
- s2c 70 MAP_ANIM_SPECIFIC round-trip not compared: codec p2Alt2 p2Alt2 p1Alt1 p3Alt3, client p2Alt2 p2Alt2 p1Alt2 p1 p1 p1
- s2c 84 HIDELOCOPS round-trip not compared: codec , client p1
- s2c 93 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 93 LOC_ANIM_SPECIFIC round-trip not compared: codec p3Alt2 p1Alt1 p2, client p1 p1 p1 p1 p2
- s2c 116 HIDEOBJOPS round-trip not compared: codec , client p1
- s2c 127 OBJ_CUSTOMISE_SPECIFIC: client widths [1, 1, 2, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 127 OBJ_CUSTOMISE_SPECIFIC round-trip not compared: codec p2Alt3 p4Alt1 p2 p2 p2Alt3 p2Alt2 p4Alt1 p2Alt2, client p2Alt3 p4Alt1 p2 p2 p2Alt3 p1 p1Alt1 p4Alt1 p2Alt2

## Bench against the hand-made mapping (2 differences)

- c2s 17: protmap CLANCHANNEL_FULL_REQUEST (carry-over), reference CLANSETTINGS_FULL_REQUEST
- c2s 70: protmap CLANSETTINGS_FULL_REQUEST (carry-over), reference CLANCHANNEL_FULL_REQUEST
