# Android protocol, official build 243.2

Build 243.2, revision 243, from `~/osrs-plugins-reverse/re/243.2/osclient.so` (dispatcher 0x54a4f8), protmap tables `protmap/243.2` (the RSProt android module's mapping). 250 carry-over.

## Change from 241.4

### Server->client

- 131 prots in both; 2 keep their opcode, 129 move (most common shift +1, 7 prots)
- added: CAM_TARGET_V2 (46, size 5), LOC_ADD_CHANGE_V3 (50, size -2), LOC_ADD_CHANGE_V4 (99, size -2), NPC_SPOTANIM_SPECIFIC_V2 (19, size 9), OBJ_CUSTOMISE_SPECIFIC (127, size 20), PLAYER_INFO_V2 (48, size -2), PLAYER_SPOTANIM_SPECIFIC_V2 (85, size 9), PROJANIM_SPECIFIC_V5 (37, size 27), REBUILD_NORMAL_V3 (68, size -2), REBUILD_WORLDENTITY_V2 (35, size -2), SET_WEBSITE_TOKEN (134, size -2), SOUND_AREA_V2 (119, size 7), UNKNOWN_STRING (103, size -1), UPDATE_RUNENERGY_V2 (122, size 2), UPDATE_STOCKMARKET_SLOT (114, size 20), UPDATE_TRADINGPOST (81, size -2), UPDATE_ZONE_FULL_FOLLOWS_V2 (120, size 3), UPDATE_ZONE_PARTIAL_ENCLOSED_V2 (34, size -2), UPDATE_ZONE_PARTIAL_FOLLOWS_V2 (9, size 3)
- removed: CAM_TARGET_V4 (was 108), LOC_ADD_CHANGE_V2 (was 14), NPC_SPOTANIM_SPECIFIC (was 37), OBJ_CUSTOMISE_SPECIFIC_V1 (was 12), PLAYER_INFO (was 90), PLAYER_SPOTANIM_SPECIFIC (was 98), PROJANIM_SPECIFIC_V4 (was 76), REBUILD_NORMAL_V2 (was 6), REBUILD_WORLDENTITY_V4 (was 70), SOUND_AREA (was 48), UPDATE_RUNENERGY (was 102), UPDATE_STOCKMARKET_SLOT_V1 (was 54), UPDATE_TRADINGPOST_V1 (was 58), UPDATE_ZONE_FULL_FOLLOWS (was 68), UPDATE_ZONE_PARTIAL_ENCLOSED (was 23), UPDATE_ZONE_PARTIAL_FOLLOWS (was 7)
- resized: none

### Client->server

- 84 prots in both; 3 keep their opcode, 81 move (most common shift +7, 4 prots)
- added: EVENT_MOUSE_CLICK (5, size 6), EVENT_NATIVE_MOUSE_CLICK_V2 (63, size 7), EXAMINE_LOC (13, size 2), EXAMINE_LOC_V2 (45, size 3), EXAMINE_NPC (24, size 2), EXAMINE_OBJ_V2 (66, size 6), OPLOC1_V3 (48, size 9), OPLOC2_V3 (73, size 9), OPLOC3_V3 (109, size 9), OPLOC4_V3 (42, size 9), OPLOC5_V3 (107, size 9), OPLOCT_V2 (21, size 15), OPLOCT_V3 (31, size 16), OPNPCT_V2 (55, size 11), OPOBJT_V2 (25, size 15), OPPLAYERT_V2 (43, size 11)
- removed: EVENT_MOUSE_CLICK_V1 (was 21), EVENT_MOUSE_CLICK_V2 (was 77), OPLOC6 (was 38), OPLOCT (was 63), OPNPC6 (was 49), OPNPCT (was 2), OPOBJ6 (was 6), OPOBJT (was 74), OPPLAYERT (was 5)
- resized: none

## Tables: Server->client

| Opcode | Prot | Size | Identified | Client layout |
|---|---|---|---|---|
| 0 | CHAT_FILTER_SETTINGS | 2 | carry-over | 0:p1Alt3 1:p1Alt2 |
| 1 | LOGOUT | 0 | carry-over | - |
| 2 | UPDATE_REBOOT_TIMER_V2 | -1 | carry-over | 0:p2Alt2 |
| 3 | MIDI_JINGLE | 5 | carry-over | 0:p2 |
| 4 | PACKET_GROUP_START | 2 | carry-over | - |
| 5 | TRIGGER_ONDIALOGABORT | 0 | carry-over | - |
| 6 | LOC_DEL | 2 | carry-over | - |
| 7 | NPC_ANIM_SPECIFIC | 5 | carry-over | 0:p1Alt1 1:p2Alt3 3:p2Alt2 |
| 8 | HISCORE_REPLY | -2 | carry-over | - |
| 9 | UPDATE_ZONE_PARTIAL_FOLLOWS_V2 | 3 | carry-over | 0:p1 1:p1Alt3 2:p1 |
| 10 | SET_PLAYER_OP | -1 | carry-over | 0:p1Alt1 1:p1 |
| 11 | IF_CLOSESUB | 4 | carry-over | 0:p4 |
| 12 | SYNTH_SOUND | 5 | carry-over | 0:p2 2:p1 3:p2 |
| 13 | LOGOUT_TRANSFER | -1 | carry-over | 0:p2 2:p4 |
| 14 | LOC_ANIM | 4 | carry-over | - |
| 15 | IF_SETPLAYERMODEL_OBJ | 8 | carry-over | 0:p4 4:p4Alt1 |
| 16 | UPDATE_STOCKMARKET_SLOT_V2 | 34 | carry-over | 0:p1 1:p1 |
| 17 | IF_SETTEXT | -2 | carry-over | 0:p4Alt2 |
| 18 | UPDATE_TRADINGPOST_V2 | -2 | carry-over | 0:p1 1:w8? |
| 19 | NPC_SPOTANIM_SPECIFIC_V2 | 9 | carry-over | 0:p2Alt2 2:p2Alt3 4:p1Alt3 5:p4Alt1 |
| 20 | HINT_ARROW | 6 | carry-over | - |
| 21 | IF_SETSCROLLPOS | 6 | carry-over | 0:p2Alt2 |
| 22 | VARP_LONG | 10 | carry-over | 0:p2 |
| 23 | IF_OPENSUB | 7 | carry-over | 0:p2Alt1 2:p4Alt3 6:p1 |
| 24 | SET_ACTIVE_WORLD_V2 | 3 | carry-over | 0:p2 2:p1 |
| 25 | SEND_PING | 8 | carry-over | 0:p4 4:p4 |
| 26 | MESSAGE_GAME | -1 | carry-over | 0:p1 3:p1 |
| 27 | OBJ_ENABLED_OPS_SPECIFIC | 7 | carry-over | 0:p1 1:p2Alt2 3:p4Alt2 |
| 28 | MESSAGE_CLANCHANNEL | -1 | carry-over | 0:p1 1:p2 3:p3 6:p1 |
| 29 | IF_SETNPCHEAD | 6 | carry-over | 0:p2Alt1 |
| 30 | CLANSETTINGS_FULL | -2 | carry-over | 0:p1 |
| 31 | IF_SETANGLE | 10 | carry-over | 0:p2Alt2 2:p2Alt3 8:p2Alt3 |
| 32 | CLANCHANNEL_FULL | -2 | carry-over | 0:p1 |
| 33 | FRIENDLIST_LOADED | 0 | carry-over | - |
| 34 | UPDATE_ZONE_PARTIAL_ENCLOSED_V2 | -2 | carry-over | 0:p1Alt3 1:p1Alt1 2:p1Alt1 3:p1 |
| 35 | REBUILD_WORLDENTITY_V2 | -2 | carry-over | - |
| 36 | MIDI_SONG_V2 | 10 | carry-over | 0:p2Alt1 2:p2Alt3 4:p2Alt1 6:p2Alt3 8:p2Alt1 |
| 37 | PROJANIM_SPECIFIC_V5 | 27 | carry-over | 0:p4 4:p2Alt1 6:p1 7:p2Alt2 9:p3Alt1 12:p3Alt1 15:p4Alt1 19:p2Alt2 21:p2 23:p2Alt2 25:p2Alt2 |
| 38 | VARCLAN_ENABLE | 0 | carry-over | - |
| 39 | ANIM_SPECIFIC | 3 | carry-over | 0:p1 1:p2 |
| 40 | CLANCHANNEL_DELTA | -2 | carry-over | 0:p1 |
| 41 | REBUILD_REGION_V2 | -2 | carry-over | - |
| 42 | OBJ_ADD_SPECIFIC | 17 | carry-over | 0:p1Alt2 1:p2Alt1 3:p2Alt1 5:p4Alt2 9:p1 10:p1Alt1 11:p4Alt2 15:p2Alt3 |
| 43 | IF_MOVESUB | 8 | carry-over | 0:p4Alt1 4:p4 |
| 44 | LOC_MERGE | 14 | carry-over | - |
| 45 | MESSAGE_PRIVATE_ECHO | -2 | carry-over | - |
| 46 | CAM_TARGET_V2 | 5 | carry-over | 0:p1 3:p2 |
| 47 | CAM_RESET | 0 | carry-over | - |
| 48 | PLAYER_INFO_V2 | -2 | carry-over | - |
| 49 | IF_OPENTOP | 2 | carry-over | 0:p2Alt3 |
| 50 | LOC_ADD_CHANGE_V3 | -2 | carry-over | - |
| 51 | IF_RESYNC_V2 | -2 | carry-over | 0:p2 2:p2 4:p4 8:p2 10:p1 11:p4 15:p2 17:p2 19:p4 23:p4 |
| 52 | IF_SETPOSITION | 8 | carry-over | 0:p4 4:p2Alt3 6:p2Alt2 |
| 53 | IF_SETROTATESPEED | 8 | carry-over | 0:p4Alt2 4:p2Alt1 6:p2 |
| 54 | UPDATE_FRIENDCHAT_CHANNEL_FULL_V2 | -2 | carry-over | - |
| 55 | HIDENPCOPS | 1 | carry-over | 0:p1 |
| 56 | CAM_TARGET_V3 | 5 | carry-over | 0:p1Alt1 1:p4Alt3 |
| 57 | IF_SETHIDE | 5 | carry-over | 0:p1Alt1 1:p4Alt3 |
| 58 | ACCOUNT_FLAGS | 8 | carry-over | 0:w8? |
| 59 | CAM_ROTATETO | 7 | carry-over | 0:p2 2:p2 4:p2 6:p1 |
| 60 | CLANSETTINGS_DELTA | -2 | carry-over | 0:p1 |
| 61 | IF_SETPLAYERHEAD | 4 | carry-over | 0:p2 2:p2 3:p1 |
| 62 | URL_OPEN | -2 | carry-over | - |
| 63 | IF_SETANIM | 6 | carry-over | 0:p4Alt2 4:p2Alt1 |
| 64 | VARCLAN | -1 | carry-over | - |
| 65 | UPDATE_UID192 | 28 | carry-over | - |
| 66 | CAM_SHAKE | 4 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 67 | NPC_HEADICON_SPECIFIC | 9 | carry-over | 0:p1Alt1 1:p2 3:p4Alt3 7:p2 |
| 68 | REBUILD_NORMAL_V3 | -2 | carry-over | - |
| 69 | OCULUS_SYNC | 4 | carry-over | 0:p4 |
| 70 | MAP_ANIM_SPECIFIC | 8 | carry-over | 0:p2Alt2 2:p2Alt2 4:p1Alt1 5:p1 6:p1 7:p1 |
| 71 | UPDATE_STAT_V2 | 7 | carry-over | 0:p1 1:p1 2:p1Alt1 3:p4Alt1 |
| 72 | VARP_RESET | 0 | carry-over | - |
| 73 | MINIMAP_TOGGLE | 1 | carry-over | 0:p1 |
| 74 | UPDATE_INV_STOPTRANSMIT | 2 | carry-over | 0:p2 |
| 75 | RUNCLIENTSCRIPT | -2 | carry-over | 0:p1 1:p1 2:p4 6:p1 |
| 76 | VARP_LARGE | 6 | carry-over | 0:p4Alt1 4:p2Alt2 |
| 77 | MESSAGE_PRIVATE | -2 | carry-over | 0:p2 2:p3 5:p1 |
| 78 | IF_SETOBJECT | 10 | carry-over | 0:p2Alt3 2:p4Alt2 6:p4Alt2 |
| 79 | IF_SETCOLOUR | 6 | carry-over | 0:w2? 2:p4 |
| 80 | UPDATE_INV_FULL | -2 | carry-over | 0:p4 4:p2 6:p2 8:p1 9:p4 13:p2Alt3 |
| 81 | UPDATE_TRADINGPOST | -2 | carry-over | 0:p1 1:w8? |
| 82 | VARP_SMALL | 3 | carry-over | 0:p2 2:p1 |
| 83 | MESSAGE_CLANCHANNEL_SYSTEM | -1 | carry-over | 0:p1 1:p2 3:p3 |
| 84 | HIDELOCOPS | 1 | carry-over | 0:p1 |
| 85 | PLAYER_SPOTANIM_SPECIFIC_V2 | 9 | carry-over | 0:p2Alt3 2:p1Alt2 3:w2? 5:p2Alt1 7:p2Alt1 |
| 86 | IF_SETNPCHEAD_ACTIVE | 6 | carry-over | 0:p2Alt1 2:p4Alt2 |
| 87 | IF_SETEVENTS_V2 | 16 | carry-over | 0:p2 2:p4Alt1 6:p2Alt3 8:p4Alt1 12:p4Alt3 |
| 88 | IF_SETPLAYERMODEL_SELF | 5 | carry-over | 0:p4 4:p1 |
| 89 | MIDI_SWAP | 8 | carry-over | 0:p2Alt3 2:p2Alt1 4:p2 6:p2Alt1 |
| 90 | OBJ_COUNT_SPECIFIC | 14 | carry-over | 0:p4Alt2 4:p2Alt1 6:p4Alt1 10:p4Alt3 |
| 91 | UPDATE_INV_PARTIAL | -2 | carry-over | 0:p4 4:p2 6:p1 7:p2 9:p1 10:p4 |
| 92 | RESET_ANIMS | 0 | carry-over | - |
| 93 | LOC_ANIM_SPECIFIC | 6 | carry-over | 0:p1 1:p1 2:p1 3:p1 4:p2 |
| 94 | SITE_SETTINGS | -1 | carry-over | - |
| 95 | UPDATE_RUNWEIGHT | 2 | carry-over | 0:p2 |
| 96 | SERVER_TICK_END | 0 | carry-over | - |
| 97 | VARCLAN_DISABLE | 0 | carry-over | - |
| 98 | IF_SETPLAYERMODEL_BASECOLOUR | 6 | carry-over | 0:p1Alt3 1:p4Alt1 5:p1Alt1 |
| 99 | LOC_ADD_CHANGE_V4 | -2 | carry-over | - |
| 100 | CAM_MODE | 1 | carry-over | 0:p1 |
| 101 | UPDATE_FRIENDCHAT_CHANNEL_SINGLEUSER | -1 | carry-over | - |
| 102 | VARP_SYNC | 0 | carry-over | - |
| 103 | UNKNOWN_STRING | -1 | carry-over | - |
| 104 | IF_SETPLAYERMODEL_BODYTYPE | 5 | carry-over | 0:p4 4:p1Alt3 |
| 105 | UPDATE_FRIENDLIST | -2 | carry-over | - |
| 106 | MESSAGE_FRIENDCHANNEL | -1 | carry-over | 0:w8? 8:p2 10:p3 13:p1 |
| 107 | LOGOUT_WITHREASON | 1 | carry-over | 0:p1 |
| 108 | MIDI_SONG_WITHSECONDARY | 12 | carry-over | 0:p2 2:p2Alt2 4:p2Alt3 6:p2Alt2 8:p2Alt2 10:p2Alt3 |
| 109 | MIDI_SONG_STOP | 4 | carry-over | 0:p2Alt3 2:p2 |
| 110 | CAM_SMOOTHRESET | 4 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 111 | IF_CLEARINV | 4 | carry-over | 0:p4Alt3 |
| 112 | OP_112 | 1 | dead | - |
| 113 | SET_NPC_UPDATE_ORIGIN | 2 | carry-over | 0:p1 1:p1 |
| 114 | UPDATE_STOCKMARKET_SLOT | 20 | carry-over | 0:p1 1:p1 |
| 115 | CHAT_FILTER_SETTINGS_PRIVATECHAT | 1 | carry-over | 0:p1 |
| 116 | HIDEOBJOPS | 1 | carry-over | 0:p1 |
| 117 | RESET_INTERACTION_MODE | 2 | carry-over | 0:p2 |
| 118 | SET_INTERACTION_MODE | 4 | carry-over | 0:p2 |
| 119 | SOUND_AREA_V2 | 7 | carry-over | - |
| 120 | UPDATE_ZONE_FULL_FOLLOWS_V2 | 3 | carry-over | 0:p1Alt1 1:p1Alt1 2:p1Alt1 |
| 121 | OP_121 | -2 | dead | - |
| 122 | UPDATE_RUNENERGY_V2 | 2 | carry-over | 0:p2 |
| 123 | CAM_ROTATEBY | 7 | carry-over | 0:p2 2:p2 4:p2 6:p1 |
| 124 | UPDATE_IGNORELIST | -2 | carry-over | - |
| 125 | MAP_ANIM | 6 | carry-over | - |
| 126 | OBJ_DEL_SPECIFIC | 10 | carry-over | 0:p4Alt2 4:p2 6:p4Alt2 |
| 127 | OBJ_CUSTOMISE_SPECIFIC | 20 | carry-over | 0:p2Alt3 2:p4Alt1 6:p2 8:p2 10:p2Alt3 12:p1 13:p1Alt1 14:p4Alt1 18:p2Alt2 |
| 128 | GROUP_FULL | -2 | carry-over | - |
| 129 | OBJUNLOCK_UPDATE | -2 | carry-over | - |
| 130 | CAM_MOVETO_CYCLES_V3 | 11 | carry-over | 0:p2Alt3 2:p1Alt1 3:p2 5:p2Alt2 7:p1Alt1 8:p1Alt1 9:p2Alt1 |
| 131 | NPC_INFO_LARGE_V6 | -2 | carry-over | - |
| 132 | CAM_UNLOCK | 1 | carry-over | 0:p1 |
| 133 | IF_SETMODEL_V2 | 8 | carry-over | 0:p4 4:p4 |
| 134 | SET_WEBSITE_TOKEN | -2 | carry-over | - |
| 135 | OP_135 | -2 | dead | - |
| 136 | OBJUNLOCK_RESET | 0 | carry-over | - |
| 137 | AMBIENTSOUND_START | 3 | carry-over | 0:p1 1:p2Alt3 |
| 138 | OBJ_CUSTOMISE_SPECIFIC_V2 | -2 | carry-over | 0:p2Alt2 2:p4 6:p1Alt1 7:p1Alt1 8:p2 10:p1Alt2 11:p2Alt2 13:p1 14:p1Alt3 15:p2Alt2 17:p4 |
| 139 | GROUP_VAR | -2 | carry-over | - |
| 140 | CAM_SKYBOX | 4 | carry-over | 0:p4Alt1 |
| 141 | CAM_LOOKAT_V3 | 9 | carry-over | 0:p2Alt3 2:p2Alt1 4:p1 5:p1Alt2 6:p1Alt1 7:p2Alt3 |
| 142 | AMBIENTSOUND_STOP | 1 | carry-over | 0:p1Alt1 |
| 143 | CAM_ROTATETO_COORDINATE_V3 | 11 | carry-over | 0:p2Alt1 2:p1Alt1 3:p1 4:p1 5:p2Alt2 7:p2Alt3 9:p2 |
| 144 | SET_MAP_FLAG_V2 | 4 | carry-over | 0:p4 |
| 145 | CAM_LOOKAT_CYCLES | 10 | carry-over | 0:p2Alt2 2:p1 3:p2Alt3 5:p1Alt2 6:p2Alt3 8:p2Alt2 |
| 146 | GROUP_VAR_INT | 9 | carry-over | - |
| 147 | NPC_INFO_SMALL_V6 | -2 | carry-over | - |
| 148 | WORLDENTITY_INFO_V7 | -2 | carry-over | - |
| 149 | CAM_MOVETO_ARC_V3 | 15 | carry-over | 0:p1Alt2 1:p2 3:p2Alt2 5:p2Alt2 7:p1Alt1 8:p2Alt1 10:p2Alt1 12:p1Alt1 13:p2Alt3 |
| 150 | GROUP_VAR_LONG | 13 | carry-over | - |
| 151 | OBJ_UNCUSTOMISE_SPECIFIC | 10 | carry-over | 0:p4Alt2 4:p2Alt3 6:p4Alt1 |
| 152 | CAM_MOVETO_V3 | 9 | carry-over | 0:p2Alt1 2:p2 4:p1 5:p1Alt1 6:p2Alt2 8:p1Alt1 |

## Tables: Client->server

| Opcode | Prot | Size | Identified | Client layout |
|---|---|---|---|---|
| 0 | OP_0 | 15 | dead | - |
| 1 | OPWORLDENTITY3 | 3 | carry-over | 0:p2 2:p1Alt2 |
| 2 | OPPLAYER7 | 3 | carry-over | 0:p1Alt2 1:p2Alt3 |
| 3 | OPPLAYER1 | 3 | carry-over | 0:p2 2:p1Alt1 |
| 4 | OPNPC1_V2 | 4 | carry-over | 0:p1 1:p2Alt2 3:p1Alt3 |
| 5 | EVENT_MOUSE_CLICK | 6 | carry-over | 0:p2 2:p2 4:p2 |
| 6 | EVENT_NATIVE_MOUSE_MOVE | -1 | carry-over | 0:p1 3:p1 |
| 7 | FRIENDLIST_DEL | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 8 | OPOBJ2_V2 | 8 | carry-over | 0:p1 1:p1Alt2 2:p2 4:p2 6:p2 |
| 9 | RESUME_P_LONGDIALOG | 8 | carry-over | 0:p8 |
| 10 | WINDOW_STATUS | 5 | carry-over | 0:p1 1:p2 3:p2 |
| 11 | OP_11 | 15 | dead | - |
| 12 | TELEPORT | 9 | carry-over | 0:p1Alt3 1:p2Alt1 3:p4 7:p2 |
| 13 | EXAMINE_LOC | 2 | carry-over | 0:p2 |
| 14 | OPOBJ1_V2 | 8 | carry-over | 0:p2Alt1 2:p1Alt2 3:p2 5:p1 6:p2Alt1 |
| 15 | IF_BUTTONT | 16 | carry-over | 0:p2Alt2 2:p2 4:p4 8:p2 10:p2Alt2 12:p4Alt3 |
| 16 | OPPLAYER8 | 3 | carry-over | 0:p1Alt3 1:p2 |
| 17 | CLANSETTINGS_FULL_REQUEST | 1 | carry-over | 0:p1 |
| 18 | OPWORLDENTITY2 | 3 | carry-over | 0:p2 2:p1Alt3 |
| 19 | IGNORELIST_DEL | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 20 | OPPLAYER2 | 3 | carry-over | 0:p2 2:p1Alt3 |
| 21 | OPLOCT_V2 | 15 | carry-over | 0:p2Alt2 2:p4Alt3 6:p2Alt1 8:p1Alt2 9:p2Alt1 11:p2Alt3 13:p2Alt3 |
| 22 | OPPLAYER4 | 3 | carry-over | 0:p2Alt3 2:p1Alt1 |
| 23 | RESUME_P_COUNTDIALOG | 4 | carry-over | 0:p4 |
| 24 | EXAMINE_NPC | 2 | carry-over | 0:p2Alt3 |
| 25 | OPOBJT_V2 | 15 | carry-over | 0:p2 2:p2 4:p2Alt2 6:p1Alt1 7:p2Alt2 9:p4 13:p2Alt1 |
| 26 | SEND_PING_REPLY | 10 | carry-over | 0:p4Alt1 4:p4 8:p1 9:p1 |
| 27 | MESSAGE_PRIVATE | -2 | carry-over | 0:p2Alt1 2:p1 3:p1 |
| 28 | MOVE_GAMECLICK | -1 | carry-over | 0:p1 1:p2 3:p2Alt2 5:p1Alt3 |
| 29 | OPPLAYER5 | 3 | carry-over | 0:p1 1:p2Alt1 |
| 30 | MESSAGE_PUBLIC | -1 | carry-over | 0:p1 1:p1 |
| 31 | OPLOCT_V3 | 16 | carry-over | 0:p2Alt1 2:p2Alt2 4:p1 5:p2Alt2 7:p2Alt3 9:p4Alt3 13:p3Alt2 |
| 32 | FRIENDCHAT_JOIN_LEAVE | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 33 | RSEVEN_STATUS | 1 | carry-over | 0:p1 |
| 34 | IF_BUTTON | 4 | carry-over | 0:p4 |
| 35 | OP_35 | -1 | dead | - |
| 36 | AFFINEDCLANSETTINGS_SETMUTED_FROMCHANNEL | -1 | carry-over | 0:p1 1:p1 2:p2 4:p1 5:p1 6:p1 |
| 37 | HISCORE_REQUEST | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1 4:p1 |
| 38 | EVENT_MOUSE_MOVE | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 39 | OP_39 | 11 | dead | - |
| 40 | SET_HEADING | 1 | carry-over | 0:p1 |
| 41 | DETECT_MODIFIED_CLIENT | 4 | carry-over | 0:p4 |
| 42 | OPLOC4_V3 | 9 | carry-over | 0:p3Alt3 3:p1Alt3 4:p2Alt2 6:p2Alt1 8:p1Alt2 |
| 43 | OPPLAYERT_V2 | 11 | carry-over | 0:p1Alt1 1:p2Alt2 3:p2Alt3 5:p4Alt2 9:p2 |
| 44 | MAP_BUILD_COMPLETE | 0 | carry-over | - |
| 45 | EXAMINE_LOC_V2 | 3 | carry-over | 0:p3Alt2 |
| 46 | MOVE_MINIMAPCLICK | -1 | carry-over | 0:p1 1:p2 3:p2Alt2 5:p1Alt3 6:p1 7:p1 8:p2 10:p1 11:p1 12:p1 13:p1 14:p2 16:p2 18:p2 20:p1 |
| 47 | EVENT_CAMERA_POSITION | 4 | carry-over | 0:p2 2:p2Alt2 |
| 48 | OPLOC1_V3 | 9 | carry-over | 0:p1Alt3 1:p1Alt3 2:p2Alt1 4:p2Alt2 6:p3 |
| 49 | IF_SUBOP | 10 | carry-over | 0:p4 4:p2 6:p2 8:p1 9:p1 |
| 50 | OPWORLDENTITY4 | 3 | carry-over | 0:p1Alt1 1:p2 |
| 51 | OPNPC3_V2 | 4 | carry-over | 0:p1Alt3 1:p2Alt1 3:p1Alt2 |
| 52 | EVENT_MOUSE_SCROLL | 2 | carry-over | 0:p2 |
| 53 | CLIENT_CHEAT | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 54 | OP_54 | 11 | dead | - |
| 55 | OPNPCT_V2 | 11 | carry-over | 0:p2Alt3 2:p2 4:p1 5:p2Alt1 7:p4Alt1 |
| 56 | EXIT_FREECAM | 0 | carry-over | - |
| 57 | CONNECTION_TELEMETRY | -1 | carry-over | 0:p1 1:p2 3:p2 5:p2 7:p2 9:p2 11:p2 13:p2 |
| 58 | CLANCHANNEL_KICKUSER | -1 | carry-over | 0:p1 1:p1 2:p2 4:p1 5:p1 |
| 59 | OPLOC1_V2 | 8 | carry-over | 0:p1 1:p2Alt2 3:p1Alt3 4:p2Alt1 6:p2 |
| 60 | OPLOC3_V2 | 8 | carry-over | 0:p2 2:p1Alt3 3:p1Alt2 4:p2Alt3 6:p2Alt2 |
| 61 | OPLOC4_V2 | 8 | carry-over | 0:p2 2:p2 4:p1Alt1 5:p1 6:p2Alt2 |
| 62 | AFFINEDCLANSETTINGS_ADDBANNED_FROMCHANNEL | -1 | carry-over | 0:p1 1:p1 2:p2 4:p1 5:p1 |
| 63 | EVENT_NATIVE_MOUSE_CLICK_V2 | 7 | carry-over | 0:p1Alt1 1:p2 3:p2 5:p2Alt2 |
| 64 | OPNPC2_V2 | 4 | carry-over | 0:p1Alt1 1:p2 3:p1Alt1 |
| 65 | FRIENDLIST_ADD | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 66 | EXAMINE_OBJ_V2 | 6 | carry-over | 0:p2Alt3 2:p2Alt3 4:p2Alt1 |
| 67 | OPOBJ3_V2 | 8 | carry-over | 0:p1 1:p2Alt1 3:p2Alt2 5:p2Alt1 7:p1Alt1 |
| 68 | NO_TIMEOUT | 0 | carry-over | - |
| 69 | EVENT_KEYBOARD | -2 | carry-over | 0:p2Alt1 2:p3Alt2 5:p1Alt2 |
| 70 | CLANCHANNEL_FULL_REQUEST | 1 | carry-over | 0:p1 |
| 71 | MEMBERSHIP_PROMOTION_ELIGIBILITY | 2 | carry-over | 0:p1 1:p1 |
| 72 | OPOBJ5_V2 | 8 | carry-over | 0:p1Alt2 1:p2Alt2 3:p2Alt1 5:p2Alt2 7:p1Alt1 |
| 73 | OPLOC2_V3 | 9 | carry-over | 0:p2 2:p1Alt2 3:p2Alt1 5:p3 8:p1Alt2 |
| 74 | IF_CRMVIEW_OP | 22 | carry-over | 0:p4 4:p2Alt3 6:p4Alt3 10:p4Alt2 14:p4Alt1 18:p4 |
| 75 | CLOSE_MODAL | 0 | carry-over | - |
| 76 | OP_76 | 7 | dead | - |
| 77 | RESUME_PAUSEBUTTON | 6 | carry-over | 0:p2Alt1 2:p4 |
| 78 | OPWORLDENTITY1 | 3 | carry-over | 0:p2Alt2 2:p1 |
| 79 | OP_79 | 16 | dead | - |
| 80 | SOUND_JINGLEEND | 4 | carry-over | 0:p4 |
| 81 | OPOBJ4_V2 | 8 | carry-over | 0:p2 2:p2Alt1 4:p1 5:p1Alt2 6:p2Alt1 |
| 82 | OPWORLDENTITY5 | 3 | carry-over | 0:p1 1:p2 |
| 83 | IF_SCRIPT_TRIGGER | -2 | carry-over | 0:p2Alt1 2:p4Alt2 6:p4Alt3 10:p2Alt1 12:p2Alt1 14:p1Alt1 15:p1 |
| 84 | OP_84 | 11 | dead | - |
| 85 | OP_85 | 1 | dead | - |
| 86 | IF_BUTTOND | 16 | carry-over | 0:p2Alt1 2:p2Alt2 4:p4Alt2 8:p4Alt3 12:p2Alt2 14:p2Alt2 |
| 87 | SET_CHATFILTERSETTINGS | 3 | carry-over | 0:p1 1:p1 2:p1 |
| 88 | OPLOC2_V2 | 8 | carry-over | 0:p2 2:p2Alt2 4:p1Alt1 5:p2Alt3 7:p1Alt2 |
| 89 | OPNPC4_V2 | 4 | carry-over | 0:p1 1:p2 3:p1Alt2 |
| 90 | IGNORELIST_ADD | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 91 | OPLOC5_V2 | 8 | carry-over | 0:p2Alt1 2:p1Alt2 3:p2Alt1 5:p2Alt2 7:p1Alt2 |
| 92 | OP_92 | 11 | dead | - |
| 93 | CLICKWORLDMAP | 4 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 94 | RESUME_P_OBJDIALOG | 2 | carry-over | 0:p2 |
| 95 | OPPLAYER3 | 3 | carry-over | - |
| 96 | OPPLAYER6 | 3 | carry-over | 0:p2Alt2 2:p1 |
| 97 | UPDATE_PLAYER_MODEL_V2 | 26 | carry-over | 0:p1 1:p2 3:p2 5:p2 7:p2 9:p2 11:p2 13:p2 15:p1 16:p1 17:p1 18:p1 19:p1 |
| 98 | RESUME_P_STRINGDIALOG | -1 | carry-over | 0:p1 |
| 99 | FRIENDCHAT_KICK | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 100 | RESUME_P_NAMEDIALOG | -1 | carry-over | 0:p1 |
| 101 | IDLE | 0 | carry-over | - |
| 102 | SEND_SNAPSHOT | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1 4:p1 |
| 103 | OPWORLDENTITY6 | 2 | carry-over | 0:p2Alt2 |
| 104 | FRIENDCHAT_SETRANK | -1 | carry-over | 0:p1 1:p1Alt3 2:p1 3:p1 |
| 105 | OPNPC5_V2 | 4 | carry-over | 0:p1 1:p1Alt3 2:p2 |
| 106 | IF_BUTTONX | 9 | carry-over | 0:p4 4:p2 6:p2 8:p1 |
| 107 | OPLOC5_V3 | 9 | carry-over | 0:p3Alt1 3:p2Alt1 5:p2Alt1 7:p1Alt2 8:p1Alt1 |
| 108 | BUG_REPORT | -2 | carry-over | 0:p2 2000:p1Alt1 |
| 109 | OPLOC3_V3 | 9 | carry-over | 0:p2 2:p1 3:p2Alt2 5:p1 6:p3Alt3 |
