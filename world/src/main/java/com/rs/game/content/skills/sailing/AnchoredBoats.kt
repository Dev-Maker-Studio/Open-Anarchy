package com.rs.game.content.skills.sailing

import com.rs.game.model.entity.npc.NPC
import com.rs.game.model.entity.player.Player
import org.darkan.core.map.GeneratedWorld
import org.darkan.core.map.WorldWindow
import world.gregs.voidps.type.Tile
import java.util.concurrent.ConcurrentHashMap

private const val GROUND_LEVEL = 0

object AnchoredBoats {
    private class Anchored(val boat: Boat, val npc: NPC)

    private val anchored = ConcurrentHashMap<Long, Anchored>()

    fun refresh(owner: String) {
        val boats = BoatStore.ownedBy(owner).filter { it.state == BoatState.ANCHORED && inSector(it) }
        anchored.values.filter { it.boat.owner == owner && boats.none { boat -> boat === it.boat } }.forEach { remove(it.boat.id) }
        for (boat in boats) {
            anchored.computeIfAbsent(boat.id) { Anchored(boat, BoatVisuals.spawn(boat, Voyages.sectorLocalX(boat.globalX), Voyages.sectorLocalY(boat.globalY), boat.heading)) }
        }
    }

    fun remove(id: Long) {
        anchored.remove(id)?.npc?.finish()
    }

    fun boatOf(npc: NPC): Boat? = anchored.values.firstOrNull { it.npc === npc }?.boat

    fun prune(online: Set<String>) {
        anchored.values.filter { it.boat.owner !in online }.forEach { remove(it.boat.id) }
    }

    fun markers(player: Player): List<Tile> = BoatStore.ownedBy(player.username).mapNotNull { boat ->
        when (boat.state) {
            BoatState.ANCHORED, BoatState.SAILING -> boat.takeIf(::inSector)?.let { Tile.of(Voyages.sectorLocalX(it.globalX), Voyages.sectorLocalY(it.globalY), GROUND_LEVEL) }
            BoatState.DOCKED -> PortSites.byName(boat.dockPort)?.let { Tile.of(it.shoreX, it.shoreY, GROUND_LEVEL) }
            else -> null
        }
    }

    private fun inSector(boat: Boat): Boolean =
        WorldWindow.contains(GeneratedWorld.windowX, boat.globalX) && WorldWindow.contains(GeneratedWorld.windowY, boat.globalY)
}
