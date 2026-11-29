package com.rs.game.content.skills.sailing

import org.darkan.core.EnvVars
import org.darkan.core.map.GeneratedWorld
import org.darkan.core.map.WorldWindow
import org.darkan.core.port.PortPlan
import world.gregs.voidps.cache.source.codec.WorldGenerator
import world.gregs.voidps.cache.source.codec.WorldGenerator.Biome
import world.gregs.voidps.cache.source.codec.WorldGenerator.Liquid
import kotlin.math.abs
import kotlin.math.atan2

enum class PortKind { OCEAN }

class PortSite(val plan: PortPlan, val threatLevel: Int) {
    val name: String get() = plan.name
    val shoreX: Int get() = plan.x
    val shoreY: Int get() = plan.y
    val dirX: Int get() = plan.dirX
    val dirY: Int get() = plan.dirY
    val kind: PortKind get() = PortKind.OCEAN

    val awayHeading: Int get() = Math.floorMod(Math.toDegrees(atan2(dirX.toDouble(), dirY.toDouble())).toInt(), FULL_TURN)

    fun x(forward: Int, side: Int): Int = plan.x(forward, side)

    fun y(forward: Int, side: Int): Int = plan.y(forward, side)

    fun inZone(tileX: Int, tileY: Int, margin: Int = 0): Boolean = abs(tileX - shoreX) <= PortSites.ZONE_RADIUS + margin && abs(tileY - shoreY) <= PortSites.ZONE_RADIUS + margin

    fun berth(type: BoatType, slot: Int): Triple<Int, Int, Int> {
        val lane = PortPlan.BERTH_LANES[slot % PortPlan.BERTH_LANES.size]
        val row = slot / PortPlan.BERTH_LANES.size
        val forward = PortSites.BERTH_BASE + type.length / 2 + row * (type.length + PortSites.BERTH_GAP)
        return Triple(x(forward, lane), y(forward, lane), awayHeading)
    }

    fun sailingLevel(): Int = (threatLevel * PortSites.LEVEL_PER_THREAT).coerceAtMost(PortSites.MAX_PORT_LEVEL)

    fun asPort(): Port = Port(name, shoreX, shoreY, sailingLevel(), threatLevel)

    private companion object {
        const val FULL_TURN = 360
    }
}

object PortSites {
    const val ZONE_RADIUS = 22
    const val BERTH_BASE = 2
    const val BERTH_GAP = 2
    const val LEVEL_PER_THREAT = 2
    const val MAX_PORT_LEVEL = 99
    private const val REGION_TILES = 64
    private const val TILES_PER_LEVEL = 200

    private val generator: WorldGenerator get() = GeneratedWorld.generator
    private val sectorX get() = GeneratedWorld.windowX
    private val sectorY get() = GeneratedWorld.windowY

    val all: List<PortSite> by lazy { if (enabled) GeneratedWorld.ports.map { PortSite(it, levelAt(it.x, it.y)) } else emptyList() }

    private val named: Map<String, PortSite> by lazy { all.associateBy { it.name } }

    val sector: String get() = sectorName(sectorX, sectorY)

    val enabled: Boolean get() = EnvVars.generateMaps

    fun near(x: Int, y: Int, radius: Int): List<PortSite> = all.filter { abs(it.shoreX - x) <= radius && abs(it.shoreY - y) <= radius }

    fun nearest(x: Int, y: Int, radius: Int): PortSite? =
        near(x, y, radius).minByOrNull { maxOf(abs(it.shoreX - x), abs(it.shoreY - y)) }

    fun byName(name: String): PortSite? = named[name]

    fun zoneTouches(minX: Int, minY: Int, maxX: Int, maxY: Int): Boolean =
        all.any { maxX >= it.shoreX - ZONE_RADIUS && minX <= it.shoreX + ZONE_RADIUS && maxY >= it.shoreY - ZONE_RADIUS && minY <= it.shoreY + ZONE_RADIUS }

    fun inZone(x: Int, y: Int): Boolean = zoneTouches(x, y, x, y)

    fun isWater(x: Int, y: Int): Boolean = generator.liquidTileAt(x, y) == Liquid.WATER

    fun sailable(x: Int, y: Int): Boolean = inGenerated(x, y) && isWater(x, y)

    fun generatedAt(x: Int, y: Int): Boolean = inGenerated(x, y)

    fun biomeAt(x: Int, y: Int): Biome = generator.biomeAt(x, y)

    fun levelAt(x: Int, y: Int): Int = 1 + maxOf(
        abs(WorldWindow.origin(sectorX) + x - WorldGenerator.ORIGIN_X),
        abs(WorldWindow.origin(sectorY) + y - WorldGenerator.ORIGIN_Y)
    ) / TILES_PER_LEVEL

    private fun inGenerated(x: Int, y: Int): Boolean =
        x in 0 until WorldWindow.WINDOW_TILES && y in 0 until WorldWindow.WINDOW_TILES && generator.inArea(Math.floorDiv(x, REGION_TILES), Math.floorDiv(y, REGION_TILES))
}
