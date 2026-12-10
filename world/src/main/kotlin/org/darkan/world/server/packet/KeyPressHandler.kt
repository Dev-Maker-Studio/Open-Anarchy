package org.darkan.world.server.packet

import com.rs.game.content.interfacehandlers.openWorldMap
import com.rs.game.model.entity.player.Player
import org.darkan.core.net.prot.packet.KeyPress
import org.darkan.core.net.prot.handler.PacketHandler

/**
 * The keys the world acts on. Escape closes what is open. F6 to F10 are the hotkeys a game controller is mapped to on the
 * play page (its buttons become these keys there), and work from a keyboard as well: the side tab to the left and to the
 * right of the open one, quick prayers, run, and the world map.
 */
class KeyPressHandler : PacketHandler<Player, KeyPress> {
    override suspend fun handle(player: Player, packet: KeyPress) {
        player.refreshIdleTime()
        when (packet.keyCode) {
            ESCAPE -> {
                if (player.interfaceManager.containsScreenInter())
                    player.closeInterfaces()
                if (player.tempAttribs.removeB("worldMap"))
                    player.packets.sendVarc(622, 0)
            }
            F6 -> player.packets.sendRunScript(TAB_STEP_SCRIPT, -1)
            F7 -> player.packets.sendRunScript(TAB_STEP_SCRIPT, 1)
            F8 -> player.prayer.switchQuickPrayers()
            F9 -> {
                player.toggleRun(!player.isResting)
                if (player.isResting) player.stopAll()
            }
            F10 -> openWorldMap(player)
        }
    }

    private companion object {
        const val F6 = 6
        const val F7 = 7
        const val F8 = 8
        const val F9 = 9
        const val F10 = 10
        const val ESCAPE = 13
        /** `[clientscript,pad_tab_step]` in the cache source. */
        const val TAB_STEP_SCRIPT = 6751
    }
}
