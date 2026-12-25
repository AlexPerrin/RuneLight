# protmap check, rev 241.4

Round-trip: 155 pass, 4 fail, 81 not run (client layout not fully read: bytes not read (read in pieces, or through a call) 12, client layout not fully read: the sender reads no byte the extractor follows 7, a segment between reader calls not read 5, shapes differ 5, var-size, the handler's reads past the fixed part not read (no reader call given the buffer) 5, client layout not fully read: a field whose transform the extractor does not read 5, var-size, the sender's writes not cut into a sequence: no store after the constructor call 3, a call given the buffer the extractor does not follow (FUN_006871e0: reads the buffer in a loop (entries or the rest of the packet)) 3, a call given the buffer the extractor does not follow (FUN_00569778: reads the buffer in a loop (entries or the rest of the packet)) 2, var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p2) 1, a loop the extractor does not read entry by entry 1, a field whose transform the extractor does not read (2 bytes) 1, var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p1 1:p1) 1, var-size, the sender's writes not cut into a sequence: the senders write different sequences 1, the client's reads (p1) are no path of the branching codec (p1 p1 p1 p1 p1 | p1 p1 p1 p1 | p1 p1 p1): the client branches too 1, no codec on either side (Android module or desktop) 1, a call given the buffer the extractor does not follow (FUN_006551dc: reads no byte of the buffer) 1, the client's reads (str p1 p1 p4 p1) are no path of the branching codec (str pVarInt2 pVarInt2s p4 | str pVarInt2 str p4 | str str p4 | str p8 p4): the client branches too 1, a call given the buffer the extractor does not follow (FUN_0066ee54: reads the buffer in a loop (entries or the rest of the packet)) 1, the zone payload is var-size 1, a call given the buffer the extractor does not follow (FUN_0056e768: through FUN_006f8a04: reads no byte of the buffer; FUN_0056e768: through FUN_006f8a04: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_0056eaf8: reads the buffer in a loop (entries or the rest of the packet); FUN_0053c300: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_0056edb0) 1, a call given the buffer the extractor does not follow (FUN_004fbd30: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_00569184: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_006ff0cc: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_005689fc: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00655510: through FUN_006580e4: not decompiled) 1, a field whose transform the extractor does not read (8 bytes) 1, a call given the buffer the extractor does not follow (FUN_00700428: reads the buffer in a loop (entries or the rest of the packet)) 1, client layout not fully read: the case reads no byte the extractor follows 1, codec not straight-line 1, a call given the buffer the extractor does not follow (FUN_00655634: through FUN_00658a04: reads the buffer in a loop (entries or the rest of the packet)) 1, a segment between reader calls not fully read 1, a call given the buffer the extractor does not follow (FUN_0056e7e8: through FUN_006fbcac: reads no byte of the buffer; FUN_0056e7e8: through FUN_006fbcac: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_0056ea04: through FUN_006fe600: through FUN_006fe6f0: reads the buffer in a loop (entries or the rest of the packet); FUN_0056ea04: through FUN_006fe600: through FUN_006fe6f0: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_0056e910: through FUN_006faa38: through FUN_006fab28: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00669a04: reads the buffer in a loop (entries or the rest of the packet)) 1, client layout not fully read: fields that overlap (one byte read as part of two fields) 1, the client's reads (p2) are no path of the branching codec (p2 p4 | p2 p8 | p2 str): the client branches too 1, a call given the buffer the extractor does not follow (FUN_007599a0: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_006863e8: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_0050f78c: reads the buffer in a loop (entries or the rest of the packet)) 1).

## Failures (4)

- c2s 8 IF_SCRIPT_TRIGGER round-trip: (sequence) field 1: codec p2, client p2Alt1
- c2s 31 MOVE_GAMECLICK round-trip: (sequence) field 2: codec p1Alt1, client p1Alt3
- c2s 38 OPLOC6 round-trip (falls back to desktop OpLoc6Decoder): field 0: codec p2Alt3, client p2
- s2c 108 CAM_TARGET_V4 round-trip: (paths) field 1: codec p1Alt2, client p1Alt3 (the path of the codec's 1 of the client's shape)

