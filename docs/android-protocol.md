# Android protocol, official build 242.4

Build 242.4, revision 242, from `~/osrs-plugins-reverse/re/242.4/osclient.so` (dispatcher 0x5489ac), protmap tables `protmap/242.4` (the RSProt android module's mapping). 250 carry-over.

## Change from 241.4

### Server->client

- 147 prots in both; 2 keep their opcode, 145 move (most common shift +4, 4 prots)
- added: LOC_ADD_CHANGE_V3 (43, size -2), SET_WEBSITE_TOKEN (145, size -2), UNKNOWN_STRING (12, size -1)
- removed: none
- resized: none

### Client->server

- 91 prots in both; 1 keep their opcode, 90 move (most common shift +71, 4 prots)
- added: OPLOC1_V3 (88, size 9), OPLOC2_V3 (72, size 9), OPLOC3_V3 (0, size 9), OPLOC4_V3 (56, size 9), OPLOC5_V3 (64, size 9), OPLOC6_V1 (5, size 2), OPLOC6_V2 (67, size 3), OPLOCT_V1 (12, size 15), OPLOCT_V2 (29, size 16)
- removed: OPLOC6 (was 38), OPLOCT (was 63)
- resized: none

## Tables: Server->client

| Opcode | Prot | Size | Identified | Client layout |
|---|---|---|---|---|
| 0 | MESSAGE_CLANCHANNEL_SYSTEM | -1 | carry-over | 0:p1 1:p2 3:p3 |
| 1 | IF_SETPLAYERMODEL_BASECOLOUR | 6 | carry-over | 0:p1Alt1 1:p4Alt3 5:p1Alt2 |
| 2 | IF_OPENTOP | 2 | carry-over | 0:p2 |
| 3 | MESSAGE_PRIVATE_ECHO | -2 | carry-over | - |
| 4 | VARP_RESET | 0 | carry-over | - |
| 5 | IF_SETPLAYERMODEL_SELF | 5 | carry-over | 0:p4Alt2 4:p1 |
| 6 | CAM_TARGET_V4 | 5 | carry-over | 0:p1Alt1 1:p4Alt1 |
| 7 | UPDATE_ZONE_PARTIAL_ENCLOSED | -2 | carry-over | 0:p1Alt2 1:p1Alt3 2:p1Alt3 3:p1 |
| 8 | IF_SETOBJECT | 10 | carry-over | 0:p4Alt1 4:p4Alt3 8:p2Alt3 |
| 9 | REBUILD_NORMAL_V2 | -2 | carry-over | - |
| 10 | UPDATE_INV_STOPTRANSMIT | 2 | carry-over | 0:p2Alt2 |
| 11 | OBJ_ENABLED_OPS_SPECIFIC | 7 | carry-over | 0:p2Alt3 2:p4 6:p1Alt1 |
| 12 | UNKNOWN_STRING | -1 | carry-over | - |
| 13 | NPC_SPOTANIM_SPECIFIC | 9 | carry-over | 0:p4Alt1 4:p2Alt1 6:p1Alt2 7:p2 |
| 14 | MESSAGE_CLANCHANNEL | -1 | carry-over | 0:p1 1:p2 3:p3 6:p1 |
| 15 | UPDATE_RUNENERGY | 2 | carry-over | 0:p2 |
| 16 | UPDATE_REBOOT_TIMER_V2 | -1 | carry-over | 0:p2Alt3 |
| 17 | CLANSETTINGS_DELTA | -2 | carry-over | 0:p1 |
| 18 | CAM_TARGET_V3 | 5 | carry-over | 0:p1 3:p2 |
| 19 | IF_SETEVENTS_V2 | 16 | carry-over | 0:p4 4:p4 8:p2 10:p4 14:p2Alt3 |
| 20 | LOC_DEL | 2 | carry-over | - |
| 21 | TRIGGER_ONDIALOGABORT | 0 | carry-over | - |
| 22 | VARP_LONG | 10 | carry-over | 0:p2Alt3 |
| 23 | PLAYER_SPOTANIM_SPECIFIC | 9 | carry-over | 0:p2Alt3 2:p2Alt3 4:p4 8:p1Alt2 |
| 24 | UPDATE_INV_PARTIAL | -2 | carry-over | 0:p4 4:p2 6:p1 7:p2 9:p1 10:p4 |
| 25 | IF_MOVESUB | 8 | carry-over | 0:p4Alt2 4:p4Alt2 |
| 26 | MESSAGE_GAME | -1 | carry-over | 0:p1 3:p1 |
| 27 | REBUILD_WORLDENTITY_V4 | -2 | carry-over | - |
| 28 | VARCLAN_ENABLE | 0 | carry-over | - |
| 29 | VARP_SMALL | 3 | carry-over | 0:p2Alt1 2:p1Alt1 |
| 30 | HINT_ARROW | 6 | carry-over | - |
| 31 | LOC_ANIM | 4 | carry-over | - |
| 32 | MIDI_JINGLE | 5 | carry-over | 0:p2 |
| 33 | IF_SETSCROLLPOS | 6 | carry-over | 0:p2 2:p4Alt3 |
| 34 | MINIMAP_TOGGLE | 1 | carry-over | 0:p1 |
| 35 | IF_CLEARINV | 4 | carry-over | 0:p4Alt3 |
| 36 | SET_ACTIVE_WORLD_V2 | 3 | carry-over | 0:p2 2:p1 |
| 37 | LOGOUT | 0 | carry-over | - |
| 38 | UPDATE_RUNWEIGHT | 2 | carry-over | 0:p2 |
| 39 | UPDATE_TRADINGPOST_V2 | -2 | carry-over | 0:p1 1:w8? |
| 40 | MESSAGE_PRIVATE | -2 | carry-over | 0:p2 2:p3 5:p1 |
| 41 | CAM_MODE | 1 | carry-over | 0:p1 |
| 42 | UPDATE_ZONE_PARTIAL_FOLLOWS | 3 | carry-over | 0:p1Alt1 1:p1 2:p1Alt2 |
| 43 | LOC_ADD_CHANGE_V3 | -2 | carry-over | - |
| 44 | ACCOUNT_FLAGS | 8 | carry-over | 0:w8? |
| 45 | CAM_ROTATETO | 7 | carry-over | 0:p2 2:p2 4:p2 6:p1 |
| 46 | VARCLAN_DISABLE | 0 | carry-over | - |
| 47 | CLANCHANNEL_DELTA | -2 | carry-over | 0:p1 |
| 48 | VARP_SYNC | 0 | carry-over | - |
| 49 | SET_PLAYER_OP | -1 | carry-over | 0:p1Alt3 1:p1Alt1 |
| 50 | UPDATE_STAT_V2 | 7 | carry-over | 0:p1Alt3 1:p1 2:p1 3:p4Alt1 |
| 51 | IF_SETTEXT | -2 | carry-over | 0:p4 |
| 52 | IF_SETPOSITION | 8 | carry-over | 0:p2 2:p2Alt3 4:w2? 6:p2Alt1 |
| 53 | OBJ_COUNT_SPECIFIC | 14 | carry-over | 0:p2 2:p4 6:p4Alt3 10:p4Alt1 |
| 54 | HISCORE_REPLY | -2 | carry-over | - |
| 55 | CLANCHANNEL_FULL | -2 | carry-over | 0:p1 |
| 56 | RUNCLIENTSCRIPT | -2 | carry-over | 0:p1 1:p1 2:p4 6:p1 |
| 57 | UPDATE_INV_FULL | -2 | carry-over | 0:p4 4:p2 6:p2 8:p2Alt1 10:p1Alt1 11:p4Alt3 |
| 58 | UPDATE_STOCKMARKET_SLOT_V1 | 20 | carry-over | 0:p1 1:p1 |
| 59 | RESET_INTERACTION_MODE | 2 | carry-over | 0:p2 |
| 60 | MAP_ANIM | 6 | carry-over | - |
| 61 | IF_SETPLAYERHEAD | 4 | carry-over | 0:p4Alt1 |
| 62 | SET_INTERACTION_MODE | 4 | carry-over | 0:p2 |
| 63 | LOC_MERGE | 14 | carry-over | - |
| 64 | PACKET_GROUP_START | 2 | carry-over | - |
| 65 | IF_RESYNC_V2 | -2 | carry-over | 0:p2 2:p2 4:p4 8:p2 10:p1 11:p4 15:p2 17:p2 19:p4 23:p4 |
| 66 | UPDATE_ZONE_FULL_FOLLOWS | 3 | carry-over | 0:p1Alt2 1:p1Alt2 2:p1Alt3 |
| 67 | OP_67 | -2 | dead | - |
| 68 | IF_SETHIDE | 5 | carry-over | 0:p4 4:p1Alt2 |
| 69 | OP_69 | 1 | dead | - |
| 70 | MIDI_SONG_V2 | 10 | carry-over | 0:p2 2:p2 4:p2Alt1 6:p2Alt3 8:p2Alt3 |
| 71 | IF_SETANGLE | 10 | carry-over | 0:p2Alt3 2:p2Alt2 4:p2Alt3 6:p4 |
| 72 | OBJ_ADD_SPECIFIC | 17 | carry-over | 0:p1Alt1 1:p4Alt3 5:p1Alt2 6:p2Alt3 8:p2Alt3 10:p2Alt3 12:p4 16:p1Alt1 |
| 73 | LOC_ADD_CHANGE_V2 | -2 | carry-over | - |
| 74 | IF_SETNPCHEAD | 6 | carry-over | 0:p4Alt2 4:p2Alt1 |
| 75 | IF_SETROTATESPEED | 8 | carry-over | 0:p2Alt2 2:p4 6:w2? |
| 76 | IF_SETPLAYERMODEL_BODYTYPE | 5 | carry-over | 0:p4Alt3 4:p1Alt1 |
| 77 | HIDENPCOPS | 1 | carry-over | 0:p1 |
| 78 | SYNTH_SOUND | 5 | carry-over | 0:p2 2:p1 3:p2 |
| 79 | SOUND_AREA | 7 | carry-over | - |
| 80 | IF_SETNPCHEAD_ACTIVE | 6 | carry-over | 0:p2Alt2 |
| 81 | URL_OPEN | -2 | carry-over | - |
| 82 | CAM_ROTATEBY | 7 | carry-over | 0:p2 2:p2 4:p2 6:p1 |
| 83 | IF_SETCOLOUR | 6 | carry-over | 0:p4Alt3 4:w2? |
| 84 | PLAYER_INFO | -2 | carry-over | - |
| 85 | RESET_ANIMS | 0 | carry-over | - |
| 86 | LOGOUT_TRANSFER | -1 | carry-over | 0:p2 2:p4 |
| 87 | UPDATE_UID192 | 28 | carry-over | - |
| 88 | VARP_LARGE | 6 | carry-over | 0:p2Alt3 2:p4 |
| 89 | SITE_SETTINGS | -1 | carry-over | - |
| 90 | MIDI_SONG_STOP | 4 | carry-over | 0:p2Alt3 2:p2Alt2 |
| 91 | CAM_SMOOTHRESET | 4 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 92 | NPC_ANIM_SPECIFIC | 5 | carry-over | 0:p2 2:p2 4:p1Alt3 |
| 93 | LOC_ANIM_SPECIFIC | 6 | carry-over | 0:p2Alt2 2:p1Alt3 3:p1 4:p1 5:p1 |
| 94 | MAP_ANIM_SPECIFIC | 8 | carry-over | 0:p2Alt2 2:p1 3:p1 4:p1 5:p1 6:p2Alt1 |
| 95 | IF_CLOSESUB | 4 | carry-over | 0:p4 |
| 96 | PROJANIM_SPECIFIC_V4 | 27 | carry-over | 0:p2Alt2 2:p2Alt3 4:p1 5:p1 6:p1 7:p1 8:p2Alt2 10:p1Alt2 11:p2Alt2 13:p2Alt3 15:p3Alt3 18:p3Alt2 21:p2 23:p4Alt3 |
| 97 | IF_SETANIM | 6 | carry-over | 0:p4Alt3 4:p2Alt2 |
| 98 | UPDATE_IGNORELIST | -2 | carry-over | - |
| 99 | UPDATE_TRADINGPOST_V1 | -2 | carry-over | 0:p1 1:w8? |
| 100 | SEND_PING | 8 | carry-over | 0:p4 4:p4 |
| 101 | CLANSETTINGS_FULL | -2 | carry-over | 0:p1 |
| 102 | IF_SETPLAYERMODEL_OBJ | 8 | carry-over | 0:p4Alt3 4:p4Alt3 |
| 103 | UPDATE_FRIENDCHAT_CHANNEL_SINGLEUSER | -1 | carry-over | - |
| 104 | CHAT_FILTER_SETTINGS | 2 | carry-over | 0:p1Alt2 1:p1Alt2 |
| 105 | MESSAGE_FRIENDCHANNEL | -1 | carry-over | 0:w8? 8:p2 10:p3 13:p1 |
| 106 | VARCLAN | -1 | carry-over | - |
| 107 | HIDELOCOPS | 1 | carry-over | 0:p1 |
| 108 | FRIENDLIST_LOADED | 0 | carry-over | - |
| 109 | SET_NPC_UPDATE_ORIGIN | 2 | carry-over | 0:p1 1:p1 |
| 110 | OBJ_DEL_SPECIFIC | 10 | carry-over | 0:p4 4:p4Alt1 8:p2 |
| 111 | MIDI_SWAP | 8 | carry-over | 0:p2Alt2 2:p2 4:p2 6:p2Alt3 |
| 112 | UPDATE_FRIENDCHAT_CHANNEL_FULL_V2 | -2 | carry-over | - |
| 113 | CAM_SHAKE | 4 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 114 | HIDEOBJOPS | 1 | carry-over | 0:p1 |
| 115 | OCULUS_SYNC | 4 | carry-over | 0:p4 |
| 116 | UPDATE_STOCKMARKET_SLOT_V2 | 34 | carry-over | 0:p1 1:p1 |
| 117 | LOGOUT_WITHREASON | 1 | carry-over | 0:p1 |
| 118 | MIDI_SONG_WITHSECONDARY | 12 | carry-over | 0:p2Alt2 2:p2 4:p2Alt2 6:p2 8:p2Alt3 10:p2 |
| 119 | IF_OPENSUB | 7 | carry-over | 0:p1 1:p4Alt2 5:p2Alt1 |
| 120 | ANIM_SPECIFIC | 3 | carry-over | 0:p2Alt3 2:p1 |
| 121 | CAM_RESET | 0 | carry-over | - |
| 122 | SERVER_TICK_END | 0 | carry-over | - |
| 123 | UPDATE_FRIENDLIST | -2 | carry-over | - |
| 124 | CHAT_FILTER_SETTINGS_PRIVATECHAT | 1 | carry-over | 0:p1 |
| 125 | REBUILD_REGION_V2 | -2 | carry-over | - |
| 126 | NPC_HEADICON_SPECIFIC | 9 | carry-over | 0:p2Alt1 2:p1Alt1 3:p4Alt1 7:p2Alt2 |
| 127 | OBJ_CUSTOMISE_SPECIFIC_V1 | 20 | carry-over | 0:p2Alt2 2:p1 3:p1 4:p2Alt2 6:p4Alt2 10:p2Alt1 12:p1 13:p1 14:p4Alt1 18:p2Alt1 |
| 128 | CAM_MOVETO_ARC_V3 | 15 | carry-over | 0:p1Alt2 1:p2Alt2 3:p2 5:p2Alt3 7:p2 9:p1Alt1 10:p1 11:p2Alt3 13:p2Alt3 |
| 129 | GROUP_VAR_INT | 9 | carry-over | - |
| 130 | SET_MAP_FLAG_V2 | 4 | carry-over | 0:p4 |
| 131 | AMBIENTSOUND_STOP | 1 | carry-over | 0:p1 |
| 132 | CAM_LOOKAT_CYCLES | 10 | carry-over | 0:p2Alt1 2:p2Alt3 4:p2Alt1 6:p1 7:p1Alt1 8:p2Alt3 |
| 133 | CAM_UNLOCK | 1 | carry-over | 0:p1 |
| 134 | WORLDENTITY_INFO_V7 | -2 | carry-over | - |
| 135 | GROUP_VAR | -2 | carry-over | - |
| 136 | IF_SETMODEL_V2 | 8 | carry-over | 0:p4 4:p4Alt3 |
| 137 | OBJ_CUSTOMISE_SPECIFIC_V2 | -2 | carry-over | 0:p4Alt3 4:p1Alt1 5:p1Alt3 6:p2Alt3 8:p4 12:p2Alt2 14:p1Alt2 15:p1 16:p2 18:p1Alt2 19:p2Alt3 |
| 138 | CAM_SKYBOX | 4 | carry-over | 0:p4Alt2 |
| 139 | GROUP_FULL | -2 | carry-over | - |
| 140 | AMBIENTSOUND_START | 3 | carry-over | 0:p2 2:p1 |
| 141 | OBJUNLOCK_RESET | 0 | carry-over | - |
| 142 | GROUP_VAR_LONG | 13 | carry-over | - |
| 143 | NPC_INFO_LARGE_V6 | -2 | carry-over | - |
| 144 | CAM_MOVETO_V3 | 9 | carry-over | 0:p2Alt2 2:p1Alt2 3:p1 4:p2Alt2 6:p2Alt1 8:p1 |
| 145 | SET_WEBSITE_TOKEN | -2 | carry-over | - |
| 146 | OBJUNLOCK_UPDATE | -2 | carry-over | - |
| 147 | CAM_ROTATETO_COORDINATE_V3 | 11 | carry-over | 0:p2 2:p1 3:p2Alt2 5:p2Alt3 7:p2Alt1 9:p1 10:p1 |
| 148 | OP_148 | -2 | dead | - |
| 149 | OBJ_UNCUSTOMISE_SPECIFIC | 10 | carry-over | 0:p4Alt2 4:p2Alt2 6:p4 |
| 150 | NPC_INFO_SMALL_V6 | -2 | carry-over | - |
| 151 | CAM_LOOKAT_V3 | 9 | carry-over | 0:p1Alt3 1:p2 3:p1Alt1 4:p2Alt1 6:p2Alt1 8:p1 |
| 152 | CAM_MOVETO_CYCLES_V3 | 11 | carry-over | 0:p2Alt1 2:p1Alt1 3:p1Alt1 4:p1Alt2 5:p2Alt3 7:p2Alt1 9:p2Alt2 |

## Tables: Client->server

| Opcode | Prot | Size | Identified | Client layout |
|---|---|---|---|---|
| 0 | OPLOC3_V3 | 9 | carry-over | 0:p1Alt3 1:p2Alt2 3:p3Alt1 6:p2Alt1 8:p1Alt1 |
| 1 | OP_1 | -1 | dead | - |
| 2 | IDLE | 0 | carry-over | - |
| 3 | EVENT_MOUSE_CLICK_V1 | 6 | carry-over | 0:p2 2:p2 4:p2 |
| 4 | IF_SCRIPT_TRIGGER | -2 | carry-over | 0:p2Alt1 2:p4Alt3 6:p4Alt1 10:p2Alt2 12:p2Alt2 14:p1Alt1 15:p1 |
| 5 | OPLOC6_V1 | 2 | carry-over | 0:p2Alt2 |
| 6 | OPPLAYER5 | 3 | carry-over | 0:p2Alt2 2:p1 |
| 7 | AFFINEDCLANSETTINGS_ADDBANNED_FROMCHANNEL | -1 | carry-over | 0:p1 1:p1 2:p2 4:p1 5:p1 |
| 8 | EVENT_CAMERA_POSITION | 4 | carry-over | 0:p2Alt3 2:p2 |
| 9 | DETECT_MODIFIED_CLIENT | 4 | carry-over | 0:p4 |
| 10 | EVENT_MOUSE_MOVE | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 11 | IF_BUTTONT | 16 | carry-over | 0:p2Alt3 2:p4Alt3 6:p4Alt3 10:p2Alt3 12:p2 14:p2Alt3 |
| 12 | OPLOCT_V1 | 15 | carry-over | 0:p2 2:p1Alt2 3:p2Alt1 5:p2 7:p4Alt3 11:p2Alt3 13:p2 |
| 13 | OP_13 | 11 | dead | - |
| 14 | MEMBERSHIP_PROMOTION_ELIGIBILITY | 2 | carry-over | 0:p1 1:p1 |
| 15 | RESUME_P_COUNTDIALOG | 4 | carry-over | 0:p4 |
| 16 | OP_16 | 15 | dead | - |
| 17 | OP_17 | 11 | dead | - |
| 18 | MAP_BUILD_COMPLETE | 0 | carry-over | - |
| 19 | OPPLAYER1 | 3 | carry-over | 0:p2 2:p1Alt1 |
| 20 | OPPLAYER2 | 3 | carry-over | 0:p1Alt2 1:p2 |
| 21 | EVENT_MOUSE_SCROLL | 2 | carry-over | 0:p2 |
| 22 | SOUND_JINGLEEND | 4 | carry-over | 0:p4 |
| 23 | OPOBJ2_V2 | 8 | carry-over | 0:p2Alt1 2:p1Alt1 3:p1Alt3 4:p2 6:p2Alt2 |
| 24 | MESSAGE_PRIVATE | -2 | carry-over | 0:p2Alt1 2:p1 3:p1 |
| 25 | SEND_SNAPSHOT | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1 4:p1 |
| 26 | OP_26 | 11 | dead | - |
| 27 | OPOBJ3_V2 | 8 | carry-over | 0:p1Alt3 1:p1Alt1 2:p2Alt3 4:p2Alt3 6:p2Alt1 |
| 28 | SEND_PING_REPLY | 10 | carry-over | 0:p1Alt1 1:p4 5:p4 9:p1 |
| 29 | OPLOCT_V2 | 16 | carry-over | 0:p4Alt3 4:p2Alt1 6:p2Alt2 8:p2Alt3 10:p2Alt3 12:p3Alt3 15:p1 |
| 30 | CLOSE_MODAL | 0 | carry-over | - |
| 31 | OPWORLDENTITY1 | 3 | carry-over | 0:p1Alt2 1:p2 |
| 32 | IF_BUTTON | 4 | carry-over | 0:p4 |
| 33 | OPPLAYER4 | 3 | carry-over | 0:p2Alt3 2:p1Alt3 |
| 34 | EVENT_KEYBOARD | -2 | carry-over | 0:p2Alt1 2:p3Alt3 5:p1Alt1 |
| 35 | OPWORLDENTITY2 | 3 | carry-over | 0:p2Alt2 2:p1Alt3 |
| 36 | EXIT_FREECAM | 0 | carry-over | - |
| 37 | FRIENDCHAT_JOIN_LEAVE | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 38 | FRIENDLIST_ADD | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 39 | OPPLAYER8 | 3 | carry-over | 0:p2Alt3 2:p1Alt3 |
| 40 | FRIENDCHAT_SETRANK | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1Alt1 |
| 41 | OPNPC1_V2 | 4 | carry-over | 0:p1Alt2 1:p1Alt3 2:p2Alt1 |
| 42 | IF_SUBOP | 10 | carry-over | 0:p4 4:p2 6:p2 8:p1 9:p1 |
| 43 | OPOBJ6 | 6 | carry-over | 0:p2Alt1 2:p2Alt3 4:p2 |
| 44 | CLANCHANNEL_KICKUSER | -1 | carry-over | 0:p1 1:p1 2:p2 4:p1 5:p1 |
| 45 | RESUME_PAUSEBUTTON | 6 | carry-over | 0:p4 4:p2Alt1 |
| 46 | OPOBJT | 15 | carry-over | 0:p2 2:p1Alt1 3:p4Alt3 7:p2Alt1 9:p2Alt2 11:p2 13:p2Alt3 |
| 47 | OPNPCT | 11 | carry-over | 0:p2Alt1 2:p4Alt3 6:p1Alt2 7:p2 9:p2Alt2 |
| 48 | CLANCHANNEL_FULL_REQUEST | 1 | carry-over | 0:p1 |
| 49 | SET_CHATFILTERSETTINGS | 3 | carry-over | 0:p1 1:p1 2:p1 |
| 50 | OPOBJ4_V2 | 8 | carry-over | 0:p1 1:p2 3:p2Alt3 5:p1Alt3 6:p2 |
| 51 | FRIENDLIST_DEL | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 52 | IF_BUTTONX | 9 | carry-over | 0:p4 4:p2 6:p2 8:p1 |
| 53 | OPLOC5_V2 | 8 | carry-over | 0:p1Alt3 1:p1Alt1 2:p2Alt3 4:p2Alt2 6:p2Alt3 |
| 54 | RESUME_P_LONGDIALOG | 8 | carry-over | 0:p8 |
| 55 | RESUME_P_NAMEDIALOG | -1 | carry-over | 0:p1 |
| 56 | OPLOC4_V3 | 9 | carry-over | 0:p1 1:p1Alt1 2:p2Alt2 4:p3Alt1 7:p2Alt2 |
| 57 | OPOBJ5_V2 | 8 | carry-over | 0:p2Alt3 2:p1Alt1 3:p2Alt1 5:p1 6:p2Alt3 |
| 58 | OPLOC4_V2 | 8 | carry-over | 0:p2Alt1 2:p2Alt2 4:p2 6:p1 7:p1 |
| 59 | OP_59 | 7 | dead | - |
| 60 | FRIENDCHAT_KICK | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 61 | OPLOC2_V2 | 8 | carry-over | 0:p2 2:p1Alt3 3:p2Alt1 5:p2Alt3 7:p1Alt1 |
| 62 | OPPLAYER3 | 3 | carry-over | 0:p2 2:p1Alt3 |
| 63 | OPWORLDENTITY6 | 2 | carry-over | 0:p2Alt2 |
| 64 | OPLOC5_V3 | 9 | carry-over | 0:p3Alt1 3:p2Alt1 5:p1Alt2 6:p1Alt1 7:p2Alt2 |
| 65 | OPPLAYER6 | 3 | carry-over | 0:p1Alt2 1:p2 |
| 66 | OPOBJ1_V2 | 8 | carry-over | 0:p2Alt3 2:p2 4:p1Alt2 5:p2Alt3 7:p1 |
| 67 | OPLOC6_V2 | 3 | carry-over | 0:p3 |
| 68 | NO_TIMEOUT | 0 | carry-over | - |
| 69 | CLIENT_CHEAT | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1 |
| 70 | CLANSETTINGS_FULL_REQUEST | 1 | carry-over | 0:p1 |
| 71 | IF_CRMVIEW_OP | 22 | carry-over | 0:p4Alt2 4:p4 8:p2 10:p4 14:p4Alt1 18:p4Alt1 |
| 72 | OPLOC2_V3 | 9 | carry-over | 0:p2Alt2 2:p1Alt3 3:p3Alt2 6:p1Alt2 7:p2Alt1 |
| 73 | OPNPC2_V2 | 4 | carry-over | 0:p1Alt1 1:p1Alt2 2:p2 |
| 74 | MOVE_GAMECLICK | -1 | carry-over | 0:p1 1:p1 2:p2Alt1 4:p2Alt2 |
| 75 | CLICKWORLDMAP | 4 | carry-over | 0:p1 1:w3? |
| 76 | OPPLAYERT | 11 | carry-over | 0:p1Alt2 1:p2 3:p4Alt3 7:p2Alt2 9:p2 |
| 77 | TELEPORT | 9 | carry-over | 0:p4Alt1 4:p1Alt1 5:p2 7:p2Alt1 |
| 78 | OPWORLDENTITY4 | 3 | carry-over | 0:p1Alt2 1:p2Alt3 |
| 79 | MESSAGE_PUBLIC | -1 | carry-over | 0:p1 1:p1 |
| 80 | OPNPC5_V2 | 4 | carry-over | 0:p1 1:p2Alt3 3:p1Alt1 |
| 81 | OPNPC4_V2 | 4 | carry-over | 0:p2Alt1 2:p1Alt2 3:p1Alt1 |
| 82 | IGNORELIST_ADD | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 83 | OPPLAYER7 | 3 | carry-over | 0:p2Alt1 2:p1 |
| 84 | OP_84 | 11 | dead | - |
| 85 | HISCORE_REQUEST | -1 | carry-over | 0:p1 1:p1 2:p1 3:p1 4:p1 |
| 86 | IGNORELIST_DEL | -1 | carry-over | 0:p1 1:p1 2:p1 |
| 87 | MOVE_MINIMAPCLICK | -1 | carry-over | 0:p1 8:p2 10:p1 11:p1 12:p1 13:p1 14:p2 16:p2 18:p2 20:p1 |
| 88 | OPLOC1_V3 | 9 | carry-over | 0:p2Alt3 2:p2 4:p1Alt2 5:p3Alt1 8:p1 |
| 89 | EVENT_MOUSE_CLICK_V2 | 7 | carry-over | 0:p1 1:p2 3:p2Alt3 5:p2 |
| 90 | SET_HEADING | 1 | carry-over | 0:p1Alt3 |
| 91 | AFFINEDCLANSETTINGS_SETMUTED_FROMCHANNEL | -1 | carry-over | 0:p1 1:p1 2:p2 4:p1 5:p1 6:p1 |
| 92 | OPNPC6 | 2 | carry-over | 0:p2Alt3 |
| 93 | CONNECTION_TELEMETRY | -1 | carry-over | 0:p1 1:p2 3:p2 5:p2 7:p2 9:p2 11:p2 13:p2 |
| 94 | OP_94 | 1 | dead | - |
| 95 | RESUME_P_STRINGDIALOG | -1 | carry-over | 0:p1 |
| 96 | OPWORLDENTITY3 | 3 | carry-over | 0:p2Alt3 2:p1 |
| 97 | OPNPC3_V2 | 4 | carry-over | 0:p2Alt1 2:p1Alt2 3:p1Alt3 |
| 98 | EVENT_NATIVE_MOUSE_MOVE | -1 | carry-over | 0:p1 3:p1 |
| 99 | OPWORLDENTITY5 | 3 | carry-over | 0:p2 2:p1 |
| 100 | OPLOC3_V2 | 8 | carry-over | 0:p2 2:p1Alt1 3:p2 5:p1Alt1 6:p2Alt2 |
| 101 | UPDATE_PLAYER_MODEL_V2 | 26 | carry-over | 0:p1 1:p2 3:p2 5:p2 7:p2 9:p2 11:p2 13:p2 15:p1 16:p1 17:p1 18:p1 19:p1 |
| 102 | OP_102 | 15 | dead | - |
| 103 | OPLOC1_V2 | 8 | carry-over | 0:p1 1:p2Alt2 3:p2 5:p2Alt2 7:p1 |
| 104 | BUG_REPORT | -2 | carry-over | 0:p2 2000:p1 |
| 105 | RSEVEN_STATUS | 1 | carry-over | 0:p1 |
| 106 | WINDOW_STATUS | 5 | carry-over | 0:p1 1:p2 3:p2 |
| 107 | RESUME_P_OBJDIALOG | 2 | carry-over | 0:p2 |
| 108 | OP_108 | 16 | dead | - |
| 109 | IF_BUTTOND | 16 | carry-over | 0:p2Alt1 2:p2Alt3 4:p2Alt1 6:p4Alt2 10:p2Alt2 12:p4Alt1 |
