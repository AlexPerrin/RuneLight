package net.rsprot.protocol.android.generated

import net.rsprot.buffer.JagByteBuf
import net.rsprot.compression.provider.HuffmanCodecProvider
import net.rsprot.crypto.cipher.StreamCipher
import net.rsprot.protocol.ServerProt
import net.rsprot.protocol.game.outgoing.camera.CamLookAtCycles
import net.rsprot.protocol.game.outgoing.camera.CamLookAtV3
import net.rsprot.protocol.game.outgoing.camera.CamMode
import net.rsprot.protocol.game.outgoing.camera.CamMoveToArcV3
import net.rsprot.protocol.game.outgoing.camera.CamMoveToCyclesV3
import net.rsprot.protocol.game.outgoing.camera.CamMoveToV3
import net.rsprot.protocol.game.outgoing.camera.CamReset
import net.rsprot.protocol.game.outgoing.camera.CamRotateBy
import net.rsprot.protocol.game.outgoing.camera.CamRotateTo
import net.rsprot.protocol.game.outgoing.camera.CamRotateToCoordinateV3
import net.rsprot.protocol.game.outgoing.camera.CamShake
import net.rsprot.protocol.game.outgoing.camera.CamSkybox
import net.rsprot.protocol.game.outgoing.camera.CamSmoothReset
import net.rsprot.protocol.game.outgoing.camera.CamTargetV3
import net.rsprot.protocol.game.outgoing.camera.CamUnlock
import net.rsprot.protocol.game.outgoing.camera.OculusSync
import net.rsprot.protocol.game.outgoing.clan.MessageClanChannel
import net.rsprot.protocol.game.outgoing.clan.MessageClanChannelSystem
import net.rsprot.protocol.game.outgoing.clan.VarClanDisable
import net.rsprot.protocol.game.outgoing.clan.VarClanEnable
import net.rsprot.protocol.game.outgoing.info.npcinfo.SetNpcUpdateOrigin
import net.rsprot.protocol.game.outgoing.info.worldentityinfo.WorldEntityInfo
import net.rsprot.protocol.game.outgoing.interfaces.IfClearInv
import net.rsprot.protocol.game.outgoing.interfaces.IfCloseSub
import net.rsprot.protocol.game.outgoing.interfaces.IfMoveSub
import net.rsprot.protocol.game.outgoing.interfaces.IfOpenSub
import net.rsprot.protocol.game.outgoing.interfaces.IfOpenTop
import net.rsprot.protocol.game.outgoing.interfaces.IfSetAnim
import net.rsprot.protocol.game.outgoing.interfaces.IfSetEventsV2
import net.rsprot.protocol.game.outgoing.interfaces.IfSetHide
import net.rsprot.protocol.game.outgoing.interfaces.IfSetModelV2
import net.rsprot.protocol.game.outgoing.interfaces.IfSetNpcHeadActive
import net.rsprot.protocol.game.outgoing.interfaces.IfSetObject
import net.rsprot.protocol.game.outgoing.interfaces.IfSetPlayerModelBaseColour
import net.rsprot.protocol.game.outgoing.interfaces.IfSetPlayerModelBodyType
import net.rsprot.protocol.game.outgoing.interfaces.IfSetPlayerModelObj
import net.rsprot.protocol.game.outgoing.interfaces.IfSetPlayerModelSelf
import net.rsprot.protocol.game.outgoing.interfaces.IfSetPosition
import net.rsprot.protocol.game.outgoing.interfaces.IfSetRotateSpeed
import net.rsprot.protocol.game.outgoing.interfaces.IfSetText
import net.rsprot.protocol.game.outgoing.inv.UpdateInvStopTransmit
import net.rsprot.protocol.game.outgoing.logout.Logout
import net.rsprot.protocol.game.outgoing.logout.LogoutTransfer
import net.rsprot.protocol.game.outgoing.logout.LogoutWithReason
import net.rsprot.protocol.game.outgoing.misc.client.HideLocOps
import net.rsprot.protocol.game.outgoing.misc.client.HideNpcOps
import net.rsprot.protocol.game.outgoing.misc.client.HideObjOps
import net.rsprot.protocol.game.outgoing.misc.client.MinimapToggle
import net.rsprot.protocol.game.outgoing.misc.client.ResetAnims
import net.rsprot.protocol.game.outgoing.misc.client.ResetInteractionMode
import net.rsprot.protocol.game.outgoing.misc.client.SendPing
import net.rsprot.protocol.game.outgoing.misc.client.ServerTickEnd
import net.rsprot.protocol.game.outgoing.misc.client.SetWebsiteToken
import net.rsprot.protocol.game.outgoing.misc.client.SiteSettings
import net.rsprot.protocol.game.outgoing.misc.client.UpdateRebootTimerV2
import net.rsprot.protocol.game.outgoing.misc.client.UrlOpen
import net.rsprot.protocol.game.outgoing.misc.player.ChatFilterSettings
import net.rsprot.protocol.game.outgoing.misc.player.ChatFilterSettingsPrivateChat
import net.rsprot.protocol.game.outgoing.misc.player.MessageGame
import net.rsprot.protocol.game.outgoing.misc.player.ObjUnlockReset
import net.rsprot.protocol.game.outgoing.misc.player.SetMapFlagV2
import net.rsprot.protocol.game.outgoing.misc.player.SetPlayerOp
import net.rsprot.protocol.game.outgoing.misc.player.TriggerOnDialogAbort
import net.rsprot.protocol.game.outgoing.misc.player.UpdateRunEnergyV2
import net.rsprot.protocol.game.outgoing.misc.player.UpdateRunWeight
import net.rsprot.protocol.game.outgoing.misc.player.UpdateStatV2
import net.rsprot.protocol.game.outgoing.social.FriendListLoaded
import net.rsprot.protocol.game.outgoing.social.MessagePrivate
import net.rsprot.protocol.game.outgoing.social.MessagePrivateEcho
import net.rsprot.protocol.game.outgoing.sound.AmbientSoundStart
import net.rsprot.protocol.game.outgoing.sound.AmbientSoundStop
import net.rsprot.protocol.game.outgoing.sound.MidiSongStop
import net.rsprot.protocol.game.outgoing.sound.MidiSongV2
import net.rsprot.protocol.game.outgoing.sound.MidiSongWithSecondary
import net.rsprot.protocol.game.outgoing.sound.MidiSwap
import net.rsprot.protocol.game.outgoing.sound.SynthSound
import net.rsprot.protocol.game.outgoing.specific.AnimSpecific
import net.rsprot.protocol.game.outgoing.specific.NpcAnimSpecific
import net.rsprot.protocol.game.outgoing.specific.NpcHeadIconSpecific
import net.rsprot.protocol.game.outgoing.specific.NpcSpotAnimSpecificV2
import net.rsprot.protocol.game.outgoing.specific.ObjAddSpecific
import net.rsprot.protocol.game.outgoing.specific.ObjCountSpecific
import net.rsprot.protocol.game.outgoing.specific.ObjDelSpecific
import net.rsprot.protocol.game.outgoing.specific.ObjEnabledOpsSpecific
import net.rsprot.protocol.game.outgoing.specific.ObjUncustomiseSpecific
import net.rsprot.protocol.game.outgoing.specific.ProjAnimSpecificV5
import net.rsprot.protocol.game.outgoing.varp.VarpLarge
import net.rsprot.protocol.game.outgoing.varp.VarpReset
import net.rsprot.protocol.game.outgoing.varp.VarpSmall
import net.rsprot.protocol.game.outgoing.varp.VarpSync
import net.rsprot.protocol.game.outgoing.worldentity.SetActiveWorldV2
import net.rsprot.protocol.game.outgoing.zone.header.UpdateZoneFullFollowsV2
import net.rsprot.protocol.game.outgoing.zone.header.UpdateZonePartialFollowsV2
import net.rsprot.protocol.message.codec.MessageEncoder
import net.rsprot.protocol.message.codec.NoOpMessageEncoder
import net.rsprot.protocol.metadata.Consistent
import net.rsprot.protocol.util.pCombinedId
import net.rsprot.protocol.util.pCombinedIdAlt1
import net.rsprot.protocol.util.pCombinedIdAlt2
import net.rsprot.protocol.util.pCombinedIdAlt3

