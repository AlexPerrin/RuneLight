# protmap check, rev 242.4

Round-trip: 172 pass, 1 fail, 77 not run (client layout not fully read: bytes not read (read in pieces, or through a call) 7, client layout not fully read: the sender reads no byte the extractor follows 6, var-size, the handler's reads past the fixed part not read (no reader call given the buffer) 6, a segment between reader calls not read 5, client layout not fully read: a field whose transform the extractor does not read 5, shapes differ 4, var-size, the sender's writes not cut into a sequence: no store after the constructor call 3, a call given the buffer the extractor does not follow (FUN_006479c4: reads the buffer in a loop (entries or the rest of the packet)) 3, a loop the extractor does not read entry by entry 2, a segment between reader calls not fully read 2, the zone payload is var-size 2, a call given the buffer the extractor does not follow (FUN_0056f6a0: reads the buffer in a loop (entries or the rest of the packet)) 2, var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p1 1:p1) 1, var-size, the sender's writes not cut into a sequence: the senders write different sequences 1, the client's reads (p1) are no path of the branching codec (p1 p1 p1 p1 p1 | p1 p1 p1 p1 | p1 p1 p1): the client branches too 1, var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p2) 1, no codec on either side (Android module or desktop) 1, a call given the buffer the extractor does not follow (FUN_00574c48) 1, a call given the buffer the extractor does not follow (FUN_005ebc90: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_0057489c: through FUN_0070bf24: through FUN_0070c014: reads the buffer in a loop (entries or the rest of the packet); FUN_0057489c: through FUN_0070bf24: through FUN_0070c014: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00572cdc: a fixed read the extractor does not read whole (0:p1 1:p1 2:p1 3:p1, position P8)) 1, a call given the buffer the extractor does not follow (FUN_005ec0e0: through FUN_005ef4b0: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_0070c9f0: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_005747a8: through FUN_0070835c: through FUN_0070844c: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00574600: through FUN_00706328: reads no byte of the buffer; FUN_00574600: through FUN_00706328: reads no byte of the buffer) 1, the client's reads (str p1 p1 p4 p1) are no path of the branching codec (str pVarInt2 pVarInt2s p4 | str pVarInt2 str p4 | str str p4 | str p8 p4): the client branches too 1, a call given the buffer the extractor does not follow (FUN_0070dd4c: reads the buffer in a loop (entries or the rest of the packet)) 1, client layout not fully read: the case reads no byte the extractor follows 1, a call given the buffer the extractor does not follow (FUN_005b2bb8: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00574990: reads the buffer in a loop (entries or the rest of the packet); FUN_00542e28: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_005b69d4: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00574680: through FUN_007095d0: reads no byte of the buffer; FUN_00574680: through FUN_007095d0: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_0056f0ac: reads the buffer in a loop (entries or the rest of the packet)) 1, a field whose transform the extractor does not read (8 bytes) 1, the client's reads (p2) are no path of the branching codec (p2 p4 | p2 p8 | p2 str): the client branches too 1, a call given the buffer the extractor does not follow (FUN_0056e924: reads the buffer in a loop (entries or the rest of the packet)) 1, codec not straight-line 1, a call given the buffer the extractor does not follow (FUN_00501338: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_005ebfbc: through FUN_005eeb80: not decompiled) 1, a call given the buffer the extractor does not follow (FUN_00515e74: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00646bcc: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00767860: reads the buffer in a loop (entries or the rest of the packet)) 1).

## Failures (1)

- c2s 76 OPPLAYERT round-trip: field 3: codec p2Alt3, client p2Alt2

