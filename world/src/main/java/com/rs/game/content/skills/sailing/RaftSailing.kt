package com.rs.game.content.skills.sailing

import com.rs.game.World
import com.rs.game.model.entity.player.Player
import org.darkan.core.gameval.gen.Bas
import world.gregs.voidps.type.Tile
import kotlin.math.abs

private const val GROUND_LEVEL = 0
private const val ROUTE_REACH = 64
private const val STEP_XP = 1.0
private const val MAX_STEP = 2
private const val ABANDON_DISTANCE = 48
private val NEIGHBOURS = listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0, 1 to 1, 1 to -1, -1 to -1, -1 to 1)

object RaftSailing {

    fun click(player: Player, voyage: Voyage, tile: Tile): Boolean {
        val raft = Tile.of(voyage.tileX, voyage.tileY, GROUND_LEVEL)
        if (voyage.ashore) {
            voyage.boarding = distance(tile, raft) <= 1
            if (!voyage.boarding) return false
            if (distance(player.tile, raft) > 1) return false
            board(player, voyage)
            return true
        }
        val water = Voyages.sailable(tile.x, tile.y)
        val boat = voyage.visual
        player.resetWalkSteps()
        boat.resetWalkSteps()
        val from = Tile.of(player.x, player.y, GROUND_LEVEL)
        if (boat.x != from.x || boat.y != from.y) boat.tele(from)
        val route = route(from, tile)
        var last = from
        for (step in route) {
            player.addWalkStep(step.x, step.y, last.x, last.y, false)
            boat.addWalkStep(step.x, step.y, last.x, last.y, false)
            last = step
        }
        voyage.landing = tile.takeIf { !water && distance(last, tile) == 1 && World.floorFree(GROUND_LEVEL, tile.x, tile.y) }
        if (!water && voyage.landing == null && route.isEmpty()) player.sendMessage("Your raft cannot reach that.")
        return true
    }

    fun tick(voyage: Voyage, player: Player) {
        val raft = voyage.visual
        if (voyage.ashore) {
            if (player.plane != GROUND_LEVEL || distance(player.tile, raft.tile) > ABANDON_DISTANCE) return Voyages.driftHome(voyage, player)
            if (voyage.boarding && !player.hasWalkSteps() && distance(player.tile, raft.tile) <= 1) board(player, voyage)
            return
        }
        if (player.run) player.run = false
        val sailed = maxOf(abs(player.x - voyage.tileX), abs(player.y - voyage.tileY))
        if (sailed > 0) {
            if (sailed <= MAX_STEP) SailingXp.grant(player, voyage.boat, STEP_XP * sailed)
            voyage.movement.place(player.x.toDouble(), player.y.toDouble(), voyage.movement.heading)
        }
        if (player.hasWalkSteps()) return
        if (raft.hasWalkSteps() && distance(player.tile, raft.tile) > 1) raft.resetWalkSteps()
        if (!raft.hasWalkSteps() && (raft.x != player.x || raft.y != player.y)) raft.tele(Tile.of(player.x, player.y, GROUND_LEVEL))
        voyage.landing?.let { land(player, voyage, it) }
    }

    private fun land(player: Player, voyage: Voyage, tile: Tile) {
        voyage.landing = null
        if (distance(player.tile, tile) != 1) return
        if (PortSites.nearest(tile.x, tile.y, PortSites.ZONE_RADIUS)?.plan?.decked(tile.x, tile.y) == true) return Voyages.leave(player, tile)
        voyage.ashore = true
        voyage.boarding = false
        stand(player)
        player.addWalkStep(tile.x, tile.y, player.x, player.y, false)
        player.sendMessage("You step ashore. Your raft waits at the water's edge; click it to board again.")
    }

    fun seat(player: Player) {
        player.appearance.setBAS(Bas.human_raft_sit)
    }

    fun stand(player: Player) {
        player.appearance.setBAS(NO_BAS)
    }

    private fun board(player: Player, voyage: Voyage) {
        val raft = voyage.visual
        voyage.ashore = false
        voyage.boarding = false
        player.stopAll()
        seat(player)
        if (distance(player.tile, raft.tile) == 1) player.addWalkStep(raft.x, raft.y, player.x, player.y, false) else player.tele(Tile.of(raft.x, raft.y, GROUND_LEVEL))
        player.sendMessage("You climb back onto your raft.")
    }

    private fun distance(a: Tile, b: Tile): Int = maxOf(abs(a.x - b.x), abs(a.y - b.y))

    private fun route(from: Tile, to: Tile): List<Tile> {
        val side = 2 * ROUTE_REACH + 1
        val originX = from.x - ROUTE_REACH
        val originY = from.y - ROUTE_REACH
        val parent = IntArray(side * side) { UNSEEN }
        val queue = ArrayDeque<Int>()
        val start = ROUTE_REACH * side + ROUTE_REACH
        parent[start] = start
        queue.add(start)
        var best = start
        var bestDistance = distance(from, to)
        while (queue.isNotEmpty()) {
            val cell = queue.removeFirst()
            val x = originX + cell / side
            val y = originY + cell % side
            val gap = maxOf(abs(x - to.x), abs(y - to.y))
            if (gap < bestDistance) {
                bestDistance = gap
                best = cell
            }
            if (gap == 0) break
            for ((dx, dy) in NEIGHBOURS) {
                val nx = x + dx
                val ny = y + dy
                if (abs(nx - from.x) > ROUTE_REACH || abs(ny - from.y) > ROUTE_REACH) continue
                val index = (nx - originX) * side + (ny - originY)
                if (parent[index] != UNSEEN || !Voyages.sailable(nx, ny)) continue
                if (dx != 0 && dy != 0 && (!Voyages.sailable(x + dx, y) || !Voyages.sailable(x, y + dy))) continue
                parent[index] = cell
                queue.add(index)
            }
        }
        val path = ArrayList<Tile>()
        var cell = best
        while (cell != start) {
            path.add(Tile.of(originX + cell / side, originY + cell % side, GROUND_LEVEL))
            cell = parent[cell]
        }
        return path.asReversed()
    }

    private const val UNSEEN = -1
    private const val NO_BAS = -1
}