// Generated by tools/protmap/module.py from protmap/243.3: the desktop codecs in the client's field order and transforms.

public class AndroidChatFilterSettingsEncoder : MessageEncoder<ChatFilterSettings> {
    override val prot: ServerProt = AndroidGameServerProt.CHAT_FILTER_SETTINGS

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ChatFilterSettings,
    ) {
        buffer.p1Alt3(message.tradeChatFilter)
        buffer.p1Alt2(message.publicChatFilter)
    }
}

public class AndroidLogoutEncoder : NoOpMessageEncoder<Logout> {
    override val prot: ServerProt = AndroidGameServerProt.LOGOUT
}

public class AndroidUpdateRebootTimerV2Encoder : MessageEncoder<UpdateRebootTimerV2> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_REBOOT_TIMER_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateRebootTimerV2,
    ) {
        when (val mes = message.messageType) {
            UpdateRebootTimerV2.ClearUpdateMessage -> {
                buffer.pjstr(CANCEL)
            }
            UpdateRebootTimerV2.IgnoreUpdateMessage -> {
                buffer.pjstr("")
            }
            is UpdateRebootTimerV2.SetUpdateMessage -> {
                buffer.pjstr(mes.message)
            }
        }
        buffer.p2Alt2(message.gameCycles)
    }

    private companion object {
        private const val CANCEL: String = "\u0018"
    }
}

public class AndroidTriggerOnDialogAbortEncoder : NoOpMessageEncoder<TriggerOnDialogAbort> {
    override val prot: ServerProt = AndroidGameServerProt.TRIGGER_ONDIALOGABORT
}

public class AndroidNpcAnimSpecificEncoder : MessageEncoder<NpcAnimSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.NPC_ANIM_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: NpcAnimSpecific,
    ) {
        buffer.p1Alt1(message.delay)
        buffer.p2Alt3(message.index)
        buffer.p2Alt2(message.id)
    }
}

