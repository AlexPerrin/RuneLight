package net.rsprot.protocol.android.generated

import net.rsprot.buffer.JagByteBuf
import net.rsprot.protocol.ServerProt
import net.rsprot.protocol.game.outgoing.zone.payload.LocAnim
import net.rsprot.protocol.game.outgoing.zone.payload.LocDel
import net.rsprot.protocol.game.outgoing.zone.payload.MapAnim
import net.rsprot.protocol.game.outgoing.zone.payload.ObjAddV3
import net.rsprot.protocol.game.outgoing.zone.payload.ObjCountV2
import net.rsprot.protocol.game.outgoing.zone.payload.ObjCustomise
import net.rsprot.protocol.game.outgoing.zone.payload.ObjDelV3
import net.rsprot.protocol.game.outgoing.zone.payload.ObjEnabledOps
import net.rsprot.protocol.game.outgoing.zone.payload.ObjUncustomise
import net.rsprot.protocol.game.outgoing.zone.payload.SoundAreaV2

/** Zone prots of protmap/243.3: the index the dispatcher passes the zone function (also the sub-opcode in UPDATE_ZONE_PARTIAL_ENCLOSED) and each payload in the zone function's order and transforms. */
public object AndroidZoneProts {
    public const val LOC_ADD_CHANGE_V3: Int = 0
    public const val SCRIPTEDPROJ_ADD: Int = 1
    public const val OBJ_UNCUSTOMISE: Int = 2
    public const val LOC_ADD_CHANGE_V4: Int = 3
    public const val OBJ_DEL_V3: Int = 4
    public const val LOC_MERGE: Int = 5
    public const val MAP_PROJANIM_V5: Int = 6
    public const val OBJ_CUSTOMISE: Int = 7
    public const val OBJ_COUNT_V2: Int = 8
    public const val SOUND_AREA_V2: Int = 9
    public const val LOC_ANIM: Int = 10
    public const val OBJ_ENABLED_OPS: Int = 11
    public const val SCRIPTEDPROJ_CHANGE: Int = 12
    public const val MAP_ANIM: Int = 13
    public const val OBJ_ADD_V3: Int = 14
    public const val LOC_DEL: Int = 15

    /** OBJ_UNCUSTOMISE, zone index 2. */
    public fun writeObjUncustomise(buffer: JagByteBuf, message: ObjUncustomise) {
        buffer.p4Alt2(message.quantity)
        buffer.p2(message.id)
        buffer.p1(message.coordInZonePacked)
    }

    /** OBJ_DEL_V3, zone index 4. */
    public fun writeObjDelV3(buffer: JagByteBuf, message: ObjDelV3) {
        buffer.p1Alt2(message.coordInZonePacked)
        buffer.p2(message.id)
        buffer.p4Alt3(message.quantity)
    }

    /** OBJ_CUSTOMISE, zone index 7. */
    public fun writeObjCustomise(buffer: JagByteBuf, message: ObjCustomise) {
        buffer.p1(message.coordInZonePacked)
        buffer.p2(message.id)
        buffer.p4Alt3(message.quantity)
        buffer.p2Alt2(message.recolIndex)
        buffer.p2(message.retex)
        buffer.p2Alt3(message.recol)
        buffer.p2Alt1(message.model)
        buffer.p2(message.retexIndex)
    }

    /** OBJ_COUNT_V2, zone index 8. */
    public fun writeObjCountV2(buffer: JagByteBuf, message: ObjCountV2) {
        buffer.p4Alt2(message.oldQuantity)
        buffer.p2(message.id)
        buffer.p1Alt3(message.coordInZonePacked)
        buffer.p4Alt1(message.newQuantity)
    }

    /** SOUND_AREA_V2, zone index 9. */
    public fun writeSoundAreaV2(buffer: JagByteBuf, message: SoundAreaV2) {
        buffer.p2Alt3(message.id)
        buffer.p1(message.delay)
        buffer.p1Alt3(message.coordInZonePacked)
        buffer.p1Alt3(message.loops)
        buffer.p1(message.range)
        buffer.p1(message.dropOffRange)
    }

    /** LOC_ANIM, zone index 10. */
    public fun writeLocAnim(buffer: JagByteBuf, message: LocAnim) {
        buffer.p1Alt2(message.coordInZonePacked)
        buffer.p2Alt1(message.id)
        buffer.p1(message.locPropertiesPacked)
    }

    /** OBJ_ENABLED_OPS, zone index 11. */
    public fun writeObjEnabledOps(buffer: JagByteBuf, message: ObjEnabledOps) {
        buffer.p1(message.coordInZonePacked)
        buffer.p1Alt1(message.opFlags.toInt())
        buffer.p2(message.id)
    }

    /** MAP_ANIM, zone index 13. */
    public fun writeMapAnim(buffer: JagByteBuf, message: MapAnim) {
        buffer.p2Alt2(message.delay)
        buffer.p1(message.coordInZonePacked)
        buffer.p2Alt3(message.id)
        buffer.p1Alt2(message.height)
    }

    /** OBJ_ADD_V3, zone index 14. */
    public fun writeObjAddV3(buffer: JagByteBuf, message: ObjAddV3) {
        buffer.p2Alt3(message.timeUntilDespawn)
        buffer.p1Alt1(message.ownershipType)
        buffer.p1Alt3(message.coordInZonePacked)
        buffer.p2Alt1(message.timeUntilPublic)
        buffer.p1Alt2(message.opFlags.toInt())
        buffer.p1(if (message.neverBecomesPublic) 1 else 0)
        buffer.p4(message.quantity)
        buffer.p2Alt2(message.id)
    }

    /** LOC_DEL, zone index 15. */
    public fun writeLocDel(buffer: JagByteBuf, message: LocDel) {
        buffer.p1(message.locPropertiesPacked)
        buffer.p1Alt3(message.coordInZonePacked)
    }
}
