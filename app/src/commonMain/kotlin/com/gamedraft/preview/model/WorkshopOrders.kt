package com.gamedraft.preview

import kotlin.math.roundToInt
import kotlin.random.Random

internal enum class OrderDifficulty(
    val stars: Int,
    val label: String,
    val baseLaborFee: Int,
    val xpReward: Int,
) {
    Easy(1, "1★ 简单", 200, 5),
    Medium(2, "2★ 进阶", 300, 10),
    Hard(3, "3★ 困难", 400, 20),
}

internal enum class OrderKind(val label: String) {
    RepairOrUpgrade("检修/升级"),
    CustomBuild("从 0 装机"),
}

internal enum class BenchmarkMetric(val label: String) {
    Overall("综合跑分"),
    Processor("处理器跑分"),
    Graphics("显卡跑分"),
    Memory("内存跑分"),
    Storage("硬盘跑分"),
}

internal data class InvoiceLine(
    val label: String,
    val amount: Int,
)

internal data class SettlementInvoice(
    val title: String,
    val customerName: String,
    val isAbandon: Boolean,
    val lines: List<InvoiceLine>,
    val totalAmount: Int,
    val xpEarned: Int = 0,
    val orderTotalAmount: Int = totalAmount,
    val selfSales: List<SelfSaleRecord> = emptyList(),
    val expenseLines: List<InvoiceLine> = emptyList(),
) {
    val selfSalesTotal: Int get() = selfSales.sumOf { it.price }
    val expenseTotal: Int get() = expenseLines.sumOf { it.amount }
    val netProfit: Int get() = totalAmount - expenseTotal
}

internal data class OriginalPartRecord(
    val slot: ComputerPart,
    val instanceId: Long,
    val product: Product,
    val shopPrice: Int,
    val originalDurability: Int,
    val wasBroken: Boolean,
) {
    fun encode(): String = listOf(
        slot.name, instanceId, product.name, shopPrice, originalDurability, wasBroken,
    ).joinToString(":")

    companion object {
        fun decode(raw: String): OriginalPartRecord? {
            val f = raw.split(':')
            if (f.size < 6) return null
            val slot = ComputerPart.entries.firstOrNull { it.name == f[0] } ?: return null
            val id = f[1].toLongOrNull() ?: return null
            val product = Product.entries.firstOrNull { it.name == f[2] } ?: return null
            val price = f[3].toIntOrNull() ?: product.price
            val dur = f[4].toIntOrNull() ?: 100
            val broken = f[5].toBooleanStrictOrNull() ?: (slot.hasDurability && dur < 50)
            return OriginalPartRecord(slot, id, product, price, dur, broken)
        }
    }
}

internal data class OriginalBuildSnapshot(
    val parts: List<OriginalPartRecord>,
    val cpuStaticScore: Int,
    val gpuStaticTotalScore: Int,
    val ramTotalGb: Int,
    val ramStaticScore: Int,
    val storageTotalGb: Int,
    val storageStaticScore: Int,
    val psuWatts: Int,
    val coolerWatts: Int,
    val boardPrice: Int,
    val caseProduct: Product,
    val casePrice: Int,
) {
    fun encode(prefix: String): List<String> = buildList {
        add(
            "$prefix|Snap|$cpuStaticScore|$gpuStaticTotalScore|$ramTotalGb|$ramStaticScore|" +
                "$storageTotalGb|$storageStaticScore|$psuWatts|$coolerWatts|$boardPrice|${caseProduct.name}|$casePrice",
        )
        for (p in parts) add("$prefix|SnapPart|${p.encode()}")
    }

    companion object {
        fun fromParts(mounted: Map<ComputerPart, HardwarePart>): OriginalBuildSnapshot {
            val records = mounted.entries
                .filter { (slot, _) -> slot != ComputerPart.SidePanel }
                .mapNotNull { (slot, part) ->
                    val prod = part.product ?: return@mapNotNull null
                    OriginalPartRecord(
                        slot = slot,
                        instanceId = part.instanceId,
                        product = prod,
                        shopPrice = prod.price,
                        originalDurability = if (slot.hasDurability) part.durability else 100,
                        wasBroken = slot.hasDurability && part.durability < 50,
                    )
                }
            val cpuScore = mounted[ComputerPart.Processor]?.let { staticCpuScore(it.product) } ?: 0
            val gpuTotal = ComputerPart.graphicsSlots.mapNotNull { mounted[it] }.sumOf(::staticGraphicsScore)
            val ramModules = ComputerPart.memorySlots.mapNotNull { mounted[it] }
            val ramGb = ramModules.sumOf { it.specification.capacityGb }
            val ramScore = staticMemoryScore(ramModules)
            val drives = (ComputerPart.diskSlots + ComputerPart.HardDrive).mapNotNull { slot ->
                mounted[slot]?.let { slot to it }
            }
            val storageGb = drives.sumOf { it.second.specification.capacityGb }
            val storageScore = staticStorageSummaryScore(drives)
            val psuWatts = mounted[ComputerPart.PowerSupply]?.specification?.powerWatts ?: 0
            val coolerWatts = mounted[ComputerPart.Cooler]?.product?.coolerWatts ?: 0
            val boardPrice = mounted[ComputerPart.Motherboard]?.product?.price ?: 0
            val caseProd = mounted[ComputerPart.Chassis]?.product ?: Product.Frame4000D
            return OriginalBuildSnapshot(
                parts = records,
                cpuStaticScore = cpuScore,
                gpuStaticTotalScore = gpuTotal,
                ramTotalGb = ramGb,
                ramStaticScore = ramScore,
                storageTotalGb = storageGb,
                storageStaticScore = storageScore,
                psuWatts = psuWatts,
                coolerWatts = coolerWatts,
                boardPrice = boardPrice,
                caseProduct = caseProd,
                casePrice = caseProd.price,
            )
        }

        fun decode(entries: List<String>, prefix: String): OriginalBuildSnapshot? {
            val meta = entries.firstOrNull { it.startsWith("$prefix|Snap|") } ?: return null
            val f = meta.removePrefix("$prefix|Snap|").split('|')
            if (f.size < 11) return null
            val caseProd = Product.entries.firstOrNull { it.name == f[9] } ?: Product.Frame4000D
            val records = entries.filter { it.startsWith("$prefix|SnapPart|") }
                .mapNotNull { OriginalPartRecord.decode(it.removePrefix("$prefix|SnapPart|")) }
            return OriginalBuildSnapshot(
                parts = records,
                cpuStaticScore = f[0].toIntOrNull() ?: 0,
                gpuStaticTotalScore = f[1].toIntOrNull() ?: 0,
                ramTotalGb = f[2].toIntOrNull() ?: 0,
                ramStaticScore = f[3].toIntOrNull() ?: 0,
                storageTotalGb = f[4].toIntOrNull() ?: 0,
                storageStaticScore = f[5].toIntOrNull() ?: 0,
                psuWatts = f[6].toIntOrNull() ?: 0,
                coolerWatts = f[7].toIntOrNull() ?: 0,
                boardPrice = f[8].toIntOrNull() ?: 0,
                caseProduct = caseProd,
                casePrice = f[10].toIntOrNull() ?: caseProd.price,
            )
        }
    }
}

internal sealed interface OrderRequirement {
    fun encode(): String

    data object FixPowerShortage : OrderRequirement {
        override fun encode(): String = "FixPowerShortage"
    }

    data object FixCoolingShortage : OrderRequirement {
        override fun encode(): String = "FixCoolingShortage"
    }

    data class FixLowDurability(val slot: ComputerPart) : OrderRequirement {
        override fun encode(): String = "FixLowDurability:${slot.name}"
    }

    data class FixLooseContact(val slot: ComputerPart) : OrderRequirement {
        override fun encode(): String = "FixLooseContact:${slot.name}"
    }

    data object ApplyThermalPaste : OrderRequirement {
        override fun encode(): String = "ApplyThermalPaste"
    }

    data object ReinstallSystem : OrderRequirement {
        override fun encode(): String = "ReinstallSystem"
    }

    data class UpgradeRam(val minTotalGb: Int, val requiredTier: Int = -1) : OrderRequirement {
        override fun encode(): String = "UpgradeRam:$minTotalGb:$requiredTier"
    }

    data class UpgradeStorage(val minTotalGb: Int, val requiredTier: Int = -1) : OrderRequirement {
        override fun encode(): String = "UpgradeStorage:$minTotalGb:$requiredTier"
    }

    data class UpgradeGpu(val minStaticScore: Int, val minLabel: String, val targetPrice: Int = 0) : OrderRequirement {
        override fun encode(): String = "UpgradeGpu:$minStaticScore:$minLabel:$targetPrice"
    }

    data class UpgradeCpu(val minCpuScore: Int, val hintLabel: String, val targetPrice: Int = 0) : OrderRequirement {
        override fun encode(): String = "UpgradeCpu:$minCpuScore:$hintLabel:$targetPrice"
    }

    data class ChangeCase(val targetStyle: CaseStyle) : OrderRequirement {
        override fun encode(): String = "ChangeCase:${targetStyle.name}"
    }

    data class ReachBenchmark(val metric: BenchmarkMetric, val minScore: Int) : OrderRequirement {
        override fun encode(): String = "ReachBenchmark:${metric.name}:$minScore"
    }

    /**
     * Legacy requirement retained for decoding existing saved orders (0 .. +maxTierOffset).
     */
    data class FlexibleReplace(
        val slot: ComputerPart,
        val originalTier: Int,
        val maxTierOffset: Int = 3,
    ) : OrderRequirement {
        override fun encode(): String = "FlexibleReplace:${slot.name}:$originalTier:$maxTierOffset"
    }

    /**
     * Bounded model upgrade: strictly +1 .. +maxTierOffset (default +3) above originalTier.
     * Billed at actual installed part price; for RAM/Storage, capacity above original total is not billed.
     */
    data class LimitedUpgrade(
        val slot: ComputerPart,
        val originalTier: Int,
        val maxTierOffset: Int = 3,
    ) : OrderRequirement {
        override fun encode(): String = "LimitedUpgrade:${slot.name}:$originalTier:$maxTierOffset"
    }

    /**
     * Unlimited model upgrade: strictly +1 .. highest catalog tier above originalTier, no price cap.
     * For RAM/Storage, capacity above original total is not billed.
     */
    data class UnlimitedUpgrade(
        val slot: ComputerPart,
        val originalTier: Int,
    ) : OrderRequirement {
        override fun encode(): String = "UnlimitedUpgrade:${slot.name}:$originalTier"
    }

    /**
     * One or more parts are physically missing from the customer's PC.
     * - Specified mode (targetProductName non-blank): must match exact model, billed at referencePrice.
     * - Free mode (targetProductName blank, referencePrice == 0): accepts all tiers (0..max), billed at actual price.
     */
    data class ReplaceMissingPart(
        val slot: ComputerPart,
        val referencePrice: Int,
        val targetProductName: String = "",
    ) : OrderRequirement {
        override fun encode(): String = "ReplaceMissingPart:${slot.name}:$referencePrice:$targetProductName"
    }

    /**
     * Customer wants to downgrade a high-tier part to save money / cash out.
     * - Bounded downgrade: strictly -1 .. -3 tiers (origTier - 3 .. origTier - 1).
     * - Unbounded downgrade: strictly -1 .. lowest tier (0 .. origTier - 1).
     * Billed at actual installed part price (RAM/Storage excess above original capacity is not billed).
     */
    data class DowngradePart(
        val slot: ComputerPart,
        val originalTier: Int,
        val minTier: Int,
        val maxTier: Int,
        val targetProductName: String = "",
    ) : OrderRequirement {
        override fun encode(): String = "DowngradePart:${slot.name}:$originalTier:$minTier:$maxTier:$targetProductName"
    }

    /**
     * 3★ From-scratch custom build with no tier/benchmark restriction; all tiers accepted, billed at actual prices.
     */
    data object CustomBuildAny : OrderRequirement {
        override fun encode(): String = "CustomBuildAny"
    }

    /**
     * 3★ From-scratch custom build requiring top-tier (highest catalog) model in every hardware category.
     */
    data object CustomBuildMaxSpec : OrderRequirement {
        override fun encode(): String = "CustomBuildMaxSpec"
    }

    /**
     * Legacy "Just make it boot" requirement retained for decoding existing saved orders.
     */
    data object JustBoot : OrderRequirement {
        override fun encode(): String = "JustBoot"
    }

    companion object {
        fun decode(raw: String): OrderRequirement? {
            val parts = raw.split(':')
            return when (parts.firstOrNull()) {
                "FixPowerShortage" -> FixPowerShortage
                "FixCoolingShortage" -> FixCoolingShortage
                "FixLowDurability" -> ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) }?.let(::FixLowDurability)
                "FixLooseContact" -> ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) }?.let(::FixLooseContact)
                "ApplyThermalPaste" -> ApplyThermalPaste
                "ReinstallSystem" -> ReinstallSystem
                "UpgradeRam" -> {
                    val gb = parts.getOrNull(1)?.toIntOrNull() ?: return null
                    val tier = parts.getOrNull(2)?.toIntOrNull() ?: -1
                    UpgradeRam(gb, tier)
                }
                "UpgradeStorage" -> {
                    val gb = parts.getOrNull(1)?.toIntOrNull() ?: return null
                    val tier = parts.getOrNull(2)?.toIntOrNull() ?: -1
                    UpgradeStorage(gb, tier)
                }
                "UpgradeGpu" -> {
                    val value = parts.getOrNull(1)?.toIntOrNull() ?: return null
                    val score = if (value in 1..20) value * 3_500 else value
                    val targetPrice = parts.getOrNull(3)?.toIntOrNull() ?: 0
                    UpgradeGpu(score, parts.getOrNull(2).orEmpty(), targetPrice)
                }
                "UpgradeCpu" -> {
                    val score = parts.getOrNull(1)?.toIntOrNull() ?: return null
                    val targetPrice = parts.getOrNull(3)?.toIntOrNull() ?: 0
                    UpgradeCpu(score, parts.getOrNull(2).orEmpty(), targetPrice)
                }
                "ChangeCase" -> CaseStyle.entries.firstOrNull { it.name == parts.getOrNull(1) }?.let(::ChangeCase)
                "ReachBenchmark" -> {
                    val metric = BenchmarkMetric.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val score = parts.getOrNull(2)?.toIntOrNull() ?: return null
                    ReachBenchmark(metric, score)
                }
                "FlexibleReplace" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val origTier = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    val maxOffset = parts.getOrNull(3)?.toIntOrNull() ?: 3
                    FlexibleReplace(slot, origTier, maxOffset)
                }
                "LimitedUpgrade" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val origTier = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    val maxOffset = parts.getOrNull(3)?.toIntOrNull() ?: 3
                    LimitedUpgrade(slot, origTier, maxOffset)
                }
                "UnlimitedUpgrade" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val origTier = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    UnlimitedUpgrade(slot, origTier)
                }
                "ReplaceMissingPart" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val refPrice = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    val targetName = parts.getOrNull(3).orEmpty()
                    ReplaceMissingPart(slot, refPrice, targetName)
                }
                "DowngradePart" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val origTier = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    val minTier = parts.getOrNull(3)?.toIntOrNull() ?: 0
                    val maxTier = parts.getOrNull(4)?.toIntOrNull() ?: 0
                    val targetName = parts.getOrNull(5).orEmpty()
                    DowngradePart(slot, origTier, minTier, maxTier, targetName)
                }
                "CustomBuildAny" -> CustomBuildAny
                "CustomBuildMaxSpec" -> CustomBuildMaxSpec
                "JustBoot" -> JustBoot
                else -> null
            }
        }
    }
}

internal data class WorkshopOrder(
    val id: Int,
    val difficulty: OrderDifficulty,
    val kind: OrderKind,
    val customerName: String,
    val title: String,
    val description: String,
    val reward: Int = 0, // Legacy field retained for decode compatibility; actual billing uses SettlementInvoice
    val requirements: List<OrderRequirement>,
    val customerBuild: StoredComputer? = null,
    val originalSnapshot: OriginalBuildSnapshot? = null,
    val assignedBenchIndex: Int? = null,
    val budgetCap: Int = 0,
) {
    fun encode(prefix: String): List<String> = buildList {
        val safeTitle = title.replace('|', '/').replace('\n', ' ')
        val safeDesc = description.replace('|', '/').replace('\n', ' ')
        val benchStr = assignedBenchIndex?.toString() ?: "-1"
        add("$prefix|Meta|$id|${difficulty.name}|${kind.name}|$customerName|$safeTitle|$safeDesc|$reward|$benchStr|$budgetCap")
        for (req in requirements) {
            add("$prefix|Req|${req.encode()}")
        }
        originalSnapshot?.let { addAll(it.encode(prefix)) }
    }
}

internal fun decodeWorkshopOrder(entries: List<String>, prefix: String): WorkshopOrder? {
    val metaLine = entries.firstOrNull { it.startsWith("$prefix|Meta|") } ?: return null
    val fields = metaLine.removePrefix("$prefix|Meta|").split('|')
    if (fields.size < 7) return null
    val id = fields[0].toIntOrNull() ?: return null
    val difficulty = OrderDifficulty.entries.firstOrNull { it.name == fields[1] } ?: return null
    val kind = OrderKind.entries.firstOrNull { it.name == fields[2] } ?: return null
    val reward = fields[6].toIntOrNull() ?: 0
    val benchIdx = fields.getOrNull(7)?.toIntOrNull()?.takeIf { it >= 0 }
    val budgetCap = fields.getOrNull(8)?.toIntOrNull() ?: 0
    val reqs = entries.filter { it.startsWith("$prefix|Req|") }
        .mapNotNull { OrderRequirement.decode(it.removePrefix("$prefix|Req|")) }
    if (reqs.isEmpty()) return null
    val snapshot = OriginalBuildSnapshot.decode(entries, prefix)
    return WorkshopOrder(
        id = id,
        difficulty = difficulty,
        kind = kind,
        customerName = fields[3],
        title = fields[4],
        description = fields[5],
        reward = reward,
        requirements = reqs,
        customerBuild = null,
        originalSnapshot = snapshot,
        assignedBenchIndex = benchIdx,
        budgetCap = budgetCap,
    )
}

internal data class OrderEvaluation(
    val passed: Boolean,
    val feedback: String,
    val invoice: SettlementInvoice? = null,
)

internal data class AbandonPenalty(
    val forfeitFee: Int,
    val compensationFee: Int,
) {
    val totalFee: Int get() = forfeitFee + compensationFee
    val confirmationLines: List<String>
        get() = if (compensationFee > 0) {
            listOf("需要扣除违约金 ${forfeitFee} 元", "需要扣除赔偿金 ${compensationFee} 元")
        } else {
            listOf("需要扣除违约金 ${forfeitFee} 元")
        }
}

internal const val EasyOrderSlots = 5
internal const val MediumOrderSlots = 5
internal const val HardOrderSlots = 2
internal const val OrderBoardSize = EasyOrderSlots + MediumOrderSlots + HardOrderSlots

internal fun RepairSession.laborFeeFor(difficulty: OrderDifficulty): Int =
    (difficulty.baseLaborFee * ReputationTier.forStars(reputationStars).laborMultiplier).roundToInt()

internal fun RepairSession.ensureOrderBoard(): RepairSession {
    val hasExpectedCounts = availableOrders.size == OrderBoardSize &&
        availableOrders.count { it.difficulty == OrderDifficulty.Easy } == EasyOrderSlots &&
        availableOrders.count { it.difficulty == OrderDifficulty.Medium } == MediumOrderSlots &&
        availableOrders.count { it.difficulty == OrderDifficulty.Hard } == HardOrderSlots
    if (hasExpectedCounts) return this
    return refreshOrderBoard()
}

internal fun RepairSession.refreshOrderBoard(): RepairSession {
    val seed = nextOrderSeed
    val orders = OrderGenerator.generateBoard(this, seed)
    return copy(availableOrders = orders, nextOrderSeed = seed + 1)
}

internal fun RepairSession.useFreeRefresh(): RepairSession {
    if (!freeRefreshAvailable) return this
    return refreshOrderBoard().copy(freeRefreshAvailable = false)
}

internal fun RepairSession.acceptOrder(orderId: Int, benchIndex: Int? = null): RepairSession {
    if (activeOrders.any { it.id == orderId }) return this
    val order = availableOrders.firstOrNull { it.id == orderId } ?: return this
    val targetBench = benchIndex ?: idleBenches().firstOrNull()?.index ?: return this
    if (targetBench !in 0 until workbenchLevel || !benchAt(targetBench).isIdle) return this

    val accepted = order.copy(assignedBenchIndex = targetBench)
    val build = order.customerBuild
    val updated = updateBench(targetBench) { slot ->
        if (build != null) {
            slot.copy(
                ownership = BenchOwnership.Order(accepted.id, accepted.customerName),
                assembly = build.assembly,
                parts = build.parts,
                preferredDisk = build.preferredDisk,
                bootVerified = false,
                benchmarkRecord = null,
            )
        } else {
            slot.copy(
                ownership = BenchOwnership.Order(accepted.id, accepted.customerName),
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
                bootVerified = false,
                benchmarkRecord = null,
            )
        }
    }
    val nextSeed = updated.nextOrderSeed
    val replacement = OrderGenerator.generateSingle(updated, order.difficulty, nextSeed)
    val nextAvailable = updated.availableOrders.map { existing ->
        if (existing.id == orderId) replacement else existing
    }
    return updated.copy(
        activeOrders = updated.activeOrders + accepted,
        availableOrders = nextAvailable,
        nextOrderSeed = nextSeed + 1,
    )
}

