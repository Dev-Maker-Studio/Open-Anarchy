package com.rs.game.content.world.generated

import com.rs.game.World
import com.rs.game.map.Chunk
import com.rs.game.model.entity.player.Player
import com.rs.game.model.gameobject.GameObject
import com.rs.game.tasks.WorldTasks
import com.rs.plugin.annotations.ServerStartupEvent
import org.darkan.core.EnvVars
import org.darkan.core.map.GeneratedWorld
import org.darkan.core.model.ObjectShape
import org.darkan.core.net.prot.packet.Walk
import org.darkan.core.river.BridgeLayout
import world.gregs.voidps.type.Tile
import java.util.concurrent.ConcurrentHashMap

private const val GROUND_LEVEL = 0
private const val CHUNK_SHIFT = 3
private const val ZONE_MARGIN = 4

object Bridges {
    private val crossing = ConcurrentHashMap<String, Tile>()

    @JvmStatic
    fun covers(x: Int, y: Int): Boolean = GeneratedWorld.bridgeAt(x, y) != null

    @JvmStatic
    fun spawn(chunk: Chunk) {
        if (!EnvVars.generateMaps) return
        for (bridge in GeneratedWorld.rivers.bridges) {
            if (!bridge.near(chunk.x shl CHUNK_SHIFT, chunk.y shl CHUNK_SHIFT, 1 shl CHUNK_SHIFT)) continue
            for (piece in BridgeLayout.pieces(bridge)) {
                if (piece.level != chunk.plane || piece.x shr CHUNK_SHIFT != chunk.x || piece.y shr CHUNK_SHIFT != chunk.y) continue
                val shape = ObjectShape.forId(piece.shape) ?: continue
                chunk.addGeneratedObject(GameObject(piece.loc, shape, piece.rotation, piece.x, piece.y, piece.level))
            }
        }
    }

    fun tick() {
        for (player in World.players) {
            if (!player.hasStarted() || player.hasFinished()) continue
            resume(player)
            val bridge = GeneratedWorld.bridgeAt(player.x, player.y, ZONE_MARGIN) ?: continue
            val level = when {
                player.plane == GROUND_LEVEL && bridge.onLanding(player.x, player.y) -> BridgeLayout.DECK_LEVEL
                player.plane == BridgeLayout.DECK_LEVEL && !bridge.onDeck(player.x, player.y) -> GROUND_LEVEL
                else -> continue
            }
            player.walkSteps.lastOrNull()?.let { crossing[player.username] = Tile.of(it.x, it.y, level) }
            player.move(Tile.of(player.x, player.y, level))
        }
    }

    private fun resume(player: Player) {
        val destination = crossing[player.username] ?: return
        if (player.plane != destination.plane) return
        crossing.remove(player.username)
        if (player.x != destination.x || player.y != destination.y) player.walkRequest = Walk(destination.x, destination.y, false, false)
    }
}

@ServerStartupEvent
fun startBridges() {
    if (!EnvVars.generateMaps) return
    WorldTasks.scheduleTimer(0, 0) {
        runCatching { Bridges.tick() }
        true
    }
}
