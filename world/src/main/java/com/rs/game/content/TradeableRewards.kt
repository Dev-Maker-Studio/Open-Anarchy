package com.rs.game.content

import com.rs.game.content.skills.construction.TreeRoot
import org.darkan.core.gameval.gen.Obj
import org.darkan.core.model.Item

object TradeableRewards {
    private val chargedOnly = setOf(
        Obj.rand_rapier_80_reward, Obj.rand_longsword_80_reward, Obj.rand_maul_80_reward, Obj.obj_18355, Obj.obj_18357,
        Obj.rand_kiteshield_80_melee_reward, Obj.rand_kiteshield_80_range_reward, Obj.rand_kiteshield_80_magic_reward,
    )
    private val tradeable = chargedOnly + Obj.rand_reward_bonecrusher + TreeRoot.entries.map { it.root }

    @JvmStatic
    fun isChargedOnly(itemId: Int): Boolean = itemId in chargedOnly

    @JvmStatic
    fun isTradeable(itemId: Int): Boolean = itemId in tradeable

    @JvmStatic
    fun refusal(item: Item, action: String): String =
        if (isChargedOnly(item.id) && item.getMetaData() != null) "Only a fully charged ${item.definitions.name} can be $action." else "That item can't be $action."
}
