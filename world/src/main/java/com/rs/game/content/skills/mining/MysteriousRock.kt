package com.rs.game.content.skills.mining

import com.rs.plugin.annotations.ServerStartupEvent
import com.rs.plugin.kts.onObjectClick
import org.darkan.core.gameval.gen.Loc

@ServerStartupEvent
fun mapMysteriousRock() {
    onObjectClick(Loc.mysterious_rock) { e -> e.player.actionManager.setAction(Mining(RockType.MYSTERIOUS, e.obj)) }
}
