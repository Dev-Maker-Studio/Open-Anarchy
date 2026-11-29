package org.darkan.core.river

import org.darkan.core.city.Piece
import org.darkan.core.gameval.gen.Loc
import org.darkan.core.model.ObjectShape
import kotlin.math.abs

class BridgePlan(val x: Int, val y: Int, val horizontal: Boolean) {

    fun along(tileX: Int, tileY: Int): Int = if (horizontal) tileX - x else y - tileY

    fun across(tileX: Int, tileY: Int): Int = if (horizontal) tileY - y else tileX - x

    fun tileX(along: Int, across: Int): Int = if (horizontal) x + along else x + across

    fun tileY(along: Int, across: Int): Int = if (horizontal) y + across else y - along

    fun cornerAlong(pointX: Int, pointY: Int): Int = if (horizontal) pointX - x else y + 1 - pointY

    fun cornerAcross(pointX: Int, pointY: Int): Int = if (horizontal) pointY - y else pointX - x

    fun rotation(rotation: Int): Int = if (horizontal) rotation else rotation + 1 and ROTATION_MASK

    fun onDeck(tileX: Int, tileY: Int): Boolean = across(tileX, tileY) in BridgeLayout.LANES && abs(along(tileX, tileY)) <= BridgeLayout.DECK_HALF

    fun onLanding(tileX: Int, tileY: Int): Boolean = across(tileX, tileY) in BridgeLayout.LANES && abs(along(tileX, tileY)) in BridgeLayout.LANDING

    fun near(tileX: Int, tileY: Int, margin: Int = 0): Boolean =
        abs(along(tileX, tileY)) <= BridgeLayout.TERRAIN_HALF + margin && across(tileX, tileY) in BridgeLayout.TERRAIN_SIDE_MIN - margin..BridgeLayout.TERRAIN_SIDE_MAX + margin

    private companion object {
        const val ROTATION_MASK = 3
    }
}

object BridgeLayout {
    const val DECK_HALF = 5
    const val TERRAIN_HALF = 7
    const val TERRAIN_SIDE_MIN = -2
    const val TERRAIN_SIDE_MAX = 3
    const val GROUND_HEIGHT = 30
    const val APPROACH = 26
    const val DECK_LEVEL = 1
    val LANES = 0..1
    val LANDING = 4..5
    private const val FLANK_LOW = -1
    private const val FLANK_HIGH = 2
    private const val SPAN_FIRST = -3
    private const val FIRST_BANK = 4
    private const val FLAT = 3
    private const val RAMP = 14.0
    private const val SIDE_RAMP = 6.0
    private const val CAP = 6
    private const val WEST = 0
    private const val NORTH = 1
    private const val EAST = 2
    private const val SOUTH = 3
    private val ARCH = intArrayOf(34, 37, 40, 42, 42, 40, 37, 34)

    private val LOW_LANE = intArrayOf(
        Loc.build_imp_lumbridge_bridge_e, Loc.build_imp_lumbridge_bridge_d, Loc.build_imp_lumbridge_bridge_c, Loc.build_imp_lumbridge_bridge_b,
        Loc.build_imp_lumbridge_bridge_a,
        Loc.build_imp_lumbridge_bridge_b_mirror, Loc.build_imp_lumbridge_bridge_c_mirror, Loc.build_imp_lumbridge_bridge_d_mirror, Loc.build_imp_lumbridge_bridge_e_mirror,
    )
    private val HIGH_LANE = intArrayOf(
        Loc.build_imp_lumbridge_bridge_e_mirror, Loc.build_imp_lumbridge_bridge_d_mirror, Loc.build_imp_lumbridge_bridge_c_mirror, Loc.build_imp_lumbridge_bridge_b_mirror,
        Loc.build_imp_lumbridge_bridge_a,
        Loc.build_imp_lumbridge_bridge_b, Loc.build_imp_lumbridge_bridge_c, Loc.build_imp_lumbridge_bridge_d, Loc.build_imp_lumbridge_bridge_e,
    )
    private val LOW_EDGE = intArrayOf(
        Loc.build_imp_lumbridge_bridge_edge_pillar, Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_pillar,
        Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_centre,
        Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_pillar_mirror,
        Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_pillar_mirror,
    )
    private val HIGH_EDGE = intArrayOf(
        Loc.build_imp_lumbridge_bridge_edge_pillar_mirror, Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_pillar_mirror,
        Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_centre,
        Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_pillar,
        Loc.build_imp_lumbridge_bridge_edge1, Loc.build_imp_lumbridge_bridge_edge_pillar,
    )

