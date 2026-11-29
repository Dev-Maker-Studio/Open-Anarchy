package com.rs.game.content.world.generated

import com.rs.game.World
import com.rs.plugin.annotations.ServerStartupEvent
import com.rs.plugin.kts.onObjectClick
import com.rs.utils.Ticks
import org.darkan.core.cache.ItemDefinitions
import org.darkan.core.gameval.gen.Loc
import org.darkan.core.gameval.gen.Obj
import org.darkan.core.gameval.gen.Seq

private val RESPAWN_TICKS = Ticks.fromMinutes(2)
private val HERBS = mapOf(Loc.ranarr_plant to Obj.unidentified_ranarr, Loc.kwuarm_plant to Obj.unidentified_kwuarm)

@ServerStartupEvent
fun mapRanarrPlants() {
    onObjectClick(*HERBS.keys.toTypedArray()) { (player, obj) ->
        val herb = HERBS.getValue(obj.id)
        val name = ItemDefinitions.getDefs(herb).name.lowercase()
        if (!player.inventory.hasFreeSlots()) {
            player.sendMessage("You do not have enough inventory space to pick the $name.")
            return@onObjectClick
        }
        player.anim(Seq.seq_827)
        player.lock(1)
        player.inventory.addItem(herb, 1)
        player.sendMessage("You pick a $name.", true)
        World.removeObjectTemporary(obj, RESPAWN_TICKS)
    }
}
