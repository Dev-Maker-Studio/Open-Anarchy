package org.darkan.core.port

import org.darkan.core.Logger.logInfo
import org.darkan.core.city.City
import org.darkan.core.city.CityPlanner
import org.darkan.core.map.WorldWindow
import world.gregs.voidps.cache.source.codec.WorldGenerator
import world.gregs.voidps.cache.source.codec.WorldGenerator.Biome
import java.util.Random
import kotlin.math.abs

object PortPlanner {
    private const val NAME_PREFIX = "Port "
    private const val REACH = 420
    private const val OVERHANG = 2
    private const val INLAND_PROBE = 3
    private const val INLAND_STEP = 3
    private const val SEA_MARGIN = 4
    private const val SEA_AHEAD = 12
    private const val SEA_STEP = 2
    private const val CLEAR_MARGIN = 6
    private const val CITY_MARGIN = 20
    private const val SITE_MARGIN = 30
    private const val EDGE_MARGIN = 48
    private const val PORT_GAP = 90
    private const val NAME_ATTEMPTS = 64
    private const val SEED_SALT = 0x504F5254L
    private const val SEED_STEP_X = 0x9E3779B97F4A7C15uL
    private const val SEED_STEP_Y = 0xC2B2AE3D27D4EB4FuL
    private val DIRECTIONS = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    private val OFFSETS = listOf(0, 30, -30, 60, -60, 90, -90, 120, -120)
    private val SHORE_BIOMES = setOf(Biome.PLAINS, Biome.DESERT, Biome.FOREST, Biome.WILDERNESS, Biome.WINTER)

    fun plan(generator: WorldGenerator, cities: List<City>, worldSeed: Long): List<PortPlan> {
        val blocked = generator.caveSites().map { Triple(it.first, it.second, WorldGenerator.CAVE_SIZE) } +
            generator.godwarsSites().map { Triple(it.x, it.y, WorldGenerator.GODWARS_SIZE) }
        val names = cities.mapTo(HashSet()) { it.name }
        val ports = ArrayList<PortPlan>()
        for (centre in generator.oceanCentres()) {
            val seed = worldSeed xor SEED_SALT xor (centre.cellX * SEED_STEP_X.toLong()) xor (centre.cellY * SEED_STEP_Y.toLong())
            val random = Random(seed)
            val found = DIRECTIONS.shuffled(random).firstNotNullOfOrNull { walk ->
                OFFSETS.firstNotNullOfOrNull { offset -> shore(generator, cities, blocked, ports, centre.x - walk.second * offset, centre.y + walk.first * offset, walk) }
            } ?: continue
            val name = name(seed, names)
            ports += PortPlan(name.lowercase().replace(' ', '_'), name, seed, found.x, found.y, found.dirX, found.dirY)
        }
        logInfo("Planned ${ports.size} ports for ${generator.oceanCentres().size} oceans")
        return ports
    }

    private fun name(seed: Long, used: MutableSet<String>): String {
        for (attempt in 0 until NAME_ATTEMPTS) {
            val name = NAME_PREFIX + CityPlanner.seededName(seed + attempt)
            if (used.add(name) && used.add(name.removePrefix(NAME_PREFIX))) return name
        }
        return NAME_PREFIX + CityPlanner.seededName(seed) + " " + used.size
    }

    private fun shore(
        generator: WorldGenerator, cities: List<City>, blocked: List<Triple<Int, Int, Int>>, ports: List<PortPlan>, startX: Int, startY: Int, walk: Pair<Int, Int>
    ): PortPlan? {
        var x = startX
        var y = startY
        var sea = false
        var steps = 0
        while (steps++ < REACH) {
            if (!inside(x, y)) return null
            if (generator.seaAt(x, y)) sea = true
            else if (sea && generator.biomeAt(x, y) != Biome.OCEAN) break
            x += walk.first
            y += walk.second
        }
        if (steps >= REACH || !sea) return null
        val plan = PortPlan("", "", 0, x - walk.first * OVERHANG, y - walk.second * OVERHANG, -walk.first, -walk.second)
        return plan.takeIf { suitable(generator, cities, blocked, ports, it) }
    }

    private fun inside(x: Int, y: Int): Boolean = x in EDGE_MARGIN until WorldWindow.WINDOW_TILES - EDGE_MARGIN && y in EDGE_MARGIN until WorldWindow.WINDOW_TILES - EDGE_MARGIN

    private fun suitable(generator: WorldGenerator, cities: List<City>, blocked: List<Triple<Int, Int, Int>>, ports: List<PortPlan>, plan: PortPlan): Boolean {
        if (!inside(plan.minX - SITE_MARGIN, plan.minY - SITE_MARGIN) || !inside(plan.maxX + SITE_MARGIN, plan.maxY + SITE_MARGIN)) return false
        if (!generator.inArea(plan.minX / WorldWindow.REGION_TILES, plan.minY / WorldWindow.REGION_TILES)) return false
        if (!generator.inArea(plan.maxX / WorldWindow.REGION_TILES, plan.maxY / WorldWindow.REGION_TILES)) return false
        if (ports.any { maxOf(abs(it.x - plan.x), abs(it.y - plan.y)) < PORT_GAP }) return false
        val behind = -PortPlan.QUAY_DEPTH + 1 - INLAND_PROBE
        for (side in -PortPlan.QUAY_HALF..PortPlan.QUAY_HALF step INLAND_STEP) {
            val x = plan.x(behind, side)
            val y = plan.y(behind, side)
            if (!generator.dryAt(x, y) || generator.biomeAt(x, y) !in SHORE_BIOMES) return false
        }
        for (forward in OVERHANG + 1..PortPlan.PIER_LENGTH + SEA_AHEAD step SEA_STEP) {
            for (side in -PortPlan.QUAY_HALF - SEA_MARGIN..PortPlan.QUAY_HALF + SEA_MARGIN step SEA_STEP) {
                if (!generator.seaAt(plan.x(forward, side), plan.y(forward, side))) return false
            }
        }
        if (cities.any { it.touches(plan.minX, plan.minY, plan.maxX, plan.maxY, CITY_MARGIN) }) return false
        if (blocked.any { (bx, by, size) -> plan.touches(bx, by, bx + size, by + size, SITE_MARGIN) }) return false
        return !generator.occupied(plan.minX - CLEAR_MARGIN, plan.minY - CLEAR_MARGIN, plan.maxX + CLEAR_MARGIN, plan.maxY + CLEAR_MARGIN)
    }
}