public class AndroidUpdateZonePartialFollowsV2Encoder : MessageEncoder<UpdateZonePartialFollowsV2> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_ZONE_PARTIAL_FOLLOWS_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateZonePartialFollowsV2,
    ) {
        buffer.p1(message.zoneZ)
        buffer.p1Alt3(message.zoneX)
        buffer.p1(message.level)
    }
}

public class AndroidSetPlayerOpEncoder : MessageEncoder<SetPlayerOp> {
    override val prot: ServerProt = AndroidGameServerProt.SET_PLAYER_OP

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SetPlayerOp,
    ) {
        buffer.p1Alt1(if (message.priority) 1 else 0)
        buffer.pjstr(message.op ?: "null")
        buffer.p1(message.id)
    }
}

public class AndroidIfCloseSubEncoder : MessageEncoder<IfCloseSub> {
    override val prot: ServerProt = AndroidGameServerProt.IF_CLOSESUB

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfCloseSub,
    ) {
        buffer.pCombinedId(message.combinedId)
    }
}

public class AndroidSynthSoundEncoder : MessageEncoder<SynthSound> {
    override val prot: ServerProt = AndroidGameServerProt.SYNTH_SOUND

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SynthSound,
    ) {
        buffer.p2(message.id)
        buffer.p1(message.loops)
        buffer.p2(message.delay)
    }
}

public class AndroidLogoutTransferEncoder : MessageEncoder<LogoutTransfer> {
    override val prot: ServerProt = AndroidGameServerProt.LOGOUT_TRANSFER

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: LogoutTransfer,
    ) {
        buffer.pjstr(message.host)
        buffer.p2(message.id)
        buffer.p4(message.properties)
    }
}

public class AndroidIfSetPlayerModelObjEncoder : MessageEncoder<IfSetPlayerModelObj> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETPLAYERMODEL_OBJ

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetPlayerModelObj,
    ) {
        buffer.p4(message.obj)
        buffer.pCombinedIdAlt1(message.combinedId)
    }
}

public class AndroidIfSetTextEncoder : MessageEncoder<IfSetText> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETTEXT

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetText,
    ) {
        buffer.pCombinedIdAlt2(message.combinedId)
        buffer.pjstr(message.text)
    }
}

public class AndroidNpcSpotAnimSpecificV2Encoder : MessageEncoder<NpcSpotAnimSpecificV2> {
    override val prot: ServerProt = AndroidGameServerProt.NPC_SPOTANIM_SPECIFIC_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: NpcSpotAnimSpecificV2,
    ) {
        buffer.p2Alt2(message.id)
        buffer.p2Alt3(message.index)
        buffer.p1Alt3(message.slot)
        buffer.p4Alt1((message.height shl 16) or message.delay)
    }
}

public class AndroidIfOpenSubEncoder : MessageEncoder<IfOpenSub> {
    override val prot: ServerProt = AndroidGameServerProt.IF_OPENSUB

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfOpenSub,
    ) {
        buffer.p2Alt1(message.interfaceId)
        buffer.pCombinedIdAlt3(message.destinationCombinedId)
        buffer.p1(message.type)
    }
}

public class AndroidSetActiveWorldV2Encoder : MessageEncoder<SetActiveWorldV2> {
    override val prot: ServerProt = AndroidGameServerProt.SET_ACTIVE_WORLD_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SetActiveWorldV2,
    ) {
        when (val type = message.worldType) {
            is SetActiveWorldV2.RootWorldType -> {
                // The slot is ignored for root world updates
                buffer.p2(WorldEntityInfo.ROOT_WORLD)
                buffer.p1(type.activeLevel)
            }
            is SetActiveWorldV2.DynamicWorldType -> {
                buffer.p2(type.index)
                buffer.p1(type.activeLevel)
            }
        }
    }
}

public class AndroidSendPingEncoder : MessageEncoder<SendPing> {
    override val prot: ServerProt = AndroidGameServerProt.SEND_PING

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SendPing,
    ) {
        buffer.p4(message.value1)
        buffer.p4(message.value2)
    }
}

public class AndroidMessageGameEncoder : MessageEncoder<MessageGame> {
    override val prot: ServerProt = AndroidGameServerProt.MESSAGE_GAME

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MessageGame,
    ) {
        buffer.pSmart1or2(message.type)
        val name = message.name
        if (name != null) {
            buffer.p1(1)
            buffer.pjstr(name)
        } else {
            buffer.p1(0)
        }
        buffer.pjstr(message.message)
    }
}

public class AndroidObjEnabledOpsSpecificEncoder : MessageEncoder<ObjEnabledOpsSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.OBJ_ENABLED_OPS_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ObjEnabledOpsSpecific,
    ) {
        buffer.p1(message.opFlags.toInt())
        buffer.p2Alt2(message.id)
        buffer.p4Alt2(message.coordGrid.packed)
    }
}

public class AndroidMessageClanChannelEncoder(
    private val huffmanCodecProvider: HuffmanCodecProvider,
) : MessageEncoder<MessageClanChannel> {
    override val prot: ServerProt = AndroidGameServerProt.MESSAGE_CLANCHANNEL

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MessageClanChannel,
    ) {
        val huffman = huffmanCodecProvider.provide()
        buffer.p1(message.clanType)
        buffer.pjstr(message.name)
        buffer.p2(message.worldId)
        buffer.p3(message.worldMessageCounter)
        buffer.p1(message.chatCrownType)
        huffman.encode(buffer, message.message)
    }
}

