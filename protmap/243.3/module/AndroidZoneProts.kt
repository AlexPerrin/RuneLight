package net.rsprot.protocol.android.generated

import net.rsprot.buffer.JagByteBuf
import net.rsprot.protocol.ServerProt
import net.rsprot.protocol.game.outgoing.zone.payload.LocAnim
import net.rsprot.protocol.game.outgoing.zone.payload.LocDel
import net.rsprot.protocol.game.outgoing.zone.payload.MapAnim
import net.rsprot.protocol.game.outgoing.zone.payload.SoundAreaV2

/** Zone prots of protmap/243.3: the index the dispatcher passes the zone function (also the sub-opcode in UPDATE_ZONE_PARTIAL_ENCLOSED) and each payload in the zone function's order and transforms. */
public object AndroidZoneProts {
    public const val LOC_ADD_CHANGE_V4: Int = 0
    public const val LOC_ADD_CHANGE_V3: Int = 3
    public const val LOC_MERGE: Int = 5
    public const val SOUND_AREA_V2: Int = 9
    public const val LOC_ANIM: Int = 10
    public const val MAP_ANIM: Int = 13
    public const val LOC_DEL: Int = 15

    /** SOUND_AREA_V2, zone index 9. */
    public fun writeSoundAreaV2(buffer: JagByteBuf, message: SoundAreaV2) {
        buffer.p2Alt3(message.id)
        buffer.p1(message.dropOffRange)
        buffer.p1Alt3(message.loops)
        buffer.p1(message.range)
        buffer.p1(message.coordInZonePacked)
        buffer.p1(message.delay)
    }

    /** LOC_ANIM, zone index 10. */
    public fun writeLocAnim(buffer: JagByteBuf, message: LocAnim) {
        buffer.p1Alt2(message.coordInZonePacked)
        buffer.p2Alt1(message.id)
        buffer.p1(message.locPropertiesPacked)
    }

    /** MAP_ANIM, zone index 13. */
    public fun writeMapAnim(buffer: JagByteBuf, message: MapAnim) {
        buffer.p2Alt2(message.id)
        buffer.p1(message.height)
        buffer.p2Alt3(message.delay)
        buffer.p1Alt2(message.coordInZonePacked)
    }

    /** LOC_DEL, zone index 15. */
    public fun writeLocDel(buffer: JagByteBuf, message: LocDel) {
        buffer.p1(message.locPropertiesPacked)
        buffer.p1Alt3(message.coordInZonePacked)
    }
}
