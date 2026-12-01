package com.rs.game.ge

import com.rs.db.WorldDB
import com.rs.game.World
import com.rs.game.content.TradeableRewards
import com.rs.game.content.interfacehandlers.ItemSelectInventory
import com.rs.game.content.skills.summoning.Familiar
import com.rs.game.ge.Offer.State
import com.rs.game.model.entity.player.BotContainment
import com.rs.game.model.entity.player.Player
import com.rs.plugin.annotations.ServerStartupEvent
import com.rs.plugin.kts.getInteractionDistance
import com.rs.plugin.kts.onButtonClick
import com.rs.plugin.kts.onNpcClick
import com.rs.utils.ItemConfig
import com.rs.utils.copyItem
import org.darkan.core.Logger
import org.darkan.core.Utils
import org.darkan.core.cache.ItemDefinitions
import org.darkan.core.gameval.gen.Component
import org.darkan.core.gameval.gen.Interface
import org.darkan.core.gameval.gen.Inv
import org.darkan.core.gameval.gen.Obj
import org.darkan.core.gameval.gen.Sound
import org.darkan.core.gameval.gen.Varp
import org.darkan.core.model.IFEvents
import org.darkan.core.model.Item

private const val CLERK = "Grand Exchange clerk"
private const val CLERK_DISTANCE = 1
private const val LOCKED = "geLocked"
private const val COLLECTION_VIEW = "geCollectionView"
private const val NOTIFICATION_TIME = "GENotificationTime"
private const val NOTIFICATION_INTERVAL_MILLIS = 60_000L
private const val OFFER_UPDATED_JINGLE = 284
private const val NO_BOX = -1
private const val COLLECT_OPTIONS_PER_ITEM = 2
private const val PRICE_STEP_UP = 1.05
private const val PRICE_STEP_DOWN = 0.95

private const val VAR_ITEM = Varp.varp_1109
private const val VAR_AMOUNT = Varp.varp_1110
private const val VAR_PRICE = Varp.varp_1111
private const val VAR_SLOT = Varp.varp_1112
private const val VAR_SELLING = Varp.varp_1113
private const val VAR_GUIDE_PRICE = Varp.varp_1114

private val OFFER_INVS = intArrayOf(Inv.inv_523, Inv.inv_524, Inv.inv_525, Inv.inv_526, Inv.inv_527, Inv.inv_528)

private val BUY_BUTTONS = intArrayOf(
    Component.interface_105.component_105_31, Component.interface_105.component_105_47, Component.interface_105.component_105_63,
    Component.interface_105.component_105_82, Component.interface_105.component_105_101, Component.interface_105.component_105_120,
)
private val SELL_BUTTONS = intArrayOf(
    Component.interface_105.component_105_32, Component.interface_105.component_105_48, Component.interface_105.component_105_64,
    Component.interface_105.component_105_83, Component.interface_105.component_105_102, Component.interface_105.component_105_121,
)
private val OFFER_BOXES = intArrayOf(
    Component.interface_105.component_105_19, Component.interface_105.component_105_35, Component.interface_105.component_105_51,
    Component.interface_105.component_105_70, Component.interface_105.component_105_89, Component.interface_105.component_105_108,
)
private val COLLECTION_BOXES = intArrayOf(
    Component.interface_109.component_109_19, Component.interface_109.component_109_23, Component.interface_109.component_109_27,
    Component.interface_109.component_109_32, Component.interface_109.component_109_37, Component.interface_109.component_109_42,
)
private val COLLECT_BUTTONS = intArrayOf(Component.interface_105.component_105_206, Component.interface_105.component_105_208)

object GE {
    const val SLOTS_PER_PAGE = 6
    const val PAGES = 100
    const val MAX_OFFERS = SLOTS_PER_PAGE * PAGES

    enum class GrandExchangeType { BUYING, SELLING, ABORTED }

    enum class OfferType { BUY, SELL }

    private fun refused(player: Player): Boolean {
        if (BotContainment.refuseEconomy(player)) return true
        if (player.isIronMan) {
            player.sendMessage("Ironmen stand alone.")
            return true
        }
        return player.tempAttribs.getB(LOCKED)
    }

    private fun page(player: Player): Int = player.vars.getVar(Varp.stockmarket_page).coerceIn(0, PAGES - 1)

    private fun view(player: Player): IntArray =
        player.tempAttribs.getO<IntArray>(COLLECTION_VIEW) ?: IntArray(SLOTS_PER_PAGE) { page(player) * SLOTS_PER_PAGE + it }