public class AndroidFriendListLoadedEncoder : NoOpMessageEncoder<FriendListLoaded> {
    override val prot: ServerProt = AndroidGameServerProt.FRIENDLIST_LOADED
}

public class AndroidMidiSongV2Encoder : MessageEncoder<MidiSongV2> {
    override val prot: ServerProt = AndroidGameServerProt.MIDI_SONG_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MidiSongV2,
    ) {
        buffer.p2Alt1(message.fadeOutDelay)
        buffer.p2Alt3(message.id)
        buffer.p2Alt1(message.fadeInSpeed)
        buffer.p2Alt3(message.fadeInDelay)
        buffer.p2Alt1(message.fadeOutSpeed)
    }
}

public class AndroidProjAnimSpecificV5Encoder : MessageEncoder<ProjAnimSpecificV5> {
    override val prot: ServerProt = AndroidGameServerProt.PROJANIM_SPECIFIC_V5

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ProjAnimSpecificV5,
    ) {
        buffer.p4(message.start.packed)
        buffer.p2Alt1(message.startTime)
        buffer.p1(message.angle)
        buffer.p2Alt2(message.id)
        buffer.p3Alt1(message.targetIndex)
        buffer.p3Alt1(message.sourceIndex)
        buffer.p4Alt1(message.end.packed)
        buffer.p2Alt2(message.endTime)
        buffer.p2(message.endHeight)
        buffer.p2Alt2(message.startHeight)
        buffer.p2Alt2(message.progress)
    }
}

public class AndroidVarClanEnableEncoder : NoOpMessageEncoder<VarClanEnable> {
    override val prot: ServerProt = AndroidGameServerProt.VARCLAN_ENABLE
}

public class AndroidAnimSpecificEncoder : MessageEncoder<AnimSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.ANIM_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: AnimSpecific,
    ) {
        buffer.p1(message.delay)
        buffer.p2(message.id)
    }
}

public class AndroidObjAddSpecificEncoder : MessageEncoder<ObjAddSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.OBJ_ADD_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ObjAddSpecific,
    ) {
        buffer.p1Alt2(if (message.neverBecomesPublic) 1 else 0)
        buffer.p2Alt1(message.id)
        buffer.p2Alt1(message.timeUntilPublic)
        buffer.p4Alt2(message.coordGrid.packed)
        buffer.p1(message.ownershipType)
        buffer.p1Alt1(message.opFlags.toInt())
        buffer.p4Alt2(message.quantity)
        buffer.p2Alt3(message.timeUntilDespawn)
    }
}

public class AndroidIfMoveSubEncoder : MessageEncoder<IfMoveSub> {
    override val prot: ServerProt = AndroidGameServerProt.IF_MOVESUB

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfMoveSub,
    ) {
        buffer.pCombinedIdAlt1(message.sourceCombinedId)
        buffer.pCombinedId(message.destinationCombinedId)
    }
}

public class AndroidMessagePrivateEchoEncoder(
    private val huffmanCodecProvider: HuffmanCodecProvider,
) : MessageEncoder<MessagePrivateEcho> {
    override val prot: ServerProt = AndroidGameServerProt.MESSAGE_PRIVATE_ECHO

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MessagePrivateEcho,
    ) {
        val huffman = huffmanCodecProvider.provide()
        buffer.pjstr(message.recipient)
        huffman.encode(buffer, message.message)
    }
}

public class AndroidCamResetEncoder : NoOpMessageEncoder<CamReset> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_RESET
}

public class AndroidIfOpenTopEncoder : MessageEncoder<IfOpenTop> {
    override val prot: ServerProt = AndroidGameServerProt.IF_OPENTOP

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfOpenTop,
    ) {
        buffer.p2Alt3(message.interfaceId)
    }
}

public class AndroidIfSetPositionEncoder : MessageEncoder<IfSetPosition> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETPOSITION

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetPosition,
    ) {
        buffer.pCombinedId(message.combinedId)
        buffer.p2Alt3(message.x)
        buffer.p2Alt2(message.y)
    }
}

public class AndroidIfSetRotateSpeedEncoder : MessageEncoder<IfSetRotateSpeed> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETROTATESPEED

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetRotateSpeed,
    ) {
        buffer.pCombinedIdAlt2(message.combinedId)
        buffer.p2Alt1(message.ySpeed)
        buffer.p2(message.xSpeed)
    }
}

public class AndroidHideNpcOpsEncoder : MessageEncoder<HideNpcOps> {
    override val prot: ServerProt = AndroidGameServerProt.HIDENPCOPS

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: HideNpcOps,
    ) {
        buffer.pboolean(message.hidden)
    }
}