    fun deckHeight(cornerAlong: Int): Int? = ARCH.getOrNull(cornerAlong - SPAN_FIRST)

    fun flank(across: Int): Boolean = across == FLANK_LOW || across == FLANK_HIGH

    fun ground(cornerAlong: Int, cornerAcross: Int, natural: Double): Double {
        val bank = when {
            cornerAlong <= -FIRST_BANK -> -FIRST_BANK - cornerAlong
            cornerAlong >= FIRST_BANK -> cornerAlong - FIRST_BANK
            else -> return natural
        }
        val side = maxOf(0, FLANK_LOW - cornerAcross, cornerAcross - TERRAIN_SIDE_MAX)
        val weight = fade((bank - FLAT) / RAMP) * fade(side / SIDE_RAMP)
        return natural + (GROUND_HEIGHT - natural) * weight
    }

    private fun fade(distance: Double): Double {
        val t = (1 - distance).coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    fun pieces(bridge: BridgePlan): List<Piece> {
        val pieces = ArrayList<Piece>()
        fun add(loc: Int, shape: ObjectShape, rotation: Int, along: Int, across: Int, level: Int) {
            pieces += Piece(loc, shape.id, bridge.rotation(rotation), bridge.tileX(along, across), bridge.tileY(along, across), level)
        }
        for (index in LOW_LANE.indices) {
            val along = index - LOW_LANE.size / 2
            val turned = if (along > 0) EAST else WEST
            add(LOW_LANE[index], ObjectShape.SCENERY_INTERACT, turned, along, LANES.first, 0)
            add(HIGH_LANE[index], ObjectShape.SCENERY_INTERACT, if (along == 0) EAST else turned, along, LANES.last, 0)
        }
        add(Loc.build_imp_lumbridge_bridge_detail, ObjectShape.SCENERY_INTERACT, WEST, SPAN_FIRST, FLANK_LOW, 0)
        add(Loc.build_imp_lumbridge_bridge_detail_mirror, ObjectShape.SCENERY_INTERACT, WEST, SPAN_FIRST, FLANK_HIGH, 0)
        add(Loc.build_imp_lumbridge_bridge_detail_mirror, ObjectShape.SCENERY_INTERACT, EAST, -SPAN_FIRST, FLANK_LOW, 0)
        add(Loc.build_imp_lumbridge_bridge_detail, ObjectShape.SCENERY_INTERACT, EAST, -SPAN_FIRST, FLANK_HIGH, 0)
        add(Loc.build_imp_lumbridge_bridge_edge2, ObjectShape.WALL_STRAIGHT, NORTH, -CAP, FLANK_LOW, 0)
        add(Loc.build_imp_lumbridge_bridge_edge2_mirror, ObjectShape.WALL_STRAIGHT, SOUTH, -CAP, FLANK_HIGH, 0)
        add(Loc.build_imp_lumbridge_bridge_edge2_mirror, ObjectShape.WALL_STRAIGHT, NORTH, CAP, FLANK_LOW, 0)
        add(Loc.build_imp_lumbridge_bridge_edge2, ObjectShape.WALL_STRAIGHT, SOUTH, CAP, FLANK_HIGH, 0)
        for (across in LANES) {
            add(Loc.build_imp_lumbridge_bridge_floor, ObjectShape.GROUND_DECORATION, EAST, -CAP, across, 0)
            add(Loc.build_imp_lumbridge_bridge_floor, ObjectShape.GROUND_DECORATION, WEST, CAP, across, 0)
        }
        for (index in LOW_EDGE.indices) {
            val along = index - DECK_HALF
            add(LOW_EDGE[index], ObjectShape.WALL_STRAIGHT, NORTH, along, FLANK_LOW, DECK_LEVEL)
            add(HIGH_EDGE[index], ObjectShape.WALL_STRAIGHT, SOUTH, along, FLANK_HIGH, DECK_LEVEL)
            for (across in LANES) add(Loc.build_imp_lumbridge_bridge_floor, ObjectShape.GROUND_DECORATION, EAST, along, across, DECK_LEVEL)
        }
        return pieces
    }
}