    private fun boxAt(player: Player, slot: Int): Int? = view(player).getOrNull(slot)?.takeIf { it in 0 until MAX_OFFERS }

    private fun selectedBox(player: Player): Int? = boxAt(player, player.vars.getVar(VAR_SLOT))

    private fun setPage(player: Player, page: Int) {
        player.vars.setVar(Varp.stockmarket_page, page.coerceIn(0, PAGES - 1))
        updateGE(player)
    }

    private fun adjust(player: Player, varp: Int, change: (Int) -> Long) {
        player.vars.setVar(varp, change(player.vars.getVar(varp)).coerceIn(0, Int.MAX_VALUE.toLong()).toInt())
        player.soundEffect(Sound.sound_4041, false)
    }

    private fun addAmount(player: Player, step: Int) {
        if (player.vars.getVar(VAR_SELLING) == 1) {
            player.vars.setVar(VAR_AMOUNT, step)
            player.soundEffect(Sound.sound_4041, false)
        } else {
            adjust(player, VAR_AMOUNT) { it.toLong() + step }
        }
    }

    internal fun handleExchangeButton(player: Player, component: Int, opNum: Int) {
        if (refused(player)) return
        val vars = player.vars
        val buy = BUY_BUTTONS.indexOf(component)
        val sell = SELL_BUTTONS.indexOf(component)
        val box = OFFER_BOXES.indexOf(component)
        when {
            buy >= 0 -> {
                openBuy(player, buy)
                player.soundEffect(Sound.sound_2266, false)
            }
            sell >= 0 -> openSell(player, sell)
            box >= 0 -> clickBox(player, box, opNum != 1)
            component in COLLECT_BUTTONS -> collectItems(player, vars.getVar(VAR_SLOT), COLLECT_BUTTONS.indexOf(component), opNum == 1)
            else -> when (component) {
                Component.interface_105.page_previous -> setPage(player, page(player) - 1)
                Component.interface_105.page_next -> setPage(player, page(player) + 1)
                Component.interface_105.page_number -> player.sendInputInteger("Enter a page from 1 to $PAGES") { setPage(player, it - 1) }
                Component.interface_105.component_105_200 -> {
                    clickBox(player, vars.getVar(VAR_SLOT), true)
                    player.soundEffect(Sound.sound_4039, true)
                }
                Component.interface_105.component_105_128 -> {
                    open(player)
                    player.soundEffect(Sound.sound_2266, false)
                }
                Component.interface_105.component_105_155 -> adjust(player, VAR_AMOUNT) { it - 1L }
                Component.interface_105.component_105_157 -> adjust(player, VAR_AMOUNT) { it + 1L }
                Component.interface_105.component_105_160 -> addAmount(player, 1)
                Component.interface_105.component_105_162 -> addAmount(player, 10)
                Component.interface_105.component_105_164 -> addAmount(player, 100)
                Component.interface_105.component_105_166 ->
                    if (vars.getVar(VAR_SELLING) == 1) {
                        vars.setVar(VAR_AMOUNT, sellable(player, vars.getVar(VAR_ITEM)))
                        player.soundEffect(Sound.sound_4041, false)
                    } else {
                        addAmount(player, 1000)
                    }
                Component.interface_105.component_105_168 -> player.sendInputInteger("Enter amount") { vars.setVar(VAR_AMOUNT, it.coerceAtLeast(0)) }
                Component.interface_105.component_105_169 -> adjust(player, VAR_PRICE) { it - 1L }
                Component.interface_105.component_105_171 -> adjust(player, VAR_PRICE) { it + 1L }
                Component.interface_105.component_105_175 -> adjust(player, VAR_PRICE) { vars.getVar(VAR_GUIDE_PRICE).toLong() }
                Component.interface_105.component_105_179 -> adjust(player, VAR_PRICE) { (it * PRICE_STEP_UP).toLong() }
                Component.interface_105.component_105_181 -> adjust(player, VAR_PRICE) { (it * PRICE_STEP_DOWN).toLong() }
                Component.interface_105.component_105_177 -> player.sendInputInteger("Enter desired price") { vars.setVar(VAR_PRICE, it.coerceAtLeast(0)) }
                Component.interface_105.component_105_186 -> {
                    confirmOffer(player)
                    player.soundEffect(Sound.sound_4044, false)
                }
                Component.interface_105.component_105_190 -> {
                    player.packets.openGESearch()
                    player.soundEffect(Sound.sound_2266, false)
                }
                else -> Logger.debug(GE::class.java, "handleExchangeButton", "Unhandled GE button: ${Utils.componentIdFromHash(component)}")
            }
        }
    }