internal fun RepairSession.calculateAbandonPenalty(orderId: Int): AbandonPenalty {
    val order = activeOrders.firstOrNull { it.id == orderId } ?: return AbandonPenalty(0, 0)
    // Forfeit fee = 100% of current-star labor fee for this order's difficulty
    val forfeit = laborFeeFor(order.difficulty)
    val snap = order.originalSnapshot ?: return AbandonPenalty(forfeit, 0)
    val benchIdx = order.assignedBenchIndex
    val benchParts = if (benchIdx != null && benchIdx in 0 until workbenchLevel) {
        benchAt(benchIdx).parts.filterKeys { it != ComputerPart.SidePanel }
    } else {
        emptyMap()
    }

    val consumedKeys = mutableSetOf<ComputerPart>()
    var compensation = 0

    // Pass 1: exact original instances still sitting on the bench never incur compensation.
    val unmatchedOriginals = mutableListOf<OriginalPartRecord>()
    for (orig in snap.parts) {
        val exactEntry = benchParts.entries.firstOrNull { (k, v) ->
            k !in consumedKeys && orig.instanceId != 0L && v.instanceId == orig.instanceId
        }
        if (exactEntry != null) {
            consumedKeys += exactEntry.key
        } else {
            unmatchedOriginals += orig
        }
    }

    // Pass 2: compliant non-original replacement covers it; otherwise 1.2x purchase price (rounded int).
    for (orig in unmatchedOriginals) {
        val replacement = benchParts.entries.firstOrNull { (slot, part) ->
            slot !in consumedKeys && isCompliantReplacementForAbandon(orig, slot, part)
        }
        if (replacement != null) {
            consumedKeys += replacement.key
        } else {
            compensation += (orig.shopPrice * 1.2).roundToInt()
        }
    }
    return AbandonPenalty(forfeit, compensation)
}

private fun isCompliantReplacementForAbandon(
    orig: OriginalPartRecord,
    slot: ComputerPart,
    candidate: HardwarePart,
): Boolean {
    val sameGroup = when {
        orig.slot in ComputerPart.diskSlots || orig.slot == ComputerPart.HardDrive ->
            slot in ComputerPart.diskSlots || slot == ComputerPart.HardDrive
        else -> slot in orig.slot.compatibleSlots
    }
    if (!sameGroup) return false
    if (orig.slot.hasDurability && candidate.durability < 80) return false
    val origPart = orig.product.newPart()
    return when (orig.slot) {
        ComputerPart.Processor -> staticCpuScore(candidate.product) >= staticCpuScore(orig.product)
        in ComputerPart.graphicsSlots -> staticGraphicsScore(candidate) >= staticGraphicsScore(origPart)
        in ComputerPart.memorySlots ->
            candidate.specification.capacityGb >= origPart.specification.capacityGb &&
                candidate.specification.memoryRateMt >= origPart.specification.memoryRateMt
        in ComputerPart.diskSlots, ComputerPart.HardDrive ->
            candidate.specification.capacityGb >= origPart.specification.capacityGb &&
                staticDriveScore(candidate, slot) >= staticDriveScore(origPart, orig.slot)
        ComputerPart.PowerSupply -> candidate.specification.powerWatts >= origPart.specification.powerWatts
        ComputerPart.Cooler -> (candidate.product?.coolerWatts ?: 0) >= orig.product.coolerWatts
        ComputerPart.Motherboard -> (candidate.product?.price ?: 0) >= orig.shopPrice
        ComputerPart.Chassis -> candidate.product == orig.product || (candidate.product?.price ?: 0) >= orig.shopPrice
        else -> true
    }
}

private fun List<InventoryItem>.clearOrderOwner(order: WorkshopOrder): List<InventoryItem> = map { item ->
    val stored = item.storedComputer
    if (stored != null && (stored.ownerOrderId == order.id || (stored.ownerOrderId == null && stored.ownerCustomerName == order.customerName))) {
        item.copy(storedComputer = stored.copy(ownerCustomerName = null, ownerOrderId = null, occupiedBenchIndex = null))
    } else {
        item
    }
}

internal fun RepairSession.abandonOrderWithInvoice(orderId: Int): Pair<RepairSession, SettlementInvoice?> {
    val order = activeOrders.firstOrNull { it.id == orderId } ?: return this to null
    val penalty = calculateAbandonPenalty(orderId)
    val benchIdx = order.assignedBenchIndex
    var next = copy(
        balance = balance - penalty.totalFee,
        activeOrders = activeOrders.filterNot { it.id == orderId },
        inventory = inventory.clearOrderOwner(order),
        warehouse = warehouse.clearOrderOwner(order),
    )
    if (benchIdx != null && benchIdx in 0 until next.workbenchLevel) {
        next = next.updateBench(benchIdx) {
            it.copy(
                ownership = BenchOwnership.Idle,
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
                bootVerified = false,
                benchmarkRecord = null,
            )
        }
    }
    val lines = buildList {
        add(InvoiceLine("违约金 (${order.difficulty.label}工时费 100%)", -penalty.forfeitFee))
        if (penalty.compensationFee > 0) {
            add(InvoiceLine("配件赔偿金 (原件进货价 ×1.2)", -penalty.compensationFee))
        }
    }
    val invoice = SettlementInvoice(
        title = "退单结算单",
        customerName = order.customerName,
        isAbandon = true,
        lines = lines,
        totalAmount = -penalty.totalFee,
    )
    return next.refreshOrderBoard() to invoice
}

internal fun RepairSession.abandonOrder(orderId: Int): RepairSession =
    abandonOrderWithInvoice(orderId).first

internal fun RepairSession.abandonActiveOrder(): RepairSession {
    val first = activeOrders.firstOrNull() ?: return this
    return abandonOrder(first.id)
}

internal fun RepairSession.evaluateOrder(orderId: Int): OrderEvaluation {
    val order = activeOrders.firstOrNull { it.id == orderId }
        ?: return OrderEvaluation(false, "当前没有对应的进行中委托。")
    val benchIdx = order.assignedBenchIndex
        ?: return OrderEvaluation(false, "请先将客户的电脑放回工作台后再提交验收。")
    val target = forBench(benchIdx)

    if (target.chassis == null) {
        return OrderEvaluation(false, "工作台${benchIdx + 1}上还没有放好待交付的主机。")
    }
    if (!target.assembly.isInstalled(ComputerPart.SidePanel)) {
        return OrderEvaluation(false, "机箱侧板还没有装回，交付前请装好侧板并拧紧螺丝。")
    }
    val looseScrews = target.assembly.installed.any { target.assembly.screwsRemaining(it) < it.screws.size }
    if (looseScrews) {
        return OrderEvaluation(false, "还有部件或侧板的螺丝没有拧紧固定。")
    }
    if (target.parts.values.any { it.looseContact }) {
        return OrderEvaluation(false, "仍有部件存在接触不良，请重新拔插后再试。")
    }
    for ((slot, part) in target.parts) {
        if (slot.hasDurability && part.durability < 50) {
            return OrderEvaluation(false, "存在损坏部件（${slot.label} 耐久 ${part.durability}），无法交付。")
        }
    }
    val gpuCount = ComputerPart.graphicsSlots.count { target.parts[it] != null }
    if (gpuCount > 1) {
        return OrderEvaluation(false, "客户订单仅接受安装 1 张显卡，不支持多卡装机结算，请拆下多余显卡。")
    }
    if (target.firstStartupFailure() != null) {
        return OrderEvaluation(false, "主机目前还无法正常开机进入桌面，请先通过开机检测排查。")
    }
    if (!target.coolingAvailable) {
        return OrderEvaluation(false, "散热或硅脂尚未处理妥当，开机后仍会过热断电。")
    }

    val isJustBoot = OrderRequirement.JustBoot in order.requirements
    val checkPower = !isJustBoot && (hasPowerMeter || OrderRequirement.FixPowerShortage in order.requirements)
    val checkCooling = !isJustBoot && (hasThermalMeter || OrderRequirement.FixCoolingShortage in order.requirements)
    if (checkPower && !target.hasEnoughPower) {
        return OrderEvaluation(false, "整机供电不足（需求 ${target.requiredPowerWatts}W，当前 ${target.suppliedPowerWatts}W），请更换最低达标规格以上的电源。")
    }
    if (checkCooling && !target.hasEnoughCooling) {
        return OrderEvaluation(false, "散热压制不足（CPU 发热 ${target.cpuThermalDemandWatts}W，散热器 ${target.coolerCapacityWatts}W），请更换最低达标规格以上的散热器。")
    }
    if (!target.bootVerified) {
        return OrderEvaluation(false, "交付前请先进入「开机检测」完成一次有效开机验机（需成功进入桌面且不触发过热断电）。")
    }
    val hasBenchmarkReq = order.requirements.any { it is OrderRequirement.ReachBenchmark }
    val record = target.benchmarkRecord
    if (hasBenchmarkReq && (record == null || !record.hasRun)) {
        return OrderEvaluation(false, "该委托包含跑分达标要求，请先在虚拟桌面运行硬件跑分后再提交验收。")
    }

    for (req in order.requirements) {
        if (!target.satisfiesRequirement(req, record, order.originalSnapshot)) {
            return OrderEvaluation(false, failureFeedbackFor(req, order))
        }
    }

    val snap = order.originalSnapshot
    if (snap == null) {
        for ((slot, part) in target.parts) {
            if (slot.hasDurability && part.durability < 80) {
                return OrderEvaluation(false, "从 0 装机交付要求所有配件耐久不低于 80（当前 ${slot.label} 耐久 ${part.durability}）。")
            }
        }
    } else {
        target.checkAntiDowngrade(snap, order.requirements)?.let { return OrderEvaluation(false, it) }
        target.checkDurabilityRules(snap, order.requirements)?.let { return OrderEvaluation(false, it) }

        if (!isJustBoot) {
            val explicitPsuReq = order.requirements.any { req ->
                when (req) {
                    is OrderRequirement.FixLowDurability -> req.slot == ComputerPart.PowerSupply
                    is OrderRequirement.FlexibleReplace -> req.slot == ComputerPart.PowerSupply
                    is OrderRequirement.LimitedUpgrade -> req.slot == ComputerPart.PowerSupply
                    is OrderRequirement.UnlimitedUpgrade -> req.slot == ComputerPart.PowerSupply
                    is OrderRequirement.ReplaceMissingPart -> req.slot == ComputerPart.PowerSupply
                    is OrderRequirement.DowngradePart -> req.slot == ComputerPart.PowerSupply
                    else -> false
                }
            }
            val origPsu = snap.parts.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val deliveredPsu = target.parts[ComputerPart.PowerSupply]
            val psuReplaced = deliveredPsu != null && (deliveredPsu.instanceId == 0L || deliveredPsu.instanceId != origPsu?.instanceId)
            val needsLowestPsu = !explicitPsuReq && (
                OrderRequirement.FixPowerShortage in order.requirements ||
                    (snap.psuWatts > 0 && target.requiredPowerWatts > snap.psuWatts && psuReplaced)
                )
            if (needsLowestPsu && deliveredPsu != null) {
                val lowestPsu = Product.entries
                    .filter { it.category == ShopCategory.Power && it.spec.powerWatts >= target.requiredPowerWatts }
                    .minByOrNull { it.price }
                if (lowestPsu != null && deliveredPsu.product != lowestPsu) {
                    return OrderEvaluation(
                        false,
                        "供电补强仅接受刚好满足整机功耗（${target.requiredPowerWatts}W）的最低达标电源：${lowestPsu.shopName}（${yuan(lowestPsu.price)}），请勿超规格安装更贵电源。",
                    )
                }
            }

            val explicitCoolerReq = order.requirements.any { req ->
                when (req) {
                    is OrderRequirement.FixLowDurability -> req.slot == ComputerPart.Cooler
                    is OrderRequirement.FlexibleReplace -> req.slot == ComputerPart.Cooler
                    is OrderRequirement.LimitedUpgrade -> req.slot == ComputerPart.Cooler
                    is OrderRequirement.UnlimitedUpgrade -> req.slot == ComputerPart.Cooler
                    is OrderRequirement.ReplaceMissingPart -> req.slot == ComputerPart.Cooler
                    is OrderRequirement.DowngradePart -> req.slot == ComputerPart.Cooler
                    else -> false
                }
            }
            val origCooler = snap.parts.firstOrNull { it.slot == ComputerPart.Cooler }
            val deliveredCooler = target.parts[ComputerPart.Cooler]
            val coolerReplaced = deliveredCooler != null && (deliveredCooler.instanceId == 0L || deliveredCooler.instanceId != origCooler?.instanceId)
            val needsLowestCooler = !explicitCoolerReq && (
                OrderRequirement.FixCoolingShortage in order.requirements ||
                    (snap.coolerWatts > 0 && target.cpuThermalDemandWatts > snap.coolerWatts && coolerReplaced)
                )
            if (needsLowestCooler && deliveredCooler != null) {
                val lowestCooler = Product.entries
                    .filter { it.category == ShopCategory.Cooling && it.coolerWatts >= target.cpuThermalDemandWatts }
                    .minByOrNull { it.price }
                if (lowestCooler != null && deliveredCooler.product != lowestCooler) {
                    return OrderEvaluation(
                        false,
                        "散热补强仅接受刚好压制处理器发热（${target.cpuThermalDemandWatts}W）的最低达标散热器：${lowestCooler.shopName}（${yuan(lowestCooler.price)}），请勿超规格安装更贵散热器。",
                    )
                }
            }
        }
    }

    val invoice = buildSubmissionInvoice(order, target)
    return OrderEvaluation(
        passed = true,
        feedback = "客户试机满意，验收通过！入账 ${yuan(invoice.totalAmount)}，声望经验 +${invoice.xpEarned}。",
        invoice = invoice,
    )
}

internal fun RepairSession.evaluateActiveOrder(): OrderEvaluation {
    val first = activeOrders.firstOrNull() ?: return OrderEvaluation(false, "当前没有进行中的委托。")
    return evaluateOrder(first.id)
}

internal fun RepairSession.submitOrder(
    orderId: Int,
    random: Random = Random.Default,
): Pair<RepairSession, OrderEvaluation> {
    val order = activeOrders.firstOrNull { it.id == orderId }
        ?: return this to OrderEvaluation(false, "当前没有对应的进行中委托。")
    val evaluation = evaluateOrder(orderId)
    val invoice = evaluation.invoice
    if (!evaluation.passed || invoice == null) return this to evaluation
    val benchIdx = order.assignedBenchIndex
    var paid = copy(
        balance = balance + invoice.orderTotalAmount,
        reputationXp = reputationXp + invoice.xpEarned,
        activeOrders = activeOrders.filterNot { it.id == orderId },
        completedOrders = completedOrders + 1,
        freeRefreshAvailable = true, // 1 free refresh per completed order (non-stacking)
        giveawayAvailable = true,    // 1 free giveaway chance per completed order (non-stacking)
        inventory = inventory.clearOrderOwner(order),
        warehouse = warehouse.clearOrderOwner(order),
    )
    if (benchIdx != null && benchIdx in 0 until paid.workbenchLevel) {
        paid = paid.updateBench(benchIdx) {
            it.copy(
                ownership = BenchOwnership.Idle,
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
                bootVerified = false,
                benchmarkRecord = null,
            )
        }
    }
    val (afterSales, soldSelfPcs) = paid.rollSelfOperatedSales(random)
    if (soldSelfPcs.isEmpty()) {
        return afterSales to evaluation
    }
    val selfTotal = soldSelfPcs.sumOf { it.price }
    val combinedInvoice = invoice.copy(
        totalAmount = invoice.orderTotalAmount + selfTotal,
        selfSales = soldSelfPcs,
    )
    val combinedEval = evaluation.copy(
        feedback = "客户试机满意，验收通过！订单入账 ${yuan(invoice.orderTotalAmount)}，自营售出 ${soldSelfPcs.size} 台（+${yuan(selfTotal)}），声望经验 +${invoice.xpEarned}。",
        invoice = combinedInvoice,
    )
    return afterSales to combinedEval
}

internal fun RepairSession.submitActiveOrder(random: Random = Random.Default): Pair<RepairSession, OrderEvaluation> {
    val first = activeOrders.firstOrNull() ?: return this to OrderEvaluation(false, "当前没有进行中的委托。")
    return submitOrder(first.id, random)
}