public class AndroidCamTargetV3Encoder : MessageEncoder<CamTargetV3> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_TARGET_V3

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamTargetV3,
    ) {
        when (val type = message.type) {
            is CamTargetV3.PlayerCamTarget -> {
                buffer.p1Alt1(0)
                buffer.p4Alt3(type.index)
            }
            is CamTargetV3.NpcCamTarget -> {
                buffer.p1Alt1(1)
                buffer.p4Alt3(type.index)
            }
            is CamTargetV3.WorldEntityTarget -> {
                buffer.p1Alt1(2)
                buffer.p4Alt3(type.index)
            }
            is CamTargetV3.CoordGridTarget -> {
                buffer.p1Alt1(3)
                buffer.p4Alt3(type.coordGrid.packed)
            }
        }
    }
}

public class AndroidIfSetHideEncoder : MessageEncoder<IfSetHide> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETHIDE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetHide,
    ) {
        buffer.p1Alt1(if (message.hidden) 1 else 0)
        buffer.pCombinedIdAlt3(message.combinedId)
    }
}

public class AndroidCamRotateToEncoder : MessageEncoder<CamRotateTo> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_ROTATETO

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamRotateTo,
    ) {
        buffer.p2(message.yaw)
        buffer.p2(message.pitch)
        buffer.p2(message.cycles)
        buffer.p1(message.easing.id)
    }
}

public class AndroidUrlOpenEncoder : MessageEncoder<UrlOpen> {
    override val prot: ServerProt = AndroidGameServerProt.URL_OPEN

    override val encryptedPayload: Boolean
        get() = true

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UrlOpen,
    ) {
        buffer.pjstr(message.url)
    }
}

public class AndroidIfSetAnimEncoder : MessageEncoder<IfSetAnim> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETANIM

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetAnim,
    ) {
        buffer.pCombinedIdAlt2(message.combinedId)
        buffer.p2Alt1(message.anim)
    }
}

public class AndroidCamShakeEncoder : MessageEncoder<CamShake> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_SHAKE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamShake,
    ) {
        buffer.p1(message.axis)
        buffer.p1(message.random)
        buffer.p1(message.amplitude)
        buffer.p1(message.rate)
    }
}

public class AndroidNpcHeadIconSpecificEncoder : MessageEncoder<NpcHeadIconSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.NPC_HEADICON_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: NpcHeadIconSpecific,
    ) {
        buffer.p1Alt1(message.headIconSlot)
        buffer.p2(message.spriteIndex)
        buffer.p4Alt3(message.spriteGroup)
        buffer.p2(message.index)
    }
}

public class AndroidOculusSyncEncoder : MessageEncoder<OculusSync> {
    override val prot: ServerProt = AndroidGameServerProt.OCULUS_SYNC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: OculusSync,
    ) {
        buffer.p4(message.value)
    }
}

public class AndroidUpdateStatV2Encoder : MessageEncoder<UpdateStatV2> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_STAT_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateStatV2,
    ) {
        buffer.p1(message.stat)
        buffer.p1(message.invisibleBoostedLevel)
        buffer.p1Alt1(message.currentLevel)
        buffer.p4Alt1(message.experience)
    }
}

public class AndroidVarpResetEncoder : NoOpMessageEncoder<VarpReset> {
    override val prot: ServerProt = AndroidGameServerProt.VARP_RESET
}

public class AndroidMinimapToggleEncoder : MessageEncoder<MinimapToggle> {
    override val prot: ServerProt = AndroidGameServerProt.MINIMAP_TOGGLE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MinimapToggle,
    ) {
        buffer.p1(message.minimapState)
    }
}

public class AndroidUpdateInvStopTransmitEncoder : MessageEncoder<UpdateInvStopTransmit> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_INV_STOPTRANSMIT

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateInvStopTransmit,
    ) {
        buffer.p2(message.inventoryId)
    }
}

public class AndroidVarpLargeEncoder : MessageEncoder<VarpLarge> {
    override val prot: ServerProt = AndroidGameServerProt.VARP_LARGE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: VarpLarge,
    ) {
        buffer.p4Alt1(message.value)
        buffer.p2Alt2(message.id)
    }
}

public class AndroidMessagePrivateEncoder(
    private val huffmanCodecProvider: HuffmanCodecProvider,
) : MessageEncoder<MessagePrivate> {
    override val prot: ServerProt = AndroidGameServerProt.MESSAGE_PRIVATE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MessagePrivate,
    ) {
        val huffmanCodec = huffmanCodecProvider.provide()
        buffer.pjstr(message.sender)
        buffer.p2(message.worldId)
        buffer.p3(message.worldMessageCounter)
        buffer.p1(message.chatCrownType)
        huffmanCodec.encode(buffer, message.message)
    }
}

public class AndroidIfSetObjectEncoder : MessageEncoder<IfSetObject> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETOBJECT

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetObject,
    ) {
        buffer.p2Alt3(message.obj)
        buffer.p4Alt2(message.count)
        buffer.pCombinedIdAlt2(message.combinedId)
    }
}

public class AndroidVarpSmallEncoder : MessageEncoder<VarpSmall> {
    override val prot: ServerProt = AndroidGameServerProt.VARP_SMALL

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: VarpSmall,
    ) {
        buffer.p2(message.id)
        buffer.p1(message.value)
    }
}