    internal fun handleCollectionButton(player: Player, component: Int, slotId: Int, opNum: Int) {
        if (refused(player)) return
        val slot = COLLECTION_BOXES.indexOf(component)
        if (slot < 0) {
            Logger.debug(GE::class.java, "handleCollectionButton", "Unhandled collection box button: ${Utils.componentIdFromHash(component)}, $slotId")
            return
        }
        collectItems(player, slot, slotId / COLLECT_OPTIONS_PER_ITEM, opNum == 1)
    }

    @JvmStatic
    fun handleSellInv(player: Player, slotId: Int, componentId: Int) {
        player.soundEffect(Sound.sound_4043, false)
        if (refused(player)) return
        if (componentId != Utils.componentIdFromHash(Component.interface_107.component_107_18)) return
        val item = player.inventory.getItem(slotId) ?: return
        if (item.getMetaData() != null) {
            player.sendMessage(TradeableRewards.refusal(item, "exchanged"))
            player.soundEffect(Sound.sound_2277, false)
            return
        }
        selectItem(player, if (item.definitions.isNoted()) item.definitions.getCertId() else item.id, item.amount)
    }

    @JvmStatic
    fun open(player: Player) {
        player.abortDialogue()
        resetVars(player)
        if (player.interfaceManager.containsInventoryInter()) player.interfaceManager.removeInventoryInterface()
        if (!player.interfaceManager.topOpen(Interface.interface_105)) player.interfaceManager.sendInterface(Interface.interface_105)
        player.tempAttribs.removeO<IntArray>(COLLECTION_VIEW)
        player.setCloseInterfacesEvent {
            player.abortDialogue()
            Familiar.sendLeftClickOption(player)
        }
        updateGE(player)
    }

    @JvmStatic
    fun openCollection(player: Player) {
        player.interfaceManager.sendInterface(Interface.interface_109)
        COLLECTION_BOXES.forEach { player.packets.setIFEvents(IFEvents(it, 0, 2).enableRightClickOptions(0, 1)) }
        player.tempAttribs.setO<IntArray>(COLLECTION_VIEW, collectable(player))
        player.setCloseInterfacesEvent {
            player.tempAttribs.removeO<IntArray>(COLLECTION_VIEW)
            updateGE(player)
        }
        updateGE(player)
    }

    private fun collectable(player: Player): IntArray {
        val boxes = player.geOffers.values.filter { it.hasItemsToCollect }.map { it.box }.sorted()
        return IntArray(SLOTS_PER_PAGE) { boxes.getOrElse(it) { NO_BOX } }
    }

    private fun refillCollection(player: Player) {
        val shown = player.tempAttribs.getO<IntArray>(COLLECTION_VIEW) ?: return
        if (shown.none { player.geOffers[it]?.hasItemsToCollect == true }) player.tempAttribs.setO<IntArray>(COLLECTION_VIEW, collectable(player))
    }

    private fun collectItems(player: Player, slot: Int, itemSlot: Int, noted: Boolean) {
        player.soundEffect(Sound.sound_4040, true)
        val box = boxAt(player, slot) ?: return
        val offer = player.geOffers[box] ?: return
        val original = offer.processedItems[itemSlot]?.copyItem() ?: return
        val item = original.copyItem()
        val defs = item.definitions
        if (noted && item.amount > 1 && !defs.isNoted() && defs.getCertId() != -1 && item.getMetaData() == null) item.id = defs.getCertId()
        if (!item.definitions.isStackable() && item.amount > player.inventory.freeSlots) item.amount = player.inventory.freeSlots
        if (item.amount <= 0 || !player.inventory.hasRoomFor(item)) {
            player.sendMessage("Not enough space in your inventory.")
            player.soundEffect(Sound.sound_2277, false)
            return
        }
        player.tempAttribs.setB(LOCKED, true)
        offer.processedItems.remove(Item(original.id, item.amount))
        val collected = {
            player.inventory.addItemDrop(item)
            player.tempAttribs.setB(LOCKED, false)
            refillCollection(player)
            updateGE(player)
        }
        if (!offer.hasItemsToCollect && offer.state != State.STABLE) {
            WorldDB.getGE().remove(offer.owner, box) {
                player.geOffers.remove(box)
                collected()
            }
        } else {
            WorldDB.getGE().save(offer, collected)
        }
    }