## Shapes not compared (10)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- s2c 6 CAM_TARGET_V4: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 36 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 93 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 93 LOC_ANIM_SPECIFIC round-trip not compared: codec p2Alt2 p1Alt3 p3Alt2, client p2Alt2 p1Alt3 p1 p1 p1
- s2c 94 MAP_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 2, 2, 3]
- s2c 94 MAP_ANIM_SPECIFIC round-trip not compared: codec p2Alt2 p3Alt1 p1 p2Alt1, client p2Alt2 p1 p1 p1 p1 p2Alt1
- s2c 96 PROJANIM_SPECIFIC_V4: client widths [1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 3, 3, 4], RSProt [1, 2, 2, 2, 2, 2, 2, 3, 3, 4, 4]
- s2c 96 PROJANIM_SPECIFIC_V4 round-trip not compared: codec p2Alt2 p2Alt3 p4Alt2 p2Alt2 p1Alt2 p2Alt2 p2Alt3 p3Alt3 p3Alt2 p2 p4Alt3, client p2Alt2 p2Alt3 p1 p1 p1 p1 p2Alt2 p1Alt2 p2Alt2 p2Alt3 p3Alt3 p3Alt2 p2 p4Alt3
- s2c 127 OBJ_CUSTOMISE_SPECIFIC_V1: client widths [1, 1, 1, 1, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 127 OBJ_CUSTOMISE_SPECIFIC_V1 round-trip not compared: codec p2Alt2 p2Alt1 p2Alt2 p4Alt2 p2Alt1 p2Alt1 p4Alt1 p2Alt1, client p2Alt2 p1 p1 p2Alt2 p4Alt2 p2Alt1 p1 p1 p4Alt1 p2Alt1

## Bench against the hand-made mapping (0 differences)


## Not run (77): each row and its reason

- c2s 3 EVENT_MOUSE_CLICK_V1: client layout not fully read: bytes 1, 5 of 6 not read (read in pieces, or through a call)
- c2s 4 IF_SCRIPT_TRIGGER: a loop the extractor does not read entry by entry
- c2s 10 EVENT_MOUSE_MOVE: a segment between reader calls not read
- c2s 14 MEMBERSHIP_PROMOTION_ELIGIBILITY: client layout not fully read: the sender reads no byte the extractor follows
- c2s 15 RESUME_P_COUNTDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 24 MESSAGE_PRIVATE: var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p1 1:p1)
- c2s 28 SEND_PING_REPLY: client layout not fully read: the sender reads no byte the extractor follows
- c2s 34 EVENT_KEYBOARD: a loop the extractor does not read entry by entry
- c2s 37 FRIENDCHAT_JOIN_LEAVE: var-size, the sender's writes not cut into a sequence: the senders write different sequences
- c2s 54 RESUME_P_LONGDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 55 RESUME_P_NAMEDIALOG: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 71 IF_CRMVIEW_OP: client layout not fully read: bytes 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21 of 22 not read (read in pieces, or through a call)
- c2s 75 CLICKWORLDMAP: client layout not fully read: a field whose transform the extractor does not read
- c2s 79 MESSAGE_PUBLIC: the client's reads (p1) are no path of the branching codec (p1 p1 p1 p1 p1 | p1 p1 p1 p1 | p1 p1 p1): the client branches too
- c2s 87 MOVE_MINIMAPCLICK: a segment between reader calls not fully read
- c2s 91 AFFINEDCLANSETTINGS_SETMUTED_FROMCHANNEL: var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p2)
- c2s 93 CONNECTION_TELEMETRY: a segment between reader calls not read
- c2s 95 RESUME_P_STRINGDIALOG: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 98 EVENT_NATIVE_MOUSE_MOVE: a segment between reader calls not read
- c2s 101 UPDATE_PLAYER_MODEL_V2: no codec on either side (Android module or desktop)
- c2s 104 BUG_REPORT: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 105 RSEVEN_STATUS: client layout not fully read: the sender reads no byte the extractor follows
- c2s 106 WINDOW_STATUS: client layout not fully read: bytes 2, 4 of 5 not read (read in pieces, or through a call)
- c2s 107 RESUME_P_OBJDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- s2c 7 UPDATE_ZONE_PARTIAL_ENCLOSED: a call given the buffer the extractor does not follow (FUN_00574c48)
- s2c 9 REBUILD_NORMAL_V2: a call given the buffer the extractor does not follow (FUN_005ebc90: reads no byte of the buffer)
- s2c 12 UNKNOWN_STRING: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 17 CLANSETTINGS_DELTA: a call given the buffer the extractor does not follow (FUN_0057489c: through FUN_0070bf24: through FUN_0070c014: reads the buffer in a loop (entries or the rest of the packet); FUN_0057489c: through FUN_0070bf24: through FUN_0070c014: reads the buffer in a loop (entries or the rest of the packet))
- s2c 18 CAM_TARGET_V3: client layout not fully read: bytes 1, 2 of 5 not read (read in pieces, or through a call)
- s2c 22 VARP_LONG: a call given the buffer the extractor does not follow (FUN_00572cdc: a fixed read the extractor does not read whole (0:p1 1:p1 2:p1 3:p1, position P8))
- s2c 24 UPDATE_INV_PARTIAL: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 26 MESSAGE_GAME: a segment between reader calls not fully read
- s2c 27 REBUILD_WORLDENTITY_V4: a call given the buffer the extractor does not follow (FUN_005ec0e0: through FUN_005ef4b0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 32 MIDI_JINGLE: client layout not fully read: bytes 2, 3, 4 of 5 not read (read in pieces, or through a call)
- s2c 39 UPDATE_TRADINGPOST_V2: a call given the buffer the extractor does not follow (FUN_0070c9f0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 43 LOC_ADD_CHANGE_V3: the zone payload is var-size
- s2c 44 ACCOUNT_FLAGS: client layout not fully read: a field whose transform the extractor does not read
- s2c 47 CLANCHANNEL_DELTA: a call given the buffer the extractor does not follow (FUN_005747a8: through FUN_0070835c: through FUN_0070844c: reads the buffer in a loop (entries or the rest of the packet))
- s2c 52 IF_SETPOSITION: client layout not fully read: a field whose transform the extractor does not read
- s2c 54 HISCORE_REPLY: a segment between reader calls not read
- s2c 55 CLANCHANNEL_FULL: a call given the buffer the extractor does not follow (FUN_00574600: through FUN_00706328: reads no byte of the buffer; FUN_00574600: through FUN_00706328: reads no byte of the buffer)
- s2c 56 RUNCLIENTSCRIPT: the client's reads (str p1 p1 p4 p1) are no path of the branching codec (str pVarInt2 pVarInt2s p4 | str pVarInt2 str p4 | str str p4 | str p8 p4): the client branches too
- s2c 57 UPDATE_INV_FULL: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 58 UPDATE_STOCKMARKET_SLOT_V1: a call given the buffer the extractor does not follow (FUN_0070dd4c: reads the buffer in a loop (entries or the rest of the packet))
- s2c 62 SET_INTERACTION_MODE: client layout not fully read: bytes 2, 3 of 4 not read (read in pieces, or through a call)
- s2c 63 LOC_MERGE: a segment between reader calls not read
- s2c 64 PACKET_GROUP_START: client layout not fully read: the case reads no byte the extractor follows
- s2c 65 IF_RESYNC_V2: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 73 LOC_ADD_CHANGE_V2: the zone payload is var-size
- s2c 75 IF_SETROTATESPEED: client layout not fully read: a field whose transform the extractor does not read
- s2c 80 IF_SETNPCHEAD_ACTIVE: client layout not fully read: bytes 2, 3, 4, 5 of 6 not read (read in pieces, or through a call)
- s2c 83 IF_SETCOLOUR: client layout not fully read: a field whose transform the extractor does not read
- s2c 84 PLAYER_INFO: a call given the buffer the extractor does not follow (FUN_005b2bb8: reads the buffer in a loop (entries or the rest of the packet))
- s2c 87 UPDATE_UID192: a call given the buffer the extractor does not follow (FUN_00574990: reads the buffer in a loop (entries or the rest of the packet); FUN_00542e28: reads no byte of the buffer)
- s2c 93 LOC_ANIM_SPECIFIC: codec p2Alt2 p1Alt3 p3Alt2, client p2Alt2 p1Alt3 p1 p1 p1
- s2c 94 MAP_ANIM_SPECIFIC: codec p2Alt2 p3Alt1 p1 p2Alt1, client p2Alt2 p1 p1 p1 p1 p2Alt1
- s2c 96 PROJANIM_SPECIFIC_V4: codec p2Alt2 p2Alt3 p4Alt2 p2Alt2 p1Alt2 p2Alt2 p2Alt3 p3Alt3 p3Alt2 p2 p4Alt3, client p2Alt2 p2Alt3 p1 p1 p1 p1 p2Alt2 p1Alt2 p2Alt2 p2Alt3 p3Alt3 p3Alt2 p2 p4Alt3
- s2c 98 UPDATE_IGNORELIST: a call given the buffer the extractor does not follow (FUN_005b69d4: reads the buffer in a loop (entries or the rest of the packet))
- s2c 99 UPDATE_TRADINGPOST_V1: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 101 CLANSETTINGS_FULL: a call given the buffer the extractor does not follow (FUN_00574680: through FUN_007095d0: reads no byte of the buffer; FUN_00574680: through FUN_007095d0: reads no byte of the buffer)
- s2c 103 UPDATE_FRIENDCHAT_CHANNEL_SINGLEUSER: a call given the buffer the extractor does not follow (FUN_0056f0ac: reads the buffer in a loop (entries or the rest of the packet))
- s2c 105 MESSAGE_FRIENDCHANNEL: a field whose transform the extractor does not read (8 bytes)
- s2c 106 VARCLAN: the client's reads (p2) are no path of the branching codec (p2 p4 | p2 p8 | p2 str): the client branches too
- s2c 112 UPDATE_FRIENDCHAT_CHANNEL_FULL_V2: a call given the buffer the extractor does not follow (FUN_0056e924: reads the buffer in a loop (entries or the rest of the packet))
- s2c 116 UPDATE_STOCKMARKET_SLOT_V2: codec not straight-line
- s2c 123 UPDATE_FRIENDLIST: a call given the buffer the extractor does not follow (FUN_00501338: reads no byte of the buffer)
- s2c 125 REBUILD_REGION_V2: a call given the buffer the extractor does not follow (FUN_005ebfbc: through FUN_005eeb80: not decompiled)
- s2c 127 OBJ_CUSTOMISE_SPECIFIC_V1: codec p2Alt2 p2Alt1 p2Alt2 p4Alt2 p2Alt1 p2Alt1 p4Alt1 p2Alt1, client p2Alt2 p1 p1 p2Alt2 p4Alt2 p2Alt1 p1 p1 p4Alt1 p2Alt1
- s2c 129 GROUP_VAR_INT: a call given the buffer the extractor does not follow (FUN_006479c4: reads the buffer in a loop (entries or the rest of the packet))
- s2c 134 WORLDENTITY_INFO_V7: a call given the buffer the extractor does not follow (FUN_00515e74: reads the buffer in a loop (entries or the rest of the packet))
- s2c 135 GROUP_VAR: a call given the buffer the extractor does not follow (FUN_006479c4: reads the buffer in a loop (entries or the rest of the packet))
- s2c 137 OBJ_CUSTOMISE_SPECIFIC_V2: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 139 GROUP_FULL: a call given the buffer the extractor does not follow (FUN_00646bcc: reads the buffer in a loop (entries or the rest of the packet))
- s2c 142 GROUP_VAR_LONG: a call given the buffer the extractor does not follow (FUN_006479c4: reads the buffer in a loop (entries or the rest of the packet))
- s2c 143 NPC_INFO_LARGE_V6: a call given the buffer the extractor does not follow (FUN_0056f6a0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 146 OBJUNLOCK_UPDATE: a call given the buffer the extractor does not follow (FUN_00767860: reads the buffer in a loop (entries or the rest of the packet))
- s2c 150 NPC_INFO_SMALL_V6: a call given the buffer the extractor does not follow (FUN_0056f6a0: reads the buffer in a loop (entries or the rest of the packet))