public class AndroidMessageClanChannelSystemEncoder(
    private val huffmanCodecProvider: HuffmanCodecProvider,
) : MessageEncoder<MessageClanChannelSystem> {
    override val prot: ServerProt = AndroidGameServerProt.MESSAGE_CLANCHANNEL_SYSTEM

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MessageClanChannelSystem,
    ) {
        val huffman = huffmanCodecProvider.provide()
        buffer.p1(message.clanType)
        buffer.p2(message.worldId)
        buffer.p3(message.worldMessageCounter)
        huffman.encode(buffer, message.message)
    }
}

public class AndroidHideLocOpsEncoder : MessageEncoder<HideLocOps> {
    override val prot: ServerProt = AndroidGameServerProt.HIDELOCOPS

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: HideLocOps,
    ) {
        buffer.pboolean(message.hidden)
    }
}

public class AndroidIfSetNpcHeadActiveEncoder : MessageEncoder<IfSetNpcHeadActive> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETNPCHEAD_ACTIVE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetNpcHeadActive,
    ) {
        buffer.p2Alt1(message.index)
        buffer.pCombinedIdAlt2(message.combinedId)
    }
}

public class AndroidIfSetEventsV2Encoder : MessageEncoder<IfSetEventsV2> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETEVENTS_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetEventsV2,
    ) {
        buffer.p2(message.start)
        buffer.pCombinedIdAlt1(message.combinedId)
        buffer.p2Alt3(message.end)
        buffer.p4Alt1(message.events1)
        buffer.p4Alt3(message.events2)
    }
}

public class AndroidIfSetPlayerModelSelfEncoder : MessageEncoder<IfSetPlayerModelSelf> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETPLAYERMODEL_SELF

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetPlayerModelSelf,
    ) {
        buffer.pCombinedId(message.combinedId)
        buffer.p1(if (message.copyObjs) 1 else 0)
    }
}

public class AndroidMidiSwapEncoder : MessageEncoder<MidiSwap> {
    override val prot: ServerProt = AndroidGameServerProt.MIDI_SWAP

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MidiSwap,
    ) {
        buffer.p2Alt3(message.fadeOutSpeed)
        buffer.p2Alt1(message.fadeInDelay)
        buffer.p2(message.fadeOutDelay)
        buffer.p2Alt1(message.fadeInSpeed)
    }
}

public class AndroidObjCountSpecificEncoder : MessageEncoder<ObjCountSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.OBJ_COUNT_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ObjCountSpecific,
    ) {
        buffer.p4Alt2(message.coordGrid.packed)
        buffer.p2Alt1(message.id)
        buffer.p4Alt1(message.oldQuantity)
        buffer.p4Alt3(message.newQuantity)
    }
}

public class AndroidResetAnimsEncoder : NoOpMessageEncoder<ResetAnims> {
    override val prot: ServerProt = AndroidGameServerProt.RESET_ANIMS
}

public class AndroidSiteSettingsEncoder : MessageEncoder<SiteSettings> {
    override val prot: ServerProt = AndroidGameServerProt.SITE_SETTINGS

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SiteSettings,
    ) {
        buffer.pjstr(message.settings)
    }
}

public class AndroidUpdateRunWeightEncoder : MessageEncoder<UpdateRunWeight> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_RUNWEIGHT

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateRunWeight,
    ) {
        buffer.p2(message.runweight)
    }
}

public class AndroidServerTickEndEncoder : NoOpMessageEncoder<ServerTickEnd> {
    override val prot: ServerProt = AndroidGameServerProt.SERVER_TICK_END
}

public class AndroidVarClanDisableEncoder : NoOpMessageEncoder<VarClanDisable> {
    override val prot: ServerProt = AndroidGameServerProt.VARCLAN_DISABLE
}

public class AndroidIfSetPlayerModelBaseColourEncoder : MessageEncoder<IfSetPlayerModelBaseColour> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETPLAYERMODEL_BASECOLOUR

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetPlayerModelBaseColour,
    ) {
        buffer.p1Alt3(message.index)
        buffer.pCombinedIdAlt1(message.combinedId)
        buffer.p1Alt1(message.colour)
    }
}

public class AndroidCamModeEncoder : MessageEncoder<CamMode> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_MODE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamMode,
    ) {
        buffer.p1(message.mode)
    }
}

public class AndroidVarpSyncEncoder : NoOpMessageEncoder<VarpSync> {
    override val prot: ServerProt = AndroidGameServerProt.VARP_SYNC
}

public class AndroidIfSetPlayerModelBodyTypeEncoder : MessageEncoder<IfSetPlayerModelBodyType> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETPLAYERMODEL_BODYTYPE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetPlayerModelBodyType,
    ) {
        buffer.pCombinedId(message.combinedId)
        buffer.p1Alt3(message.bodyType)
    }
}

public class AndroidLogoutWithReasonEncoder : MessageEncoder<LogoutWithReason> {
    override val prot: ServerProt = AndroidGameServerProt.LOGOUT_WITHREASON

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: LogoutWithReason,
    ) {
        buffer.p1(message.reason)
    }
}