    private fun clickBox(player: Player, slot: Int, abort: Boolean) {
        val box = boxAt(player, slot) ?: return
        val offer = player.geOffers[box] ?: return
        if (abort) {
            if (offer.state == State.FINISHED) return
            player.tempAttribs.setB(LOCKED, true)
            WorldDB.getGE().execute {
                val current = WorldDB.getGE().getSync(offer.owner)?.firstOrNull { it.box == box } ?: offer
                if (current.state != State.FINISHED) {
                    current.abort()
                    WorldDB.getGE().saveSync(current)
                }
                player.geOffers[box] = current
                player.tempAttribs.setB(LOCKED, false)
                updateGE(player)
            }
            return
        }
        player.vars.setVar(VAR_SLOT, slot)
        player.packets.setIFText(Interface.interface_105, Utils.componentIdFromHash(Component.interface_105.component_105_143), ItemConfig.get(offer.itemId).getExamine(Item(offer.itemId)))
        enableCollectButtons(player)
    }

    private fun enableCollectButtons(player: Player) {
        COLLECT_BUTTONS.forEach { player.packets.setIFEvents(IFEvents(it, -1, 0).enableRightClickOptions(0, 1)) }
    }

    private fun openBuy(player: Player, slot: Int) {
        player.vars.setVar(VAR_SLOT, slot)
        player.vars.setVar(VAR_SELLING, 0)
        player.packets.openGESearch()
    }

    private fun openSell(player: Player, slot: Int) {
        player.vars.setVar(VAR_SLOT, slot)
        player.vars.setVar(VAR_SELLING, 1)
        ItemSelectInventory.openItemSelectInventory(player, ItemSelectInventory.Mode.GE_SELL)
        player.packets.setIFHidden(Interface.interface_105, Utils.componentIdFromHash(Component.interface_105.component_105_196), true)
        player.soundEffect(Sound.sound_2266, false)
    }

    @JvmStatic
    fun selectItem(player: Player, itemId: Int, amount: Int) {
        val defs = ItemDefinitions.getDefs(itemId)
        if (!defs.canExchange()) {
            player.sendMessage("That item can't be exchanged.")
            player.soundEffect(Sound.sound_2277, false)
            return
        }
        val examine = ItemConfig.get(itemId).getExamine(Item(itemId))
        val component = Utils.componentIdFromHash(Component.interface_105.component_105_143)
        player.vars.setVar(VAR_ITEM, itemId)
        player.vars.setVar(VAR_AMOUNT, amount)
        player.vars.setVar(VAR_PRICE, defs.getHighAlchPrice())
        player.vars.setVar(VAR_GUIDE_PRICE, defs.getHighAlchPrice())
        player.packets.setIFText(Interface.interface_105, component, examine)
        WorldDB.getGE().getBestOffer(itemId, player.vars.getVar(VAR_SELLING) == 1) { best ->
            player.packets.setIFText(Interface.interface_105, component, "$examine<br>Best offer: ${best?.let { Utils.formatNumber(it.price) } ?: "None"}")
        }
    }

    private fun confirmOffer(player: Player) {
        val vars = player.vars
        if (vars.getVar(VAR_SELLING) == -1) return
        val selling = vars.getVar(VAR_SELLING) == 1
        val itemId = vars.getVar(VAR_ITEM)
        val amount = vars.getVar(VAR_AMOUNT)
        val price = vars.getVar(VAR_PRICE)
        val box = selectedBox(player)
        if (box == null || player.geOffers[box] != null) {
            player.sendMessage("Invalid box selection.")
            return
        }
        if (itemId <= 0) return
        if (amount <= 0) {
            player.sendMessage("Invalid amount.")
            return
        }
        val total = price.toLong() * amount
        if (total <= 0 || total > Int.MAX_VALUE) {
            player.sendMessage("Invalid total price.")
            return
        }
        val offer = Offer(player.username, box, selling, itemId, amount, price, if (selling) OfferType.SELL else OfferType.BUY)
        if (!takeStake(player, offer)) {
            player.sendMessage("You don't have the items to cover the offer.")
            return
        }
        resetVars(player)
        player.geOffers[box] = offer
        updateGE(player)
        player.tempAttribs.setB(LOCKED, true)
        WorldDB.getGE().execute {
            val matches = WorldDB.getGE().getBestOffersSync(offer).orEmpty()
            offer.state = State.STABLE
            val owners = HashSet<String>()
            for (other in matches) {
                if (!offer.process(other)) continue
                WorldDB.getGE().saveSync(other)
                owners += other.owner
            }
            WorldDB.getGE().saveSync(offer)
            updateGE(player)
            player.tempAttribs.setB(LOCKED, false)
            owners.forEach(::updateOffers)
        }
    }

