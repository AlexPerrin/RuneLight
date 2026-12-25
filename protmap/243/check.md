# protmap check, rev 243

Round-trip: 169 pass, 0 fail, 81 not run (client layout not fully read: bytes not read (read in pieces, or through a call) 12, client layout not fully read: the sender reads no byte the extractor follows 7, var-size, the handler's reads past the fixed part not read (no reader call given the buffer) 6, a segment between reader calls not read 4, shapes differ 4, var-size, the sender's writes not cut into a sequence: no store after the constructor call 3, client layout not fully read: a field whose transform the extractor does not read 3, a call given the buffer the extractor does not follow (FUN_00650658: reads the buffer in a loop (entries or the rest of the packet)) 3, a loop the extractor does not read entry by entry 2, no codec on either side (Android module or desktop) 2, the zone payload is var-size 2, a call given the buffer the extractor does not follow (FUN_005717f8: hands the buffer to 7 functions (FUN_005be788, FUN_005be788, FUN_005be788, FUN_005be788, FUN_005bf4c0, FUN_005be788, FUN_0057945c)) 2, var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p1 1:p1) 1, the client's reads (p1) are no path of the branching codec (p1 p1 p1 p1 p1 | p1 p1 p1 p1 | p1 p1 p1): the client branches too 1, var-size, the sender's writes not cut into a sequence: the senders write different sequences 1, var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p2) 1, a field whose transform the extractor does not read (2 bytes) 1, client layout not fully read: the case reads no byte the extractor follows 1, a call given the buffer the extractor does not follow (FUN_00718660: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_007172a8: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_005750a4: a fixed read the extractor does not read whole (0:p1 1:p1 2:p1 3:p1, position P8)) 1, a segment between reader calls not fully read 1, a call given the buffer the extractor does not follow (FUN_00576a48: through FUN_00713e88: reads no byte of the buffer; FUN_00576a48: through FUN_00713e88: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_005769c8: through FUN_00710be0: reads no byte of the buffer; FUN_005769c8: through FUN_00710be0: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_00577010) 1, a call given the buffer the extractor does not follow (FUN_005f2ad4: through FUN_005f5ea4: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00576b70: through FUN_00712c14: through FUN_00712d04: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_005f29b0: through FUN_005f557c: not decompiled) 1, a call given the buffer the extractor does not follow (FUN_005b5d54: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00570a7c: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00576c64: through FUN_007167dc: through FUN_007168cc: reads the buffer in a loop (entries or the rest of the packet); FUN_00576c64: through FUN_007167dc: through FUN_007168cc: reads the buffer in a loop (entries or the rest of the packet)) 1, client layout not fully read: fields that overlap (one byte read as part of two fields) 1, the client's reads (p2) are no path of the branching codec (p2 p4 | p2 p8 | p2 str): the client branches too 1, a call given the buffer the extractor does not follow (FUN_00576d58: reads the buffer in a loop (entries or the rest of the packet); FUN_00544acc: reads no byte of the buffer) 1, a call given the buffer the extractor does not follow (FUN_005f2684: reads no byte of the buffer) 1, the client's reads (str p1 p1 p4 p1) are no path of the branching codec (str pVarInt2 pVarInt2s p4 | str pVarInt2 str p4 | str str p4 | str p8 p4): the client branches too 1, a call given the buffer the extractor does not follow (FUN_00571204: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00503b94: reads no byte of the buffer) 1, a field whose transform the extractor does not read (8 bytes) 1, a call given the buffer the extractor does not follow (FUN_005b9ba8: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_0064f860: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00773708: reads the buffer in a loop (entries or the rest of the packet)) 1, a call given the buffer the extractor does not follow (FUN_00518738: reads the buffer in a loop (entries or the rest of the packet)) 1).

## Failures (0)


## Shapes not compared (10)

The client reads a field in pieces (a packed coordinate or colour byte by byte), or the codec branches, so field-by-field comparison does not apply; the size check still does.