public class AndroidMidiSongWithSecondaryEncoder : MessageEncoder<MidiSongWithSecondary> {
    override val prot: ServerProt = AndroidGameServerProt.MIDI_SONG_WITHSECONDARY

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MidiSongWithSecondary,
    ) {
        buffer.p2(message.fadeInDelay)
        buffer.p2Alt2(message.primaryId)
        buffer.p2Alt3(message.fadeInSpeed)
        buffer.p2Alt2(message.fadeOutDelay)
        buffer.p2Alt2(message.fadeOutSpeed)
        buffer.p2Alt3(message.secondaryId)
    }
}

public class AndroidMidiSongStopEncoder : MessageEncoder<MidiSongStop> {
    override val prot: ServerProt = AndroidGameServerProt.MIDI_SONG_STOP

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: MidiSongStop,
    ) {
        buffer.p2Alt3(message.fadeOutDelay)
        buffer.p2(message.fadeOutSpeed)
    }
}

public class AndroidCamSmoothResetEncoder : MessageEncoder<CamSmoothReset> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_SMOOTHRESET

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamSmoothReset,
    ) {
        buffer.p1(message.cameraMoveConstantSpeed)
        buffer.p1(message.cameraMoveProportionalSpeed)
        buffer.p1(message.cameraLookConstantSpeed)
        buffer.p1(message.cameraLookProportionalSpeed)
    }
}

public class AndroidIfClearInvEncoder : MessageEncoder<IfClearInv> {
    override val prot: ServerProt = AndroidGameServerProt.IF_CLEARINV

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfClearInv,
    ) {
        buffer.pCombinedIdAlt3(message.combinedId)
    }
}

public class AndroidSetNpcUpdateOriginEncoder : MessageEncoder<SetNpcUpdateOrigin> {
    override val prot: ServerProt
        get() = AndroidGameServerProt.SET_NPC_UPDATE_ORIGIN

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SetNpcUpdateOrigin,
    ) {
        buffer.p1(message.originX)
        buffer.p1(message.originZ)
    }
}

public class AndroidChatFilterSettingsPrivateChatEncoder : MessageEncoder<ChatFilterSettingsPrivateChat> {
    override val prot: ServerProt = AndroidGameServerProt.CHAT_FILTER_SETTINGS_PRIVATECHAT

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ChatFilterSettingsPrivateChat,
    ) {
        buffer.p1(message.privateChatFilter)
    }
}

public class AndroidHideObjOpsEncoder : MessageEncoder<HideObjOps> {
    override val prot: ServerProt = AndroidGameServerProt.HIDEOBJOPS

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: HideObjOps,
    ) {
        buffer.pboolean(message.hidden)
    }
}

public class AndroidResetInteractionModeEncoder : MessageEncoder<ResetInteractionMode> {
    override val prot: ServerProt = AndroidGameServerProt.RESET_INTERACTION_MODE

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ResetInteractionMode,
    ) {
        buffer.p2(message.worldId)
    }
}

public class AndroidUpdateZoneFullFollowsV2Encoder : MessageEncoder<UpdateZoneFullFollowsV2> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_ZONE_FULL_FOLLOWS_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateZoneFullFollowsV2,
    ) {
        buffer.p1Alt1(message.level)
        buffer.p1Alt1(message.zoneX)
        buffer.p1Alt1(message.zoneZ)
    }
}

public class AndroidUpdateRunEnergyV2Encoder : MessageEncoder<UpdateRunEnergyV2> {
    override val prot: ServerProt = AndroidGameServerProt.UPDATE_RUNENERGY_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: UpdateRunEnergyV2,
    ) {
        buffer.p2(message.runenergy)
    }
}

public class AndroidCamRotateByEncoder : MessageEncoder<CamRotateBy> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_ROTATEBY

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamRotateBy,
    ) {
        buffer.p2(message.yaw)
        buffer.p2(message.pitch)
        buffer.p2(message.cycles)
        buffer.p1(message.easing.id)
    }
}

public class AndroidObjDelSpecificEncoder : MessageEncoder<ObjDelSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.OBJ_DEL_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ObjDelSpecific,
    ) {
        buffer.p4Alt2(message.quantity)
        buffer.p2(message.id)
        buffer.p4Alt2(message.coordGrid.packed)
    }
}

public class AndroidCamMoveToCyclesV3Encoder : MessageEncoder<CamMoveToCyclesV3> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_MOVETO_CYCLES_V3

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamMoveToCyclesV3,
    ) {
        buffer.p2Alt3(message.cycles)
        buffer.p1Alt1(if (message.ignoreTerrain) 1 else 0)
        buffer.p2(message.z)
        buffer.p2Alt2(message.x)
        buffer.p1Alt1(message.easing.id)
        buffer.p1Alt1(if (message.heightRelative) 1 else 0)
        buffer.p2Alt1(message.height)
    }
}

public class AndroidCamUnlockEncoder : MessageEncoder<CamUnlock> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_UNLOCK

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamUnlock,
    ) {
        buffer.p1(if (message.unlock) 1 else 0)
    }
}

