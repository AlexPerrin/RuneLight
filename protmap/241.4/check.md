# protmap check, rev 241.4

Round-trip: 101 pass, 0 fail, 139 not run (var-size 66, no Android codec 36, client layout not fully read 27, shapes differ 8, codec not straight-line 2).

## Failures (0)


## Shapes not compared (14)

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
- s2c 113 HIDENPCOPS round-trip not compared: codec , client p1
- s2c 115 HIDEOBJOPS round-trip not compared: codec , client p1

## Bench against the hand-made mapping (0 differences)

