package com.rs.game.content.skills.sailing

import com.rs.game.World
import com.rs.game.content.world.npcs.merchant.MerchantNPC
import com.rs.game.map.Chunk
import com.rs.game.model.entity.npc.NPC
import com.rs.game.model.entity.player.Player
import com.rs.game.model.gameobject.GameObject
import com.rs.game.tasks.WorldTasks
import com.rs.plugin.annotations.ServerStartupEvent
import org.darkan.core.EnvVars
import org.darkan.core.gameval.gen.Npc
import org.darkan.core.map.GeneratedWorld
import org.darkan.core.model.ObjectShape
import org.darkan.core.port.PortLayout
import world.gregs.voidps.type.Tile
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

enum class PortRole { SHIPWRIGHT, PORT_MASTER }

class PortStaffNPC(id: Int, tile: Tile, val role: PortRole, val port: String) : NPC(id, tile, null, true) {
    init {
        setRandomWalk(false)
    }

    override fun canBeAttackedBy(player: Player): Boolean = false

    override fun randomWalk() {}

    override fun checkAggressivity(): Boolean = false
}

class ActivePort(val site: PortSite) {
    val npcs = mutableListOf<NPC>()
    val boats = ConcurrentHashMap<Long, NPC>()
    var merchant: MerchantNPC? = null
}

private const val GROUND_LEVEL = 0
private const val CHECK_TICKS = 20
private const val ACTIVATE_RADIUS = 48
private const val DEACTIVATE_RADIUS = 140
private const val CHUNK_SHIFT = 3
private const val CHUNK_SIZE = 8
private const val SCENERY_MARGIN = 2
private const val MERCHANT_NPC = Npc.wandering_merchant_01

object Ports {
    val active = ConcurrentHashMap<String, ActivePort>()

    @JvmStatic
    fun covers(x: Int, y: Int): Boolean = GeneratedWorld.portAt(x, y, SCENERY_MARGIN) != null

    @JvmStatic
    fun spawn(chunk: Chunk) {
        if (!EnvVars.generateMaps || chunk.plane != GROUND_LEVEL) return
        val minX = chunk.x shl CHUNK_SHIFT
        val minY = chunk.y shl CHUNK_SHIFT
        for (port in GeneratedWorld.ports) {
            if (!port.touches(minX, minY, minX + CHUNK_SIZE - 1, minY + CHUNK_SIZE - 1, SCENERY_MARGIN)) continue
            for (piece in PortLayout.pieces(port)) {
                if (piece.x shr CHUNK_SHIFT != chunk.x || piece.y shr CHUNK_SHIFT != chunk.y) continue
                val shape = ObjectShape.forId(piece.shape) ?: continue
                chunk.addGeneratedObject(GameObject(piece.loc, shape, piece.rotation, piece.x, piece.y, piece.level))
            }
        }
    }

    fun landingTile(site: PortSite): Tile = Tile.of(site.x(PortLayout.LANDING_FORWARD, 0), site.y(PortLayout.LANDING_FORWARD, 0), GROUND_LEVEL)

    fun refreshBoats(site: PortSite) {
        val port = active[site.name] ?: return
        val docked = BoatStore.dockedAt(site.name).sortedBy { it.id }
        port.boats.keys.filter { id -> docked.none { it.id == id } }.forEach { id -> port.boats.remove(id)?.finish() }
        docked.forEachIndexed { slot, boat ->
            if (port.boats.containsKey(boat.id)) return@forEachIndexed
            val (x, y, heading) = site.berth(boat.type, slot)
            if (!BoatVisuals.fits(boat, x, y, heading)) return@forEachIndexed
            port.boats[boat.id] = BoatVisuals.spawn(boat, x, y, heading)
        }
    }

    private fun staffTile(site: PortSite, forward: Int, side: Int): Tile = Tile.of(site.x(forward, side), site.y(forward, side), GROUND_LEVEL)

    private fun activate(site: PortSite) {
        val port = ActivePort(site)
        if (active.putIfAbsent(site.name, port) != null) return
        port.npcs.add(PortStaffNPC(Npc.sailing_shipwright, staffTile(site, PortLayout.SHIPWRIGHT_FORWARD, PortLayout.SHIPWRIGHT_SIDE), PortRole.SHIPWRIGHT, site.name))
        port.npcs.add(PortStaffNPC(Npc.sailing_port_master, staffTile(site, PortLayout.PORT_MASTER_FORWARD, PortLayout.PORT_MASTER_SIDE), PortRole.PORT_MASTER, site.name))
        port.merchant = World.spawnNPC(MERCHANT_NPC, staffTile(site, PortLayout.MERCHANT_FORWARD, PortLayout.MERCHANT_SIDE), true) as? MerchantNPC
        refreshBoats(site)
    }

    private fun deactivate(port: ActivePort) {
        if (active.remove(port.site.name, port).not()) return
        port.npcs.forEach { it.finish() }
        port.boats.values.forEach { it.finish() }
        port.merchant?.finish()
    }

    fun tick() {
        val players = World.players.filter { it.hasStarted() && !it.hasFinished() && it.plane == GROUND_LEVEL }
        players.forEach { player -> PortSites.near(player.x, player.y, ACTIVATE_RADIUS).forEach(::activate) }
        active.values.toList().forEach { port ->
            if (players.none { maxOf(kotlin.math.abs(it.x - port.site.shoreX), kotlin.math.abs(it.y - port.site.shoreY)) <= DEACTIVATE_RADIUS }) deactivate(port)
        }
    }

    fun warmUp() {
        thread(name = "port-warmup", isDaemon = true) { runCatching { PortSites.all } }
    }
}

@ServerStartupEvent
fun startPorts() {
    if (!EnvVars.generateMaps) return
    Ports.warmUp()
    WorldTasks.scheduleTimer(CHECK_TICKS, CHECK_TICKS) {
        runCatching { Ports.tick() }
        true
    }
}