## Shapes not compared (12)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- c2s 29 CLICKWORLDMAP: client widths [1, 1, 1, 1], RSProt [4]
- c2s 29 CLICKWORLDMAP round-trip not compared: codec p4Alt3, client p1 p1 p1 p1
- s2c 12 OBJ_CUSTOMISE_SPECIFIC_V1: client widths [1, 1, 2, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 12 OBJ_CUSTOMISE_SPECIFIC_V1 round-trip not compared: codec p2 p2 p4 p2Alt2 p2Alt1 p2Alt2 p2Alt2 p4, client p2 p2 p4 p2Alt2 p1 p1 p2Alt2 p2Alt2 p4
- s2c 79 IF_SETPLAYERHEAD: client widths [1, 1, 2], RSProt [4]
- s2c 79 IF_SETPLAYERHEAD round-trip not compared: codec p4Alt3, client p1 p1 p2Alt1
- s2c 99 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 104 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 104 LOC_ANIM_SPECIFIC round-trip not compared: codec p1Alt3 p2Alt1 p3Alt3, client p1Alt3 p2Alt1 p1 p1 p1
- s2c 108 CAM_TARGET_V4: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 111 MAP_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 2, 2, 3]
- s2c 111 MAP_ANIM_SPECIFIC round-trip not compared: codec p2Alt3 p1Alt3 p3Alt3 p2Alt3, client p2Alt3 p1Alt3 p1 p1 p1 p2Alt3

## Bench against the hand-made mapping (0 differences)


## Not run (81): each row and its reason

