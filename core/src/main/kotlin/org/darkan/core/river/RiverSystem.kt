package org.darkan.core.river

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

class RiverPoint(val x: Double, val y: Double, val half: Double)

class River(val from: Int, val to: Int, val points: List<RiverPoint>)

class RiverSystem(val rivers: List<River>, val bridges: List<BridgePlan>) {

    private class Segment(val ax: Double, val ay: Double, val ah: Double, val bx: Double, val by: Double, val bh: Double) {
        fun gap(x: Double, y: Double): Double {
            val dx = bx - ax
            val dy = by - ay
            val length = dx * dx + dy * dy
            val along = if (length == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / length).coerceIn(0.0, 1.0)
            return hypot(x - (ax + dx * along), y - (ay + dy * along)) - (ah + (bh - ah) * along)
        }
    }

    private val buckets: Map<Long, List<Segment>> = index()

    private fun index(): Map<Long, List<Segment>> {
        val found = HashMap<Long, MutableList<Segment>>()
        for (river in rivers) {
            for (index in 0 until river.points.size - 1) {
                val a = river.points[index]
                val b = river.points[index + 1]
                val segment = Segment(a.x, a.y, a.half, b.x, b.y, b.half)
                val reach = maxOf(a.half, b.half) + REACH
                for (bucketX in bucket(minOf(a.x, b.x) - reach)..bucket(maxOf(a.x, b.x) + reach)) {
                    for (bucketY in bucket(minOf(a.y, b.y) - reach)..bucket(maxOf(a.y, b.y) + reach)) {
                        found.getOrPut(key(bucketX, bucketY)) { ArrayList() }.add(segment)
                    }
                }
            }
        }
        return found
    }

    val empty: Boolean get() = rivers.isEmpty()

    fun gap(x: Double, y: Double): Double {
        val segments = buckets[key(bucket(x), bucket(y))] ?: return FAR
        var best = FAR
        for (segment in segments) {
            val gap = segment.gap(x, y)
            if (gap < best) best = gap
        }
        return best
    }

    fun wet(x: Int, y: Int): Boolean = gap(x.toDouble(), y.toDouble()) <= 0.0

    fun bridgeNear(x: Int, y: Int, reach: Int): BridgePlan? =
        bridges.firstOrNull { abs(it.x - x) <= reach && abs(it.y - y) <= reach }

    private fun bucket(value: Double): Int = floor(value / BUCKET).toInt()

    private fun key(bucketX: Int, bucketY: Int): Long = bucketX.toLong() shl KEY_SHIFT or (bucketY.toLong() and KEY_MASK)

    companion object {
        const val REACH = 24.0
        const val FAR = 1.0e9
        const val WIDE_HALF = 5.0
        const val BRIDGE_HALF = 3.5
        private const val BUCKET = 64.0
        private const val KEY_SHIFT = 32
        private const val KEY_MASK = 0xFFFFFFFFL
        val NONE = RiverSystem(emptyList(), emptyList())
    }
}
