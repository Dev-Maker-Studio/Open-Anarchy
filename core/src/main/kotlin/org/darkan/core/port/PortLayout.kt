package org.darkan.core.port

import org.darkan.core.city.Piece
import org.darkan.core.gameval.gen.Loc
import org.darkan.core.model.ObjectShape

object PortLayout {
    const val SHIPWRIGHT_FORWARD = -4
    const val SHIPWRIGHT_SIDE = -9
    const val PORT_MASTER_FORWARD = -4
    const val PORT_MASTER_SIDE = 9
    const val MERCHANT_FORWARD = -6
    const val MERCHANT_SIDE = 0
    const val LANDING_FORWARD = -2
    const val ICON_FORWARD = -4
    private const val WEST = 0
    private const val NORTH = 1
    private const val EAST = 2
    private const val SOUTH = 3
    private const val BACK = -PortPlan.QUAY_DEPTH + 1
    private const val EDGE = PortPlan.QUAY_HALF
    private const val BOARD_FORWARD = -6
    private const val BOARD_SIDE = 5
    private const val BOARD_WALL_HALF = 1
    private const val LEDGER_FORWARD = -5
    private const val LEDGER_SIDE = -5
    private const val STATION_FORWARD = -6
    private const val STATION_SIDE = 11
    private const val POST_GAP = 5
    private const val POST_START = 3

    private class Prop(val loc: Int, val forward: Int, val side: Int)

    private val PROPS = listOf(
        Prop(Loc.crate, BACK, -EDGE), Prop(Loc.crate2, BACK, -EDGE + 1), Prop(Loc.crate3, BACK + 1, -EDGE), Prop(Loc.crate_old, BACK, -EDGE + 3),
        Prop(Loc.barrel, BACK, EDGE), Prop(Loc.barrel_fish, BACK, EDGE - 1), Prop(Loc.barrel_stacked, BACK + 1, EDGE), Prop(Loc.sacks, BACK, EDGE - 3),
        Prop(Loc.anchor, 0, EDGE), Prop(Loc.fishing_net_full, 0, -EDGE), Prop(Loc.barrel_fish, 0, -EDGE + 4), Prop(Loc.crate2, 0, EDGE - 4),
        Prop(Loc.sacks, BACK, -2), Prop(Loc.crate3, BACK, 2), Prop(Loc.barrel, BACK + 3, -EDGE), Prop(Loc.crate, BACK + 3, EDGE),
    )

    fun pieces(port: PortPlan): List<Piece> {
        val pieces = ArrayList<Piece>()
        fun add(loc: Int, shape: ObjectShape, rotation: Int, forward: Int, side: Int) {
            pieces += Piece(loc, shape.id, rotation, port.x(forward, side), port.y(forward, side))
        }
        val seaward = toward(port.dirX, port.dirY)
        val landward = toward(-port.dirX, -port.dirY)
        for (pier in PortPlan.PIERS) {
            add(Loc.sailing_gangplank, ObjectShape.SCENERY_INTERACT, seaward, PortPlan.PIER_LENGTH, pier)
            for (forward in POST_START until PortPlan.PIER_LENGTH step POST_GAP) {
                add(Loc.sailing_mooring_post, ObjectShape.SCENERY_INTERACT, seaward, forward, pier - PortPlan.PIER_HALF)
                add(Loc.sailing_mooring_post, ObjectShape.SCENERY_INTERACT, seaward, forward, pier + PortPlan.PIER_HALF)
            }
        }
        for (side in BOARD_SIDE - BOARD_WALL_HALF..BOARD_SIDE + BOARD_WALL_HALF) {
            add(Loc.rellekka_update_2011_wooden_plank_wall, ObjectShape.WALL_STRAIGHT, landward, BOARD_FORWARD, side)
        }
        add(Loc.sailing_notice_board, ObjectShape.STRAIGHT_INSIDE_WALL_DEC, landward, BOARD_FORWARD, BOARD_SIDE)
        add(Loc.sailing_ledger_table, ObjectShape.SCENERY_INTERACT, landward, LEDGER_FORWARD, LEDGER_SIDE)
        add(Loc.sailing_salvaging_station, ObjectShape.SCENERY_INTERACT, landward, STATION_FORWARD, STATION_SIDE)
        add(Loc.transportation_icon, ObjectShape.GROUND_DECORATION, seaward, ICON_FORWARD, 0)
        PROPS.forEach { add(it.loc, ObjectShape.SCENERY_INTERACT, seaward, it.forward, it.side) }
        return pieces
    }

    private fun toward(dx: Int, dy: Int): Int = when {
        dx > 0 -> EAST
        dx < 0 -> WEST
        dy > 0 -> NORTH
        else -> SOUTH
    }
}