public class AndroidIfSetModelV2Encoder : MessageEncoder<IfSetModelV2> {
    override val prot: ServerProt = AndroidGameServerProt.IF_SETMODEL_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: IfSetModelV2,
    ) {
        buffer.p4(message.model)
        buffer.pCombinedId(message.combinedId)
    }
}

public class AndroidSetWebsiteTokenEncoder : MessageEncoder<SetWebsiteToken> {
    override val prot: ServerProt = AndroidGameServerProt.SET_WEBSITE_TOKEN

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SetWebsiteToken,
    ) {
        buffer.pjstr(message.token)
    }
}

public class AndroidObjUnlockResetEncoder : MessageEncoder<ObjUnlockReset> {
    override val prot: ServerProt = AndroidGameServerProt.OBJUNLOCK_RESET

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ObjUnlockReset,
    ) {
    }
}

public class AndroidAmbientSoundStartEncoder : MessageEncoder<AmbientSoundStart> {
    override val prot: ServerProt = AndroidGameServerProt.AMBIENTSOUND_START

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: AmbientSoundStart,
    ) {
        buffer.p1(if (message.fade) 1 else 0)
        buffer.p2Alt3(message.id)
    }
}

public class AndroidCamSkyboxEncoder : MessageEncoder<CamSkybox> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_SKYBOX

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamSkybox,
    ) {
        buffer.p4Alt1(message.model)
    }
}

public class AndroidCamLookAtV3Encoder : MessageEncoder<CamLookAtV3> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_LOOKAT_V3

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamLookAtV3,
    ) {
        buffer.p2Alt3(message.x)
        buffer.p2Alt1(message.height)
        buffer.p1(message.rate2)
        buffer.p1Alt2(message.rate)
        buffer.p1Alt1(if (message.heightRelative) 1 else 0)
        buffer.p2Alt3(message.z)
    }
}

public class AndroidAmbientSoundStopEncoder : MessageEncoder<AmbientSoundStop> {
    override val prot: ServerProt = AndroidGameServerProt.AMBIENTSOUND_STOP

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: AmbientSoundStop,
    ) {
        buffer.p1Alt1(if (message.fade) 1 else 0)
    }
}

public class AndroidCamRotateToCoordinateV3Encoder : MessageEncoder<CamRotateToCoordinateV3> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_ROTATETO_COORDINATE_V3

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamRotateToCoordinateV3,
    ) {
        buffer.p2Alt1(message.height)
        buffer.p1Alt1(if (message.trackTarget) 1 else 0)
        buffer.p1(if (message.heightRelative) 1 else 0)
        buffer.p1(message.easing.id)
        buffer.p2Alt2(message.cycles)
        buffer.p2Alt3(message.z)
        buffer.p2(message.x)
    }
}

public class AndroidSetMapFlagV2Encoder : MessageEncoder<SetMapFlagV2> {
    override val prot: ServerProt = AndroidGameServerProt.SET_MAP_FLAG_V2

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: SetMapFlagV2,
    ) {
        buffer.p4(message.coordGrid.packed)
    }
}

public class AndroidCamLookAtCyclesEncoder : MessageEncoder<CamLookAtCycles> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_LOOKAT_CYCLES

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamLookAtCycles,
    ) {
        buffer.p2Alt2(message.height)
        buffer.p1(if (message.heightRelative) 1 else 0)
        buffer.p2Alt3(message.z)
        buffer.p1Alt2(message.easing.id)
        buffer.p2Alt3(message.x)
        buffer.p2Alt2(message.cycles)
    }
}

public class AndroidCamMoveToArcV3Encoder : MessageEncoder<CamMoveToArcV3> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_MOVETO_ARC_V3

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamMoveToArcV3,
    ) {
        buffer.p1Alt2(if (message.ignoreTerrain) 1 else 0)
        buffer.p2(message.cycles)
        buffer.p2Alt2(message.destinationX)
        buffer.p2Alt2(message.destinationZ)
        buffer.p1Alt1(message.easing.id)
        buffer.p2Alt1(message.height)
        buffer.p2Alt1(message.centerX)
        buffer.p1Alt1(if (message.heightRelative) 1 else 0)
        buffer.p2Alt3(message.centerZ)
    }
}

public class AndroidObjUncustomiseSpecificEncoder : MessageEncoder<ObjUncustomiseSpecific> {
    override val prot: ServerProt = AndroidGameServerProt.OBJ_UNCUSTOMISE_SPECIFIC

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: ObjUncustomiseSpecific,
    ) {
        buffer.p4Alt2(message.coordGrid.packed)
        buffer.p2Alt3(message.id)
        buffer.p4Alt1(message.quantity)
    }
}

public class AndroidCamMoveToV3Encoder : MessageEncoder<CamMoveToV3> {
    override val prot: ServerProt = AndroidGameServerProt.CAM_MOVETO_V3

    override fun encode(
        streamCipher: StreamCipher,
        buffer: JagByteBuf,
        message: CamMoveToV3,
    ) {
        buffer.p2Alt1(message.z)
        buffer.p2(message.x)
        buffer.p1(if (message.heightRelative) 1 else 0)
        buffer.p1Alt1(message.rate)
        buffer.p2Alt2(message.height)
        buffer.p1Alt1(message.rate2)
    }
}