private fun RepairSession.buildSubmissionInvoice(order: WorkshopOrder, target: RepairSession): SettlementInvoice {
    val lines = mutableListOf<InvoiceLine>()
    val snap = order.originalSnapshot
    val markup = ReputationTier.forStars(reputationStars).partMarkupMultiplier
    var effectivePartsBaseCost = 0

    if (snap == null) {
        // From-scratch build: sum all mounted parts (excluding SidePanel, and at most 1 GPU + 1 GPU cable),
        // capped by budgetCap if > 0, billed at star markup.
        val allowedGpuSlot = ComputerPart.graphicsSlots.firstOrNull { target.parts[it] != null }
        val allowedGpuLead = allowedGpuSlot?.let { ComputerPart.graphicsLeads[ComputerPart.graphicsSlots.indexOf(it)] }
        val rawCost = target.parts.entries
            .filter { (slot, _) ->
                slot != ComputerPart.SidePanel &&
                    (slot !in ComputerPart.graphicsSlots || slot == allowedGpuSlot) &&
                    (slot !in ComputerPart.graphicsLeads || slot == allowedGpuLead)
            }
            .sumOf { (_, part) -> part.product?.price ?: 0 }
        val cappedBase = if (order.budgetCap > 0) minOf(rawCost, order.budgetCap) else rawCost
        effectivePartsBaseCost += cappedBase
        val partsCharge = (cappedBase * markup).roundToInt()
        if (partsCharge > 0) {
            lines += InvoiceLine("配件费 · 整机装机", partsCharge)
        }
    } else {
        val reqs = order.requirements
        val hasBenchmarkUpgrade = reqs.any { it is OrderRequirement.ReachBenchmark }
        val isJustBootRepair = OrderRequirement.JustBoot in reqs

        if (hasBenchmarkUpgrade || isJustBootRepair) {
            // Legacy upgrade-to-benchmark or JustBoot repair: bill all parts that are NOT retained healthy originals, capped by order.budgetCap
            val healthyIds = snap.parts.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
            val brokenById = snap.parts.filter { it.wasBroken && it.instanceId != 0L }.associateBy { it.instanceId }
            val allowedGpuSlot = ComputerPart.graphicsSlots.firstOrNull { target.parts[it] != null }
            var remainingCap = if (order.budgetCap > 0) order.budgetCap else Int.MAX_VALUE
            var partsTotal = 0
            for ((slot, part) in target.parts) {
                if (slot == ComputerPart.SidePanel) continue
                if (slot in ComputerPart.graphicsSlots && slot != allowedGpuSlot) continue
                if (part.instanceId != 0L && part.instanceId in healthyIds) continue
                val basePrice = part.product?.price ?: 0
                val allowed = minOf(basePrice, remainingCap).coerceAtLeast(0)
                remainingCap -= allowed
                effectivePartsBaseCost += allowed
                val isRepairedBroken = part.instanceId != 0L && part.instanceId in brokenById
                partsTotal += if (isRepairedBroken) allowed else (allowed * markup).roundToInt()
            }
            val label = if (isJustBootRepair) "配件费 · 应急配齐" else "配件费 · 性能升级"
            if (partsTotal > 0) lines += InvoiceLine(label, partsTotal)
        } else {
            // Per-requirement billing (only required categories + consequential PSU/Cooler upgrades!)
            val brokenReqs = reqs.filterIsInstance<OrderRequirement.FixLowDurability>().map { it.slot }.toSet()
            val flexReqs = reqs.filterIsInstance<OrderRequirement.FlexibleReplace>()
            val limitedUpReqs = reqs.filterIsInstance<OrderRequirement.LimitedUpgrade>()
            val unlimitedReqs = reqs.filterIsInstance<OrderRequirement.UnlimitedUpgrade>()
            val missingReqs = reqs.filterIsInstance<OrderRequirement.ReplaceMissingPart>()
            val downgradeReqs = reqs.filterIsInstance<OrderRequirement.DowngradePart>()
            val gpuUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeGpu>().firstOrNull()
            val cpuUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeCpu>().firstOrNull()
            val ramUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeRam>().firstOrNull()
            val storageUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeStorage>().firstOrNull()
            val caseChange = reqs.filterIsInstance<OrderRequirement.ChangeCase>().firstOrNull()
            val fixPower = OrderRequirement.FixPowerShortage in reqs
            val fixCooling = OrderRequirement.FixCoolingShortage in reqs

            fun tierCapFor(slot: ComputerPart, maxTier: Int): Int {
                val cat = shopCategoryForSlot(slot) ?: return 0
                val tiers = catalogTiersFor(cat)
                if (tiers.isEmpty()) return 0
                return tiers[maxTier.coerceIn(0, tiers.lastIndex)].price
            }

            fun flexCapFor(req: OrderRequirement.FlexibleReplace): Int =
                tierCapFor(req.slot, req.originalTier + req.maxTierOffset)

            fun limitedUpCapFor(req: OrderRequirement.LimitedUpgrade): Int =
                tierCapFor(req.slot, req.originalTier + req.maxTierOffset)

            fun downgradeCapFor(req: OrderRequirement.DowngradePart): Int {
                if (req.targetProductName.isNotBlank()) {
                    Product.entries.firstOrNull { it.name == req.targetProductName }?.let { return it.price }
                }
                return tierCapFor(req.slot, req.maxTier)
            }

            fun billSinglePart(
                label: String,
                delivered: HardwarePart?,
                origRecord: OriginalPartRecord?,
                capPrice: Int,
            ) {
                val p = delivered ?: return
                val raw = p.product?.price ?: return
                val capped = if (capPrice > 0) minOf(raw, capPrice) else raw
                effectivePartsBaseCost += capped
                val repairedOrig = origRecord != null && origRecord.wasBroken &&
                    origRecord.instanceId != 0L && p.instanceId == origRecord.instanceId
                val charge = if (repairedOrig) capped else (capped * markup).roundToInt()
                if (charge > 0) {
                    val suffix = if (repairedOrig) " (原件修复)" else ""
                    lines += InvoiceLine("配件费 · $label$suffix", charge)
                }
            }

            fun billMultiSlotParts(
                label: String,
                billableParts: List<HardwarePart>,
                brokenIds: Set<Long>,
                maxAllowedGb: Int,
                priceCap: Int,
                maxUnits: Int = Int.MAX_VALUE,
            ) {
                var remainingGb = maxAllowedGb
                var remainingCap = priceCap
                var totalCharge = 0
                for (part in billableParts.take(maxUnits)) {
                    val raw = part.product?.price ?: continue
                    val capGb = part.specification.capacityGb
                    val gbAllowedBase = when {
                        remainingGb == Int.MAX_VALUE || capGb <= 0 -> raw
                        remainingGb <= 0 -> 0
                        capGb <= remainingGb -> {
                            remainingGb -= capGb
                            raw
                        }
                        else -> {
                            val proRata = (raw.toDouble() * remainingGb / capGb).roundToInt()
                            remainingGb = 0
                            proRata
                        }
                    }
                    val allowed = minOf(gbAllowedBase, remainingCap).coerceAtLeast(0)
                    if (remainingCap != Int.MAX_VALUE) remainingCap -= allowed
                    effectivePartsBaseCost += allowed
                    val isRepaired = part.instanceId != 0L && part.instanceId in brokenIds
                    totalCharge += if (isRepaired) allowed else (allowed * markup).roundToInt()
                }
                if (totalCharge > 0) lines += InvoiceLine("配件费 · $label", totalCharge)
            }

            // GPU (strictly at most 1 GPU billed!)
            val gpuBroken = brokenReqs.any { it in ComputerPart.graphicsSlots }
            val gpuFlex = flexReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuLimitedUp = limitedUpReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuUnlimited = unlimitedReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuMissing = missingReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuDowngrade = downgradeReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            if (gpuBroken || gpuUpgrade != null || gpuFlex != null || gpuLimitedUp != null || gpuUnlimited != null || gpuMissing != null || gpuDowngrade != null) {
                val origGpu = snap.parts.firstOrNull { it.slot in ComputerPart.graphicsSlots }
                val deliveredGpu = ComputerPart.graphicsSlots.mapNotNull { target.parts[it] }.firstOrNull()
                val targetCap = gpuUpgrade?.let { ug ->
                    ug.targetPrice.takeIf { it > 0 }
                        ?: Product.entries.filter { it.category == ShopCategory.Graphics && staticGraphicsScore(it.newPart()) >= ug.minStaticScore }
                            .minOfOrNull { it.price } ?: 0
                } ?: 0
                val uncapped = gpuUnlimited != null || (gpuMissing != null && gpuMissing.referencePrice <= 0)
                val cap = if (uncapped) {
                    0
                } else {
                    maxOf(
                        if (gpuBroken) origGpu?.shopPrice ?: 0 else 0,
                        targetCap,
                        gpuFlex?.let(::flexCapFor) ?: 0,
                        gpuLimitedUp?.let(::limitedUpCapFor) ?: 0,
                        gpuMissing?.referencePrice ?: 0,
                        gpuDowngrade?.let(::downgradeCapFor) ?: 0,
                    )
                }
                billSinglePart("显卡", deliveredGpu, origGpu, cap)
            }

            // CPU
            val cpuBroken = ComputerPart.Processor in brokenReqs
            val cpuFlex = flexReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuLimitedUp = limitedUpReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuUnlimited = unlimitedReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuMissing = missingReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuDowngrade = downgradeReqs.firstOrNull { it.slot == ComputerPart.Processor }
            if (cpuBroken || cpuUpgrade != null || cpuFlex != null || cpuLimitedUp != null || cpuUnlimited != null || cpuMissing != null || cpuDowngrade != null) {
                val origCpu = snap.parts.firstOrNull { it.slot == ComputerPart.Processor }
                val deliveredCpu = target.parts[ComputerPart.Processor]
                val targetCap = cpuUpgrade?.let { uc ->
                    uc.targetPrice.takeIf { it > 0 }
                        ?: Product.entries.filter { it.category == ShopCategory.Cpu && staticCpuScore(it) >= uc.minCpuScore }
                            .minOfOrNull { it.price } ?: 0
                } ?: 0
                val uncapped = cpuUnlimited != null || (cpuMissing != null && cpuMissing.referencePrice <= 0)
                val cap = if (uncapped) {
                    0
                } else {
                    maxOf(
                        if (cpuBroken) origCpu?.shopPrice ?: 0 else 0,
                        targetCap,
                        cpuFlex?.let(::flexCapFor) ?: 0,
                        cpuLimitedUp?.let(::limitedUpCapFor) ?: 0,
                        cpuMissing?.referencePrice ?: 0,
                        cpuDowngrade?.let(::downgradeCapFor) ?: 0,
                    )
                }
                billSinglePart("处理器", deliveredCpu, origCpu, cap)
            }

            // Motherboard
            val boardBroken = ComputerPart.Motherboard in brokenReqs
            val boardFlex = flexReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            val boardLimitedUp = limitedUpReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            val boardUnlimited = unlimitedReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            val boardMissing = missingReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            if (boardBroken || boardFlex != null || boardLimitedUp != null || boardUnlimited != null || boardMissing != null) {
                val origBoard = snap.parts.firstOrNull { it.slot == ComputerPart.Motherboard }
                val uncapped = boardUnlimited != null || (boardMissing != null && boardMissing.referencePrice <= 0)
                val cap = if (uncapped) {
                    0
                } else {
                    maxOf(
                        if (boardBroken) origBoard?.shopPrice ?: 0 else 0,
                        boardFlex?.let(::flexCapFor) ?: 0,
                        boardLimitedUp?.let(::limitedUpCapFor) ?: 0,
                        boardMissing?.referencePrice ?: 0,
                    )
                }
                billSinglePart("主板", target.parts[ComputerPart.Motherboard], origBoard, cap)
            }

            // PSU (including consequential PSU upgrade when upgraded GPU/CPU exceeds original PSU capacity!)
            val origPsu = snap.parts.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val deliveredPsu = target.parts[ComputerPart.PowerSupply]
            val psuBroken = ComputerPart.PowerSupply in brokenReqs
            val psuFlex = flexReqs.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val psuLimitedUp = limitedUpReqs.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val psuUnlimited = unlimitedReqs.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val psuMissing = missingReqs.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val psuConsequential = snap.psuWatts > 0 && target.requiredPowerWatts > snap.psuWatts &&
                deliveredPsu != null && (deliveredPsu.instanceId == 0L || deliveredPsu.instanceId != origPsu?.instanceId)
            if (psuBroken || fixPower || psuConsequential || psuFlex != null || psuLimitedUp != null || psuUnlimited != null || psuMissing != null) {
                val neededWatts = target.requiredPowerWatts
                val targetCap = if (fixPower || psuConsequential) {
                    Product.entries.filter { it.category == ShopCategory.Power && it.spec.powerWatts >= neededWatts }
                        .minOfOrNull { it.price }
                        ?: Product.entries.filter { it.category == ShopCategory.Power }.maxOf { it.price }
                } else 0
                val uncapped = psuUnlimited != null || (psuMissing != null && psuMissing.referencePrice <= 0)
                val cap = if (uncapped) {
                    0
                } else {
                    maxOf(
                        if (psuBroken) origPsu?.shopPrice ?: 0 else 0,
                        targetCap,
                        psuFlex?.let(::flexCapFor) ?: 0,
                        psuLimitedUp?.let(::limitedUpCapFor) ?: 0,
                        psuMissing?.referencePrice ?: 0,
                    )
                }
                billSinglePart("电源", deliveredPsu, origPsu, cap)
            }

            // Cooler (including consequential Cooler upgrade when upgraded CPU exceeds original Cooler capacity!)
            val origCooler = snap.parts.firstOrNull { it.slot == ComputerPart.Cooler }
            val deliveredCooler = target.parts[ComputerPart.Cooler]
            val coolerBroken = ComputerPart.Cooler in brokenReqs
            val coolerFlex = flexReqs.firstOrNull { it.slot == ComputerPart.Cooler }
            val coolerLimitedUp = limitedUpReqs.firstOrNull { it.slot == ComputerPart.Cooler }
            val coolerUnlimited = unlimitedReqs.firstOrNull { it.slot == ComputerPart.Cooler }
            val coolerMissing = missingReqs.firstOrNull { it.slot == ComputerPart.Cooler }
            val coolerConsequential = snap.coolerWatts > 0 && target.cpuThermalDemandWatts > snap.coolerWatts &&
                deliveredCooler != null && (deliveredCooler.instanceId == 0L || deliveredCooler.instanceId != origCooler?.instanceId)
            if (coolerBroken || fixCooling || coolerConsequential || coolerFlex != null || coolerLimitedUp != null || coolerUnlimited != null || coolerMissing != null) {
                val neededWatts = target.cpuThermalDemandWatts
                val targetCap = if (fixCooling || coolerConsequential) {
                    Product.entries.filter { it.category == ShopCategory.Cooling && it.coolerWatts >= neededWatts }
                        .minOfOrNull { it.price }
                        ?: Product.entries.filter { it.category == ShopCategory.Cooling }.maxOf { it.price }
                } else 0
                val uncapped = coolerUnlimited != null || (coolerMissing != null && coolerMissing.referencePrice <= 0)
                val cap = if (uncapped) {
                    0
                } else {
                    maxOf(
                        if (coolerBroken) origCooler?.shopPrice ?: 0 else 0,
                        targetCap,
                        coolerFlex?.let(::flexCapFor) ?: 0,
                        coolerLimitedUp?.let(::limitedUpCapFor) ?: 0,
                        coolerMissing?.referencePrice ?: 0,
                    )
                }
                billSinglePart("散热器", deliveredCooler, origCooler, cap)
            }

            // Case
            if (caseChange != null) {
                val targetCap = Product.entries.firstOrNull { it.caseStyle == caseChange.targetStyle }?.price ?: 0
                billSinglePart("机箱", target.parts[ComputerPart.Chassis], null, targetCap)
            }

            // RAM (broken, limited/unlimited model upgrade, expansion, missing, downgrade, legacy flex)
            val ramBroken = brokenReqs.any { it in ComputerPart.memorySlots }
            val ramFlex = flexReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramLimitedUp = limitedUpReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramUnlimited = unlimitedReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramMissing = missingReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramDowngrade = downgradeReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            if (ramBroken || ramUpgrade != null || ramFlex != null || ramLimitedUp != null || ramUnlimited != null || ramMissing != null || ramDowngrade != null) {
                val origRams = snap.parts.filter { it.slot in ComputerPart.memorySlots }
                val healthyIds = origRams.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val brokenIds = origRams.filter { it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val billableSticks = ComputerPart.memorySlots.mapNotNull { target.parts[it] }
                    .filter { it.instanceId == 0L || it.instanceId !in healthyIds }
                val origHealthyGb = origRams.filter { !it.wasBroken }.sumOf { it.product.spec.capacityGb }
                when {
                    ramLimitedUp != null || ramUnlimited != null -> {
                        // Model upgrade: accept 1..N qualifying sticks, bill up to original total capacity (excess not billed)
                        billMultiSlotParts("内存", billableSticks, brokenIds, maxAllowedGb = snap.ramTotalGb.coerceAtLeast(8), priceCap = Int.MAX_VALUE)
                    }
                    ramDowngrade != null -> {
                        billMultiSlotParts("内存", billableSticks, brokenIds, maxAllowedGb = snap.ramTotalGb.coerceAtLeast(8), priceCap = Int.MAX_VALUE)
                    }
                    ramUpgrade != null && ramUpgrade.requiredTier >= 0 -> {
                        // Same-tier expansion: bill added same-tier sticks up to targetTotalGb (excess capacity not billed)
                        val allowedAddedGb = (ramUpgrade.minTotalGb - origHealthyGb).coerceAtLeast(0)
                        billMultiSlotParts("内存", billableSticks, brokenIds, maxAllowedGb = allowedAddedGb, priceCap = Int.MAX_VALUE)
                    }
                    ramUpgrade != null -> {
                        // Legacy expansion order fallback
                        val cap = if (order.budgetCap > 0) order.budgetCap else {
                            val addedGb = (ramUpgrade.minTotalGb - snap.ramTotalGb).coerceAtLeast(16)
                            (((addedGb + 15) / 16).coerceAtLeast(1) * Product.HynixDdr5_16G_5600.price * 1.3).roundToInt()
                        }
                        billMultiSlotParts("内存", billableSticks, brokenIds, maxAllowedGb = Int.MAX_VALUE, priceCap = cap)
                    }
                    ramMissing != null -> {
                        val cap = if (ramMissing.referencePrice > 0) ramMissing.referencePrice else Int.MAX_VALUE
                        billMultiSlotParts("内存", billableSticks, brokenIds, maxAllowedGb = Int.MAX_VALUE, priceCap = cap, maxUnits = 1)
                    }
                    else -> {
                        val cap = maxOf(
                            origRams.filter { it.wasBroken }.sumOf { it.shopPrice },
                            ramFlex?.let(::flexCapFor) ?: 0,
                        )
                        val brokenGb = origRams.filter { it.wasBroken }.sumOf { it.product.spec.capacityGb }.takeIf { it > 0 } ?: Int.MAX_VALUE
                        billMultiSlotParts("内存", billableSticks, brokenIds, maxAllowedGb = brokenGb, priceCap = cap)
                    }
                }
            }

            // Storage (same exact logic as RAM: model upgrade capped by orig capacity; expansion same-tier capped by target capacity)
            val diskSlots = ComputerPart.diskSlots + ComputerPart.HardDrive
            val diskBroken = brokenReqs.any { it in diskSlots }
            val diskFlex = flexReqs.firstOrNull { it.slot in diskSlots }
            val diskLimitedUp = limitedUpReqs.firstOrNull { it.slot in diskSlots }
            val diskUnlimited = unlimitedReqs.firstOrNull { it.slot in diskSlots }
            val diskMissing = missingReqs.firstOrNull { it.slot in diskSlots }
            val diskDowngrade = downgradeReqs.firstOrNull { it.slot in diskSlots }
            if (diskBroken || storageUpgrade != null || diskFlex != null || diskLimitedUp != null || diskUnlimited != null || diskMissing != null || diskDowngrade != null) {
                val origDisks = snap.parts.filter { it.slot in diskSlots }
                val healthyIds = origDisks.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val brokenIds = origDisks.filter { it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val billableDisks = diskSlots.mapNotNull { target.parts[it] }
                    .filter { it.instanceId == 0L || it.instanceId !in healthyIds }
                val origHealthyGb = origDisks.filter { !it.wasBroken }.sumOf { it.product.spec.capacityGb }
                when {
                    diskLimitedUp != null || diskUnlimited != null -> {
                        billMultiSlotParts("硬盘", billableDisks, brokenIds, maxAllowedGb = snap.storageTotalGb.coerceAtLeast(500), priceCap = Int.MAX_VALUE)
                    }
                    diskDowngrade != null -> {
                        billMultiSlotParts("硬盘", billableDisks, brokenIds, maxAllowedGb = snap.storageTotalGb.coerceAtLeast(500), priceCap = Int.MAX_VALUE)
                    }
                    storageUpgrade != null && storageUpgrade.requiredTier >= 0 -> {
                        val allowedAddedGb = (storageUpgrade.minTotalGb - origHealthyGb).coerceAtLeast(0)
                        billMultiSlotParts("硬盘", billableDisks, brokenIds, maxAllowedGb = allowedAddedGb, priceCap = Int.MAX_VALUE)
                    }
                    storageUpgrade != null -> {
                        val cap = if (order.budgetCap > 0) order.budgetCap else (Product.Pro990_2T.price * 1.2).roundToInt()
                        billMultiSlotParts("硬盘", billableDisks, brokenIds, maxAllowedGb = Int.MAX_VALUE, priceCap = cap)
                    }
                    diskMissing != null -> {
                        val cap = if (diskMissing.referencePrice > 0) diskMissing.referencePrice else Int.MAX_VALUE
                        billMultiSlotParts("硬盘", billableDisks, brokenIds, maxAllowedGb = Int.MAX_VALUE, priceCap = cap, maxUnits = 1)
                    }
                    else -> {
                        val cap = maxOf(
                            origDisks.filter { it.wasBroken }.sumOf { it.shopPrice },
                            diskFlex?.let(::flexCapFor) ?: 0,
                        )
                        val brokenGb = origDisks.filter { it.wasBroken }.sumOf { it.product.spec.capacityGb }.takeIf { it > 0 } ?: Int.MAX_VALUE
                        billMultiSlotParts("硬盘", billableDisks, brokenIds, maxAllowedGb = brokenGb, priceCap = cap)
                    }
                }
            }

            // Newly installed cables required by missing parts (e.g., GraphicsCable / MotherboardCable / DriveCable)
            if (missingReqs.isNotEmpty()) {
                val cableSlots = listOf(ComputerPart.MotherboardCable, ComputerPart.DriveCable, ComputerPart.GraphicsCable)
                val origCableSlots = snap.parts.map { it.slot }.toSet()
                var cableBase = 0
                for (cSlot in cableSlots) {
                    if (cSlot !in origCableSlots) {
                        cableBase += target.parts[cSlot]?.product?.price ?: 0
                    }
                }
                if (cableBase > 0) {
                    effectivePartsBaseCost += cableBase
                    lines += InvoiceLine("配件费 · 补配线材", (cableBase * markup).roundToInt())
                }
            }
        }
    }

    // Thermal paste consumable charge (¥20) only when order requirements inevitably disturb CPU/Cooler/Board
    val pasteUsed = orderRequiresThermalPaste(order, target)
    if (pasteUsed) {
        lines += InvoiceLine("耗材费 · CPU 硅脂", PasteChargePerUse)
    }

    // OS installation fee only when the order genuinely requires installing the OS (reinstall, custom build, replaced boot disk)
    if (orderRequiresOsInstall(order, target)) {
        val osFee = osInstallFee()
        lines += InvoiceLine("系统安装费 (${reputationStars}★)", osFee)
    }

    // Fixed ¥500 inspection fee for 3★ Blind Mystery Diagnosis orders
    if (order.title.startsWith("盲检排障")) {
        lines += InvoiceLine("专家检查费", BlindDiagnosisBaseFee)
    }

    // Labor fee scaled by current reputation star multiplier
    val labor = laborFeeFor(order.difficulty)
    lines += InvoiceLine("工时费 (${order.difficulty.label} · ${reputationStars}★)", labor)

    // Collect actual shopkeeper expenses (purchase cost basis of newly installed parts + paste cost)
    val expenseLines = mutableListOf<InvoiceLine>()
    val origInstanceIds = snap?.parts?.map { it.instanceId }?.filter { it != 0L }?.toSet().orEmpty()
    val installedEntries = target.parts.entries
        .filter { (slot, _) -> slot != ComputerPart.SidePanel }
        .filter { (_, part) -> snap == null || part.instanceId == 0L || part.instanceId !in origInstanceIds }
        .sortedBy { (slot, _) -> slot.inventoryOrder }
    val expenseByLabel = linkedMapOf<String, Int>()
    for ((slot, part) in installedEntries) {
        val key = if (part.costBasis > 0) "进货 · ${slot.label}" else "库存复用 · ${slot.label}"
        expenseByLabel[key] = (expenseByLabel[key] ?: 0) + part.costBasis
    }
    for ((label, cost) in expenseByLabel) {
        expenseLines += InvoiceLine(label, cost)
    }
    if (pasteUsed) {
        expenseLines += InvoiceLine("耗材 · CPU 硅脂", PasteCostPerUse)
    }

    val orderTotal = lines.sumOf { it.amount }
    val xpEarned = order.difficulty.xpReward + (effectivePartsBaseCost / 1000)

    return SettlementInvoice(
        title = "交单结算单",
        customerName = order.customerName,
        isAbandon = false,
        lines = lines,
        totalAmount = orderTotal,
        xpEarned = xpEarned,
        orderTotalAmount = orderTotal,
        expenseLines = expenseLines,
    )
}

internal fun RepairSession.osInstallFee(): Int =
    (OsInstallBaseFee * ReputationTier.forStars(reputationStars).laborMultiplier).roundToInt()

private fun orderRequiresOsInstall(order: WorkshopOrder, target: RepairSession): Boolean {
    if (order.kind == OrderKind.CustomBuild) return true
    if (OrderRequirement.ReinstallSystem in order.requirements) return true
    val bootSlot = target.bootDisk ?: return false
    val bootPart = target.parts[bootSlot] ?: return false
    if (bootPart.system != DiskSystem.Reinstalled) return false
    val diskSlots = ComputerPart.diskSlots + ComputerPart.HardDrive
    return order.requirements.any { req ->
        when (req) {
            is OrderRequirement.FixLowDurability -> req.slot in diskSlots
            is OrderRequirement.FlexibleReplace -> req.slot in diskSlots
            is OrderRequirement.LimitedUpgrade -> req.slot in diskSlots
            is OrderRequirement.UnlimitedUpgrade -> req.slot in diskSlots
            is OrderRequirement.ReplaceMissingPart -> req.slot in diskSlots
            is OrderRequirement.DowngradePart -> req.slot in diskSlots
            is OrderRequirement.UpgradeStorage -> true
            OrderRequirement.JustBoot,
            is OrderRequirement.ReachBenchmark -> {
                val origIds = order.originalSnapshot?.parts
                    ?.filter { it.slot in diskSlots && it.instanceId != 0L }
                    ?.map { it.instanceId }?.toSet().orEmpty()
                bootPart.instanceId == 0L || bootPart.instanceId !in origIds
            }
            else -> false
        }
    }
}

private fun orderRequiresThermalPaste(order: WorkshopOrder, target: RepairSession): Boolean {
    if (order.kind == OrderKind.CustomBuild) return true
    val snap = order.originalSnapshot
    if (snap != null && snap.coolerWatts > 0 && target.cpuThermalDemandWatts > snap.coolerWatts) {
        val origCooler = snap.parts.firstOrNull { it.slot == ComputerPart.Cooler }
        val deliveredCooler = target.parts[ComputerPart.Cooler]
        if (deliveredCooler != null && (deliveredCooler.instanceId == 0L || deliveredCooler.instanceId != origCooler?.instanceId)) {
            return true
        }
    }
    val pasteSlots = setOf(ComputerPart.Processor, ComputerPart.Cooler, ComputerPart.Motherboard)
    for (req in order.requirements) {
        when (req) {
            OrderRequirement.ApplyThermalPaste,
            OrderRequirement.FixCoolingShortage,
            is OrderRequirement.UpgradeCpu,
            is OrderRequirement.ChangeCase -> return true
            is OrderRequirement.FixLowDurability -> if (req.slot in pasteSlots) return true
            is OrderRequirement.FlexibleReplace -> if (req.slot in pasteSlots) return true
            is OrderRequirement.LimitedUpgrade -> if (req.slot in pasteSlots) return true
            is OrderRequirement.UnlimitedUpgrade -> if (req.slot in pasteSlots) return true
            is OrderRequirement.ReplaceMissingPart -> if (req.slot in pasteSlots) return true
            is OrderRequirement.DowngradePart -> if (req.slot in pasteSlots) return true
            is OrderRequirement.FixLooseContact -> if (req.slot in pasteSlots) return true
            OrderRequirement.JustBoot,
            is OrderRequirement.ReachBenchmark -> {
                if (snap != null) {
                    val cpuChanged = target.parts[ComputerPart.Processor]?.instanceId !=
                        snap.parts.firstOrNull { it.slot == ComputerPart.Processor }?.instanceId
                    val coolerChanged = target.parts[ComputerPart.Cooler]?.instanceId !=
                        snap.parts.firstOrNull { it.slot == ComputerPart.Cooler }?.instanceId
                    if (cpuChanged || coolerChanged) return true
                }
            }
            else -> Unit
        }
    }
    return false
}

private fun RepairSession.checkAntiDowngrade(
    snap: OriginalBuildSnapshot,
    reqs: List<OrderRequirement>,
): String? {
    if (OrderRequirement.JustBoot in reqs) return null
    val relaxedSlots = (
        reqs.filterIsInstance<OrderRequirement.FlexibleReplace>().map { it.slot } +
        reqs.filterIsInstance<OrderRequirement.DowngradePart>().map { it.slot }
    ).toSet()

    if (ComputerPart.Processor !in relaxedSlots) {
        val cpuScore = detectedPart(ComputerPart.Processor)?.let { staticCpuScore(it.product) } ?: 0
        if (cpuScore < snap.cpuStaticScore) return "处理器配置低于原机基线，请勿降级替换。"
    }

    if (relaxedSlots.none { it in ComputerPart.graphicsSlots }) {
        val gpuTotal = ComputerPart.graphicsSlots.indices
            .filter(::graphicsPowered)
            .mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
            .sumOf(::staticGraphicsScore)
        if (gpuTotal < snap.gpuStaticTotalScore) return "显卡配置低于原机基线，请勿降级替换。"
    }

    if (relaxedSlots.none { it in ComputerPart.memorySlots }) {
        val ramModules = ComputerPart.memorySlots.mapNotNull(::detectedPart)
        val ramGb = ramModules.sumOf { it.specification.capacityGb }
        val ramScore = staticMemoryScore(ramModules)
        if (ramGb < snap.ramTotalGb || ramScore < snap.ramStaticScore) {
            return "内存总容量或规格低于原机基线（原机 ${snap.ramTotalGb}GB），请勿降级替换。"
        }
    }

    if (relaxedSlots.none { it in ComputerPart.diskSlots || it == ComputerPart.HardDrive }) {
        val drives = availableDisks.mapNotNull { slot -> parts[slot]?.let { slot to it } }
        val storageGb = drives.sumOf { it.second.specification.capacityGb }
        val storageScore = staticStorageSummaryScore(drives)
        if (storageGb < snap.storageTotalGb || storageScore < snap.storageStaticScore) {
            return "硬盘总容量或规格低于原机基线，请勿降级替换。"
        }
    }

    if (ComputerPart.PowerSupply !in relaxedSlots && suppliedPowerWatts < snap.psuWatts) {
        return "电源功率低于原机基线（原机 ${snap.psuWatts}W），请勿降级替换。"
    }
    if (ComputerPart.Cooler !in relaxedSlots && coolerCapacityWatts < snap.coolerWatts) {
        return "散热器压制能力低于原机基线（原机 ${snap.coolerWatts}W），请勿降级替换。"
    }
    if (ComputerPart.Motherboard !in relaxedSlots) {
        val boardPrice = detectedPart(ComputerPart.Motherboard)?.product?.price ?: 0
        if (boardPrice < snap.boardPrice) {
            return "主板档次低于原机基线，请勿降级替换。"
        }
    }
    val hasChangeCase = reqs.any { it is OrderRequirement.ChangeCase }
    if (!hasChangeCase) {
        val currentCase = chassis
        if (currentCase != snap.caseProduct && (currentCase?.price ?: 0) < snap.casePrice) {
            return "机箱规格低于原机基线，请保留原机箱或更换不低于原价的机箱。"
        }
    }
    return null
}

private fun RepairSession.checkDurabilityRules(
    snap: OriginalBuildSnapshot,
    reqs: List<OrderRequirement>,
): String? {
    val upgradedCpu = reqs.any { it is OrderRequirement.UpgradeCpu || (it is OrderRequirement.LimitedUpgrade && it.slot == ComputerPart.Processor) || (it is OrderRequirement.UnlimitedUpgrade && it.slot == ComputerPart.Processor) }
    val upgradedGpu = reqs.any { it is OrderRequirement.UpgradeGpu || (it is OrderRequirement.LimitedUpgrade && it.slot in ComputerPart.graphicsSlots) || (it is OrderRequirement.UnlimitedUpgrade && it.slot in ComputerPart.graphicsSlots) }
    val upgradedRam = reqs.any { it is OrderRequirement.UpgradeRam }
    val upgradedStorage = reqs.any { it is OrderRequirement.UpgradeStorage }
    val upgradedPsu = reqs.any { it is OrderRequirement.FixPowerShortage } || (snap.psuWatts > 0 && requiredPowerWatts > snap.psuWatts)
    val upgradedCooler = reqs.any { it is OrderRequirement.FixCoolingShortage } || (snap.coolerWatts > 0 && cpuThermalDemandWatts > snap.coolerWatts)

    val singles = listOf(
        ComputerPart.Motherboard to false,
        ComputerPart.Processor to upgradedCpu,
        ComputerPart.Cooler to upgradedCooler,
        ComputerPart.PowerSupply to upgradedPsu,
    )
    for ((slot, force80) in singles) {
        val cur = parts[slot] ?: continue
        val orig = snap.parts.firstOrNull { it.slot == slot }
        val minDur = when {
            force80 || orig == null || orig.wasBroken -> 80
            else -> minOf(80, orig.originalDurability)
        }
        if (cur.durability < minDur) {
            return "${slot.label}耐久不足（当前 ${cur.durability}，要求 ≥ $minDur）。"
        }
    }

    checkMultiSlotDurability(
        label = "显卡",
        curParts = ComputerPart.graphicsSlots.mapNotNull { parts[it] },
        origRecords = snap.parts.filter { it.slot in ComputerPart.graphicsSlots },
        isUpgradeAll = upgradedGpu,
        isExpansion = false,
    )?.let { return it }

    checkMultiSlotDurability(
        label = "内存",
        curParts = ComputerPart.memorySlots.mapNotNull { parts[it] },
        origRecords = snap.parts.filter { it.slot in ComputerPart.memorySlots },
        isUpgradeAll = reqs.any {
            (it is OrderRequirement.LimitedUpgrade && it.slot in ComputerPart.memorySlots) ||
                (it is OrderRequirement.UnlimitedUpgrade && it.slot in ComputerPart.memorySlots)
        },
        isExpansion = upgradedRam,
    )?.let { return it }

    checkMultiSlotDurability(
        label = "硬盘",
        curParts = (ComputerPart.diskSlots + ComputerPart.HardDrive).mapNotNull { parts[it] },
        origRecords = snap.parts.filter { it.slot in ComputerPart.diskSlots || it.slot == ComputerPart.HardDrive },
        isUpgradeAll = reqs.any {
            (it is OrderRequirement.LimitedUpgrade && (it.slot in ComputerPart.diskSlots || it.slot == ComputerPart.HardDrive)) ||
                (it is OrderRequirement.UnlimitedUpgrade && (it.slot in ComputerPart.diskSlots || it.slot == ComputerPart.HardDrive))
        },
        isExpansion = upgradedStorage,
    )?.let { return it }

    return null
}

private fun checkMultiSlotDurability(
    label: String,
    curParts: List<HardwarePart>,
    origRecords: List<OriginalPartRecord>,
    isUpgradeAll: Boolean,
    isExpansion: Boolean,
): String? {
    if (curParts.isEmpty()) return null
    if (isUpgradeAll || curParts.size < origRecords.size) {
        val bad = curParts.firstOrNull { it.durability < 80 }
        if (bad != null) return "${label}耐久不足（当前 ${bad.durability}，要求 ≥ 80）。"
        return null
    }
    if (isExpansion) {
        val healthyById = origRecords.filter { !it.wasBroken && it.instanceId != 0L }
            .associateBy { it.instanceId }
        for (cur in curParts) {
            val orig = healthyById[cur.instanceId]
            val minDur = if (orig != null) minOf(80, orig.originalDurability) else 80
            if (cur.durability < minDur) {
                return "${label}耐久不足（当前 ${cur.durability}，要求 ≥ $minDur）。"
            }
        }
        return null
    }
    val remainingOrig = origRecords.toMutableList()
    val unmatchedCur = mutableListOf<HardwarePart>()
    for (cur in curParts) {
        val exact = remainingOrig.firstOrNull { it.instanceId != 0L && it.instanceId == cur.instanceId }
        if (exact != null) {
            remainingOrig.remove(exact)
            val minDur = if (exact.wasBroken) 80 else minOf(80, exact.originalDurability)
            if (cur.durability < minDur) return "${label}耐久不足（当前 ${cur.durability}，要求 ≥ $minDur）。"
        } else {
            unmatchedCur += cur
        }
    }
    val thresholds = remainingOrig.map { if (it.wasBroken) 80 else minOf(80, it.originalDurability) } +
        List((unmatchedCur.size - remainingOrig.size).coerceAtLeast(0)) { 80 }
    val sortedCur = unmatchedCur.sortedBy { it.durability }
    val sortedMin = thresholds.sorted()
    for (i in sortedCur.indices) {
        if (sortedCur[i].durability < sortedMin[i]) {
            return "${label}耐久不足（当前 ${sortedCur[i].durability}，要求 ≥ ${sortedMin[i]}）。"
        }
    }
    return null
}

private fun RepairSession.workingPartsForSlot(slot: ComputerPart): List<HardwarePart> = when {
    slot in ComputerPart.graphicsSlots ->
        ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
    slot in ComputerPart.diskSlots || slot == ComputerPart.HardDrive ->
        availableDisks.mapNotNull { parts[it] }
    else -> slot.compatibleSlots.mapNotNull(::detectedPart)
}

private fun RepairSession.satisfiesRequirement(
    req: OrderRequirement,
    record: BenchmarkRecord?,
    snap: OriginalBuildSnapshot? = null,
): Boolean = when (req) {
    OrderRequirement.FixPowerShortage -> suppliedPowerWatts > 0 && hasEnoughPower
    OrderRequirement.FixCoolingShortage -> coolerCapacityWatts > 0 && hasEnoughCooling
    is OrderRequirement.FixLowDurability -> {
        val workingParts = workingPartsForSlot(req.slot)
        val healthyOrigIds = snap?.parts?.filter { !it.wasBroken && it.instanceId != 0L }?.map { it.instanceId }?.toSet().orEmpty()
        val origBroken = snap?.parts?.firstOrNull {
            it.wasBroken && (
                it.slot == req.slot ||
                    (req.slot in ComputerPart.graphicsSlots && it.slot in ComputerPart.graphicsSlots) ||
                    (req.slot in ComputerPart.memorySlots && it.slot in ComputerPart.memorySlots) ||
                    ((req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) &&
                        (it.slot in ComputerPart.diskSlots || it.slot == ComputerPart.HardDrive))
                )
        }
        val durOk = workingParts.isNotEmpty() && workingParts.all { part ->
            val orig = snap?.parts?.firstOrNull { it.instanceId != 0L && it.instanceId == part.instanceId }
            val minDur = if (orig != null && !orig.wasBroken) minOf(80, orig.originalDurability) else 80
            part.durability >= minDur
        }
        if (!durOk || origBroken == null) {
            durOk
        } else {
            val origTier = productTierIndex(origBroken.product)
            val replaced = workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
            val tierOk = replaced.isNotEmpty() && replaced.all { part ->
                val prod = part.product ?: return@all false
                productTierIndex(prod) == origTier
            }
            val capOk = when {
                req.slot in ComputerPart.memorySlots ->
                    workingParts.sumOf { it.specification.capacityGb } == snap.ramTotalGb
                req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive ->
                    workingParts.sumOf { it.specification.capacityGb } == snap.storageTotalGb
                else -> true
            }
            tierOk && capOk
        }
    }
    is OrderRequirement.FixLooseContact -> {
        val group = req.slot.compatibleSlots
        group.none { parts[it]?.looseContact == true } && group.any { detectedPart(it) != null }
    }
    OrderRequirement.ApplyThermalPaste ->
        parts[ComputerPart.Processor]?.hasPaste == true && coolingAvailable
    OrderRequirement.ReinstallSystem ->
        bootDisk != null && parts[bootDisk]?.system == DiskSystem.Reinstalled
    is OrderRequirement.UpgradeRam -> {
        val working = ComputerPart.memorySlots.mapNotNull(::detectedPart)
        val totalRam = working.sumOf { it.specification.capacityGb }
        if (totalRam < req.minTotalGb) {
            false
        } else if (req.requiredTier >= 0) {
            val healthyOrigIds = snap?.parts?.filter { !it.wasBroken && it.instanceId != 0L }?.map { it.instanceId }?.toSet().orEmpty()
            val added = working.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
            added.isNotEmpty() && added.all { part ->
                val prod = part.product ?: return@all false
                part.durability >= 80 && productTierIndex(prod) == req.requiredTier
            }
        } else {
            true
        }
    }
    is OrderRequirement.UpgradeStorage -> {
        val working = availableDisks.mapNotNull { parts[it] }
        val totalStorage = working.sumOf { it.specification.capacityGb }
        if (totalStorage < req.minTotalGb) {
            false
        } else if (req.requiredTier >= 0) {
            val healthyOrigIds = snap?.parts?.filter { !it.wasBroken && it.instanceId != 0L }?.map { it.instanceId }?.toSet().orEmpty()
            val added = working.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
            added.isNotEmpty() && added.all { part ->
                val prod = part.product ?: return@all false
                part.durability >= 80 && productTierIndex(prod) == req.requiredTier
            }
        } else {
            true
        }
    }
    is OrderRequirement.UpgradeGpu -> {
        val bestStaticGpu = ComputerPart.graphicsSlots.indices
            .filter(::graphicsPowered)
            .mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
            .maxOfOrNull(::staticGraphicsScore) ?: 0
        bestStaticGpu >= req.minStaticScore
    }
    is OrderRequirement.UpgradeCpu -> {
        val cpuStatic = detectedPart(ComputerPart.Processor)?.let { staticCpuScore(it.product) } ?: 0
        cpuStatic >= req.minCpuScore
    }
    is OrderRequirement.ChangeCase -> chassis?.caseStyle == req.targetStyle
    is OrderRequirement.ReachBenchmark -> {
        if (!hasEnoughPower || !hasEnoughCooling || record == null || !record.hasRun) {
            false
        } else {
            record.scoreFor(req.metric) >= req.minScore
        }
    }
    is OrderRequirement.FlexibleReplace -> {
        val workingParts = workingPartsForSlot(req.slot)
        val healthyOrigIds = snap?.parts
            ?.filter { !it.wasBroken && it.instanceId != 0L }
            ?.map { it.instanceId }?.toSet().orEmpty()
        val maxAllowedTier = req.originalTier + req.maxTierOffset
        workingParts.isNotEmpty() &&
            workingParts.all { part ->
                val orig = snap?.parts?.firstOrNull { it.instanceId != 0L && it.instanceId == part.instanceId }
                val minDur = if (orig != null && !orig.wasBroken) minOf(80, orig.originalDurability) else 80
                part.durability >= minDur
            } &&
            workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }.all { part ->
                val prod = part.product ?: return@all false
                productTierIndex(prod) in req.originalTier..maxAllowedTier
            }
    }
    is OrderRequirement.LimitedUpgrade -> {
        val workingParts = workingPartsForSlot(req.slot)
        val healthyOrigIds = snap?.parts
            ?.filter { !it.wasBroken && it.instanceId != 0L }
            ?.map { it.instanceId }?.toSet().orEmpty()
        val cat = shopCategoryForSlot(req.slot)
        val maxCatalogTier = cat?.let { catalogTiersFor(it).lastIndex } ?: (req.originalTier + req.maxTierOffset)
        val minAllowedTier = (req.originalTier + 1).coerceAtMost(maxCatalogTier)
        val maxAllowedTier = (req.originalTier + req.maxTierOffset).coerceAtMost(maxCatalogTier)
        val isMulti = req.slot in ComputerPart.memorySlots || req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive
        val checkedParts = if (isMulti) workingParts else workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
        val capOk = when {
            snap == null -> true
            req.slot in ComputerPart.memorySlots -> workingParts.sumOf { it.specification.capacityGb } >= snap.ramTotalGb
            req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive -> workingParts.sumOf { it.specification.capacityGb } >= snap.storageTotalGb
            else -> true
        }
        workingParts.isNotEmpty() &&
            checkedParts.isNotEmpty() &&
            checkedParts.all { part ->
                val prod = part.product ?: return@all false
                (part.instanceId == 0L || part.instanceId !in healthyOrigIds) &&
                    part.durability >= 80 &&
                    productTierIndex(prod) in minAllowedTier..maxAllowedTier
            } && capOk
    }
    is OrderRequirement.UnlimitedUpgrade -> {
        val workingParts = workingPartsForSlot(req.slot)
        val healthyOrigIds = snap?.parts
            ?.filter { !it.wasBroken && it.instanceId != 0L }
            ?.map { it.instanceId }?.toSet().orEmpty()
        val isMulti = req.slot in ComputerPart.memorySlots || req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive
        val checkedParts = if (isMulti) workingParts else workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
        val capOk = when {
            snap == null -> true
            req.slot in ComputerPart.memorySlots -> workingParts.sumOf { it.specification.capacityGb } >= snap.ramTotalGb
            req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive -> workingParts.sumOf { it.specification.capacityGb } >= snap.storageTotalGb
            else -> true
        }
        workingParts.isNotEmpty() &&
            checkedParts.isNotEmpty() &&
            checkedParts.all { part ->
                val prod = part.product ?: return@all false
                (part.instanceId == 0L || part.instanceId !in healthyOrigIds) &&
                    part.durability >= 80 &&
                    productTierIndex(prod) >= req.originalTier + 1
            } && capOk
    }
    is OrderRequirement.ReplaceMissingPart -> {
        val workingParts = workingPartsForSlot(req.slot)
        workingParts.isNotEmpty() && workingParts.all { part ->
            val prod = part.product ?: return@all false
            val durOk = part.durability >= 80
            val modelOk = req.targetProductName.isBlank() || prod.name == req.targetProductName
            durOk && modelOk
        }
    }
    is OrderRequirement.DowngradePart -> {
        val workingParts = workingPartsForSlot(req.slot)
        val healthyOrigIds = snap?.parts
            ?.filter { !it.wasBroken && it.instanceId != 0L }
            ?.map { it.instanceId }?.toSet().orEmpty()
        val isMulti = req.slot in ComputerPart.memorySlots || req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive
        val checkedParts = if (isMulti) workingParts else workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
        workingParts.isNotEmpty() &&
            checkedParts.isNotEmpty() &&
            checkedParts.all { part ->
                val prod = part.product ?: return@all false
                val durOk = part.durability >= 80
                val tierOk = if (req.targetProductName.isNotBlank()) {
                    prod.name == req.targetProductName
                } else {
                    productTierIndex(prod) in req.minTier..req.maxTier
                }
                (part.instanceId == 0L || part.instanceId !in healthyOrigIds) && durOk && tierOk
            }
    }
    OrderRequirement.CustomBuildAny -> firstStartupFailure() == null && coolingAvailable
    OrderRequirement.CustomBuildMaxSpec -> {
        val topCase = catalogTiersFor(ShopCategory.Cases).maxBy { it.price }
        val topBoard = catalogTiersFor(ShopCategory.Board).maxBy { it.price }
        val topCpu = catalogTiersFor(ShopCategory.Cpu).maxBy { it.price }
        val topCooler = catalogTiersFor(ShopCategory.Cooling).maxBy { it.price }
        val topGpu = catalogTiersFor(ShopCategory.Graphics).maxBy { it.price }
        val topPsu = catalogTiersFor(ShopCategory.Power).maxBy { it.price }
        val topRam = catalogTiersFor(ShopCategory.Ram).maxBy { it.price }
        val topDrive = catalogTiersFor(ShopCategory.Drives).maxBy { it.price }
        val rams = ComputerPart.memorySlots.mapNotNull(::detectedPart)
        val drives = availableDisks.mapNotNull { parts[it] }
        val gpus = ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
        chassis == topCase &&
            detectedPart(ComputerPart.Motherboard)?.product == topBoard &&
            detectedPart(ComputerPart.Processor)?.product == topCpu &&
            detectedPart(ComputerPart.Cooler)?.product == topCooler &&
            gpus.size == 1 && gpus.single().product == topGpu &&
            detectedPart(ComputerPart.PowerSupply)?.product == topPsu &&
            rams.isNotEmpty() && rams.all { it.product == topRam } &&
            drives.isNotEmpty() && drives.all { it.product == topDrive }
    }
    OrderRequirement.JustBoot -> firstStartupFailure() == null && coolingAvailable
}

private fun failureFeedbackFor(req: OrderRequirement, order: WorkshopOrder): String = when (req) {
    OrderRequirement.FixPowerShortage -> "客户实测满载跑分依然明显偏低，建议开机复查整机供电情况。"
    OrderRequirement.FixCoolingShortage -> "客户反映高负载下温度和降频问题仍未解决，建议开机复查散热表现。"
    is OrderRequirement.FixLowDurability -> "故障的${req.slot.label}未按同等级同容量修好或换新（需耐久 ≥ 80 且保持原型号档次与容量）。"
    is OrderRequirement.FixLooseContact -> "客户反馈仍有部件识别异常，请确认接触不良的位置已重新插牢。"
    OrderRequirement.ApplyThermalPaste -> "处理器导热仍有问题，请确认已涂好硅脂并装稳散热器。"
    OrderRequirement.ReinstallSystem -> "客户开机发现系统尚未重新安装完成。"
    is OrderRequirement.UpgradeRam ->
        if (req.requiredTier >= 0) {
            "内存扩容未达标：需使用与原机同等级的内存条（不允许升级或降级型号，耐久 ≥ 80）将总容量扩至 ${req.minTotalGb} GB。"
        } else {
            "客户查看系统配置发现内存容量还未达到 ${req.minTotalGb} GB 要求。"
        }
    is OrderRequirement.UpgradeStorage ->
        if (req.requiredTier >= 0) {
            "硬盘扩容未达标：需使用与原机同等级的硬盘（不允许升级或降级型号，耐久 ≥ 80）将总容量扩至 ${req.minTotalGb / 1000} TB。"
        } else {
            "客户查看硬盘空间发现总容量还未达到 ${req.minTotalGb / 1000} TB 要求。"
        }
    is OrderRequirement.UpgradeGpu -> "显卡规格未达到客户要求的 ${req.minLabel} 档次。"
    is OrderRequirement.UpgradeCpu -> "处理器规格未达到客户要求的 ${req.hintLabel} 档次。"
    is OrderRequirement.ChangeCase -> "客户表示机箱外观风格还未换成要求的款式。"
    is OrderRequirement.ReachBenchmark ->
        if (order.kind == OrderKind.CustomBuild) {
            "实测${req.metric.label}尚未达到客户要求的 ${req.minScore} 分（同时需确保供电与散热达标）。"
        } else {
            "升级后的${req.metric.label}仍未达到 ${req.minScore} 分，建议检查性能瓶颈、供电或散热。"
        }
    is OrderRequirement.FlexibleReplace ->
        "客户觉得更换的${req.slot.label}不符合要求（需平级至高 ${req.maxTierOffset} 档且耐久 ≥ 80）。"
    is OrderRequirement.LimitedUpgrade ->
        "有限升级未达标：${req.slot.label}需比原型号高 1~${req.maxTierOffset} 级（不可平级也不可超出 ${req.maxTierOffset} 级，耐久 ≥ 80）。"
    is OrderRequirement.UnlimitedUpgrade ->
        "无上限升级未达标：${req.slot.label}需升级至比原型号更高的档次（+1 级至最高级，不可平级，耐久 ≥ 80）。"
    is OrderRequirement.ReplaceMissingPart -> {
        if (req.targetProductName.isNotBlank()) {
            val targetModel = Product.entries.firstOrNull { it.name == req.targetProductName }?.shopName ?: req.targetProductName
            "客户指定缺失的${req.slot.label}必须补装 $targetModel（耐久 ≥ 80）。"
        } else {
            "缺失的${req.slot.label}尚未补装到位或耐久不足（需耐久 ≥ 80）。"
        }
    }
    is OrderRequirement.DowngradePart -> {
        if (req.targetProductName.isNotBlank()) {
            val targetModel = Product.entries.firstOrNull { it.name == req.targetProductName }?.shopName ?: req.targetProductName
            "客户指定将${req.slot.label}更换为 $targetModel（耐久 ≥ 80）。"
        } else if (req.minTier > 0) {
            "有限降级未达标：${req.slot.label}需比原型号低 1~3 级（不可平级也不可降超 3 级，耐久 ≥ 80）。"
        } else {
            "无下限降级未达标：${req.slot.label}需降至低于原型号的任意档次（-1 级至最低级，不可平级，耐久 ≥ 80）。"
        }
    }
    OrderRequirement.CustomBuildAny -> "从 0 装机主机需配齐所有必需部件、正常开机进桌面并满足供电与散热要求。"
    OrderRequirement.CustomBuildMaxSpec ->
        "最高配装机未达标：全部件均须选用商店最高档型号（分形工艺-North-黑、华硕-Z890、英特尔-U9 285K、九州-320W-水冷360、英伟达-RTX5090-32G 单卡、海韵-2200W-白金、金士顿-DDR5-32G-7200、三星-NVMe-4T）。"
    OrderRequirement.JustBoot -> "这台电脑只要能正常开机进入桌面且不过热断电就能交差。"
}

internal object OrderGenerator {
    internal val customerTitles = listOf(
        "剪辑师", "设计师", "程序员", "摄影师", "插画师",
        "大学生", "主播", "网管", "音乐人", "建模师",
        "画师", "会计", "研究生", "老板", "老师",
        "工程师", "编剧", "极客", "玩家", "达人",
    )

    internal val customerNames = listOf(
        "阿K", "阿杰", "小满", "老周", "林晚", "大鹏",
        "小陈", "小李", "苏苏", "老吴", "阿远", "小雨",
        "大刘", "老王", "小张", "阿泽", "可乐", "团子",
        "阿明", "小七", "老郑", "小北", "阿哲", "小川",
    )

    private fun pickCustomer(rng: Random, used: MutableSet<String>): String {
        repeat(40) {
            val candidate = customerTitles[rng.nextInt(customerTitles.size)] +
                customerNames[rng.nextInt(customerNames.size)]
            if (used.add(candidate)) return candidate
        }
        for (title in customerTitles) {
            for (name in customerNames) {
                val candidate = title + name
                if (used.add(candidate)) return candidate
            }
        }
        return "顾客${rng.nextInt(100, 999)}"
    }

    internal val powerShortagePhrasings = listOf(
        "我跑了个分，结果跟网上查到的同配置分数差了一大截，帮我排查供电短板，按最低达标规格换新电源结算就行。",
        "打游戏画面明显卡顿，甚至比朋友那台低配电脑还要卡，排查后帮我换个刚好够用的最低达标电源就行。",
        "总觉得这台机器没发挥出应有的实力，一进大型 3D 场景帧率就掉得离谱，帮我查下供电，按最低够用功率换电源即可。",
        "前阵子自己折腾换了硬件，结果现在跑测试分数低得吓人，麻烦查清供电瓶颈，按最低达标电源售价结算就行。",
        "朋友同款显卡跑分比我高出好多，我这台软绵绵的使不上劲，帮我查查是不是供电不够，按最低符合要求的电源换上就行。",
        "开高画质玩游戏卡成幻灯片，但也不死机不黑屏，排查完按刚好满足整机功耗的最低达标电源更换即可。",
        "明明花了不少钱配的电脑，实测性能和评测差了快一半，麻烦查下供电问题，按最低达标功率电源结算就行。",
        "渲染画面和玩游戏时总感觉被限速拖了后腿，排查完按最低达标电源更换就行，不用上过高瓦数。",
        "电脑能正常开机进桌面，就是一干重活跑分低得离谱，帮我修好供电，按最低符合要求的电源型号结算。",
        "感觉整台机器被限电了一样，跑啥测试分数都偏低，麻烦排查供电并换上最低达标规格的电源。",
    )

    internal val coolingShortagePhrasings = listOf(
        "风扇一跑起来呜呜狂转，机箱吹出来的风烫手，干重活时掉速严重，帮我排查散热，按最低达标规格换散热器结算就行。",
        "电脑能正常开机也不关机，但剪视频导出慢得离谱，跑分比同款低太多，排查后按最低压得住的散热器更换即可。",
        "打一会游戏感觉整机都在发烫，帧率越掉越狠，帮我查查散热短板，按最低符合解热要求的散热器结算就行。",
        "处理器一满载就特别卡，跑分跟评测差了老大一截，查出散热不足后按最低达标散热器型号换上就行。",
        "机箱里面热烘烘的，开大型软件非常迟钝，感觉压不住这颗处理器，帮我换个最低达标解热规格的散热器即可。",
        "平时看网页还行，一开渲染或游戏就明显掉速，噪音还大，麻烦排查并按最低达标散热器更换结算。",
        "前阵子换了颗高性能处理器，结果跑分没涨还特别烫，帮我查下散热，按最低够压的散热器换上就行。",
        "机器一干重活就喘不过气来，越用越卡，帮我检查是不是过热降频，按最低符合要求的散热器更换结算。",
        "测了一下处理器分数低得不正常，风扇转得像起飞一样还是卡，麻烦按最低达标解热规格换个散热器。",
        "这电脑满载时候性能掉得太厉害了，摸着机箱侧板都发烫，帮我排查并按最低达标规格换散热器就行。",
    )

    internal val lowDurabilityGpuPhrasings = listOf(
        "开机主机风扇都在转，就是显示器一直黑屏没信号，怀疑显卡出毛病了。",
        "昨天玩游戏玩着玩着突然花屏黑掉了，今天再开机屏幕彻底点不亮。",
        "显示器线换了好几根还是提示无信号，主机灯亮着就是不出画面。",
        "电脑能通电，但屏幕一点反应都没有，怀疑里面显卡老化损坏了。",
        "早上开机屏幕一片漆黑，显示器接笔记本是好的，肯定是主机显卡坏了。",
        "最近玩游戏经常闪退花屏，今天直接彻底没画面了，帮我检修显卡。",
        "主机按下开关风扇正常转，可屏幕一直待机黑屏，进不去系统。",
        "这台电脑之前画面偶尔闪烁，现在彻底点不亮显示器了。",
        "帮我看看主机，通电正常但怎么折腾显示器都不亮，急着用。",
        "昨天还好好的，今天开机画面彻底没了，麻烦老板查查显卡。",
    )

    internal val lowDurabilityRamPhrasings = listOf(
        "按下开机键风扇转了两下就卡住，屏幕黑着完全进不去，感觉内存自检过不了。",
        "电脑开不了机了，通电后黑屏没反应，之前还经常莫名其妙蓝屏死机。",
        "最近开机越来越费劲，今天直接点不亮了，主板内存自检好像卡死了。",
        "主机通电风扇在转，但键盘灯都不亮，屏幕也一直黑着。",
        "这台机器用得有点久了，现在开机根本进不去，怀疑内存条老化坏了。",
        "早上想开电脑写材料，按了开关除了风扇响啥反应都没有。",
        "电脑突然彻底趴窝了，通电后既没画面也没动静，怀疑内存坏了。",
        "之前运行软件老蓝屏报错，今天开机直接卡死黑屏，麻烦老板看看。",
        "开机黑屏进不去，键盘鼠标都不通电，感觉是内存条出问题了。",
        "老机器突然点不亮了，通电有声音但屏幕一直是黑的。",
    )

    internal val lowDurabilityDrivePhrasings = listOf(
        "开机半天进不去桌面，一直提示找不到启动设备，感觉硬盘出问题了。",
        "昨天拷贝文件特别慢，今天开机直接认不到硬盘，进不了系统了。",
        "电脑通电有画面，但卡在启动界面说找不到盘，麻烦帮我处理。",
        "老硬盘用了好几年，今天开机直接识别不到了，帮我修好或换盘并装好系统。",
        "开机报错说没有可启动的存储，里面本来有系统的，突然就读不出来了。",
        "系统彻底进不去，自检完就提示缺启动盘，估计硬盘挂了。",
        "电脑亮屏了但一直停在报错画面，说检测不到系统盘。",
        "之前读取文件老卡顿，今天直接彻底读不到盘了，帮我修一下。",
        "开机找不到系统，感觉是存资料的那块盘寿终正寝了。",
        "能亮屏但进不了桌面，提示没有可用启动盘，老板帮我看看。",
    )

    internal val lowDurabilityCpuPhrasings = listOf(
        "开机主板故障灯常亮，屏幕一片黑，找懂行的朋友看了一眼说多半是处理器挂了。",
        "前两天折腾过头，啪一下黑屏后再也点不亮了，怀疑是处理器烧坏了。",
        "按下开关风扇狂转但完全不过自检，拆下来闻着 CPU 附近还有点焦糊味。",
        "这颗老处理器用了好几年，最近频繁蓝屏死机，今天彻底罢工点不亮了。",
        "主机通电没画面，内存显卡都换别的机器试过是好的，八成是处理器出问题了。",
        "剪片子渲染到一半突然死机，之后怎么按开关都黑屏进不去自检。",
        "老机子跑满载时突然黑屏，现在通电风扇转两下就停，麻烦查查处理器。",
        "朋友帮我排查说主板和内存都没事，大概率是处理器老化损坏了。",
        "开机键盘灯都不亮，屏幕一直无信号，感觉处理器彻底歇菜了。",
        "昨天还好好的，今天开机自检直接卡死，怀疑处理器寿终正寝了。",
    )

    internal val lowDurabilityPsuPhrasings = listOf(
        "按下开机键主机一点动静都没有，连风扇都不转，怀疑是供电电源彻底坏了。",
        "昨天打雷跳闸之后，主机啪的一声响再也通不上电了，麻烦帮我检修电源。",
        "电源线换了好几根、插座也是好的，但主机彻底没电，估计里面电源烧了。",
        "最近开机偶尔要按好几次才通电，今天彻底按不亮了，多半是电源老化了。",
        "玩游戏玩到一半突然啪一下全机断电，闻着机箱下面有股焦味，电源肯定挂了。",
        "主机插上电毫无反应，指示灯都不亮，老板帮我检查下是不是电源报废了。",
        "老电源嗡嗡响了好几个月，今天终于彻底罢工，电脑一点电都通不进去。",
        "早上开机听到机箱底下轻微爆了一声，之后就再也没反应了，帮我修一下电源。",
        "通电瞬间风扇抽搐一下就彻底没气了，朋友说是电源坏了。",
        "这台主机完全开不了机，电源开关拨来拨去也没动静，麻烦检修电源。",
    )

    internal val lowDurabilityCoolerPhrasings = listOf(
        "开机没几秒就嗡嗡怪响然后直接过热断电，看了一眼散热器风扇好像彻底卡死坏了。",
        "机箱里散热器发出咯吱咯吱的异响，刚进桌面温度就飙红关机，散热器多半废了。",
        "这台电脑的散热器彻底停转了，开机撑不过十秒就保护性黑屏。",
        "昨天散热器彻底罢工了，开机温度一路狂飙直接断电，麻烦老板处理下。",
        "散热风扇轴断了歪在一边，现在一开机就过热熄火，帮我把散热器弄好。",
        "前阵子觉得风扇越来越吵，今天干脆彻底不转了，开机几秒就热关机。",
        "一通电散热器就发出拖拉机一样的怪声，马上温度报警自动关机了。",
        "拆开侧板摸了一下散热器底座烫得吓人，风扇一动不动，肯定是散热器坏了。",
        "电脑一开机就因为过热强制断电，硅脂之前刚涂过，多半是散热器本身坏了。",
        "老散热器彻底罢工了，开机撑不到进系统就黑屏，麻烦帮我处理。",
    )

    internal val lowDurabilityBoardPhrasings = listOf(
        "主机通电后接口全失灵，屏幕也点不亮，懂行的朋友说主板彻底老化坏掉了。",
        "前两天不小心洒了半杯可乐进机箱，擦干后彻底开不了机，多半是主板烧了。",
        "电脑反复重启黑屏，内存显卡插别家机子都正常，看来是我这块主板寿终正寝了。",
        "开机主板指示灯乱闪然后直接熄火，完全进不去自检，麻烦帮我查查主板。",
        "USB 和网卡前阵子就时好时坏，今天直接彻底点不亮，估计主板彻底挂了。",
        "老主板电容好像鼓包了，现在按开关毫无反应，老板帮我修一下或者换块板子。",
        "雷雨天没拔网线，早上起来主机直接变砖，朋友帮测说大概率是主板击穿了。",
        "通电后风扇转一会儿就停，什么硬件都识别不到，感觉是主板彻底趴窝了。",
        "自己拆机时螺丝刀手滑划到板子，现在彻底点不亮了，麻烦处理主板。",
        "这台机器核心配件应该都还行，就是主板彻底失灵开不了机，麻烦检修。",
    )

    internal val looseContactPhrasings = listOf(
        "昨天搬家路上颠簸了一下机箱，今天接上电开机就没反应了，零件应该没坏。",
        "不小心踢到机箱一脚，屏幕瞬间黑掉，之后就再也点不亮了。",
        "前两天自己打开机箱清灰，装回去之后就开不开机了，估计哪里没插紧。",
        "快递寄过来的主机，拆箱一开机发现点不亮，八成是运输途中震松了。",
        "挪了一下电脑桌之后开机就出故障了，之前一直用得好好的。",
        "感觉机箱里面好像有什么松动了，突然就识别异常开不了机。",
        "自己擦完灰合上盖子，结果通电进不去桌面，麻烦老板帮我重新紧一紧。",
        "家里猫跳到机箱上撞了一下，之后开机就报错进不去了。",
        "搬到新房间插上线开机就黑屏，但我看着零件都是新的应该没坏。",
        "前天还好好的，把机箱搬地上放了一会再开机就出毛病了，帮查查连接。",
    )

    internal val pastePhrasings = listOf(
        "开机不到十秒钟就啪一下自动断电黑屏了，每次都撑不过几秒。",
        "刚按下开关风扇转一会就突然关机，机箱里感觉热得特别快。",
        "这台电脑买了好几年从来没保养过，现在一开机几秒钟就自动关掉。",
        "开机屏幕亮了一下，还没来得及操作就自己断电了，反复好几次都这样。",
        "前阵子自己拆开散热器看了看又装回去，结果现在开机撑不过十秒就关机。",
        "电脑一启动温度好像飙得特别快，几秒钟就保护性黑屏断电了。",
        "开机能进自检，但坚持不到十秒就突然熄火，麻烦帮我保养排查下。",
        "不知道为啥现在一通电开机过几秒就灭，感觉像是过热保护了。",
        "老主机放柜子里吃灰半年，今天拿出来开机撑不到十秒就自己关了。",
        "每次开机刚看到画面就突然断电，歇一会再开还是撑不过几秒。",
    )

    internal val reinstallOsPhrasings = listOf(
        "开机能亮屏但提示没有系统，麻烦帮我把系统重新装好能正常进桌面。",
        "自己手滑把系统分区格掉了，现在开机进不去，求老板重装一下系统。",
        "电脑中了恶意软件把系统彻底搞崩了，能通电但卡在启动盘界面。",
        "新换的盘里面是空的，开机进不去桌面，帮我装个系统吧。",
        "系统更新到一半断电彻底起不来了，麻烦直接帮我重装好。",
        "开机一直停在找不到引导系统的页面，硬件应该都没事，重装下就行。",
        "这台电脑系统彻底坏了，进不去桌面，老板帮我重新灌个系统。",
        "之前乱删系统文件导致开不了机，帮忙重装一套干净的系统。",
        "开机提示缺少操作系统，麻烦处理一下让我能顺利进桌面。",
        "电脑启动卡在系统加载前，应该是系统丢了，帮我重装一下。",
    )

    // 1. 同等级内存扩容（严禁升级型号）
    internal fun upgradeRamPhrasings(gb: Int, origModel: String = ""): List<String> {
        val modelNote = if (origModel.isNotBlank()) "（原机为 $origModel，须加装同等级内存条，不升级型号，超出 ${gb}GB 部分不结算）" else ""
        return listOf(
            "平时开十几个网页加办公软件就卡顿，帮我加装同等级内存条把总容量扩到 ${gb}GB 就行${modelNote}。",
            "剪辑视频素材一多就提示内存不足，不用升级型号，帮我加同等级条子把内存扩到 ${gb}GB${modelNote}。",
            "打大型网游后台挂语音和浏览器就爆内存，直接补同等级内存条扩到 ${gb}GB 即可${modelNote}。",
            "最近多开软件总觉得内存捉襟见肘，请用同等级内存条把总容量扩充到 ${gb}GB${modelNote}。",
            "现在内存太小动不动就卡死，麻烦加装同等级内存条把容量补齐到 ${gb}GB，不用换更高等级${modelNote}。",
            "做设计开大图特别吃内存，帮我用同等级内存把整机容量扩到 ${gb}GB 就够用${modelNote}。",
            "电脑多开几个程序就转圈圈，麻烦补同等级内存条把总内存扩到 ${gb}GB${modelNote}。",
            "想让机器多任务更顺滑些，请加装同等级内存条使总容量达到 ${gb}GB，不升级型号${modelNote}。",
            "最近要跑虚拟机，原有内存不够用，请补同等级条子扩充至 ${gb}GB${modelNote}。",
            "平时办公和玩游戏内存总飙红，帮我加同等级内存条扩到 ${gb}GB 刚好够用就行${modelNote}。",
        )
    }

    // 2. 同等级硬盘扩容（严禁升级型号）
    internal fun upgradeStoragePhrasings(gb: Int, origModel: String = ""): List<String> {
        val tb = gb / 1000
        val modelNote = if (origModel.isNotBlank()) "（原机为 $origModel，须加装同等级硬盘，不升级型号，超出 ${tb}TB 部分不结算）" else ""
        return listOf(
            "硬盘空间全红了，新游戏更新包都下不了，帮我加装同等级硬盘把总容量扩到 ${tb}TB 就行${modelNote}。",
            "平时拍的照片和视频太多存不下，不用升级型号，帮我加同等级硬盘把总容量扩到 ${tb}TB${modelNote}。",
            "电脑天天弹窗提示磁盘空间不足，麻烦补同等级硬盘把存储扩到 ${tb}TB 够用就行${modelNote}。",
            "装了三个大型游戏盘就满了，请加装同等级硬盘把总容量扩充到 ${tb}TB，不用升级型号${modelNote}。",
            "工作素材越攒越多，想加同等级硬盘把总容量扩到 ${tb}TB 即可${modelNote}。",
            "原来的硬盘容量不够存东西，帮我加同等级硬盘扩到 ${tb}TB 就行${modelNote}。",
            "懒得老是删文件腾空间了，请帮我补装同等级硬盘把整机存储扩到 ${tb}TB${modelNote}。",
            "最近要存不少项目资料，帮我加同等级硬盘把总容量凑够 ${tb}TB 就安心了${modelNote}。",
            "下载电影和游戏总提示空间不够，希望加装同等级硬盘把总容量扩到 ${tb}TB，不升级型号${modelNote}。",
            "硬盘快塞爆了，老板帮忙补同等级硬盘扩容一下，凑够 ${tb}TB 就行${modelNote}。",
        )
    }

    // 3. 有限升级（+1 ~ +3 级，实际装机配件售价结算；内存/硬盘超原容量不结算）
    internal fun limitedUpgradePhrasings(
        partLabel: String,
        origModel: String = "",
        rangeText: String = "",
        isMultiCap: Boolean = false,
    ): List<String> {
        val detail = buildString {
            if (origModel.isNotBlank()) append("（原机：$origModel")
            if (rangeText.isNotBlank()) append(if (isEmpty()) "（" else "，").append("接受高 1~3 级：$rangeText")
            if (isMultiCap) append(if (isEmpty()) "（" else "，").append("总容量不超过原容量，超容部分不结算")
            if (isNotEmpty()) append("，按实际装机配件售价结算）")
        }
        return listOf(
            "旧${partLabel}性能有点跟不上了，帮我往高升级 1~3 个档次就行，别平级也别超 3 级${detail}。",
            "想给这台电脑的${partLabel}做个适度升级，比原来高 1~3 级最合适，按实际装机型号照价结算${detail}。",
            "手头预算够小升一波，帮我把${partLabel}换成比原型号高 1~3 级的型号，别买太顶配的${detail}。",
            "最近玩新游戏和干活觉得${partLabel}偏弱，帮我小幅升级高 1~3 级，按实价结账${detail}。",
            "原来的${partLabel}档次有点落伍了，麻烦升级成高 1~3 级的型号，不能平级也别超 3 级${detail}。",
            "准备把主机核心体验提一提，${partLabel}请帮我升 1~3 级，挑合适的装完按实价结算${detail}。",
            "这台机器的${partLabel}拖了后腿，老板帮我往上换高 1~3 级的型号，超出 3 级预算吃不消${detail}。",
            "攒了点升级预算，想把${partLabel}换强一点，高出原型号 1~3 级我都接受，按实际装机价付钱${detail}。",
            "旧${partLabel}干重活有点吃力，麻烦帮我换个高 1~3 级的升级款，别平级也别一步上天价顶配${detail}。",
            "想合理升级下这台电脑，${partLabel}比原配高 1~3 级即可，装完按实际型号售价结算${detail}。",
        )
    }

    // Legacy wrappers kept for existing unit tests
    internal fun upgradeGpuPhrasings(label: String, budgetCap: Int = 0): List<String> =
        limitedUpgradePhrasings("显卡", origModel = label, rangeText = if (budgetCap > 0) "参考 ${yuan(budgetCap)}" else "")

    internal fun upgradeCpuPhrasings(label: String, budgetCap: Int = 0): List<String> =
        limitedUpgradePhrasings("处理器", origModel = label, rangeText = if (budgetCap > 0) "参考 ${yuan(budgetCap)}" else "")

    internal fun flexibleReplacePhrasings(partLabel: String): List<String> =
        limitedUpgradePhrasings(partLabel)

    // 4. 无上限升级（+1 ~ 最高级，不接受平级，无价格封顶，实际售价结算；内存/硬盘超原容量不结算）
    internal fun unlimitedUpgradePhrasings(
        partLabel: String,
        origModel: String = "",
        isMultiCap: Boolean = false,
    ): List<String> {
        val detail = buildString {
            if (origModel.isNotBlank()) append("（原机：$origModel，须高于原型号至最高级")
            if (isMultiCap) append(if (isEmpty()) "（" else "，").append("总容量不超过原容量，超容部分不结算")
            if (isNotEmpty()) append("，预算无上限按实价结算）")
        }
        return listOf(
            "老板我不差钱！这台电脑的${partLabel}性能跟不上节奏了，帮我往上升级（+1 级到最高顶配都行），预算不封顶、按实价结账${detail}！",
            "刚拿了年终奖，预算随便花！把旧${partLabel}给我升级成更强型号，高 1 级到顶配随便挑，越猛越好${detail}！",
            "这台机器的${partLabel}明显落后了，帮我直接往高配升级（必须比原来强），预算无上限，按实际装机价结算${detail}！",
            "钱不是问题，我就图个痛快！旧${partLabel}帮我往高了换，随便上顶配我也照单全收，预算不封顶${detail}！",
            "刚谈成一笔大单心情好，电脑的${partLabel}帮我升级成更高档次的，不接受平级，上顶配也按实价付钱${detail}！",
            "平时剪 8K 视频加玩顶级大作，旧${partLabel}拖后腿了，直接往更高档次甚至顶配升级，预算不封顶${detail}！",
            "老板放开手脚配！把我的${partLabel}升级成比原配更强的型号，不用考虑价格上限，按实际型号售价结算${detail}！",
            "家里拆迁款刚到账，这台电脑的${partLabel}帮我往高了升（+1 级至顶配均可），性能越高我越满意${detail}！",
            "我对价格不敏感，只在乎体验！${partLabel}帮我往高配升级，绝不要同级，随便换强力顶配按实价结账${detail}！",
            "老板别客气，这台主机的${partLabel}帮我往高了升级，追求极致性能，贵点完全无所谓、预算无上限${detail}！",
            "想一步到位爽玩几年，旧${partLabel}帮我往更高档次换，不差钱，直接上顶配硬货按实价结算${detail}！",
            "老${partLabel}用着不够爽，预算随便你发挥，帮我升级成比原型号更高的型号，预算不封顶、越强越好${detail}！",
        )
    }

    // 5. 有限降级（严格 -1 ~ -3 级，实际装机配件售价结算）
    internal fun downgradeBoundedPhrasings(
        partLabel: String,
        isBroken: Boolean = false,
        origModel: String = "",
        rangeText: String = "",
    ): List<String> {
        val detail = buildString {
            if (origModel.isNotBlank()) append("（原机：$origModel")
            if (rangeText.isNotBlank()) append(if (isEmpty()) "（" else "，").append("接受低 1~3 级：$rangeText")
            if (isNotEmpty()) append("，不可平级也不可降超 3 级，按实价结算）")
        }
        return if (isBroken) {
            listOf(
                "高配${partLabel}坏了实在修不起原款，手头周转不开，帮我往下低 1~3 级换个实惠点的，别平级也别降太狠${detail}。",
                "最近炒股亏麻了，原来的高配${partLabel}又坏了，帮我降 1~3 级省点钱，别降超 3 级太拉胯就行${detail}。",
                "房东突然涨房租还要押一付三，高配${partLabel}坏了扛不住原价，帮我往下换低 1~3 级的型号${detail}。",
                "刚交完驾校和演唱会门票彻底吃土了，坏掉的高配${partLabel}帮我降 1~3 级换上，别太差就行${detail}。",
                "欠了朋友一笔钱月底得还，坏掉的${partLabel}帮我往下低 1~3 级更换，日常流畅不卡就行${detail}。",
                "家里猫主子体检花了好几千，坏掉的${partLabel}想降 1~3 级换个实惠点的，千万别降超 3 级${detail}。",
                "前阵子冲动消费刷爆了卡，坏掉的高配${partLabel}往低换 1~3 级顶上吧，不能太掉档次${detail}。",
                "结婚凑彩礼到处抠预算，这台机器坏了的${partLabel}帮我降 1~3 级吧，别平级也别降太低${detail}。",
                "车蹭了别人保险杠赔了一笔，坏掉的${partLabel}帮我换低 1~3 级的型号，按实价结账${detail}。",
                "毕业找工作还没发工资，高配${partLabel}坏了修不起原档，往下低 1~3 级换个实惠款就行${detail}。",
            )
        } else {
            listOf(
                "女朋友过生日看上一个限量包包，我手头周转不开，想把高配${partLabel}往下低 1~3 级回点血，别平级也别降超 3 级${detail}。",
                "最近炒股亏麻了，想把原来的高配${partLabel}降 1~3 级省点钱，不过别太便宜太拉胯就行${detail}。",
                "房东突然涨房租还要押一付三，高配${partLabel}实在扛不住了，帮我往下换个低 1~3 级的型号${detail}。",
                "刚交完驾校和演唱会门票彻底吃土了，高配${partLabel}用着也浪费，帮我往下低 1~3 级换个实惠点的${detail}。",
                "欠了朋友一笔钱月底得还，把这台机子的${partLabel}往下低 1~3 级换一下，别降太低就行${detail}。",
                "家里猫主子做体检花了好几千，${partLabel}想降 1~3 级换实惠点的，别降超 3 级影响日常使用${detail}。",
                "前阵子冲动消费刷爆了卡，高配${partLabel}往低换 1~3 级顶上吧，别平级也别太低配${detail}。",
                "结婚凑彩礼到处抠预算，这台机器的${partLabel}帮我降 1~3 级吧，按实际装机型号售价结算${detail}。",
                "车蹭了别人保险杠赔了一笔，手头紧得很，${partLabel}帮我换低 1~3 级的型号，别太老太差就行${detail}。",
                "毕业找工作还没发工资，高配${partLabel}用不着那么猛，往下低 1~3 级换个实惠款就行${detail}。",
            )
        }
    }

    // 6. 无下限降级（严格 -1 ~ 最低级，实际装机配件售价结算）
    internal fun downgradeAnyPhrasings(
        partLabel: String,
        isBroken: Boolean = false,
        origModel: String = "",
    ): List<String> {
        val detail = if (origModel.isNotBlank()) "（原机：$origModel，接受低 1 级至入门最低级，不可平级，按实价结算）" else ""
        return if (isBroken) {
            listOf(
                "老板救急！打牌欠了一屁股债，机箱里高配${partLabel}又坏了，往下随便降级换个便宜的就行，低到入门级我都接受${detail}！",
                "炒币爆仓了实在没钱，高配${partLabel}坏了换不起原款，只要比原型号低，多低配我都接受，越省钱越好${detail}！",
                "为了给对象凑纪念日礼物把积蓄花光了，${partLabel}又坏了，帮我降级随便换个低配能亮机的就行${detail}！",
                "急着交下季度房租，坏掉的高配${partLabel}原款太奢侈了，往下降级随便换，哪怕入门最低级我也完全接受${detail}！",
                "家里急用钱周转，把这台机子里坏掉的${partLabel}往低配降级吧，-1 级到最低级随便换，能正常开机就行${detail}！",
                "高配${partLabel}坏了我也早就不当游戏主播了，往下随便降级换个便宜能用的就行，多低配都行${detail}！",
                "创业失败回来躺平了，坏掉的高配${partLabel}不修原档了，帮我往下随便降级，档次多低都没关系${detail}。",
                "刚还完花呗白条口袋比脸还干净，坏掉的${partLabel}直接往下随便降级换个低配能用的就行${detail}！",
                "手头实在吃紧，坏了的高配${partLabel}换不起同档，老板帮我往下随便降级换个低配型号，越便宜越好${detail}。",
                "准备考研戒游戏了，高配${partLabel}正好坏了，麻烦往下随便降级，入门最低级我都乐意${detail}！",
            )
        } else {
            listOf(
                "老板救急！打牌欠了一屁股债急着变现，我机箱里这块高配${partLabel}往下随便降级换个便宜的就行，多低我都接受${detail}！",
                "炒币爆仓了实在没钱，高配${partLabel}留不住了，老板往下随便帮我降级换个能用的就行，越省钱越好${detail}！",
                "为了给对象凑纪念日礼物把积蓄花光了，${partLabel}帮我往下降级吧，随便换个便宜能亮机的就行${detail}！",
                "急着交下季度房租，高配${partLabel}对我来说太奢侈了，往下降级随便换，哪怕入门最低级我也完全接受${detail}！",
                "家里急用钱周转，把这台机子里的${partLabel}降级换成便宜型号吧，-1 级到最低级随便换，能正常开机就行${detail}！",
                "本来买高配${partLabel}想当游戏主播，结果播了一周只有两个观众……算了，往下降级随便换个便宜的就行${detail}！",
                "创业失败回来躺平了，高配${partLabel}完全不想再留了，帮我往下降级随便换一个，档次多低都没关系${detail}。",
                "刚还完花呗白条口袋比脸还干净，${partLabel}直接往下降级随便换个便宜能用的就行${detail}！",
                "老婆查私房钱查得紧，高配${partLabel}留不住了，老板帮我往下降级随便换个低配型号，越便宜越好${detail}。",
                "准备考研戒游戏了，高配${partLabel}留在机箱里纯属诱惑我，麻烦往下降级随便换，入门最低级我都乐意${detail}！",
            )
        }
    }

    // Legacy kept for unit tests
    internal fun downgradeSpecificPhrasings(partLabel: String, targetLabel: String): List<String> = listOf(
        "手头实在紧张，打算把高配${partLabel}降级换成 ${targetLabel}，我查过了这款够我日常用，老板直接帮我换上吧！",
        "为了给女朋友买礼物把预算砍了一大截，${partLabel}不用那么高的配置了，直接帮我换成 ${targetLabel} 就行。",
        "最近还债压力太大，原来那块${partLabel}太贵用不起了，麻烦帮我降级更换成 ${targetLabel}。",
        "平时就看看剧写写文档，高配${partLabel}纯属浪费，朋友推荐我降级换成 ${targetLabel}，照这个型号装就行。",
        "炒股亏了不少想省点钱，老板帮我把${partLabel}换成指定型号 ${targetLabel} 吧，稳定能用就好。",
        "房租水电涨得太猛了，高配${partLabel}坏了换不起原款，直接帮我降级装一块 ${targetLabel} 顶上就行。",
        "家里孩子天天拿高配电脑打游戏，我干脆把${partLabel}降级换成 ${targetLabel}，够他上网课就行！",
        "欠了发小一笔钱急着还，高配${partLabel}不留了，请老板帮我换成 ${targetLabel}，性能刚好够我办公。",
        "买了演唱会内场票彻底月光，${partLabel}帮我降级成 ${targetLabel} 吧，指定这款就行。",
        "刚毕业预算有限，高配${partLabel}坏了实在修不起同档，麻烦直接帮我换成 ${targetLabel}。",
    )

    // 7. 缺件故事 + 两种补件模式（指定补件 / 随意补件）
    internal fun missingPartStoryPhrasings(partLabel: String): List<String> = listOf(
        "说出来你可能不信，我妈嫌客厅饭桌晃悠，趁我上班把机箱里的${partLabel}拆下去垫桌角了，赶紧帮我补装一个吧！",
        "昨天回家发现机箱盖开着，里面的${partLabel}不翼而飞！一问才知道我姐拿它去砸核桃顺便当镇纸了，求老板帮我重新配一个。",
        "放假回宿舍一看傻眼了，合租室友退租搬家时把我机箱里的${partLabel}拆走了，电话都拉黑了，麻烦帮我补齐。",
        "家里熊孩子说学校要交科技手工作业，趁我午睡把我电脑里的${partLabel}拆走交差了，老师还夸他做得逼真……老板帮我补一个吧。",
        "前任分手搬家时说要留个纪念，结果临走把我的${partLabel}拔走了，现在电脑彻底开不了机，求老板救急补装。",
        "家里那只橘猫趁我清灰跳进机箱，把刚拆下来的${partLabel}一路扒拉进阳台鱼缸里泡汤了，麻烦帮我重新装一个。",
        "前阵子借给发小“测试两天”，结果发小带着我的${partLabel}去外地出差失联了，现在主机缺件亮不了，帮我补配一个。",
        "上周搬家打包太匆忙，装零件的纸箱底漏了，我的${partLabel}不知道掉哪段高架上了，麻烦老板帮我重新装齐。",
        "我爸以为机箱里那个${partLabel}是多余的防潮板，随手拿去阳台压咸菜坛子了，现在彻底找不回来了，请帮我补装。",
        "家里哈士奇趁我换配件时把${partLabel}叼去窝里当磨牙棒啃得稀巴烂，老板帮我补装一个能正常开机的吧。",
        "弟弟偷偷把我的${partLabel}拆下来拿去和同学换了一套奥特曼绝版卡片，我血压都上来了，赶紧帮我补齐开机！",
        "上次把电脑放朋友工作室借用，拿回来一开机没反应，拆开一看里面的${partLabel}被人拆走了，麻烦帮我补上。",
        "老婆大扫除时觉得桌上那块拆下来的${partLabel}像废铁，直接当废品卖给收破烂的换了两块钱，求老板重新给我配一个。",
        "我表哥来家里做客，说帮我看看电脑，结果走的时候把${partLabel}塞包里带走说回去研究，老板先帮我补一个吧。",
        "公司年会抽奖搬主机去现场，回来拆箱发现${partLabel}不知道被谁拆走了，急着用机器，麻烦老板马上帮我补装！",
        "邻居小孩来串门，趁我不注意打开机箱把${partLabel}拔走当变形金刚零件玩丢了，求老板帮我补配装好。",
    )

    internal fun missingPartBudgetSuffix(
        refLabel: String,
        refPrice: Int,
        specified: Boolean,
        slot: ComputerPart? = null,
    ): String =
        if (specified) {
            "原来装的是 $refLabel，请帮我补装指定同款 $refLabel（按指定型号 ${yuan(refPrice)} 结算）。"
        } else {
            when (slot) {
                ComputerPart.PowerSupply -> "型号等级我不挑，只要功率满足整机供电，从达标入门到顶配全等级都接受，帮我补装一件就行，按实际装机配件售价结算！"
                ComputerPart.Cooler -> "型号等级我不挑，只要解热压得住处理器，从达标入门到顶配全等级都接受，帮我补装一件就行，按实际装机配件售价结算！"
                else -> "型号等级我不挑，从入门到顶配全等级都接受，帮我补装一件就行，按实际装机配件售价结算！"
            }
        }

    // 8. 机箱换壳
    internal fun changeCasePhrasings(style: CaseStyle): List<String> {
        val styleName = caseStyleLabel(style)
        return listOf(
            "旧机箱看腻了，想换个${styleName}机箱摆桌面上看着舒服。",
            "刚重新布置了书桌，想把整机挪到一个${styleName}机箱里。",
            "原来机箱颜值实在太普通，麻烦帮我换成${styleName}那款。",
            "喜欢${styleName}的质感，老板帮忙把这套配置搬进${styleName}机箱吧。",
            "想给电脑换个新造型，机箱请帮我换成${styleName}风格的。",
            "朋友推荐了${styleName}机箱，麻烦帮我更换一下外壳。",
            "家里装修偏简约，旧箱子太违和了，想换个${styleName}机箱。",
            "想做个机箱迁徙，把里面的配件全装到${styleName}机箱里就行。",
            "旧机箱划痕太多不好看，帮我换成全新的${styleName}机箱吧。",
            "看中了${styleName}机箱的外观，麻烦老板帮忙换壳装好。",
        )
    }

    // 9. 3★ 盲检排障（不说原因的机器排查修复：随机 3~4 件损坏，同等级同容量接受，另加检查费 ¥500）
    internal enum class BlindPersona(val titlePrefix: String, val scripts: List<String>) {
        ParanoidDemon(
            "盲检排障 · 神秘铁盒",
            listOf(
                "这种满是电线的铁盒子有时就像活过来一样，闪烁着神奇的光芒，有时还发出嗡嗡的声音，我认为它们是魔鬼，我用扫把打它，用脏水泼它，它终于安静了。老板居然给我你的联系方式，听说你是治愈魔鬼的医生，里面坏了几样你自己排查，按同等级同容量修好或换新，另付 500 元检查费！",
                "这个发光的方盒子每天半夜都在对我低语，里面的小风车转得像在念咒语！我往里面撒了点盐又拿拖鞋拍了三下，它总算闭嘴不动了。房东说不修好就扣押金，坏件你自己全查出来按原规格修好或换新，另加 500 元检查费！",
                "别信这台机器！它昨天突然自己亮起彩灯，还发出一阵热浪想把我烤熟，我果断狠狠敲了几下才镇住它。现在彻底装死了，既然你是机械驱魔师，自己查清坏了哪几件，按同等级同容量修好，额外给 500 元检查费！",
                "我怀疑这台铁疙瘩里住着一只暴躁的小精灵，天天嗡嗡骂我，我拿鸡毛掸子捅了半天它彻底不动弹了。家里人非说我搞坏了好几个贵重零件，你自己排查并按原规格修好，另加 500 元检查费！",
            ),
        ),
        ElderlyNovice(
            "盲检排障 · 电子盲求助",
            listOf(
                "小伙子啊，我年纪大了实在不懂这些洋玩意儿，这是孙子放假留下的铁疙瘩，今儿怎么戳都没反应，我也说不清哪几样坏了，你费心帮大爷里外全排查，按原档次同容量修好或换新，另付 500 元检查费。",
                "老板你好，我是彻底的电子盲，连啥叫显卡内存都分不清。这台电脑最近突然彻底罢工了，我也讲不明白症状，全拜托你逐个检测，坏件按同等级同容量修好，另加 500 元检查费。",
                "姑娘说电脑坏了让我抱来修，问我哪儿出了毛病我哪知道呀！你是行家，帮忙从头到尾全面排查一遍，坏了哪几样按原型号规格修妥当，另加 500 元检查费，配件照实价结。",
                "我一辈子没碰过几次电脑，退休了想学着炒股，结果这机子折腾半天就是开不了。你别问我啥报错，麻烦老板自己检测把所有坏件按原规格同容量修好，额外付 500 元检查费。",
            ),
        ),
        BusyExecutive(
            "盲检排障 · 甩手掌柜",
            listOf(
                "我十分钟后要登机去上海谈个千万级项目，没空跟你解释这台电脑出了什么毛病。机器放你这了，坏了哪几件你自己查、按同等级同容量修好或换新，额外给你 500 元检查费，直接发结算单。",
                "正在开跨国视频会，助理把这台罢工的主机送你店里了。别问我之前发生过什么！你全权负责排查所有坏件，按原档次同容量修复，另加 500 元检查费，完事通知我付款。",
                "我每天日程排到半夜，实在没精力研究电脑坏了哪几样。你把硬件逐个测一遍，坏的按原型号同容量修好或换新，另付 500 元检查费，弄利索了我让人来取。",
                "时间就是金钱，我没工夫听一堆硬件术语。这台机器交给你了，自己排查全部损坏件并按同等级同容量修好，配件按实价结，另加 500 元检查费。",
            ),
        ),
        ArrogantClient(
            "盲检排障 · 苛刻甲方",
            listOf(
                "修电脑是你的专业不是我的，坏了哪几样你应该自己判断！我要是知道哪儿坏了还花钱找你干嘛？机箱放这了，自己查清并按同等级同容量修好，另给你 500 元检查费。",
                "别问我电脑怎么坏的，花钱请专业人士不就是为了省心吗？自己拆开逐项排查，所有损坏件按原规格同容量修完美，配件按实价结算，另加 500 元检查费。",
                "我只看结果，不听过程。至于里面是坏了三样还是四样，那是你的工作。自己检测自己按同等级同容量修好，额外 500 元检查费照付，验收不过我不买单。",
                "笑话，去医院看病还得病人自己写诊断书吗？机器已经搬到工作台了，故障清单你自己查清楚，坏件按原档次同容量修好或换新，另加 500 元检查费。",
            ),
        ),
        BlameShifter(
            "盲检排障 · 疑难杂症",
            listOf(
                "老板我发誓我啥也没干啊！就昨晚照着教程折腾了一下机箱，结果彻底开不了机了。里面到底坏了哪几样我一头雾水，请你全盘排查并按同等级同容量修好，另付 500 元检查费！",
                "这台电脑借给室友用了两天，拿回来就成这副鬼样子了，室友一口咬定他只用来写 PPT。里面到底烧了哪几个零件帮我彻彻底底排查，按原规格同容量修好，另加 500 元检查费！",
                "公司淘汰下来的老工作站，之前被好几个实习生轮流拆着玩过，现在好几个部件都疑似挂了。实在搞不清有哪些暗病，请你全面排查并按同等级同容量修好，额外给 500 元检查费。",
                "昨天搬家找了个不靠谱的搬家队，主机箱从楼梯滚下去两格，里面估计摔坏了好几个地方。我也说不清具体哪坏了，拜托全面排查按原规格同容量修好，另加 500 元检查费。",
            ),
        ),
    }

    internal val hardVagueDiagnosisPhrasings: List<String> =
        BlindPersona.entries.flatMap { it.scripts }

    // 10. 3★ 从0装机 · 指定总跑分 / 指定项跑分（按实际装机配件售价结算，单卡）
    internal fun customBuildBenchmarkPhrasings(targetText: String, budgetCap: Int = 0): List<String> {
        val capNote = if (budgetCap > 0) "，预算控制在 ${yuan(budgetCap)} 以内" else "，所有配件按实际装机售价结算（单显卡）"
        return listOf(
            "我想从零配一台新主机，品牌型号不限，只要实测${targetText}，供电散热稳妥就行${capNote}。",
            "打算重新装一台主力电脑，老板按你经验搭配，验收硬指标就看${targetText}${capNote}。",
            "帮我从头组装一台整机，配件你自由组合，只要实测跑分达到${targetText}${capNote}。",
            "新工作室缺一台干活的机器，请从零配齐装好系统，要求跑分满足${targetText}${capNote}。",
            "我不太懂具体型号，直接从零帮我攒一台能跑出${targetText}的整机吧${capNote}。",
            "准备换新电脑玩大作兼剪辑，从零装一台，实测能达到${targetText}就立刻照价结账${capNote}。",
            "想定制一台稳定不降频的新机，配件你自由发挥，只要实测${targetText}${capNote}。",
            "需要一台全新组装机，性能要扎实，验机标准就是${targetText}${capNote}。",
            "老板帮我从零配一台主机吧，装好系统测完能跑出${targetText}就收货付款${capNote}。",
            "朋友介绍来的，想从头装一台强力电脑，只要最终跑分达成${targetText}${capNote}。",
        )
    }

    // 11. 3★ 从0装机 · 无限制（全等级接受，所有部件均按实际装机配件售价结算，单卡）
    internal val customBuildUnlimitedPhrasings = listOf(
        "老板帮我从零装一台能正常开机使用的电脑，配件等级完全不限，你随便发挥搭配，所有部件按实际装机售价结算！",
        "我想配一台全新整机，但对配置档次毫无概念，入门到顶配全等级我都接受，装好系统能正常跑就行，按实价结账！",
        "刚搬新家想添置一台台式机，不挑型号也不限跑分，老板按你店里合适的配件从零装一台，全部按实际售价结算！",
        "给工作室新来同事配台电脑，配置高低不限，只要从零配齐、供电散热稳妥能进桌面，全套按实际配件售价付款！",
        "手头资金宽裕，想从零攒一台电脑，对具体型号和跑分都没硬要求，全等级接受，按实际装机配件售价结算！",
        "朋友推荐来你这装机，我就图省心，配件档次你随便挑，从零装好能稳稳开机就行，所有部件照实价买单！",
        "需要一台全新组装主机，品牌型号与档次统统不限，老板自由搭配装好系统，按实际装机配件售价一次性结清！",
        "平时啥都沾一点，干脆全权交给老板从零配一台主机，任何等级我都接受，全部配件按实际售价结算！",
        "想新装一台台式机，不想研究参数表了，从入门到旗舰你看着配就行，单卡稳妥能开机，按实际售价结账！",
        "帮我从头组装一台完整的电脑吧，不限制硬件等级也不卡跑分，装好系统验机通过直接按实际配件售价结算！",
    )

    // 12. 3★ 从0装机 · 最高配（全部最高规格，按实际装机配件售价结算，单卡）
    internal val customBuildMaxSpecPhrasings = listOf(
        "老板直接给我从零装一台全店最高配的终极旗舰主机！机箱、主板、处理器、360水冷、单张RTX5090、2200W电源、顶级DDR5-7200内存、三星4T固态全部拉满顶配，按实价结账！",
        "预算彻底无上限！我要一台每一项都拉满商店最高规格的顶配机皇（单卡RTX5090 + U9 285K + Z890 + 全套顶配），装好系统按实际装机配件售价结算！",
        "刚中了大奖想圆梦一台天花板级电脑！从零组装，全部硬件一律选用店里最高档型号（单显卡），绝不妥协，按实际配件售价买单！",
        "帮我从零打造一台全顶级旗舰整机，所有槽位核心配件必须都是店里最顶级的型号（单卡RTX5090，内存硬盘可按需多条全顶配），照实价结算！",
        "我是硬核硬件发烧友，别给我省钱！从机箱到主板、CPU、散热、电源、单张旗舰显卡、内存和固态全部选最高配装一台，按实价付款！",
        "新工作室要做门面展示机，要求从零装一台全套最高规格主机，每个大类配件都必须是商店最高档，装完按实际售价结算！",
        "老板把你店里最贵最强的配件全给我攒成一台顶级电脑吧！单显卡即可，其余全部按商店最高规格装齐，按实际配件售价结清！",
        "十年磨一剑，这次就要一步到位全顶配！请从零配齐商店各品类最高配型号（单张RTX5090），装好系统验收通过直接按实价结算！",
        "帮我装一台全维度无短板的终极最高配主机，所有配件均须采用商店最高档次型号，绝不降配，按实际装机售价结账！",
        "不差钱只求最顶！请按商店最高配置清单从零装一台旗舰主机（单卡顶配），验收开机正常直接按实价结算！",
    )

    // Legacy phrasing functions retained for test compatibility
    internal fun upgradeBenchmarkPhrasings(targetText: String, budgetCap: Int = 0): List<String> =
        customBuildBenchmarkPhrasings(targetText, budgetCap)

    internal val justBootBuildPhrasings: List<String> = customBuildUnlimitedPhrasings

    private fun caseStyleLabel(style: CaseStyle): String = when (style) {
        CaseStyle.White -> "纯白"
        CaseStyle.North -> "胡桃木炭黑"
        CaseStyle.Blue -> "海蓝网孔"
        CaseStyle.Gold -> "黑金"
        CaseStyle.Gray -> "深灰简约"
    }

    private fun brokenPhrasingFor(slot: ComputerPart, origProd: Product?, rng: Random): String {
        val base = when (slot) {
            in ComputerPart.graphicsSlots -> lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
            in ComputerPart.memorySlots -> lowDurabilityRamPhrasings[rng.nextInt(lowDurabilityRamPhrasings.size)]
            in ComputerPart.diskSlots, ComputerPart.HardDrive -> lowDurabilityDrivePhrasings[rng.nextInt(lowDurabilityDrivePhrasings.size)]
            ComputerPart.Processor -> lowDurabilityCpuPhrasings[rng.nextInt(lowDurabilityCpuPhrasings.size)]
            ComputerPart.PowerSupply -> lowDurabilityPsuPhrasings[rng.nextInt(lowDurabilityPsuPhrasings.size)]
            ComputerPart.Cooler -> lowDurabilityCoolerPhrasings[rng.nextInt(lowDurabilityCoolerPhrasings.size)]
            ComputerPart.Motherboard -> lowDurabilityBoardPhrasings[rng.nextInt(lowDurabilityBoardPhrasings.size)]
            else -> lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
        }
        return if (origProd != null) {
            "${base}麻烦按原型号 ${origProd.shopName}（${yuan(origProd.price)}）修好或平级换新，不接受换其他档次。"
        } else base
    }

    /**
     * Generates 12 orders: 5 Easy (1★), 5 Medium (2★), 2 Hard (3★).
     */
    fun generateBoard(session: RepairSession, seed: Int): List<WorkshopOrder> {
        val baseId = seed * 20
        val usedCustomers = (session.activeOrders.map { it.customerName } +
            session.availableOrders.map { it.customerName }).toMutableSet()
        return buildList {
            for (i in 0 until EasyOrderSlots) {
                add(generateEasy(session, baseId + 1 + i, Random(seed * 997 + 11 + i * 131), usedCustomers))
            }
            for (i in 0 until MediumOrderSlots) {
                add(generateMedium(session, baseId + 1 + EasyOrderSlots + i, Random(seed * 997 + 37 + i * 157), usedCustomers))
            }
            for (i in 0 until HardOrderSlots) {
                add(generateHard(session, baseId + 1 + EasyOrderSlots + MediumOrderSlots + i, Random(seed * 997 + 73 + i * 193), usedCustomers))
            }
        }
    }

    fun generateSingle(session: RepairSession, difficulty: OrderDifficulty, seed: Int): WorkshopOrder {
        val id = seed * 20 + 19
        val usedCustomers = (session.activeOrders.map { it.customerName } +
            session.availableOrders.map { it.customerName }).toMutableSet()
        val rng = Random(seed * 997 + difficulty.ordinal * 41 + 17)
        return when (difficulty) {
            OrderDifficulty.Easy -> generateEasy(session, id, rng, usedCustomers)
            OrderDifficulty.Medium -> generateMedium(session, id, rng, usedCustomers)
            OrderDifficulty.Hard -> generateHard(session, id, rng, usedCustomers)
        }
    }

    /**
     * Unified 1★/2★ task problem generator.
     * Adds 1 non-conflicting problem to [builder], appending to [reqs] and [clauses].
     * Returns the short title label for this problem, or null if skipped due to category lock.
     */
    private fun addStandardProblem(
        session: RepairSession,
        builder: BuildComposer,
        rng: Random,
        lockedCategories: MutableSet<String>,
        reqs: MutableList<OrderRequirement>,
        clauses: MutableList<String>,
    ): String? {
        val weightedPool = listOf(
            "same_tier_repair", "same_tier_repair", "same_tier_repair",
            "downgrade_bounded", "downgrade_bounded",
            "downgrade_any",
            "limited_upgrade", "limited_upgrade", "limited_upgrade",
            "unlimited_upgrade", "unlimited_upgrade",
            "expand_ram",
            "expand_storage",
            "missing_specified", "missing_specified",
            "missing_free",
            "basic_maintenance",
        )
        repeat(16) {
            when (val chosenType = weightedPool[rng.nextInt(weightedPool.size)]) {
                "same_tier_repair" -> {
                    val slotPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("ram" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if ("psu" !in lockedCategories) add(ComputerPart.PowerSupply to "psu")
                        if ("cooler" !in lockedCategories) add(ComputerPart.Cooler to "cooler")
                        if ("cpu" !in lockedCategories) add(ComputerPart.Processor to "cpu")
                        if ("board" !in lockedCategories && "ram" !in lockedCategories && "disk" !in lockedCategories) {
                            add(ComputerPart.Motherboard to "board")
                        }
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories) {
                            add(builder.preferredDisk to "disk")
                        }
                    }
                    if (slotPool.isEmpty()) return@repeat
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val origProd = builder.productAt(slot) ?: return@repeat
                    builder.breakExistingPart(slot)
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    reqs += OrderRequirement.FixLowDurability(slot)
                    clauses += brokenPhrasingFor(slot, origProd, rng)
                    return "平级维修 · ${slot.label}"
                }
                "downgrade_bounded", "downgrade_any" -> {
                    val isBounded = chosenType == "downgrade_bounded"
                    val slotPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("cpu" !in lockedCategories) add(ComputerPart.Processor to "cpu")
                        if ("ram" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories) {
                            add(ComputerPart.SolidStateDrive to "disk")
                        }
                    }
                    if (slotPool.isEmpty()) return@repeat
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val cat = shopCategoryForSlot(slot) ?: return@repeat
                    val tiers = catalogTiersFor(cat)
                    val minStart = if (catKey == "disk") 6 else 3
                    val origIdx = rng.nextInt(minStart, tiers.size)
                    val origProd = tiers[origIdx]
                    when (catKey) {
                        "cpu" -> {
                            builder.setPart(slot, origProd, hasPaste = true)
                            builder.ensureAdequateCoolingFor(origProd)
                            builder.ensureAdequatePowerFor(extraCpu = origProd)
                        }
                        "gpu" -> {
                            builder.setPart(slot, origProd)
                            builder.ensureAdequatePowerFor(extraGpu = origProd)
                        }
                        "ram" -> {
                            builder.setRamConfig(origProd, 1)
                        }
                        "disk" -> {
                            builder.setNvmeConfig(origProd, 1)
                        }
                    }
                    val isBroken = rng.nextBoolean()
                    if (isBroken) builder.breakExistingPart(slot)
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    val maxT = (origIdx - 1).coerceAtLeast(0)
                    return if (isBounded) {
                        val minT = (origIdx - 3).coerceAtLeast(0)
                        val rangeText = "${tiers[minT].shopDescription} ~ ${tiers[maxT].shopDescription}"
                        reqs += OrderRequirement.DowngradePart(slot, origIdx, minT, maxT)
                        clauses += downgradeBoundedPhrasings(slot.label, isBroken, origProd.shopDescription, rangeText)
                            .let { it[rng.nextInt(it.size)] }
                        "有限降级 · ${slot.label}"
                    } else {
                        reqs += OrderRequirement.DowngradePart(slot, origIdx, 0, maxT)
                        clauses += downgradeAnyPhrasings(slot.label, isBroken, origProd.shopDescription)
                            .let { it[rng.nextInt(it.size)] }
                        "无下限降级 · ${slot.label}"
                    }
                }
                "limited_upgrade" -> {
                    val slotPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("cpu" !in lockedCategories) add(ComputerPart.Processor to "cpu")
                        if ("ram" !in lockedCategories && "board" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories && "board" !in lockedCategories) {
                            add(ComputerPart.SolidStateDrive to "disk")
                        }
                    }
                    if (slotPool.isEmpty()) return@repeat
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val cat = shopCategoryForSlot(slot) ?: return@repeat
                    val tiers = catalogTiersFor(cat)
                    val origIdx = when (catKey) {
                        "ram" -> rng.nextInt(0, 7) // 0..6
                        "disk" -> rng.nextInt(4, 10) // NVMe 4..9
                        else -> rng.nextInt(0, (tiers.size - 3).coerceAtLeast(1))
                    }
                    val origProd = tiers[origIdx]
                    val minT = (origIdx + 1).coerceAtMost(tiers.lastIndex)
                    val maxT = (origIdx + 3).coerceAtMost(tiers.lastIndex)
                    when (catKey) {
                        "cpu" -> {
                            builder.setPart(slot, origProd, hasPaste = true)
                            builder.ensureAdequateCoolingFor(origProd)
                            builder.ensureAdequatePowerFor(extraCpu = origProd)
                        }
                        "gpu" -> {
                            builder.setPart(slot, origProd)
                            builder.ensureAdequatePowerFor(extraGpu = origProd)
                        }
                        "ram" -> {
                            builder.ensureBoardMinDimms(4)
                            val count = (32 / origProd.spec.capacityGb.coerceAtLeast(8)).coerceIn(1, 4)
                            builder.setRamConfig(origProd, count)
                        }
                        "disk" -> {
                            builder.ensureBoardMinM2(2)
                            val count = if (origIdx <= 5) 2 else 2 // 2x1T=2T (tier 4..5), 2x2T=4T (tier 6..9)
                            builder.setNvmeConfig(origProd, count)
                        }
                    }
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    val isMulti = catKey == "ram" || catKey == "disk"
                    val rangeText = "${tiers[minT].shopDescription} ~ ${tiers[maxT].shopDescription}"
                    reqs += OrderRequirement.LimitedUpgrade(slot, origIdx, maxTierOffset = 3)
                    clauses += limitedUpgradePhrasings(slot.label, origProd.shopDescription, rangeText, isMulti)
                        .let { it[rng.nextInt(it.size)] }
                    return "有限升级 · ${slot.label}"
                }
                "unlimited_upgrade" -> {
                    val slotPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("cpu" !in lockedCategories) add(ComputerPart.Processor to "cpu")
                        if ("ram" !in lockedCategories && "board" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories && "board" !in lockedCategories) {
                            add(ComputerPart.SolidStateDrive to "disk")
                        }
                    }
                    if (slotPool.isEmpty()) return@repeat
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val cat = shopCategoryForSlot(slot) ?: return@repeat
                    val tiers = catalogTiersFor(cat)
                    val origIdx = when (catKey) {
                        "ram" -> rng.nextInt(0, 8) // 0..7 -> total 32GB divides 8/16/32G evenly
                        "disk" -> rng.nextInt(6, 11) // 6..10 -> total 4TB divides 2T/4T evenly
                        else -> rng.nextInt(0, (tiers.size - 2).coerceAtLeast(1))
                    }
                    val origProd = tiers[origIdx]
                    when (catKey) {
                        "cpu" -> {
                            builder.setPart(slot, origProd, hasPaste = true)
                            builder.ensureAdequateCoolingFor(origProd)
                            builder.ensureAdequatePowerFor(extraCpu = origProd)
                        }
                        "gpu" -> {
                            builder.setPart(slot, origProd)
                            builder.ensureAdequatePowerFor(extraGpu = origProd)
                        }
                        "ram" -> {
                            builder.ensureBoardMinDimms(4)
                            val count = (32 / origProd.spec.capacityGb.coerceAtLeast(8)).coerceIn(1, 4)
                            builder.setRamConfig(origProd, count)
                        }
                        "disk" -> {
                            builder.ensureBoardMinM2(2)
                            val count = if (origProd.spec.capacityGb >= 4000) 1 else 2 // 4TB total
                            builder.setNvmeConfig(origProd, count)
                        }
                    }
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    val isMulti = catKey == "ram" || catKey == "disk"
                    reqs += OrderRequirement.UnlimitedUpgrade(slot, origIdx)
                    clauses += unlimitedUpgradePhrasings(slot.label, origProd.shopDescription, isMulti)
                        .let { it[rng.nextInt(it.size)] }
                    return "无上限升级 · ${slot.label}"
                }
                "expand_ram" -> {
                    if ("ram" in lockedCategories || "board" in lockedCategories) return@repeat
                    builder.ensureBoardMinDimms(4)
                    val rams = catalogTiersFor(ShopCategory.Ram)
                    val origIdx = rng.nextInt(0, 8) // 0..7 (8G / 16G / 32G)
                    val origProd = rams[origIdx]
                    val stickGb = origProd.spec.capacityGb
                    val (startCount, targetCount) = when (stickGb) {
                        8 -> if (rng.nextBoolean()) 1 to 4 else 2 to 4 // 8->32GB or 16->32GB
                        16 -> if (rng.nextBoolean()) 1 to 2 else 2 to 4 // 16->32GB or 32->64GB
                        else -> 1 to 2 // 32->64GB
                    }
                    builder.setRamConfig(origProd, startCount)
                    val targetGb = stickGb * targetCount
                    lockedCategories += "ram"
                    reqs += OrderRequirement.UpgradeRam(targetGb, requiredTier = origIdx)
                    clauses += upgradeRamPhrasings(targetGb, origProd.shopName).let { it[rng.nextInt(it.size)] }
                    return "内存扩容至 ${targetGb}GB"
                }
                "expand_storage" -> {
                    if ("disk" in lockedCategories || "board" in lockedCategories) return@repeat
                    builder.ensureBoardMinM2(2)
                    val drives = catalogTiersFor(ShopCategory.Drives)
                    val origIdx = rng.nextInt(4, drives.size) // NVMe 4..11 (1T / 2T / 4T)
                    val origProd = drives[origIdx]
                    builder.setNvmeConfig(origProd, 1)
                    val targetGb = origProd.spec.capacityGb * 2 // 1T->2T, 2T->4T, 4T->8T
                    lockedCategories += "disk"
                    reqs += OrderRequirement.UpgradeStorage(targetGb, requiredTier = origIdx)
                    clauses += upgradeStoragePhrasings(targetGb, origProd.shopName).let { it[rng.nextInt(it.size)] }
                    return "硬盘扩容至 ${targetGb / 1000}TB"
                }
                "missing_specified", "missing_free" -> {
                    val isSpecified = chosenType == "missing_specified"
                    val missingPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("ram" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if ("cooler" !in lockedCategories && "paste" !in lockedCategories) add(ComputerPart.Cooler to "cooler")
                        if ("psu" !in lockedCategories) add(ComputerPart.PowerSupply to "psu")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories) {
                            add(builder.preferredDisk to "disk")
                        }
                    }
                    if (missingPool.isEmpty()) return@repeat
                    val (slot, catKey) = missingPool[rng.nextInt(missingPool.size)]
                    val refProd = builder.productAt(slot) ?: return@repeat
                    builder.removePart(slot)
                    if (slot == ComputerPart.Cooler) {
                        builder.clearCpuPaste()
                        lockedCategories += "paste"
                    }
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    val req = if (isSpecified) {
                        OrderRequirement.ReplaceMissingPart(slot, refProd.price, refProd.name)
                    } else {
                        OrderRequirement.ReplaceMissingPart(slot, 0, "")
                    }
                    reqs += req
                    val story = missingPartStoryPhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                    clauses += story + missingPartBudgetSuffix(refProd.shopName, refProd.price, isSpecified, slot)
                    return if (isSpecified) "缺件指定补件 · ${slot.label}" else "缺件随意补件 · ${slot.label}"
                }
                else -> { // basic_maintenance
                    val basics = buildList {
                        if ("loose" !in lockedCategories && "gpu" !in lockedCategories && "ram" !in lockedCategories && "psu" !in lockedCategories) add("loose")
                        if ("paste" !in lockedCategories && "cooler" !in lockedCategories && "cpu" !in lockedCategories) add("paste")
                        if (session.hasSystemUsb && "os" !in lockedCategories && "disk" !in lockedCategories) add("reinstall")
                        if (session.hasPowerMeter && "psu" !in lockedCategories && "gpu" !in lockedCategories && "cpu" !in lockedCategories) add("power")
                        if (session.hasThermalMeter && "cooler" !in lockedCategories && "cpu" !in lockedCategories) add("cooling")
                        if ("case" !in lockedCategories) add("case")
                    }
                    if (basics.isEmpty()) return@repeat
                    when (basics[rng.nextInt(basics.size)]) {
                        "loose" -> {
                            val looseCandidates = listOf(
                                ComputerPart.GraphicsCard, ComputerPart.MemoryLeft,
                                ComputerPart.GraphicsCable, ComputerPart.MotherboardCable,
                            ).filter { builder.hasPart(it) }
                            val looseSlot = looseCandidates.getOrNull(rng.nextInt(looseCandidates.size.coerceAtLeast(1))) ?: return@repeat
                            builder.setLoose(looseSlot)
                            lockedCategories += "loose"
                            reqs += OrderRequirement.FixLooseContact(looseSlot)
                            clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                            return "开机无响应检修"
                        }
                        "paste" -> {
                            builder.clearCpuPaste()
                            lockedCategories += "paste"
                            reqs += OrderRequirement.ApplyThermalPaste
                            clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                            return "开机秒断电保养"
                        }
                        "reinstall" -> {
                            builder.setDiskBlank()
                            lockedCategories += "os"
                            lockedCategories += "disk"
                            reqs += OrderRequirement.ReinstallSystem
                            clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                            return "无法进入系统修复"
                        }
                        "power" -> {
                            val highCpus = listOf(Product.I7_13700K, Product.I7_14700K, Product.R9_9950X)
                            val highGpus = listOf(Product.Rx7800Xt, Product.RogRtx4070TiWhite, Product.Rx9070Xt)
                            val cpu = highCpus[rng.nextInt(highCpus.size)]
                            val gpu = highGpus[rng.nextInt(highGpus.size)]
                            builder.setPart(ComputerPart.Processor, cpu, hasPaste = builder.cpuHasPaste)
                            builder.ensureAdequateCoolingFor(cpu)
                            builder.setPart(ComputerPart.GraphicsCard, gpu)
                            builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                            lockedCategories += setOf("psu", "cpu", "gpu")
                            reqs += OrderRequirement.FixPowerShortage
                            clauses += powerShortagePhrasings[rng.nextInt(powerShortagePhrasings.size)]
                            return "供电不足排查"
                        }
                        "cooling" -> {
                            val hotCpus = listOf(Product.I5_13600KF, Product.I7_13700K, Product.I7_14700K, Product.R9_9950X)
                            val cpu = hotCpus[rng.nextInt(hotCpus.size)]
                            builder.setPart(ComputerPart.Processor, cpu, hasPaste = builder.cpuHasPaste)
                            builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                            builder.ensureAdequatePowerFor(extraCpu = cpu)
                            lockedCategories += setOf("cooler", "cpu")
                            reqs += OrderRequirement.FixCoolingShortage
                            clauses += coolingShortagePhrasings[rng.nextInt(coolingShortagePhrasings.size)]
                            return "散热不足排查"
                        }
                        else -> {
                            val targetStyle = CaseStyle.entries.filterNot { it == builder.caseStyle }.let { it[rng.nextInt(it.size)] }
                            lockedCategories += "case"
                            reqs += OrderRequirement.ChangeCase(targetStyle)
                            clauses += changeCasePhrasings(targetStyle).let { it[rng.nextInt(it.size)] }
                            return "机箱换壳 · ${caseStyleLabel(targetStyle)}"
                        }
                    }
                }
            }
        }
        return null
    }

    /**
     * 1★ Easy: fixed 1 problem drawn from the unified standard task pool.
     */
    private fun generateEasy(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val band = if (rng.nextInt(100) < 60) BuildBand.Entry else BuildBand.Mid
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        val locked = mutableSetOf<String>()
        val title = addStandardProblem(session, builder, rng, locked, reqs, clauses) ?: run {
            builder.clearCpuPaste()
            reqs += OrderRequirement.ApplyThermalPaste
            clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
            "开机秒断电保养"
        }
        val (stored, snap) = builder.buildWithSnapshot()
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = title,
            description = clauses.joinToString(" 另外，"),
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }

    /**
     * 2★ Medium: same unified task category pool as 1★, with 2~3 non-conflicting problems per machine.
     */
    private fun generateMedium(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val band = if (rng.nextInt(100) < 65) BuildBand.Mid else BuildBand.High
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        val locked = mutableSetOf<String>()
        val titles = mutableListOf<String>()
        val problemCount = 2 + rng.nextInt(2) // 2 or 3 problems
        repeat(problemCount) {
            addStandardProblem(session, builder, rng, locked, reqs, clauses)?.let { titles += it }
        }
        if (reqs.isEmpty()) {
            builder.clearCpuPaste()
            reqs += OrderRequirement.ApplyThermalPaste
            clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
        }
        val title = if (titles.size >= 2) "综合委托 · ${titles.size} 项需求" else titles.firstOrNull() ?: "综合检修与升级"
        val (stored, snap) = builder.buildWithSnapshot()
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Medium,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = title,
            description = clauses.joinToString(" 另外，"),
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }

    /**
     * 3★ Hard: strictly the 5 specified 3★ task categories:
     * 1) 从0装机指定总跑分 (needs SystemUsb)
     * 2) 从0装机指定项跑分 (needs SystemUsb)
     * 3) 从0装机无限制 (needs SystemUsb)
     * 4) 从0装机最高配 (needs SystemUsb)
     * 5) 不说原因的机器排查修复 (3~4 broken parts, same tier & capacity, +¥500 inspection fee)
     */
    private fun generateHard(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val modes = buildList {
            add("blind_diagnosis")
            if (session.hasSystemUsb) {
                add("custom_overall_bench")
                add("custom_metric_bench")
                add("custom_unlimited")
                add("custom_max_spec")
            }
        }
        return when (modes[rng.nextInt(modes.size)]) {
            "custom_overall_bench" -> generateHardOverallBenchmarkBuild(id, customer, rng)
            "custom_metric_bench" -> generateHardMetricBenchmarkBuild(id, customer, rng)
            "custom_unlimited" -> generateHardUnlimitedCustomBuild(id, customer, rng)
            "custom_max_spec" -> generateHardMaxSpecCustomBuild(id, customer, rng)
            else -> generateHardVagueDiagnosis(session, id, customer, rng)
        }
    }

    private fun generateHardOverallBenchmarkBuild(id: Int, customer: String, rng: Random): WorkshopOrder {
        val scores = listOf(14_500, 18_500, 23_000)
        val minScore = scores[rng.nextInt(scores.size)]
        val targetText = "整机综合跑分 ≥ $minScore"
        val desc = customBuildBenchmarkPhrasings(targetText, budgetCap = 0).let { it[rng.nextInt(it.size)] }
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = customer,
            title = "从0装机 · 综合跑分 ≥ $minScore",
            description = desc,
            requirements = listOf(OrderRequirement.ReachBenchmark(BenchmarkMetric.Overall, minScore)),
            customerBuild = null,
            originalSnapshot = null,
            budgetCap = 0,
        )
    }

    private fun generateHardMetricBenchmarkBuild(id: Int, customer: String, rng: Random): WorkshopOrder {
        val (metric, minScore) = when (rng.nextInt(4)) {
            0 -> BenchmarkMetric.Graphics to listOf(22_000, 32_000)[rng.nextInt(2)]
            1 -> BenchmarkMetric.Processor to listOf(17_500, 23_000)[rng.nextInt(2)]
            2 -> BenchmarkMetric.Memory to listOf(12_000, 15_000)[rng.nextInt(2)]
            else -> BenchmarkMetric.Storage to listOf(5_000, 6_500)[rng.nextInt(2)]
        }
        val targetText = "${metric.label} ≥ $minScore"
        val desc = customBuildBenchmarkPhrasings(targetText, budgetCap = 0).let { it[rng.nextInt(it.size)] }
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = customer,
            title = "从0装机 · ${metric.label} ≥ $minScore",
            description = desc,
            requirements = listOf(OrderRequirement.ReachBenchmark(metric, minScore)),
            customerBuild = null,
            originalSnapshot = null,
            budgetCap = 0,
        )
    }

    private fun generateHardUnlimitedCustomBuild(id: Int, customer: String, rng: Random): WorkshopOrder {
        val desc = customBuildUnlimitedPhrasings[rng.nextInt(customBuildUnlimitedPhrasings.size)]
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = customer,
            title = "从0装机 · 全等级无限制",
            description = desc,
            requirements = listOf(OrderRequirement.CustomBuildAny),
            customerBuild = null,
            originalSnapshot = null,
            budgetCap = 0,
        )
    }

    private fun generateHardMaxSpecCustomBuild(id: Int, customer: String, rng: Random): WorkshopOrder {
        val desc = customBuildMaxSpecPhrasings[rng.nextInt(customBuildMaxSpecPhrasings.size)]
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = customer,
            title = "从0装机 · 全店最高配",
            description = desc,
            requirements = listOf(OrderRequirement.CustomBuildMaxSpec),
            customerBuild = null,
            originalSnapshot = null,
            budgetCap = 0,
        )
    }

    /**
     * 3★ 不说原因的机器排查修复：随机 3~4 个部件损坏，同等级同容量接受，按实际配件售价结算，另加检查费 500 元。
     */
    private fun generateHardVagueDiagnosis(session: RepairSession, id: Int, customer: String, rng: Random): WorkshopOrder {
        val band = if (rng.nextBoolean()) BuildBand.Mid else BuildBand.High
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()

        val breakablePool = buildList {
            add(ComputerPart.GraphicsCard)
            add(ComputerPart.Processor)
            add(ComputerPart.Motherboard)
            add(ComputerPart.MemoryLeft)
            add(ComputerPart.PowerSupply)
            add(ComputerPart.Cooler)
            if (session.hasSystemUsb) add(builder.preferredDisk)
        }
        val brokenCount = (3 + rng.nextInt(2)).coerceAtMost(breakablePool.size) // 3 or 4 broken parts
        val chosenSlots = breakablePool.shuffled(rng).take(brokenCount)
        for (slot in chosenSlots) {
            builder.breakExistingPart(slot)
            reqs += OrderRequirement.FixLowDurability(slot)
        }

        val (stored, snap) = builder.buildWithSnapshot()
        val persona = BlindPersona.entries[rng.nextInt(BlindPersona.entries.size)]
        val desc = persona.scripts[rng.nextInt(persona.scripts.size)]
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = persona.titlePrefix,
            description = desc,
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }
}