- c2s 93 CLICKWORLDMAP: client widths [1, 1, 1, 1], RSProt [4]
- c2s 93 CLICKWORLDMAP round-trip not compared: codec p4Alt3, client p1 p1 p1 p1
- s2c 24 SET_ACTIVE_WORLD_V2: client widths [1, 2], RSProt [1, 1, 2, 2]
- s2c 56 CAM_TARGET_V3: client widths [1, 4], RSProt [1, 1, 1, 1, 4, 4, 4, 4]
- s2c 70 MAP_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2, 2], RSProt [1, 2, 2, 3]
- s2c 70 MAP_ANIM_SPECIFIC round-trip not compared: codec p2Alt2 p2Alt2 p1Alt1 p3Alt3, client p2Alt2 p2Alt2 p1Alt1 p1 p1 p1
- s2c 93 LOC_ANIM_SPECIFIC: client widths [1, 1, 1, 1, 2], RSProt [1, 2, 3]
- s2c 93 LOC_ANIM_SPECIFIC round-trip not compared: codec p3Alt2 p1Alt1 p2, client p1 p1 p1 p1 p2
- s2c 127 OBJ_CUSTOMISE_SPECIFIC: client widths [1, 1, 2, 2, 2, 2, 2, 4, 4], RSProt [2, 2, 2, 2, 2, 2, 4, 4]
- s2c 127 OBJ_CUSTOMISE_SPECIFIC round-trip not compared: codec p2Alt3 p4Alt1 p2 p2 p2Alt3 p2Alt2 p4Alt1 p2Alt2, client p2Alt3 p4Alt1 p2 p2 p2Alt3 p1 p1Alt1 p4Alt1 p2Alt2

## Bench against the hand-made mapping (0 differences)


## Not run (81): each row and its reason

