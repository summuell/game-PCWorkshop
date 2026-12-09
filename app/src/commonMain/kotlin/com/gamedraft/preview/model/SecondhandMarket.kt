package com.gamedraft.preview

import kotlin.math.roundToInt
import kotlin.random.Random

internal const val SecondhandBaseCapacity = 20
internal const val SecondhandMaxDurability = 80

internal data class SecondhandListing(
    val id: Int,
    val type: ComputerPart,
    val part: HardwarePart,
    val isPlayerSold: Boolean = false,
) {
    val product: Product? get() = part.product
    val price: Int get() = secondhandPrice(part.product, type, part.durability)
}

/**
 * Unified secondhand price formula (identical for both buying and selling, unaffected by any upgrades):
 * catalog new price × durability% × 0.25.
 * Non-durability items (cases, cables) use 100% durability when sold by player.
 */
internal fun secondhandPrice(product: Product?, type: ComputerPart, durability: Int): Int {
    if (product == null || type == ComputerPart.SidePanel) return 0
    val effDur = if (type.hasDurability) durability.coerceIn(0, 100) else 100
    return (product.price * (effDur / 100.0) * 0.25).roundToInt()
}

internal fun InventoryItem.secondhandSellPrice(): Int? {
    if (storedComputer != null || type == ComputerPart.SidePanel) return null
    val prod = part.product ?: return null
    return secondhandPrice(prod, type, part.durability)
}

/**
 * Eligible hardware categories for random secondhand shelf spawning (excludes cases and cables).
 */
internal val SecondhandEligibleCategories: Set<ShopCategory> = setOf(
    ShopCategory.Board,
    ShopCategory.Cpu,
    ShopCategory.Cooling,
    ShopCategory.Ram,
    ShopCategory.Graphics,
    ShopCategory.Power,
    ShopCategory.Drives,
)

/**
 * Only the more-expensive upper half within each eligible hardware category spawns on the random shelf.
 */
internal val SecondhandValuableProducts: List<Product> = SecondhandEligibleCategories.flatMap { category ->
    val sorted = Product.entries
        .filter { it.category == category }
        .sortedBy { it.price }
    sorted.drop(sorted.size / 2)
}

internal fun generateSecondhandMarket(seed: Int): List<SecondhandListing> {
    val rng = Random(seed * 7919 + 313)
    val pool = SecondhandValuableProducts
    if (pool.isEmpty()) return emptyList()
    return (1..SecondhandBaseCapacity).map { idx ->
        val prod = pool[rng.nextInt(pool.size)]
        val dur = rng.nextInt(0, SecondhandMaxDurability + 1) // 0..80 inclusive
        val price = secondhandPrice(prod, prod.slot, dur)
        val part = prod.newPart().copy(
            durability = dur,
            costBasis = price,
            hasPaste = false,
            looseContact = false,
            system = DiskSystem.Blank,
            instanceId = 0L,
        )
        SecondhandListing(
            id = idx,
            type = prod.slot,
            part = part,
            isPlayerSold = false,
        )
    }
}

internal fun RepairSession.ensureSecondhandMarket(): RepairSession {
    if (secondhandInitialized) return this
    return copy(
        secondhandMarket = generateSecondhandMarket(secondhandSeed),
        secondhandInitialized = true,
    )
}

internal fun RepairSession.refreshSecondhandMarket(): RepairSession {
    val nextSeed = secondhandSeed + 1
    return copy(
        secondhandMarket = generateSecondhandMarket(nextSeed),
        secondhandSeed = nextSeed,
        secondhandInitialized = true,
    )
}

internal fun RepairSession.canBuySecondhand(listingId: Int): Boolean {
    val item = secondhandMarket.firstOrNull { it.id == listingId } ?: return false
    return (balance - item.price) >= MaxDebtLimit
}

internal fun RepairSession.buySecondhand(listingId: Int): RepairSession {
    val item = secondhandMarket.firstOrNull { it.id == listingId } ?: return this
    if (!canBuySecondhand(listingId)) return this
    val price = item.price
    val largestId = maxOf(
        inventory.maxOfOrNull { it.id } ?: 0,
        warehouse.maxOfOrNull { it.id } ?: 0,
    )
    val acquired = InventoryItem(
        id = largestId + 1,
        type = item.type,
        part = item.part.copy(costBasis = price, looseContact = false, instanceId = 0L),
    )
    return copy(
        balance = balance - price,
        inventory = listOf(acquired) + inventory,
        secondhandMarket = secondhandMarket.filterNot { it.id == listingId },
    )
}

internal fun RepairSession.sellInventoryToSecondhand(itemId: Int): RepairSession {
    val base = ensureSecondhandMarket()
    val item = base.inventory.firstOrNull { it.id == itemId } ?: return this
    val price = item.secondhandSellPrice() ?: return this
    val nextListingId = (base.secondhandMarket.maxOfOrNull { it.id } ?: 0) + 1
    val soldListing = SecondhandListing(
        id = nextListingId,
        type = item.type,
        part = item.part.copy(costBasis = price, looseContact = false, instanceId = 0L),
        isPlayerSold = true,
    )
    return base.copy(
        balance = base.balance + price,
        inventory = base.inventory.filterNot { it.id == itemId },
        secondhandMarket = listOf(soldListing) + base.secondhandMarket,
    )
}

internal fun RepairSession.sellWarehouseToSecondhand(itemId: Int): RepairSession {
    val base = ensureSecondhandMarket()
    val item = base.warehouse.firstOrNull { it.id == itemId } ?: return this
    val price = item.secondhandSellPrice() ?: return this
    val nextListingId = (base.secondhandMarket.maxOfOrNull { it.id } ?: 0) + 1
    val soldListing = SecondhandListing(
        id = nextListingId,
        type = item.type,
        part = item.part.copy(costBasis = price, looseContact = false, instanceId = 0L),
        isPlayerSold = true,
    )
    return base.copy(
        balance = base.balance + price,
        warehouse = base.warehouse.filterNot { it.id == itemId },
        secondhandMarket = listOf(soldListing) + base.secondhandMarket,
    )
}