- c2s 4 RESUME_P_COUNTDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 10 WINDOW_STATUS: client layout not fully read: bytes 2, 4 of 5 not read (read in pieces, or through a call)
- c2s 11 OPWORLDENTITY3: client layout not fully read: the sender reads no byte the extractor follows
- c2s 13 CONNECTION_TELEMETRY: a segment between reader calls not read
- c2s 15 IF_BUTTONT: client layout not fully read: bytes 7, 8, 9 of 16 not read (read in pieces, or through a call)
- c2s 18 EVENT_MOUSE_MOVE: a segment between reader calls not read
- c2s 19 SEND_PING_REPLY: client layout not fully read: bytes 1, 2, 3, 4, 5, 6, 7, 8, 9 of 10 not read (read in pieces, or through a call)
- c2s 20 AFFINEDCLANSETTINGS_SETMUTED_FROMCHANNEL: var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p2)
- c2s 21 EVENT_MOUSE_CLICK_V1: client layout not fully read: bytes 1, 5 of 6 not read (read in pieces, or through a call)
- c2s 22 RESUME_P_STRINGDIALOG: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 25 OPPLAYER5: client layout not fully read: the sender reads no byte the extractor follows
- c2s 29 CLICKWORLDMAP: codec p4Alt3, client p1 p1 p1 p1
- c2s 32 EVENT_NATIVE_MOUSE_MOVE: a segment between reader calls not read
- c2s 36 RESUME_P_OBJDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 37 EVENT_KEYBOARD: a loop the extractor does not read entry by entry
- c2s 39 MOVE_MINIMAPCLICK: a field whose transform the extractor does not read (2 bytes)
- c2s 42 BUG_REPORT: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 50 MESSAGE_PRIVATE: var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p1 1:p1)
- c2s 61 FRIENDCHAT_JOIN_LEAVE: var-size, the sender's writes not cut into a sequence: the senders write different sequences
- c2s 64 MESSAGE_PUBLIC: the client's reads (p1) are no path of the branching codec (p1 p1 p1 p1 p1 | p1 p1 p1 p1 | p1 p1 p1): the client branches too
- c2s 74 OPOBJT: client layout not fully read: bytes 1, 4 of 15 not read (read in pieces, or through a call)
- c2s 84 IF_CRMVIEW_OP: client layout not fully read: bytes 17, 18, 19, 20, 21 of 22 not read (read in pieces, or through a call)
- c2s 86 RESUME_P_LONGDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 90 UPDATE_PLAYER_MODEL_V2: no codec on either side (Android module or desktop)
- c2s 96 RESUME_P_NAMEDIALOG: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 98 MEMBERSHIP_PROMOTION_ELIGIBILITY: client layout not fully read: the sender reads no byte the extractor follows
- c2s 100 RSEVEN_STATUS: client layout not fully read: the sender reads no byte the extractor follows
- s2c 6 REBUILD_NORMAL_V2: a call given the buffer the extractor does not follow (FUN_006551dc: reads no byte of the buffer)
- s2c 8 UPDATE_INV_PARTIAL: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 10 RUNCLIENTSCRIPT: the client's reads (str p1 p1 p4 p1) are no path of the branching codec (str pVarInt2 pVarInt2s p4 | str pVarInt2 str p4 | str str p4 | str p8 p4): the client branches too
- s2c 12 OBJ_CUSTOMISE_SPECIFIC_V1: codec p2 p2 p4 p2Alt2 p2Alt1 p2Alt2 p2Alt2 p4, client p2 p2 p4 p2Alt2 p1 p1 p2Alt2 p2Alt2 p4
- s2c 13 UPDATE_IGNORELIST: a call given the buffer the extractor does not follow (FUN_0066ee54: reads the buffer in a loop (entries or the rest of the packet))
- s2c 14 LOC_ADD_CHANGE_V2: the zone payload is var-size
- s2c 19 CLANCHANNEL_FULL: a call given the buffer the extractor does not follow (FUN_0056e768: through FUN_006f8a04: reads no byte of the buffer; FUN_0056e768: through FUN_006f8a04: reads no byte of the buffer)
- s2c 21 UPDATE_UID192: a call given the buffer the extractor does not follow (FUN_0056eaf8: reads the buffer in a loop (entries or the rest of the packet); FUN_0053c300: reads no byte of the buffer)
- s2c 23 UPDATE_ZONE_PARTIAL_ENCLOSED: a call given the buffer the extractor does not follow (FUN_0056edb0)
- s2c 25 UPDATE_FRIENDLIST: a call given the buffer the extractor does not follow (FUN_004fbd30: reads no byte of the buffer)
- s2c 29 IF_SETCOLOUR: client layout not fully read: a field whose transform the extractor does not read
- s2c 32 UPDATE_INV_FULL: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 33 UPDATE_FRIENDCHAT_CHANNEL_SINGLEUSER: a call given the buffer the extractor does not follow (FUN_00569184: reads the buffer in a loop (entries or the rest of the packet))
- s2c 37 NPC_SPOTANIM_SPECIFIC: client layout not fully read: a field whose transform the extractor does not read
- s2c 38 ACCOUNT_FLAGS: client layout not fully read: a field whose transform the extractor does not read
- s2c 39 UPDATE_TRADINGPOST_V2: a call given the buffer the extractor does not follow (FUN_006ff0cc: reads the buffer in a loop (entries or the rest of the packet))
- s2c 40 UPDATE_FRIENDCHAT_CHANNEL_FULL_V2: a call given the buffer the extractor does not follow (FUN_005689fc: reads the buffer in a loop (entries or the rest of the packet))
- s2c 41 REBUILD_REGION_V2: a call given the buffer the extractor does not follow (FUN_00655510: through FUN_006580e4: not decompiled)
- s2c 43 MESSAGE_FRIENDCHANNEL: a field whose transform the extractor does not read (8 bytes)
- s2c 45 IF_SETPOSITION: client layout not fully read: a field whose transform the extractor does not read
- s2c 54 UPDATE_STOCKMARKET_SLOT_V1: a call given the buffer the extractor does not follow (FUN_00700428: reads the buffer in a loop (entries or the rest of the packet))
- s2c 58 UPDATE_TRADINGPOST_V1: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 60 PACKET_GROUP_START: client layout not fully read: the case reads no byte the extractor follows
- s2c 66 UPDATE_STOCKMARKET_SLOT_V2: codec not straight-line
- s2c 70 REBUILD_WORLDENTITY_V4: a call given the buffer the extractor does not follow (FUN_00655634: through FUN_00658a04: reads the buffer in a loop (entries or the rest of the packet))
- s2c 76 PROJANIM_SPECIFIC_V4: client layout not fully read: a field whose transform the extractor does not read
- s2c 79 IF_SETPLAYERHEAD: codec p4Alt3, client p1 p1 p2Alt1
- s2c 80 MIDI_JINGLE: client layout not fully read: bytes 0, 1, 2 of 5 not read (read in pieces, or through a call)
- s2c 81 MESSAGE_GAME: a segment between reader calls not fully read
- s2c 82 HISCORE_REPLY: a segment between reader calls not read
- s2c 84 CLANSETTINGS_FULL: a call given the buffer the extractor does not follow (FUN_0056e7e8: through FUN_006fbcac: reads no byte of the buffer; FUN_0056e7e8: through FUN_006fbcac: reads no byte of the buffer)
- s2c 85 SET_INTERACTION_MODE: client layout not fully read: bytes 2, 3 of 4 not read (read in pieces, or through a call)
- s2c 87 CLANSETTINGS_DELTA: a call given the buffer the extractor does not follow (FUN_0056ea04: through FUN_006fe600: through FUN_006fe6f0: reads the buffer in a loop (entries or the rest of the packet); FUN_0056ea04: through FUN_006fe600: through FUN_006fe6f0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 88 CLANCHANNEL_DELTA: a call given the buffer the extractor does not follow (FUN_0056e910: through FUN_006faa38: through FUN_006fab28: reads the buffer in a loop (entries or the rest of the packet))
- s2c 89 CAM_TARGET_V3: client layout not fully read: bytes 1, 2 of 5 not read (read in pieces, or through a call)
- s2c 90 PLAYER_INFO: a call given the buffer the extractor does not follow (FUN_00669a04: reads the buffer in a loop (entries or the rest of the packet))
- s2c 100 IF_SETPLAYERMODEL_SELF: client layout not fully read: bytes 1, 2, 3, 4 of 5 not read (read in pieces, or through a call)
- s2c 103 IF_SETPLAYERMODEL_BODYTYPE: client layout not fully read: fields that overlap (one byte read as part of two fields)
- s2c 104 LOC_ANIM_SPECIFIC: codec p1Alt3 p2Alt1 p3Alt3, client p1Alt3 p2Alt1 p1 p1 p1
- s2c 105 LOC_MERGE: a segment between reader calls not read
- s2c 111 MAP_ANIM_SPECIFIC: codec p2Alt3 p1Alt3 p3Alt3 p2Alt3, client p2Alt3 p1Alt3 p1 p1 p1 p2Alt3
- s2c 119 VARCLAN: the client's reads (p2) are no path of the branching codec (p2 p4 | p2 p8 | p2 str): the client branches too
- s2c 121 IF_RESYNC_V2: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 127 IF_SETOBJECT: client layout not fully read: bytes 6, 7, 8, 9 of 10 not read (read in pieces, or through a call)
- s2c 130 IF_SETMODEL_V2: client layout not fully read: bytes 4, 5, 6, 7 of 8 not read (read in pieces, or through a call)
- s2c 132 OBJ_CUSTOMISE_SPECIFIC_V2: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 134 GROUP_VAR_INT: a call given the buffer the extractor does not follow (FUN_006871e0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 138 GROUP_VAR: a call given the buffer the extractor does not follow (FUN_006871e0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 139 OBJUNLOCK_UPDATE: a call given the buffer the extractor does not follow (FUN_007599a0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 140 GROUP_FULL: a call given the buffer the extractor does not follow (FUN_006863e8: reads the buffer in a loop (entries or the rest of the packet))
- s2c 141 GROUP_VAR_LONG: a call given the buffer the extractor does not follow (FUN_006871e0: reads the buffer in a loop (entries or the rest of the packet))
- s2c 145 NPC_INFO_LARGE_V6: a call given the buffer the extractor does not follow (FUN_00569778: reads the buffer in a loop (entries or the rest of the packet))
- s2c 146 WORLDENTITY_INFO_V7: a call given the buffer the extractor does not follow (FUN_0050f78c: reads the buffer in a loop (entries or the rest of the packet))
- s2c 150 NPC_INFO_SMALL_V6: a call given the buffer the extractor does not follow (FUN_00569778: reads the buffer in a loop (entries or the rest of the packet))
