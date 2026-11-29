package org.darkan.core.river

import org.darkan.core.Logger.logInfo
import org.darkan.core.map.WorldWindow
import world.gregs.voidps.cache.source.codec.RoadNetwork
import world.gregs.voidps.cache.source.codec.WorldGenerator
import world.gregs.voidps.cache.source.codec.WorldGenerator.Biome
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

object RiverPlanner {

    class Zone(val x: Int, val y: Int, val radius: Int)

    private class Node(val cell: Int, val score: Float) : Comparable<Node> {
        override fun compareTo(other: Node): Int = if (score != other.score) score.compareTo(other.score) else cell.compareTo(other.cell)
    }

    private const val CELL = 16
    private const val SIDE = WorldWindow.WINDOW_TILES / CELL + 1
    private const val EDGE_CELLS = 4
    private const val SEARCH_MARGIN = 60
    private const val UNKNOWN: Byte = -1
    private const val LAND: Byte = 0
    private const val ROUGH: Byte = 1
    private const val OCEAN: Byte = 2
    private const val BLOCKED: Byte = 3
    private const val LAND_COST = 1f
    private const val ROUGH_COST = 30f
    private const val FOREIGN_COST = 80f
    private const val FOREIGN_NEAR_COST = 10f
    private const val FOREIGN_REACH = 2
    private const val ROAD_COST = 60f
    private const val ROAD_NEAR_COST = 12f
    private const val USED_COST = 40f
    private const val WANDER = 1.2f
    private const val WANDER_MASK = 0xFF
    private const val HASH_X = 73856093
    private const val HASH_Y = 19349663
    private const val DIAGONAL = 1.4142f
    private const val DECIMATE = 3
    private const val SMOOTHING = 3
    private const val QUARTER = 0.25
    private const val TWO_OPT_ROUNDS = 200
    private const val ARM_MARGIN = 8
    private const val BRIDGE_SEARCH = 400
    private const val BRIDGE_STRAIGHT = 10
    private const val BRIDGE_MIN_ALONG = 140
    private const val BRIDGE_END_MARGIN = 60
    private const val BRIDGE_GAP = 120
    private const val BRIDGE_CUT = 48.0
    private const val BRIDGE_CLEAR_CELLS = 3
    private const val BRIDGE_DRY_REACH = 30
    private const val BRIDGE_DRY_STEP = 6
    private const val LANE_CENTRE = 1.0
    private const val HALF_TILE = 0.5
    private val NEIGHBOURS = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1, 1 to 1, 1 to -1, -1 to 1, -1 to -1)
    private val ROUGH_BIOMES = setOf(Biome.MOUNTAIN, Biome.VOLCANO, Biome.RUNE_ESSENCE)

    fun plan(generator: WorldGenerator, originX: Int, originY: Int, zones: List<Zone>): RiverSystem {
        val centres = generator.oceanCentres()
        if (centres.size < 2) return RiverSystem.NONE
        val field = Field(generator, originX, originY, zones, centres)
        val order = tour(centres)
        val rivers = ArrayList<River>()
        val bridges = ArrayList<BridgePlan>()
        val legs = if (order.size == 2) 1 else order.size
        for (leg in 0 until legs) {
            val from = order[leg]
            val to = order[(leg + 1) % order.size]
            val route = field.route(from, to)
            val line = smooth(route.map { doubleArrayOf(centre(it / SIDE), centre(it % SIDE)) })
            rivers += River(from, to, field.bridged(line, bridges))
            field.claim(route)
        }
        logInfo("Planned ${rivers.size} rivers joining ${centres.size} oceans, with ${bridges.size} bridges")
        return RiverSystem(rivers, bridges)
    }

    private fun centre(cell: Int): Double = cell * CELL + CELL / 2.0

    private fun tour(centres: List<WorldGenerator.OceanCentre>): IntArray {
        val count = centres.size
        fun distance(a: Int, b: Int) = hypot((centres[a].x - centres[b].x).toDouble(), (centres[a].y - centres[b].y).toDouble())
        val visited = BooleanArray(count)
        val order = IntArray(count)
        visited[0] = true
        for (step in 1 until count) {
            val last = order[step - 1]
            val next = (0 until count).filter { !visited[it] }.minBy { distance(last, it) }
            visited[next] = true
            order[step] = next
        }
        if (count < 4) return order
        repeat(TWO_OPT_ROUNDS) {
            var improved = false
            for (first in 0 until count - 1) {
                for (second in first + 2 until count) {
                    if (first == 0 && second == count - 1) continue
                    val a = order[first]
                    val b = order[first + 1]
                    val c = order[second]
                    val d = order[(second + 1) % count]
                    if (distance(a, c) + distance(b, d) + 1.0e-6 < distance(a, b) + distance(c, d)) {
                        order.reverse(first + 1, second + 1)
                        improved = true
                    }
                }
            }
            if (!improved) return order
        }
        return order
    }

    private fun smooth(line: List<DoubleArray>): MutableList<DoubleArray> {
        var points = line.filterIndexed { index, _ -> index % DECIMATE == 0 || index == line.size - 1 }
        repeat(SMOOTHING) {
            val next = ArrayList<DoubleArray>(points.size * 2)
            next += points.first()
            for (index in 0 until points.size - 1) {
                val a = points[index]
                val b = points[index + 1]
                next += doubleArrayOf(a[0] + (b[0] - a[0]) * QUARTER, a[1] + (b[1] - a[1]) * QUARTER)
                next += doubleArrayOf(b[0] + (a[0] - b[0]) * QUARTER, b[1] + (a[1] - b[1]) * QUARTER)
            }
            next += points.last()
            points = next
        }
        return points.toMutableList()
    }

    private class Field(
        private val generator: WorldGenerator,
        private val originX: Int,
        private val originY: Int,
        private val zones: List<Zone>,
        private val centres: List<WorldGenerator.OceanCentre>
    ) {
        private val kinds = ByteArray(SIDE * SIDE) { UNKNOWN }
        private val owners = IntArray(SIDE * SIDE) { -1 }
        private val used = BooleanArray(SIDE * SIDE)
        private val road = BooleanArray(SIDE * SIDE)
        private val roadNear = BooleanArray(SIDE * SIDE)
        private val arms: List<RoadNetwork.Arm> = generator.roadArms()

        init {
            for (arm in arms) {
                for (along in 0 until arm.length) {
                    val (x, y) = arm.tile(along, arm.offsets[along].toInt())
                    val cellX = (x - originX) / CELL
                    val cellY = (y - originY) / CELL
                    if (cellX !in 0 until SIDE || cellY !in 0 until SIDE) continue
                    road[cellX * SIDE + cellY] = true
                    for ((dx, dy) in NEIGHBOURS) {
                        if (cellX + dx in 0 until SIDE && cellY + dy in 0 until SIDE) roadNear[(cellX + dx) * SIDE + cellY + dy] = true
                    }
                }
            }
        }

        private fun kind(cellX: Int, cellY: Int): Byte {
            if (cellX !in 0 until SIDE || cellY !in 0 until SIDE) return BLOCKED
            val cell = cellX * SIDE + cellY
            if (kinds[cell] != UNKNOWN) return kinds[cell]
            val x = cellX * CELL + CELL / 2
            val y = cellY * CELL + CELL / 2
            val biome = generator.biomeAt(x, y)
            val kind = when {
                biome == Biome.OCEAN -> {
                    owners[cell] = centres.indices.minBy { hypot((centres[it].x - x).toDouble(), (centres[it].y - y).toDouble()) }
                    OCEAN
                }
                cellX < EDGE_CELLS || cellY < EDGE_CELLS || cellX >= SIDE - EDGE_CELLS || cellY >= SIDE - EDGE_CELLS -> BLOCKED
                zones.any { abs(it.x - x) <= it.radius && abs(it.y - y) <= it.radius } -> BLOCKED
                biome in ROUGH_BIOMES -> ROUGH
                else -> LAND
            }
            kinds[cell] = kind
            return kind
        }

        private fun foreign(cellX: Int, cellY: Int, from: Int, to: Int): Boolean {
            if (kind(cellX, cellY) != OCEAN) return false
            val owner = owners[cellX * SIDE + cellY]
            return owner != from && owner != to
        }

        private fun cost(cellX: Int, cellY: Int, from: Int, to: Int): Float {
            val kind = kind(cellX, cellY)
            if (kind == BLOCKED) return Float.POSITIVE_INFINITY
            val cell = cellX * SIDE + cellY
            if (kind == OCEAN) return if (foreign(cellX, cellY, from, to)) FOREIGN_COST else LAND_COST
            var cost = if (kind == ROUGH) ROUGH_COST else LAND_COST
            if (road[cell]) cost += ROAD_COST else if (roadNear[cell]) cost += ROAD_NEAR_COST
            if (used[cell]) cost += USED_COST
            if (NEIGHBOURS.any { (dx, dy) -> foreign(cellX + dx * FOREIGN_REACH, cellY + dy * FOREIGN_REACH, from, to) }) cost += FOREIGN_NEAR_COST
            return cost + ((cellX * HASH_X xor cellY * HASH_Y) and WANDER_MASK) * WANDER / WANDER_MASK
        }

        fun claim(route: List<Int>) {
            for (cell in route) {
                val cellX = cell / SIDE
                val cellY = cell % SIDE
                for (dx in -1..1) for (dy in -1..1) {
                    if (cellX + dx in 0 until SIDE && cellY + dy in 0 until SIDE) used[(cellX + dx) * SIDE + cellY + dy] = true
                }
            }
        }

        fun route(from: Int, to: Int): List<Int> {
            val startX = (centres[from].x / CELL).coerceIn(0, SIDE - 1)
            val startY = (centres[from].y / CELL).coerceIn(0, SIDE - 1)
            val goalX = (centres[to].x / CELL).coerceIn(0, SIDE - 1)
            val goalY = (centres[to].y / CELL).coerceIn(0, SIDE - 1)
            val minX = maxOf(0, minOf(startX, goalX) - SEARCH_MARGIN)
            val minY = maxOf(0, minOf(startY, goalY) - SEARCH_MARGIN)
            val width = minOf(SIDE - 1, maxOf(startX, goalX) + SEARCH_MARGIN) - minX + 1
            val height = minOf(SIDE - 1, maxOf(startY, goalY) + SEARCH_MARGIN) - minY + 1
            val best = FloatArray(width * height) { Float.POSITIVE_INFINITY }
            val parent = IntArray(width * height) { -1 }
            val open = PriorityQueue<Node>()
            val start = (startX - minX) * height + startY - minY
            val goal = (goalX - minX) * height + goalY - minY
            best[start] = 0f
            open.add(Node(start, 0f))
            while (open.isNotEmpty()) {
                val node = open.poll()
                if (node.cell == goal) break
                val x = node.cell / height + minX
                val y = node.cell % height + minY
                val travelled = best[node.cell]
                if (node.score > travelled + hypot((x - goalX).toFloat(), (y - goalY).toFloat()) + 1.0e-3f) continue
                for ((dx, dy) in NEIGHBOURS) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx - minX !in 0 until width || ny - minY !in 0 until height) continue
                    val next = (nx - minX) * height + ny - minY
                    val step = if (next == goal) LAND_COST else cost(nx, ny, from, to)
                    if (step == Float.POSITIVE_INFINITY) continue
                    val total = travelled + step * if (dx != 0 && dy != 0) DIAGONAL else 1f
                    if (total >= best[next]) continue
                    best[next] = total
                    parent[next] = node.cell
                    open.add(Node(next, total + hypot((nx - goalX).toFloat(), (ny - goalY).toFloat())))
                }
            }
            if (parent[goal] == -1) return straight(startX, startY, goalX, goalY)
            val path = ArrayList<Int>()
            var cell = goal
            while (cell != -1) {
                path += (cell / height + minX) * SIDE + cell % height + minY
                cell = parent[cell]
            }
            return path.asReversed()
        }

        private fun straight(startX: Int, startY: Int, goalX: Int, goalY: Int): List<Int> {
            val steps = maxOf(abs(goalX - startX), abs(goalY - startY), 1)
            return (0..steps).map { step -> (startX + (goalX - startX) * step / steps) * SIDE + startY + (goalY - startY) * step / steps }
        }

        private fun side(arm: RoadNetwork.Arm, point: DoubleArray): Double? {
            val x = floor(point[0]).toInt() + originX
            val y = floor(point[1]).toInt() + originY
            val along = arm.along(x, y)
            if (along !in ARM_MARGIN until arm.length - ARM_MARGIN) return null
            val across = (if (arm.horizontal) point[1] + originY else point[0] + originX) - arm.lateral
            return across - (arm.offsets[along] + LANE_CENTRE)
        }

        fun bridged(line: MutableList<DoubleArray>, bridges: MutableList<BridgePlan>): List<RiverPoint> {
            val narrow = HashSet<DoubleArray>()
            for (arm in arms) {
                var index = 0
                while (index < line.size - 1) {
                    val here = side(arm, line[index])
                    val there = side(arm, line[index + 1])
                    if (here == null || there == null || here * there > 0 || here == 0.0 && there == 0.0) {
                        index++
                        continue
                    }
                    val crossing = arm.along(floor(line[index][0]).toInt() + originX, floor(line[index][1]).toInt() + originY)
                    val bridge = site(arm, crossing, bridges)
                    if (bridge == null) {
                        logInfo("River crosses the road near ${line[index][0].toInt()},${line[index][1].toInt()} with no room for a bridge")
                        index++
                        continue
                    }
                    bridges += bridge
                    val centreX = bridge.x + if (bridge.horizontal) HALF_TILE else LANE_CENTRE
                    val centreY = bridge.y + if (bridge.horizontal) LANE_CENTRE else HALF_TILE
                    val reach = BridgeLayout.APPROACH.toDouble()
                    val low = if (bridge.horizontal) doubleArrayOf(centreX, centreY - reach) else doubleArrayOf(centreX - reach, centreY)
                    val high = if (bridge.horizontal) doubleArrayOf(centreX, centreY + reach) else doubleArrayOf(centreX + reach, centreY)
                    val cut = line.indices.filter { it == index || it == index + 1 || hypot(line[it][0] - centreX, line[it][1] - centreY) < BRIDGE_CUT }
                    val first = cut.min()
                    val last = cut.max()
                    val entry = if (here < 0 || here == 0.0 && there > 0) low else high
                    val exit = if (entry === low) high else low
                    repeat(last - first + 1) { line.removeAt(first) }
                    line.add(first, exit)
                    line.add(first, entry)
                    narrow += entry
                    narrow += exit
                    index = first + 1
                }
            }
            return line.map { RiverPoint(it[0], it[1], if (it in narrow) RiverSystem.BRIDGE_HALF else RiverSystem.WIDE_HALF) }
        }

        private fun site(arm: RoadNetwork.Arm, crossing: Int, bridges: List<BridgePlan>): BridgePlan? {
            for (delta in 0..BRIDGE_SEARCH) {
                for (along in if (delta == 0) listOf(crossing) else listOf(crossing - delta, crossing + delta)) {
                    if (along < BRIDGE_MIN_ALONG || along >= arm.length - BRIDGE_END_MARGIN) continue
                    val offset = arm.offsets[along]
                    if ((along - BRIDGE_STRAIGHT..along + BRIDGE_STRAIGHT).any { arm.offsets[it] != offset }) continue
                    val (globalX, globalY) = arm.tile(along, offset.toInt())
                    val x = globalX - originX
                    val y = globalY - originY
                    if (bridges.any { abs(it.x - x) < BRIDGE_GAP && abs(it.y - y) < BRIDGE_GAP }) continue
                    if (!clear(x, y, arm.horizontal)) continue
                    return BridgePlan(x, y, arm.horizontal)
                }
            }
            return null
        }

        private fun clear(x: Int, y: Int, horizontal: Boolean): Boolean {
            val cellX = x / CELL
            val cellY = y / CELL
            for (dx in -BRIDGE_CLEAR_CELLS..BRIDGE_CLEAR_CELLS) for (dy in -BRIDGE_CLEAR_CELLS..BRIDGE_CLEAR_CELLS) {
                if (kind(cellX + dx, cellY + dy) != LAND) return false
            }
            for (far in -BRIDGE_DRY_REACH..BRIDGE_DRY_REACH step BRIDGE_DRY_STEP) for (near in -BRIDGE_DRY_STEP * 2..BRIDGE_DRY_STEP * 2 step BRIDGE_DRY_STEP) {
                val tileX = if (horizontal) x + near else x + far
                val tileY = if (horizontal) y + far else y + near
                if (generator.liquidTileAt(tileX, tileY) != null) return false
            }
            return true
        }
    }
}
