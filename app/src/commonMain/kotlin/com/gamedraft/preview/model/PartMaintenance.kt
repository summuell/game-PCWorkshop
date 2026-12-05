package com.gamedraft.preview

import kotlin.random.Random

internal const val MinRepairableDurability = 20

internal val InventoryItem.repairChance: Double
    get() = repairChance(repairLevel = 1)

internal fun InventoryItem.repairChance(repairLevel: Int): Double {
    if (repairLevel <= 0 || storedComputer != null || part.durability !in MinRepairableDurability..99) return 0.0
    return (part.durability / 2.0 + RepairTier.forLevel(repairLevel).bonusChance).coerceAtMost(100.0)
}

internal fun InventoryItem.mergedDurability(other: InventoryItem, mergeLevel: Int = 1): Int? {
    if (mergeLevel <= 0) return null
    val product = part.product ?: return null
    if (id == other.id || type != other.type || storedComputer != null || other.storedComputer != null ||
        part.durability >= 100 || other.part.durability >= 100 ||
        product != other.part.product || part.maintenanceCapacity != other.part.maintenanceCapacity
    ) return null
    val points = part.durability.coerceIn(10, 100) + other.part.durability.coerceIn(10, 100)
    val ratio = MergeTier.forLevel(mergeLevel).ratioPercent
    return (points * ratio / 100).coerceAtMost(100)
}

private val HardwarePart.maintenanceCapacity: Int
    get() = specification.capacityGb.takeIf { it > 0 } ?: product?.spec?.capacityGb ?: 0

internal fun RepairSession.repairChance(item: InventoryItem): Double = item.repairChance(repairLevel)

internal fun RepairSession.mergedDurability(primary: InventoryItem, donor: InventoryItem): Int? =
    primary.mergedDurability(donor, mergeLevel)

internal fun RepairSession.repairPart(id: Int, random: Random = Random.Default): RepairSession {
    if (!hasRepairBench) return this
    val item = inventory.firstOrNull { it.id == id } ?: return this
    val chance = item.repairChance(repairLevel)
    if (chance <= 0.0) return this
    val durability = if (random.nextDouble(100.0) < chance) 100 else 0
    return copy(inventory = inventory.map { if (it.id == id) it.withDurability(durability) else it })
}

internal fun RepairSession.mergeParts(primaryId: Int, donorId: Int): RepairSession {
    if (!hasRepairBench) return this
    val primary = inventory.firstOrNull { it.id == primaryId } ?: return this
    val donor = inventory.firstOrNull { it.id == donorId } ?: return this
    val durability = primary.mergedDurability(donor, mergeLevel) ?: return this
    return copy(inventory = inventory.filterNot { it.id == donorId }.map {
        if (it.id == primaryId) {
            it.copy(part = it.part.copy(durability = durability, costBasis = primary.part.costBasis + donor.part.costBasis))
        } else it
    })
}

private fun InventoryItem.withDurability(durability: Int): InventoryItem =
    copy(part = part.copy(durability = durability))
