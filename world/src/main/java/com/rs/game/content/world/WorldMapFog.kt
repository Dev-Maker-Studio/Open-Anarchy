package com.rs.game.content.world

import com.rs.game.model.entity.player.Player
import com.rs.plugin.annotations.ServerStartupEvent
import com.rs.plugin.kts.onChunkEnter
import com.rs.plugin.kts.onLogin
import org.darkan.core.gameval.gen.Varp
import org.darkan.core.cache.WorldMapImage
import org.darkan.core.map.WorldWindow
import world.gregs.voidps.cache.definition.data.MapDefinition

private const val FOG_CELL_TILES = 256
private const val FOG_CELLS_PER_ROW = 60
private const val FOG_REVEAL_RADIUS_TILES = 100
private const val VARP_BITS = 32
private const val FOG_VARP_COUNT = (FOG_CELLS_PER_ROW * FOG_CELLS_PER_ROW + VARP_BITS - 1) / VARP_BITS
private const val LEGACY_CELLS_PER_ROW = WorldWindow.MAP_TILES / FOG_CELL_TILES
private const val LEGACY_CELL_OFFSET = (WorldWindow.MAP_ORIGIN + FOG_CELL_TILES - 1) / FOG_CELL_TILES
private const val FOG_ORIGIN = WorldWindow.MAP_ORIGIN - LEGACY_CELL_OFFSET * FOG_CELL_TILES
private const val FOG_AREA_TILES = FOG_CELLS_PER_ROW * FOG_CELL_TILES

private val FOG_VARPS = IntArray(FOG_VARP_COUNT) { Varp.worldmap_sector_fog_0 + it }

private val LEGACY_FOG_VARPS = intArrayOf(
    Varp.worldmap_fog_0, Varp.worldmap_fog_1, Varp.worldmap_fog_2, Varp.worldmap_fog_3,
    Varp.worldmap_fog_4, Varp.worldmap_fog_5, Varp.worldmap_fog_6, Varp.worldmap_fog_7,
)

@ServerStartupEvent
fun mapWorldMapFog() {
    onLogin { (player) ->
        moveLegacyFog(player)
        revealFog(player)
    }
    onChunkEnter { e -> e.player?.let(::revealFog) }
}

private fun revealFog(player: Player) {
    revealWorldMapFog(player, player.x, player.y, FOG_REVEAL_RADIUS_TILES)
    WorldMapImage.markVisited(player.x / MapDefinition.SIZE, player.y / MapDefinition.SIZE)
}

fun revealWorldMapFog(player: Player, centreX: Int, centreY: Int, radius: Int) {
    val x = centreX - FOG_ORIGIN
    val y = centreY - FOG_ORIGIN
    if (x !in 0 until FOG_AREA_TILES || y !in 0 until FOG_AREA_TILES)
        return
    for (cellY in fogCell(y - radius)..fogCell(y + radius)) {
        for (cellX in fogCell(x - radius)..fogCell(x + radius))
            revealCell(player, cellX, cellY)
    }
}

private fun revealCell(player: Player, cellX: Int, cellY: Int) {
    val cell = cellY * FOG_CELLS_PER_ROW + cellX
    val varp = FOG_VARPS[cell / VARP_BITS]
    val bit = 1 shl (cell % VARP_BITS)
    val value = player.vars.getVar(varp)
    if (value and bit == 0)
        player.vars.saveVar(varp, value or bit)
}

private fun moveLegacyFog(player: Player) {
    for ((index, varp) in LEGACY_FOG_VARPS.withIndex()) {
        val value = player.vars.getVar(varp)
        if (value == 0) continue
        for (bit in 0 until VARP_BITS) {
            if (value and (1 shl bit) == 0) continue
            val cell = index * VARP_BITS + bit
            revealCell(player, cell % LEGACY_CELLS_PER_ROW + LEGACY_CELL_OFFSET, cell / LEGACY_CELLS_PER_ROW + LEGACY_CELL_OFFSET)
        }
        player.vars.saveVar(varp, 0)
    }
}

private fun fogCell(tile: Int) = (tile / FOG_CELL_TILES).coerceIn(0, FOG_CELLS_PER_ROW - 1)