private enum class BuildBand { Entry, Mid, High }

private class BuildComposer(
    private val orderId: Int,
    private val rng: Random,
    val caseStyle: CaseStyle,
    private val parts: MutableMap<ComputerPart, HardwarePart>,
    var preferredDisk: ComputerPart,
) {
    val cpuHasPaste: Boolean get() = parts[ComputerPart.Processor]?.hasPaste == true

    fun hasPart(slot: ComputerPart): Boolean = slot in parts

    fun productAt(slot: ComputerPart): Product? = parts[slot]?.product

    fun totalRamGb(): Int = ComputerPart.memorySlots.mapNotNull { parts[it] }.sumOf { it.specification.capacityGb }

    fun totalStorageGb(): Int = (ComputerPart.diskSlots + ComputerPart.HardDrive).mapNotNull { parts[it] }.sumOf { it.specification.capacityGb }

    private fun healthyDurability(slot: ComputerPart): Int =
        if (slot.hasDurability) rng.nextInt(50, 101) else 100

    private fun brokenDurability(slot: ComputerPart): Int =
        if (slot.hasDurability) rng.nextInt(0, 50) else 100

    private fun instanceIdFor(slot: ComputerPart): Long = orderId * 100L + slot.ordinal + 1L

    fun ensureBoardMinDimms(minDimms: Int) {
        val curBoard = parts[ComputerPart.Motherboard]?.product
        if (curBoard != null && (curBoard.board?.dimms ?: 0) >= minDimms) return
        val candidates = catalogTiersFor(ShopCategory.Board).filter { (it.board?.dimms ?: 0) >= minDimms }
        val picked = candidates.getOrElse(rng.nextInt(candidates.size.coerceAtMost(3).coerceAtLeast(1))) { Product.TufB650M }
        setPart(ComputerPart.Motherboard, picked)
    }

    fun ensureBoardMinM2(minM2: Int) {
        val curBoard = parts[ComputerPart.Motherboard]?.product
        if (curBoard != null && (curBoard.board?.m2Rows?.size ?: 0) >= minM2) return
        val candidates = catalogTiersFor(ShopCategory.Board).filter { (it.board?.m2Rows?.size ?: 0) >= minM2 }
        val picked = candidates.getOrElse(rng.nextInt(candidates.size.coerceAtMost(3).coerceAtLeast(1))) { Product.TufB650M }
        setPart(ComputerPart.Motherboard, picked)
    }

    fun setRamConfig(product: Product, count: Int) {
        for (slot in ComputerPart.memorySlots) parts.remove(slot)
        for (slot in ComputerPart.memorySlots.take(count.coerceIn(1, ComputerPart.memorySlots.size))) {
            setPart(slot, product)
        }
    }

    fun setNvmeConfig(product: Product, count: Int) {
        for (slot in ComputerPart.diskSlots + ComputerPart.HardDrive + ComputerPart.DriveCable) {
            parts.remove(slot)
        }
        val slots = ComputerPart.diskSlots.take(count.coerceIn(1, ComputerPart.diskSlots.size))
        for ((index, slot) in slots.withIndex()) {
            setPart(slot, product, system = if (index == 0) DiskSystem.Original else DiskSystem.Blank)
        }
        preferredDisk = ComputerPart.SolidStateDrive
    }

    fun setPart(
        slot: ComputerPart,
        product: Product,
        durability: Int = healthyDurability(slot),
        system: DiskSystem = DiskSystem.Blank,
        hasPaste: Boolean = false,
    ) {
        val effectiveDur = if (slot.hasDurability) durability else 100
        parts[slot] = product.newPart().copy(
            durability = effectiveDur,
            system = system,
            hasPaste = hasPaste,
            instanceId = instanceIdFor(slot),
        )
    }

    fun setBrokenPart(
        slot: ComputerPart,
        product: Product,
        system: DiskSystem = DiskSystem.Blank,
    ) {
        setPart(slot, product, durability = brokenDurability(slot), system = system)
    }

    fun breakExistingPart(slot: ComputerPart) {
        val existing = parts[slot] ?: return
        val prod = existing.product ?: return
        setPart(slot, prod, durability = brokenDurability(slot), system = existing.system, hasPaste = existing.hasPaste)
    }

    /**
     * Removes a part and cascades removal to any mounted dependent parts (e.g., removing GPU removes GraphicsCable).
     */
    fun removePart(slot: ComputerPart) {
        parts.remove(slot)
        val dependents = ComputerPart.entries.filter { dep -> slot in dep.mounts && dep in parts }
        for (dep in dependents) {
            removePart(dep)
        }
    }

    fun ensureAdequateCoolingFor(cpu: Product) {
        val cur = parts[ComputerPart.Cooler]
        val curCooler = cur?.product
        if (curCooler != null && curCooler.coolerWatts >= cpu.cpuHeatWatts) return
        val cooler = catalogTiersFor(ShopCategory.Cooling)
            .firstOrNull { it.coolerWatts >= cpu.cpuHeatWatts }
            ?: Product.CoolerLt720
        val keepDur = cur?.durability ?: healthyDurability(ComputerPart.Cooler)
        setPart(ComputerPart.Cooler, cooler, durability = keepDur)
    }

    fun ensureAdequatePowerFor(extraCpu: Product? = null, extraGpu: Product? = null) {
        val cpuW = (extraCpu ?: parts[ComputerPart.Processor]?.product)?.cpuHeatWatts ?: 65
        val gpuW = (extraGpu ?: parts[ComputerPart.GraphicsCard]?.product)?.graphics?.boardWatts ?: 150
        val needed = cpuW + gpuW + 60
        val cur = parts[ComputerPart.PowerSupply]
        val curPsuW = cur?.specification?.powerWatts ?: 0
        if (curPsuW >= needed) return
        val psu = catalogTiersFor(ShopCategory.Power)
            .firstOrNull { it.spec.powerWatts >= needed }
            ?: Product.Psu2200Plat
        val keepDur = cur?.durability ?: healthyDurability(ComputerPart.PowerSupply)
        setPart(ComputerPart.PowerSupply, psu, durability = keepDur)
    }

    fun clearCpuPaste() {
        val cpu = parts[ComputerPart.Processor] ?: return
        parts[ComputerPart.Processor] = cpu.copy(hasPaste = false)
    }

    fun setLoose(slot: ComputerPart) {
        val p = parts[slot] ?: return
        val dur = if (slot.hasDurability) p.durability.coerceIn(50, 100) else 100
        parts[slot] = p.copy(durability = dur, looseContact = true)
    }

    fun setDiskBlank() {
        val disk = parts[preferredDisk] ?: return
        parts[preferredDisk] = disk.copy(system = DiskSystem.Blank)
    }

    fun buildWithSnapshot(): Pair<StoredComputer, OriginalBuildSnapshot> {
        val snapshotMap = parts.toMap()
        val stored = StoredComputer(
            assembly = ComputerAssembly(installed = snapshotMap.keys.toSet()),
            parts = snapshotMap,
            preferredDisk = preferredDisk,
        )
        return stored to OriginalBuildSnapshot.fromParts(snapshotMap)
    }

    companion object {
        private val cases = catalogTiersFor(ShopCategory.Cases)

        private fun makePart(
            orderId: Int,
            rng: Random,
            slot: ComputerPart,
            product: Product,
            system: DiskSystem = DiskSystem.Blank,
            hasPaste: Boolean = false,
        ): HardwarePart = product.newPart().copy(
            durability = if (slot.hasDurability) rng.nextInt(50, 101) else 100,
            system = system,
            hasPaste = hasPaste,
            instanceId = orderId * 100L + slot.ordinal + 1L,
        )

        private fun pickRange(list: List<Product>, start: Int, endInclusive: Int, rng: Random): Product {
            val lo = start.coerceIn(0, list.lastIndex)
            val hi = endInclusive.coerceIn(lo, list.lastIndex)
            return list[rng.nextInt(lo, hi + 1)]
        }

        fun diverseBuild(orderId: Int, rng: Random, band: BuildBand): BuildComposer {
            val caseProduct = cases[rng.nextInt(cases.size)]
            val boards = catalogTiersFor(ShopCategory.Board)
            val cpus = catalogTiersFor(ShopCategory.Cpu)
            val rams = catalogTiersFor(ShopCategory.Ram)
            val gpus = catalogTiersFor(ShopCategory.Graphics)
            val drives = catalogTiersFor(ShopCategory.Drives)
            val coolers = catalogTiersFor(ShopCategory.Cooling)
            val psus = catalogTiersFor(ShopCategory.Power)

            val (board, cpu, ram, gpu, drive) = when (band) {
                BuildBand.Entry -> listOf(
                    pickRange(boards, 0, 3, rng),
                    pickRange(cpus, 0, 4, rng),
                    pickRange(rams, 0, 4, rng),
                    pickRange(gpus, 0, 4, rng), // Rx6600, Rtx3060, Rx7600, Rtx4060, Rx7700Xt
                    pickRange(drives, 0, 6, rng), // Includes SATA HDD, SATA SSD, and NVMe
                )
                BuildBand.Mid -> listOf(
                    pickRange(boards, 1, 5, rng),
                    pickRange(cpus, 2, 8, rng),
                    pickRange(rams, 2, 7, rng),
                    pickRange(gpus, 1, 7, rng), // Rtx3060 .. RogRtx4070TiWhite
                    pickRange(drives, 3, 9, rng),
                )
                BuildBand.High -> listOf(
                    pickRange(boards, 3, 7, rng),
                    pickRange(cpus, 5, 11, rng),
                    pickRange(rams, 4, 9, rng),
                    pickRange(gpus, 4, 10, rng), // Rx7700Xt .. Rx7900Xtx
                    pickRange(drives, 5, 11, rng),
                )
            }

            val qualifyingCoolers = coolers.filter { it.coolerWatts >= cpu.cpuHeatWatts }
            val cooler = qualifyingCoolers.getOrElse(rng.nextInt(qualifyingCoolers.size.coerceAtMost(2).coerceAtLeast(1))) { Product.CoolerLt720 }

            val estWatts = cpu.cpuHeatWatts + (gpu.graphics?.boardWatts ?: 150) + 50
            val qualifyingPsus = psus.filter { it.spec.powerWatts >= estWatts }
            val psu = qualifyingPsus.getOrElse(rng.nextInt(qualifyingPsus.size.coerceAtMost(2).coerceAtLeast(1))) { Product.Psu2200Plat }

            val blackCables = rng.nextBoolean()
            val boardLead = if (blackCables) Product.BoardLeadBlack else Product.BoardLead
            val videoLead = if (blackCables) Product.VideoLeadBlack else Product.VideoLead
            val driveLead = if (blackCables) Product.DriveLeadBlack else Product.DriveLead

            val diskSlot = if (drive.slot == ComputerPart.HardDrive) ComputerPart.HardDrive else ComputerPart.SolidStateDrive
            val map = linkedMapOf(
                ComputerPart.Chassis to makePart(orderId, rng, ComputerPart.Chassis, caseProduct),
                ComputerPart.SidePanel to makePart(orderId, rng, ComputerPart.SidePanel, caseProduct),
                ComputerPart.Motherboard to makePart(orderId, rng, ComputerPart.Motherboard, board),
                ComputerPart.Processor to makePart(orderId, rng, ComputerPart.Processor, cpu, hasPaste = true),
                ComputerPart.Cooler to makePart(orderId, rng, ComputerPart.Cooler, cooler),
                ComputerPart.MemoryLeft to makePart(orderId, rng, ComputerPart.MemoryLeft, ram),
                diskSlot to makePart(orderId, rng, diskSlot, drive, system = DiskSystem.Original),
                ComputerPart.PowerSupply to makePart(orderId, rng, ComputerPart.PowerSupply, psu),
                ComputerPart.GraphicsCard to makePart(orderId, rng, ComputerPart.GraphicsCard, gpu),
                ComputerPart.MotherboardCable to makePart(orderId, rng, ComputerPart.MotherboardCable, boardLead),
                ComputerPart.GraphicsCable to makePart(orderId, rng, ComputerPart.GraphicsCable, videoLead),
            )
            if (diskSlot == ComputerPart.HardDrive) {
                map[ComputerPart.DriveCable] = makePart(orderId, rng, ComputerPart.DriveCable, driveLead)
            }
            return BuildComposer(orderId, rng, caseProduct.caseStyle ?: CaseStyle.White, map, diskSlot)
        }
    }
}