- c2s 5 EVENT_MOUSE_CLICK: client layout not fully read: bytes 1, 5 of 6 not read (read in pieces, or through a call)
- c2s 6 EVENT_NATIVE_MOUSE_MOVE: a segment between reader calls not read
- c2s 9 RESUME_P_LONGDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 10 WINDOW_STATUS: client layout not fully read: bytes 2, 4 of 5 not read (read in pieces, or through a call)
- c2s 15 IF_BUTTONT: client layout not fully read: bytes 3, 9 of 16 not read (read in pieces, or through a call)
- c2s 23 RESUME_P_COUNTDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 26 SEND_PING_REPLY: client layout not fully read: the sender reads no byte the extractor follows
- c2s 27 MESSAGE_PRIVATE: var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p1 1:p1)
- c2s 30 MESSAGE_PUBLIC: the client's reads (p1) are no path of the branching codec (p1 p1 p1 p1 p1 | p1 p1 p1 p1 | p1 p1 p1): the client branches too
- c2s 32 FRIENDCHAT_JOIN_LEAVE: var-size, the sender's writes not cut into a sequence: the senders write different sequences
- c2s 33 RSEVEN_STATUS: client layout not fully read: the sender reads no byte the extractor follows
- c2s 36 AFFINEDCLANSETTINGS_SETMUTED_FROMCHANNEL: var-size, the sender's writes not cut into a sequence: the size header is not one field at the start (0:p2)
- c2s 38 EVENT_MOUSE_MOVE: a segment between reader calls not read
- c2s 46 MOVE_MINIMAPCLICK: a field whose transform the extractor does not read (2 bytes)
- c2s 57 CONNECTION_TELEMETRY: a segment between reader calls not read
- c2s 61 OPLOC4_V2: client layout not fully read: byte 1 of 8 not read (read in pieces, or through a call)
- c2s 69 EVENT_KEYBOARD: a loop the extractor does not read entry by entry
- c2s 71 MEMBERSHIP_PROMOTION_ELIGIBILITY: client layout not fully read: the sender reads no byte the extractor follows
- c2s 74 IF_CRMVIEW_OP: client layout not fully read: bytes 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21 of 22 not read (read in pieces, or through a call)
- c2s 83 IF_SCRIPT_TRIGGER: a loop the extractor does not read entry by entry
- c2s 93 CLICKWORLDMAP: codec p4Alt3, client p1 p1 p1 p1
- c2s 94 RESUME_P_OBJDIALOG: client layout not fully read: the sender reads no byte the extractor follows
- c2s 95 OPPLAYER3: client layout not fully read: the sender reads no byte the extractor follows
- c2s 97 UPDATE_PLAYER_MODEL_V2: no codec on either side (Android module or desktop)
- c2s 98 RESUME_P_STRINGDIALOG: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 100 RESUME_P_NAMEDIALOG: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- c2s 108 BUG_REPORT: var-size, the sender's writes not cut into a sequence: no store after the constructor call
- s2c 3 MIDI_JINGLE: client layout not fully read: bytes 2, 3, 4 of 5 not read (read in pieces, or through a call)
- s2c 4 PACKET_GROUP_START: client layout not fully read: the case reads no byte the extractor follows
- s2c 8 HISCORE_REPLY: a segment between reader calls not read
- s2c 16 UPDATE_STOCKMARKET_SLOT_V2: a call given the buffer the extractor does not follow (FUN_00718660: reads the buffer in a loop (entries or the rest of the packet))
- s2c 18 UPDATE_TRADINGPOST_V2: a call given the buffer the extractor does not follow (FUN_007172a8: reads the buffer in a loop (entries or the rest of the packet))
- s2c 21 IF_SETSCROLLPOS: client layout not fully read: bytes 2, 3, 4, 5 of 6 not read (read in pieces, or through a call)
- s2c 22 VARP_LONG: a call given the buffer the extractor does not follow (FUN_005750a4: a fixed read the extractor does not read whole (0:p1 1:p1 2:p1 3:p1, position P8))
- s2c 26 MESSAGE_GAME: a segment between reader calls not fully read
- s2c 29 IF_SETNPCHEAD: client layout not fully read: bytes 2, 3, 4, 5 of 6 not read (read in pieces, or through a call)
- s2c 30 CLANSETTINGS_FULL: a call given the buffer the extractor does not follow (FUN_00576a48: through FUN_00713e88: reads no byte of the buffer; FUN_00576a48: through FUN_00713e88: reads no byte of the buffer)
- s2c 31 IF_SETANGLE: client layout not fully read: bytes 4, 5, 6, 7 of 10 not read (read in pieces, or through a call)
- s2c 32 CLANCHANNEL_FULL: a call given the buffer the extractor does not follow (FUN_005769c8: through FUN_00710be0: reads no byte of the buffer; FUN_005769c8: through FUN_00710be0: reads no byte of the buffer)
- s2c 34 UPDATE_ZONE_PARTIAL_ENCLOSED_V2: a call given the buffer the extractor does not follow (FUN_00577010)
- s2c 35 REBUILD_WORLDENTITY_V2: a call given the buffer the extractor does not follow (FUN_005f2ad4: through FUN_005f5ea4: reads the buffer in a loop (entries or the rest of the packet))
- s2c 40 CLANCHANNEL_DELTA: a call given the buffer the extractor does not follow (FUN_00576b70: through FUN_00712c14: through FUN_00712d04: reads the buffer in a loop (entries or the rest of the packet))
- s2c 41 REBUILD_REGION_V2: a call given the buffer the extractor does not follow (FUN_005f29b0: through FUN_005f557c: not decompiled)
- s2c 44 LOC_MERGE: no codec on either side (Android module or desktop)
- s2c 46 CAM_TARGET_V2: client layout not fully read: bytes 1, 2 of 5 not read (read in pieces, or through a call)
- s2c 48 PLAYER_INFO_V2: a call given the buffer the extractor does not follow (FUN_005b5d54: reads the buffer in a loop (entries or the rest of the packet))
- s2c 50 LOC_ADD_CHANGE_V3: the zone payload is var-size
- s2c 51 IF_RESYNC_V2: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 54 UPDATE_FRIENDCHAT_CHANNEL_FULL_V2: a call given the buffer the extractor does not follow (FUN_00570a7c: reads the buffer in a loop (entries or the rest of the packet))
- s2c 58 ACCOUNT_FLAGS: client layout not fully read: a field whose transform the extractor does not read
- s2c 60 CLANSETTINGS_DELTA: a call given the buffer the extractor does not follow (FUN_00576c64: through FUN_007167dc: through FUN_007168cc: reads the buffer in a loop (entries or the rest of the packet); FUN_00576c64: through FUN_007167dc: through FUN_007168cc: reads the buffer in a loop (entries or the rest of the packet))
- s2c 61 IF_SETPLAYERHEAD: client layout not fully read: fields that overlap (one byte read as part of two fields)
- s2c 64 VARCLAN: the client's reads (p2) are no path of the branching codec (p2 p4 | p2 p8 | p2 str): the client branches too
- s2c 65 UPDATE_UID192: a call given the buffer the extractor does not follow (FUN_00576d58: reads the buffer in a loop (entries or the rest of the packet); FUN_00544acc: reads no byte of the buffer)
- s2c 68 REBUILD_NORMAL_V3: a call given the buffer the extractor does not follow (FUN_005f2684: reads no byte of the buffer)
- s2c 70 MAP_ANIM_SPECIFIC: codec p2Alt2 p2Alt2 p1Alt1 p3Alt3, client p2Alt2 p2Alt2 p1Alt1 p1 p1 p1
- s2c 75 RUNCLIENTSCRIPT: the client's reads (str p1 p1 p4 p1) are no path of the branching codec (str pVarInt2 pVarInt2s p4 | str pVarInt2 str p4 | str str p4 | str p8 p4): the client branches too
- s2c 79 IF_SETCOLOUR: client layout not fully read: a field whose transform the extractor does not read
- s2c 80 UPDATE_INV_FULL: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 81 UPDATE_TRADINGPOST: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 85 PLAYER_SPOTANIM_SPECIFIC_V2: client layout not fully read: a field whose transform the extractor does not read
- s2c 91 UPDATE_INV_PARTIAL: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 93 LOC_ANIM_SPECIFIC: codec p3Alt2 p1Alt1 p2, client p1 p1 p1 p1 p2
- s2c 99 LOC_ADD_CHANGE_V4: the zone payload is var-size
- s2c 101 UPDATE_FRIENDCHAT_CHANNEL_SINGLEUSER: a call given the buffer the extractor does not follow (FUN_00571204: reads the buffer in a loop (entries or the rest of the packet))
- s2c 103 UNKNOWN_STRING: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 105 UPDATE_FRIENDLIST: a call given the buffer the extractor does not follow (FUN_00503b94: reads no byte of the buffer)
- s2c 106 MESSAGE_FRIENDCHANNEL: a field whose transform the extractor does not read (8 bytes)
- s2c 114 UPDATE_STOCKMARKET_SLOT: client layout not fully read: bytes 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19 of 20 not read (read in pieces, or through a call)
- s2c 118 SET_INTERACTION_MODE: client layout not fully read: bytes 2, 3 of 4 not read (read in pieces, or through a call)
- s2c 124 UPDATE_IGNORELIST: a call given the buffer the extractor does not follow (FUN_005b9ba8: reads the buffer in a loop (entries or the rest of the packet))
- s2c 127 OBJ_CUSTOMISE_SPECIFIC: codec p2Alt3 p4Alt1 p2 p2 p2Alt3 p2Alt2 p4Alt1 p2Alt2, client p2Alt3 p4Alt1 p2 p2 p2Alt3 p1 p1Alt1 p4Alt1 p2Alt2
- s2c 128 GROUP_FULL: a call given the buffer the extractor does not follow (FUN_0064f860: reads the buffer in a loop (entries or the rest of the packet))
- s2c 129 OBJUNLOCK_UPDATE: a call given the buffer the extractor does not follow (FUN_00773708: reads the buffer in a loop (entries or the rest of the packet))
- s2c 131 NPC_INFO_LARGE_V6: a call given the buffer the extractor does not follow (FUN_005717f8: hands the buffer to 7 functions (FUN_005be788, FUN_005be788, FUN_005be788, FUN_005be788, FUN_005bf4c0, FUN_005be788, FUN_0057945c))
- s2c 138 OBJ_CUSTOMISE_SPECIFIC_V2: var-size, the handler's reads past the fixed part not read (no reader call given the buffer)
- s2c 139 GROUP_VAR: a call given the buffer the extractor does not follow (FUN_00650658: reads the buffer in a loop (entries or the rest of the packet))
- s2c 146 GROUP_VAR_INT: a call given the buffer the extractor does not follow (FUN_00650658: reads the buffer in a loop (entries or the rest of the packet))
- s2c 147 NPC_INFO_SMALL_V6: a call given the buffer the extractor does not follow (FUN_005717f8: hands the buffer to 7 functions (FUN_005be788, FUN_005be788, FUN_005be788, FUN_005be788, FUN_005bf4c0, FUN_005be788, FUN_0057945c))
- s2c 148 WORLDENTITY_INFO_V7: a call given the buffer the extractor does not follow (FUN_00518738: reads the buffer in a loop (entries or the rest of the packet))
- s2c 150 GROUP_VAR_LONG: a call given the buffer the extractor does not follow (FUN_00650658: reads the buffer in a loop (entries or the rest of the packet))