    private fun isPlain(item: Item?, itemId: Int): Boolean = item != null && item.id == itemId && item.getMetaData() == null

    private fun plainAmount(player: Player, itemId: Int): Int = player.inventory.items.array().sumOf { if (isPlain(it, itemId)) it?.amount ?: 0 else 0 }

    private fun sellable(player: Player, itemId: Int): Int {
        val noted = ItemDefinitions.getDefs(itemId).getCertId()
        return plainAmount(player, itemId) + if (noted == -1) 0 else player.inventory.getAmountOf(noted)
    }

    private fun takeStake(player: Player, offer: Offer): Boolean {
        if (!offer.selling) {
            val cost = offer.price.toLong() * offer.amount
            if (!player.inventory.hasCoins(cost)) return false
            player.inventory.removeCoins(cost)
            return true
        }
        val noted = ItemDefinitions.getDefs(offer.itemId).getCertId()
        if (sellable(player, offer.itemId) < offer.amount) return false
        val fromPlain = minOf(plainAmount(player, offer.itemId), offer.amount)
        if (fromPlain > 0) player.inventory.deleteItem(player.inventory.items.array().indexOfFirst { isPlain(it, offer.itemId) }, Item(offer.itemId, fromPlain))
        if (offer.amount > fromPlain) player.inventory.deleteItem(noted, offer.amount - fromPlain)
        return true
    }

    private fun resetVars(player: Player) {
        player.vars.setVar(VAR_SLOT, -1)
        player.vars.setVar(VAR_SELLING, -1)
        player.vars.setVar(VAR_ITEM, -1)
        player.vars.setVar(VAR_AMOUNT, 0)
        player.vars.setVar(VAR_PRICE, 0)
    }

    @JvmStatic
    fun updateOffers(username: String) {
        val player = World.getPlayerByUsername(username) ?: return
        WorldDB.getGE().get(username) { offers ->
            offers ?: return@get
            val previous = player.geOffers
            val changed = offers.any { offer -> previous[offer.box]?.let { it.amountLeft() != offer.amountLeft() || it.state != offer.state } == true }
            player.setGEOffers(offers)
            refillCollection(player)
            updateGE(player)
            if (changed && System.currentTimeMillis() - player.tempAttribs.getL(NOTIFICATION_TIME) > NOTIFICATION_INTERVAL_MILLIS) {
                player.tempAttribs.setL(NOTIFICATION_TIME, System.currentTimeMillis())
                player.jingle(OFFER_UPDATED_JINGLE)
                player.soundEffect(Sound.sound_4042, false)
                player.sendMessage("One or more of your grand exchange offers has been updated.")
            }
        }
    }

    private fun updateGE(player: Player) {
        val exchangeOpen = player.interfaceManager.topOpen(Interface.interface_105)
        view(player).forEachIndexed { slot, box ->
            val offer = player.geOffers[box]
            if (offer == null) {
                player.packets.updateGESlot(slot, 0, -1, -1, -1, -1, -1)
                player.packets.sendItems(OFFER_INVS[slot], arrayOf<Item?>(Item(-1, 0)))
            } else {
                player.packets.updateGESlot(slot, offer.stateHash, offer.itemId, offer.price, offer.amount, offer.completedAmount, offer.totalGold)
                player.packets.sendItems(OFFER_INVS[slot], offer.processedItems)
            }
        }
        if (exchangeOpen) enableCollectButtons(player)
    }
}

@ServerStartupEvent
fun mapGrandExchange() {
    onButtonClick(Interface.interface_105) { e -> GE.handleExchangeButton(e.player, e.component, e.opNum) }
    onButtonClick(Interface.interface_109) { e -> GE.handleCollectionButton(e.player, e.component, e.slotId, e.opNum) }
    getInteractionDistance(CLERK) { _, _ -> CLERK_DISTANCE }
    onNpcClick(CLERK) { (player, _, option) ->
        when (option) {
            "Talk-to" -> player.sendOptionDialogue("What would you like to do?") { ops ->
                ops.add("Open the Grand Exchange") { GE.open(player) }
                ops.add("Nevermind.")
            }
            "Exchange" -> GE.open(player)
            "Sets" -> Sets.open(player)
        }
    }
}
