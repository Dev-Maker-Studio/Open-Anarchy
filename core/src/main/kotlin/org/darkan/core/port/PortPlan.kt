package org.darkan.core.port

import kotlin.math.abs

class PortPlan(val id: String, val name: String, val seed: Long, val x: Int, val y: Int, val dirX: Int, val dirY: Int) {
    val perpX: Int get() = -dirY
    val perpY: Int get() = dirX

    val minX: Int = minOf(x(-QUAY_DEPTH + 1, -QUAY_HALF), x(PIER_LENGTH, QUAY_HALF))
    val minY: Int = minOf(y(-QUAY_DEPTH + 1, -QUAY_HALF), y(PIER_LENGTH, QUAY_HALF))
    val maxX: Int = maxOf(x(-QUAY_DEPTH + 1, -QUAY_HALF), x(PIER_LENGTH, QUAY_HALF))
    val maxY: Int = maxOf(y(-QUAY_DEPTH + 1, -QUAY_HALF), y(PIER_LENGTH, QUAY_HALF))

    fun x(forward: Int, side: Int): Int = x + dirX * forward + perpX * side

    fun y(forward: Int, side: Int): Int = y + dirY * forward + perpY * side

    fun forward(tileX: Int, tileY: Int): Int = (tileX - x) * dirX + (tileY - y) * dirY

    fun side(tileX: Int, tileY: Int): Int = (tileX - x) * perpX + (tileY - y) * perpY

    fun onQuay(tileX: Int, tileY: Int): Boolean = forward(tileX, tileY) in -QUAY_DEPTH + 1..0 && abs(side(tileX, tileY)) <= QUAY_HALF

    fun onPier(tileX: Int, tileY: Int): Boolean {
        val side = side(tileX, tileY)
        return forward(tileX, tileY) in 1..PIER_LENGTH && PIERS.any { abs(side - it) <= PIER_HALF }
    }

    fun decked(tileX: Int, tileY: Int): Boolean = onQuay(tileX, tileY) || onPier(tileX, tileY)

    fun covers(tileX: Int, tileY: Int, margin: Int = 0): Boolean = touches(tileX, tileY, tileX, tileY, margin)

    fun touches(minX: Int, minY: Int, maxX: Int, maxY: Int, margin: Int = 0): Boolean =
        maxX >= this.minX - margin && minX <= this.maxX + margin && maxY >= this.minY - margin && minY <= this.maxY + margin

    fun inlandDistance(tileX: Int, tileY: Int): Int {
        val behind = -QUAY_DEPTH + 1 - forward(tileX, tileY)
        val beside = abs(side(tileX, tileY)) - QUAY_HALF
        return maxOf(behind, beside)
    }

    companion object {
        const val QUAY_DEPTH = 9
        const val QUAY_HALF = 14
        const val PIER_LENGTH = 14
        const val PIER_HALF = 1
        const val PIER_SPACING = 10
        val PIERS = intArrayOf(-PIER_SPACING, 0, PIER_SPACING)
        val BERTH_LANES = intArrayOf(PIER_SPACING / 2, -PIER_SPACING / 2, PIER_SPACING + PIER_SPACING / 2, -PIER_SPACING - PIER_SPACING / 2)
    }
}
