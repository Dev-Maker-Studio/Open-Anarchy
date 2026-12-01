package com.rs.game.ge

import com.rs.db.WorldDB
import com.rs.game.model.item.ItemsContainer
import org.darkan.core.Logger
import org.darkan.core.gameval.gen.Obj
import org.darkan.core.model.Item

private const val SELLING_FLAG = 0x8
private const val PROCESSED_SLOTS = 2

class Offer(
    val owner: String,
    val box: Int,
    @get:JvmName("isSelling") val selling: Boolean,
    val itemId: Int,
    val amount: Int,
    val price: Int,
    val offerType: GE.OfferType,
) {
    var state: State = State.SUBMITTING
    var completedAmount: Int = 0
    var totalGold: Int = 0
        private set
    var currentType: GE.GrandExchangeType = if (offerType == GE.OfferType.BUY) GE.GrandExchangeType.BUYING else GE.GrandExchangeType.SELLING
        private set
    private var aborted = false
    val processedItems: ItemsContainer<Item> = ItemsContainer(PROCESSED_SLOTS, true)

    enum class State {
        EMPTY,
        SUBMITTING,
        STABLE,
        UNK_3,
        UNK_4,
        FINISHED,
        UNK_6,
        UNK_7,
    }

    val stateHash: Int get() = state.ordinal + if (selling) SELLING_FLAG else 0

    val hasItemsToCollect: Boolean get() = !processedItems.isEmpty

    fun amountLeft(): Int = amount - completedAmount

    fun addCompleted(num: Int) {
        completedAmount += num
        if (completedAmount < amount) return
        if (completedAmount > amount) Logger.error(Offer::class.java, "addCompleted", "GE completed amount higher than sale amount: $this")
        state = State.FINISHED
    }

    fun process(other: Offer): Boolean {
        if (state != State.STABLE || other.state != State.STABLE || itemId != other.itemId) return false
        if (if (selling) price > other.price else price < other.price) return false
        val traded = minOf(amountLeft(), other.amountLeft())
        val paid = traded * other.price

        WorldDB.getLogs().logGE(this, other, traded, price)

        addCompleted(traded)
        totalGold += paid
        other.addCompleted(traded)
        other.totalGold += paid

        if (selling) {
            processedItems.add(Item(Obj.coins, paid))
            other.processedItems.add(Item(itemId, traded))
        } else {
            val change = price * traded - paid
            if (change > 0) processedItems.add(Item(Obj.coins, change))
            processedItems.add(Item(itemId, traded))
            other.processedItems.add(Item(Obj.coins, paid))
        }
        return true
    }

    fun abort() {
        state = State.FINISHED
        processedItems.add(if (selling) Item(itemId, amountLeft()) else Item(Obj.coins, amountLeft() * price))
        aborted = true
        currentType = GE.GrandExchangeType.ABORTED
    }

    override fun toString(): String = "[$owner, $box, $selling, $state, $itemId, $amount, $price]"
}
