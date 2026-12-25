# protmap check, rev 243

Round-trip: 77 pass, 2 fail, 171 not run (var-size, no Android codec, the client layout not fully read, or shapes differ).

## Failures (2)

- c2s 51 OPNPC3_V2 round-trip: field 2: codec p1Alt2, client p1Alt1
- s2c 37 PROJANIM_SPECIFIC_V5 round-trip: field 8: codec p2, client p2Alt1

## Shapes not compared (14)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- c2s 59 OPLOC1_V2: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 1, 2, 2, 2]
- c2s 59 OPLOC1_V2 round-trip not compared: codec p1 p2Alt2 p1Alt3 p2Alt1 p2, client p1 p2Alt2 p1Alt3 p1Alt1 p1 p2
- c2s 60 OPLOC3_V2: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 1, 2, 2, 2]
- c2s 60 OPLOC3_V2 round-trip not compared: codec p2 p1Alt3 p1Alt2 p2Alt3 p2Alt2, client p2 p1Alt3 p1Alt2 p1Alt1 p1 p2Alt2
- s2c 24 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 24 SET_ACTIVE_WORLD_V2 round-trip not compared: codec p2 p1 p2 p1, client p2 p1
- s2c 56 CAM_TARGET_V3: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 56 CAM_TARGET_V3 round-trip not compared: codec p1Alt1 p4Alt3 p1Alt1 p4Alt3 p1Alt1 p4Alt3 p1Alt1 p4Alt3, client p1Alt1 p4Alt3
- s2c 61 IF_SETPLAYERHEAD: client widths [2, 2], RSProt [4]
- s2c 61 IF_SETPLAYERHEAD round-trip not compared: codec p4Alt2, client p2 p2
- s2c 93 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 93 LOC_ANIM_SPECIFIC round-trip not compared: codec p3Alt2 p1Alt1 p2, client p1 p1 p1 p1 p2
- s2c 127 OBJ_CUSTOMISE_SPECIFIC: client widths [1, 1, 2, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 127 OBJ_CUSTOMISE_SPECIFIC round-trip not compared: codec p2Alt3 p4Alt1 p2 p2 p2Alt3 p2Alt2 p4Alt1 p2Alt2, client p2Alt3 p4Alt1 p2 p2 p2Alt3 p1 p1Alt1 p4Alt1 p2Alt2

## Bench against the hand-made mapping (2 differences)

- c2s 17: protmap CLANCHANNEL_FULL_REQUEST (carry-over), reference CLANSETTINGS_FULL_REQUEST
- c2s 70: protmap CLANSETTINGS_FULL_REQUEST (carry-over), reference CLANCHANNEL_FULL_REQUEST
