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
    CustomBuild("新机定制"),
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
                return OrderEvaluation(false, "新机定制交付要求所有配件耐久不低于 80（当前 ${slot.label} 耐久 ${part.durability}）。")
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
    OrderRequirement.CustomBuildAny -> "新机定制需配齐所有必需部件、正常开机进桌面并满足供电与散热要求。"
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
        "我跑了个分，结果跟网上查到的同配置分数差了一大截，麻烦老板帮我看看哪儿出了问题。",
        "打游戏画面明显卡顿，甚至比朋友那台低配电脑还要卡，实在摸不着头脑，帮我查查吧。",
        "总觉得这台机器没发挥出应有的实力，一进大型 3D 场景帧率就掉得离谱，麻烦帮我检测一下。",
        "前阵子自己折腾换了点东西，结果现在跑测试分数低得吓人，帮我查查到底哪块拖了后腿。",
        "朋友同款配置跑分比我高出好多，我这台软绵绵的使不上劲，老板帮我排查一下原因。",
        "开高画质玩游戏卡成幻灯片，但也不死机不黑屏，就是性能完全拉不起来，麻烦帮我看看。",
        "明明花了不少钱配的电脑，实测性能和网上评测差了快一半，心里特憋屈，帮我查清毛病吧。",
        "渲染画面和玩游戏时总感觉被无形限速了，干啥都慢半拍，麻烦老板帮忙全面测一下。",
        "电脑能正常开机进桌面，就是一干重活跑分低得离谱，实在找不出原因，麻烦帮我查查。",
        "感觉整台机器使不出全力一样，跑啥测试分数都比别人低一大截，老板帮我诊断诊断。",
    )

    internal val coolingShortagePhrasings = listOf(
        "风扇一跑起来呜呜狂转，机箱吹出来的风烫手，干重活时掉速特别严重，帮我查查怎么回事。",
        "电脑能正常开机也不关机，但剪视频导出慢得离谱，机箱摸着滚烫，麻烦老板帮我看看。",
        "打一会游戏感觉整机都在发烫，帧率越掉越狠，玩半小时就卡得没法操作了，帮我排查一下。",
        "平时看网页还行，一开大型软件或渲染就特别卡，机箱里吵得像拖拉机一样，麻烦帮我查查。",
        "机箱里面热烘烘的，干重活非常迟钝，越用越卡，老板帮我测测到底是哪儿出了状况。",
        "前阵子折腾升级过之后，电脑一高负载就烫得厉害，跑分反而低得离谱，麻烦帮忙检查检查。",
        "机器一干重活就喘不过气来，风扇转得像要起飞一样还是越来越卡，帮我查查毛病吧。",
        "这电脑满载时候性能掉得太厉害了，摸着机箱侧板都烫手，麻烦老板帮我排查并处理妥当。",
        "刚开机还挺顺畅，玩不了十分钟整机就热得厉害、画面开始一顿一顿的，帮我看看啥问题。",
        "跑测试分数低得不正常，机箱出风口热浪滚滚的，声音还贼大，麻烦老板帮忙查清修好。",
    )

    internal val lowDurabilityGpuPhrasings = listOf(
        "开机主机风扇都在转，就是显示器一直黑屏没信号，怎么折腾都不出画面。",
        "昨天玩游戏玩着玩着突然花屏黑掉了，今天再开机屏幕彻底点不亮。",
        "显示器线换了好几根还是提示无信号，主机灯亮着就是不出画面。",
        "电脑能通电，风扇也在正常转，可显示器一点反应都没有，一直是黑屏。",
        "早上开机屏幕一片漆黑，显示器接笔记本试过是好的，主机这边死活没画面。",
        "最近玩游戏经常闪退花屏，今天开机直接彻底黑屏无信号了。",
        "主机按下开关风扇正常转，可屏幕一直待机黑屏，完全看不到启动画面。",
        "这台电脑之前画面偶尔闪烁花屏，今天干脆彻底点不亮显示器了。",
        "主机通电听着有动静，但屏幕怎么折腾都一直黑着，急着用机器。",
        "昨天还好好的，今天开机画面彻底没了，显示器只提示无信号输入。",
    )

    internal val lowDurabilityRamPhrasings = listOf(
        "按下开机键风扇转了两下就卡住，屏幕黑着完全进不去，一点画面都没有。",
        "电脑开不了机了，通电后黑屏没反应，之前还经常莫名其妙蓝屏死机。",
        "最近开机越来越费劲，今天直接点不亮了，通电后就一直黑屏发呆。",
        "主机通电风扇在转，但键盘灯都不亮，屏幕也一直黑着没反应。",
        "这台机器用得有点久了，现在按下开关风扇响着，就是彻底进不去画面。",
        "早上想开电脑写材料，按了开关除了机箱嗡嗡响，屏幕和键鼠啥反应都没有。",
        "电脑突然彻底趴窝了，通电后风扇在转但既没画面也没动静。",
        "之前运行软件老蓝屏报错，今天开机直接卡死黑屏，键鼠灯也不亮。",
        "开机黑屏进不去，键盘鼠标都不通电，主机灯亮着却一点反应没有。",
        "老机器突然点不亮了，通电有声音但屏幕一直是黑的，完全起不来。",
    )

    internal val lowDurabilityDrivePhrasings = listOf(
        "开机半天进不去桌面，一直提示找不到启动设备。",
        "昨天拷贝文件特别慢，今天开机直接进不去桌面，卡在报错界面了。",
        "电脑通电有画面，但一直停在启动界面说找不到启动项。",
        "这台电脑用了好几年，今天开机一直报错说检测不到启动设备，桌面根本进不去。",
        "开机报错说没有可启动的设备，里面本来有系统的，突然就进不去了。",
        "系统彻底进不去，自检完就停在黑底白字的报错界面不动了。",
        "电脑能亮屏，但一直卡在开机引导报错页面，进不了桌面。",
        "之前打开文件老卡顿，今天开机直接彻底进不去系统界面了。",
        "开机找不到引导系统，反复重启还是卡在同一个报错画面。",
        "能亮屏但死活进不去桌面，屏幕提示没有可用的启动设备。",
    )

    internal val lowDurabilityCpuPhrasings = listOf(
        "开机机箱里故障灯常亮，屏幕一片黑，怎么重启都起不来。",
        "前两天跑重活时突然啪一下黑屏，之后怎么按开关都再也点不亮了。",
        "按下开关风扇狂转但屏幕死活不亮，凑近闻机箱里好像还有点怪味。",
        "这台老机器用了好几年，最近频繁蓝屏死机，今天彻底罢工点不亮了。",
        "主机通电风扇在转但屏幕一直黑着，完全过不了开机自检。",
        "剪片子渲染到一半突然死机黑屏，之后怎么按开关都没画面了。",
        "老机子跑满载时突然黑屏，现在通电风扇转两下就卡住没反应。",
        "昨天玩着玩着突然定格死机，今天开机彻底黑屏点不亮了。",
        "开机键盘灯都不亮，屏幕一直无信号，重启好几次都一样。",
        "昨天还好好的，今天开机自检直接卡死，屏幕一片漆黑。",
    )

    internal val lowDurabilityPsuPhrasings = listOf(
        "按下开机键主机一点动静都没有，连指示灯和风扇都不转。",
        "昨天打雷跳闸之后，主机啪的一声响再也通不上电了。",
        "插座和外接电线我都换着试过是好的，可主机按开关彻底没反应。",
        "最近开机偶尔要按好几次开关才亮，今天彻底按不动、一点电都没有了。",
        "玩游戏玩到一半突然啪一下全机断电，现在按开机键毫无反应。",
        "主机插上电像块砖头一样毫无动静，连一点灯光都没有。",
        "机箱底下嗡嗡响了好几个月，今天终于彻底罢工，电脑一点电都通不进去。",
        "早上开机听到机箱底下轻微爆了一声，之后就再也没反应了。",
        "按开机键瞬间风扇抽搐了一下就彻底没气了，再按怎么都没反应。",
        "这台主机完全开不了机，后面开关拨来拨去也没半点动静。",
    )

    internal val lowDurabilityCoolerPhrasings = listOf(
        "开机没几秒机箱里就嗡嗡怪响，接着直接啪一下自动断电黑屏了。",
        "机箱里发出咯吱咯吱的异响，刚亮屏撑不过几秒就自动关机了。",
        "现在一开机机箱里异常安静，可撑不过十秒钟就直接黑屏断电。",
        "昨天开始一开机就莫名其妙秒关机，机箱里面感觉烫得吓人。",
        "按下开关没几秒机箱里咯哒作响，紧接着屏幕一黑自己就熄火了。",
        "前阵子觉得机箱里面声音越来越吵，今天开机几秒钟就直接黑屏关机了。",
        "一通电机箱里就发出拖拉机一样的怪声，马上就自动断电关机了。",
        "电脑一开机就热得特别快，连桌面都进不去几秒钟就自己断电了。",
        "刚按下开机键能看到画面，可不到十秒就自动保护断电，反复试都这样。",
        "这台主机开机撑不到进系统就突然熄火黑屏，怎么重启都熬不过十秒。",
    )

    internal val lowDurabilityBoardPhrasings = listOf(
        "主机通电后外设接口全失灵，屏幕也点不亮，完全开不了机。",
        "前两天不小心洒了半杯可乐进机箱，擦干后彻底开不了机了。",
        "电脑反复重启黑屏，根本进不去正常画面，越折腾越点不亮。",
        "开机机箱里指示灯乱闪了一通然后直接熄火，完全起不来。",
        "外接键鼠和网口前阵子就时好时坏，今天直接彻底点不亮了。",
        "这台老机子用了很多年，今天按下开关毫无反应，彻底开不了机。",
        "雷雨天没拔网线，早上起来主机直接变砖点不亮了。",
        "通电后风扇转一会儿就自己停，反复这样死活进不去画面。",
        "前两天自己拆机清灰不小心手滑磕碰了一下，装回去就彻底点不亮了。",
        "这台主机突然彻底失灵，通电异常、屏幕也完全没有反应。",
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
        "前阵子自己拆开里面折腾了一番又装回去，结果现在开机撑不过十秒就关机。",
        "电脑一启动温度好像飙得特别快，几秒钟就保护性黑屏断电了。",
        "开机能亮一下，但坚持不到十秒就突然熄火，麻烦帮我保养排查下。",
        "不知道为啥现在一通电开机过几秒就灭，摸着里面热得特别快。",
        "老主机放柜子里吃灰半年，今天拿出来开机撑不到十秒就自己关了。",
        "每次开机刚看到画面就突然断电，歇一会再开还是撑不过几秒。",
    )

    internal val reinstallOsPhrasings = listOf(
        "开机能亮屏但提示没有系统，麻烦帮我把系统重新装好能正常进桌面。",
        "自己手滑把系统分区格掉了，现在开机进不去，求老板重装一下系统。",
        "电脑中了恶意软件把系统彻底搞崩了，能通电但卡在启动界面。",
        "里面好像是个空系统，开机进不去桌面，帮我装个系统吧。",
        "系统更新到一半断电彻底起不来了，麻烦直接帮我重装好。",
        "开机一直停在找不到引导系统的页面，硬件应该都没事，重装下就行。",
        "这台电脑系统彻底坏了，进不去桌面，老板帮我重新灌个系统。",
        "之前乱删系统文件导致开不了机，帮忙重装一套干净的系统。",
        "开机提示缺少操作系统，麻烦处理一下让我能顺利进桌面。",
        "电脑启动卡在系统加载前，应该是系统丢了，帮我重装一下。",
    )

    // 1. 内存扩容（自然口吻：不报原型号、不提系统规则括号）
    internal fun upgradeRamPhrasings(gb: Int, origModel: String = ""): List<String> = listOf(
        "平时开十几个网页加办公软件就卡顿，帮我照着原来差不多的规格加内存到 ${gb}GB 就行，不用换更贵的。",
        "剪辑视频素材一多就提示内存不足，不用升级换代，帮我照原来的规格把内存扩到 ${gb}GB 就够用了。",
        "打大型网游后台挂语音和浏览器就爆内存，直接按原机一样的规格加到 ${gb}GB 即可，多余的也用不上。",
        "最近多开软件总觉得内存捉襟见肘，麻烦用和原来一样档次的条子把总内存扩到 ${gb}GB。",
        "现在内存太小动不动就卡死，麻烦帮我照原机规格把内存补齐到 ${gb}GB，不用换更高级的。",
        "做设计开大图特别吃内存，帮我按原来的档次加内存条扩到 ${gb}GB 就够用，别乱花钱升级。",
        "电脑多开几个程序就转圈圈，麻烦用原机同档次的条子把总内存加到 ${gb}GB 就行。",
        "想让机器多任务更顺滑些，帮我照原配规格把内存加到 ${gb}GB 就好，没必要换更高档的。",
        "最近要跑虚拟机，原有内存不够用，请按原来一样的档次帮我加到 ${gb}GB。",
        "平时办公和玩游戏内存总飙红，帮我按原机规格把总容量扩到 ${gb}GB 刚好够用就行。",
    )

    // 2. 硬盘扩容（自然口吻：不报原型号、不提系统规则括号）
    internal fun upgradeStoragePhrasings(gb: Int, origModel: String = ""): List<String> {
        val tb = gb / 1000
        return listOf(
            "硬盘空间全红了，新游戏更新包都下不了，帮我照原来差不多的规格再加盘扩到 ${tb}TB 就行，不用换更贵的。",
            "平时拍的照片和视频太多存不下，不用换更高级的型号，按原来的规格补块盘把总空间扩到 ${tb}TB 就好。",
            "电脑天天弹窗提示磁盘空间不足，麻烦按原机一样档次的盘把存储加到 ${tb}TB，多余容量也用不着。",
            "装了三个大型游戏盘就满了，请照原机规格加块盘把总容量扩到 ${tb}TB，不用升级换代。",
            "工作素材越攒越多，想按原来一样的档次加块硬盘把总空间扩到 ${tb}TB 就够了。",
            "原来的硬盘容量不够存东西，帮我照原来的规格加到总共 ${tb}TB 就行，别换更贵的。",
            "懒得老是删文件腾空间了，请帮我用原机同档次的硬盘把整机存储扩到 ${tb}TB。",
            "最近要存不少项目资料，帮我按原来的档次加盘凑够 ${tb}TB 就安心了。",
            "下载电影和游戏总提示空间不够，希望照原机规格加盘把总容量扩到 ${tb}TB，不用升档。",
            "硬盘快塞爆了，老板帮忙按原来的规格补块盘扩到 ${tb}TB 就行，实用为主。",
        )
    }

    // 3. 有限升级（自然口吻：适度升级、不提“1~3级”、不提原型号与范围、不提预算/结算规则）
    internal fun limitedUpgradePhrasings(
        partLabel: String,
        origModel: String = "",
        rangeText: String = "",
        isMultiCap: Boolean = false,
    ): List<String> {
        val capNote = if (isMultiCap) "容量保持和现在一样就行，主要想把规格速度往上小提一点。" else ""
        return listOf(
            "感觉现在的${partLabel}有点跟不上节奏了，帮我稍微升级强一点点的，别弄太贵太顶配的，够我流畅用就行。$capNote",
            "想给这台电脑的${partLabel}做个小幅升级，比原来强一截就好，预算有限，太高端的旗舰我扛不住。$capNote",
            "最近玩新游戏和干活觉得${partLabel}偏弱，麻烦帮我换个稍微高一点档次的，别一步到位买太贵的。$capNote",
            "手头攒了点小预算，想把${partLabel}适度提一提，比现在好点就行，别给我塞太夸张的高价货。$capNote",
            "原来的${partLabel}稍微有点落伍了，老板帮我往高换个中规中矩的升级款，性价比高点，别太奢侈。$capNote",
            "准备把电脑体验稍微提一提，${partLabel}帮我小升一波就好，明显比原来强就行，太顶配的没必要。$capNote",
            "这台机器的${partLabel}有点拖后腿，麻烦帮我换强一点的，控制在适度升级就好，太贵的吃不消。$capNote",
            "想合理升级下这台电脑，${partLabel}比原来更好用点就行，千万别给我配天价旗舰，钱包受不了。$capNote",
            "旧${partLabel}干重活稍微吃力了，帮我换个稍微进阶一点的款式，别原地踏步，也别太破费。$capNote",
            "平时用着觉得${partLabel}差点意思，老板帮我小幅升个档次就行，实用为主，不用追顶配。$capNote",
        )
    }

    // Legacy wrappers kept for existing unit tests
    internal fun upgradeGpuPhrasings(label: String, budgetCap: Int = 0): List<String> =
        limitedUpgradePhrasings("显卡")

    internal fun upgradeCpuPhrasings(label: String, budgetCap: Int = 0): List<String> =
        limitedUpgradePhrasings("处理器")

    internal fun flexibleReplacePhrasings(partLabel: String): List<String> =
        limitedUpgradePhrasings(partLabel)

    // 4. 无上限升级（自然口吻：不差钱/顶配也接受、不提“+1级”、不提原型号和结算规则）
    internal fun unlimitedUpgradePhrasings(
        partLabel: String,
        origModel: String = "",
        isMultiCap: Boolean = false,
    ): List<String> {
        val capNote = if (isMultiCap) "容量维持现在这么大就行，主要想换成更高规格更快的！" else ""
        return listOf(
            "老板我不差钱！这台电脑的${partLabel}用着不够爽了，帮我往高配升级，越猛越好，哪怕直接上旗舰顶配都没问题！$capNote",
            "刚拿了年终奖，预算完全敞开花！把旧${partLabel}给我换成更强的狠货，随便你挑好的上！$capNote",
            "这台机器的${partLabel}明显配不上我现在的需求了，帮我往更高档次换，不用替我省钱，强就完事了！$capNote",
            "钱不是问题，我就图个痛快！旧${partLabel}帮我往高了升，店里最顶的那种我也照单全收！$capNote",
            "刚谈成一笔大单心情好，电脑的${partLabel}帮我换个更强力的，别跟我客气，高配顶配尽管来！$capNote",
            "平时剪大片加玩顶级大作，旧${partLabel}实在不够看，帮我直接往更高档次甚至天花板级别升级！$capNote",
            "老板放开手脚配！把我的${partLabel}升级成更强的，预算完全不用操心，性能拉满我最开心！$capNote",
            "家里拆迁款刚到账，这台电脑的${partLabel}帮我往高了换，档次越高我越满意，别怕贵！$capNote",
            "我对价格不敏感，只在乎体验！${partLabel}帮我往高配升级，一定要比原来强，直接上硬货就行！$capNote",
            "老板别替我心疼钱包，这台主机的${partLabel}帮我往高了升，追求极致性能，贵点完全无所谓！$capNote",
            "想一步到位爽玩几年，旧${partLabel}帮我往更高档次换，不差钱，直接给我安排强力高配！$capNote",
            "老${partLabel}用着太憋屈了，预算随便你发挥，帮我换个明显更强的，顶配硬货我也认！$capNote",
        )
    }

    // 5. 有限降级（自然口吻：手头紧稍微降点、别太差；损坏时不泄露具体坏件，由玩家结合症状自查）
    internal fun downgradeBoundedPhrasings(
        partLabel: String,
        isBroken: Boolean = false,
        origModel: String = "",
        rangeText: String = "",
    ): List<String> = if (isBroken) {
        listOf(
            "这台电脑之前配得挺高，现在手头周转不开实在修不起原档次了，你查出坏掉的配件帮我稍微降点档次换个实惠点的，别降太狠太拉胯就行。",
            "最近炒股亏麻了，原来高配的零件又出毛病了，帮我查出来往低稍微降一点换个实惠款，不过别太差影响正常用。",
            "房东突然涨房租还要押一付三，坏掉的零件扛不住原档价了，麻烦查清后稍微降点配换上，日常能顺畅用就行。",
            "刚交完驾校和演唱会门票彻底吃土了，你排查出坏件帮我稍微往低换个便宜点的，别太老太差就行。",
            "欠了朋友一笔钱月底得还，坏掉的零件修不起原来那么高的档次了，帮我稍微降点配换上，够日常流畅用就行。",
            "家里猫主子体检花了好几千，预算吃紧，查出坏件后帮我稍微往低换个实惠点的，千万别降得太拉胯。",
            "前阵子冲动消费刷爆了卡，你测出坏的那个配件稍微往低换个档次顶上吧，别太掉档次就行。",
            "结婚凑彩礼到处抠预算，这台机器坏掉的零件帮我稍微降一点档次换个实用的，别太差就行。",
            "车蹭了别人保险杠赔了一笔，手头紧得很，坏件查出来帮我稍微降点配置换个实惠点的。",
            "毕业找工作还没发工资，高配零件坏了修不起原档，查出来帮我稍微降一点换个实惠款就行。",
        )
    } else {
        listOf(
            "女朋友过生日看上一个限量包包，我手头周转不开，想把高配${partLabel}稍微降一点档次回点血，别降太狠太拉胯就行。",
            "最近炒股亏麻了，想把原来的高配${partLabel}稍微降点配省点钱，不过别太便宜太拉胯就行。",
            "房东突然涨房租还要押一付三，高配${partLabel}实在扛不住了，帮我稍微往低换个实惠点的，日常能顺畅用就行。",
            "刚交完驾校和演唱会门票彻底吃土了，高配${partLabel}用着也浪费，帮我稍微降点档次换个实惠点的。",
            "欠了朋友一笔钱月底得还，把这台机子的${partLabel}稍微往低换一下，别降太低影响体验就行。",
            "家里猫主子做体检花了好几千，${partLabel}想稍微降点配换个实惠点的，别降太狠影响日常使用。",
            "前阵子冲动消费刷爆了卡，高配${partLabel}稍微往低换一档顶上吧，别太低配就行。",
            "结婚凑彩礼到处抠预算，这台机器的${partLabel}帮我稍微降一点档次吧，保持流畅好用就行。",
            "车蹭了别人保险杠赔了一笔，手头紧得很，${partLabel}帮我稍微往低换个实惠点的，别太老太差就行。",
            "毕业找工作还没发工资，高配${partLabel}用不着那么猛，稍微降点档次换个实惠款就行。",
        )
    }

    // 6. 无下限降级（自然口吻：急着用钱/戒游戏，越便宜越入门都接受；损坏时不泄露具体坏件）
    internal fun downgradeAnyPhrasings(
        partLabel: String,
        isBroken: Boolean = false,
        origModel: String = "",
    ): List<String> = if (isBroken) {
        listOf(
            "老板救急！打牌欠了一屁股债，这台高配电脑又坏了，你查出坏件随便往低换个便宜的就行，再入门我都接受！",
            "炒币爆仓了实在没钱，原来高配的零件坏了换不起，你测出来随便换个便宜能用的就行，越省钱越好！",
            "为了给对象凑纪念日礼物把积蓄花光了，电脑又趴窝了，查出坏的配件随便换个低配能亮机的就行！",
            "急着交下季度房租，原来那些高配零件太奢侈了，坏掉的配件你查出来随便换个便宜的，哪怕最入门我都完全接受！",
            "家里急用钱周转，你测出坏的那个零件直接往低配换吧，多便宜多入门都行，能正常开机就行！",
            "电脑坏了我也早就不当游戏主播了，坏掉的零件随便给我换个便宜能用的就行，再低配我都无所谓！",
            "创业失败回来躺平了，高配零件坏了不修原档了，查出来随便往低配换一个，档次多低都没关系。",
            "刚还完花呗白条口袋比脸还干净，查出坏掉的配件直接随便换个便宜能用的就行！",
            "手头实在吃紧，坏了的高配零件换不起同档，老板查出来帮我随便换个入门低配的，越便宜越好。",
            "准备考研戒游戏了，电脑正好坏了，你排查完随便给我换个便宜低配的，最入门的我都乐意！",
        )
    } else {
        listOf(
            "老板救急！打牌欠了一屁股债急着变现，我机箱里这块高配${partLabel}帮我随便换个便宜的就行，再入门我都接受！",
            "炒币爆仓了实在没钱，高配${partLabel}留不住了，老板往下随便帮我换个便宜能用的就行，越省钱越好！",
            "为了给对象凑纪念日礼物把积蓄花光了，${partLabel}帮我换个便宜低配的吧，能正常亮机就行！",
            "急着交下季度房租，高配${partLabel}对我来说太奢侈了，往下随便换个便宜的，哪怕最入门我也完全接受！",
            "家里急用钱周转，把这台机子里的${partLabel}换个便宜的吧，多低配都行，能正常开机就行！",
            "本来买高配${partLabel}想当游戏主播，结果播了一周只有两个观众……算了，帮我随便换个便宜能用的就行！",
            "创业失败回来躺平了，高配${partLabel}完全不想再留了，帮我往低配随便换一个，档次多低都没关系。",
            "刚还完花呗白条口袋比脸还干净，${partLabel}直接帮我换个便宜能用的就行，越省越好！",
            "老婆查私房钱查得紧，高配${partLabel}留不住了，老板帮我往低配随便换一个，再便宜我都认。",
            "准备考研戒游戏了，高配${partLabel}留在机箱里纯属诱惑我，麻烦随便换个入门便宜的，越低配我越省心！",
        )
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

    // 7. 缺件故事（只讲为什么少了，不提电脑开机反映）+ 指定/随意补件后缀
    internal fun missingPartStoryPhrasings(partLabel: String): List<String> = listOf(
        "说出来你可能不信，我妈嫌客厅饭桌晃悠，趁我上班把机箱里的${partLabel}拆下去垫桌角了，麻烦帮我补装一个。",
        "昨天回家发现机箱盖开着，里面的${partLabel}不翼而飞！一问才知道我姐拿它去垫书架顺便当镇纸了，求老板帮我重新配一个。",
        "放假回宿舍一看傻眼了，合租室友退租搬家时把我机箱里的${partLabel}顺手拆走了，电话都拉黑了，麻烦帮我补齐。",
        "家里熊孩子说学校要交科技手工作业，趁我午睡把我电脑里的${partLabel}拆走交差了，老师还夸他做得逼真……老板帮我补一个吧。",
        "前任分手搬家时说要留个纪念，结果临走把我的${partLabel}拆走了，实在无语，求老板帮我补装一个。",
        "家里那只橘猫趁我清灰跳上桌，把刚拆下来的${partLabel}一路扒拉进阳台鱼缸里泡汤了，麻烦帮我重新装一个。",
        "前阵子借给发小“测试两天”，结果发小带着我的${partLabel}去外地出差失联了，没办法，帮我补配一个吧。",
        "上周搬家打包太匆忙，装零件的纸箱底漏了，我的${partLabel}不知道掉哪段高架上了，麻烦老板帮我重新补齐。",
        "我爸以为机箱里那个${partLabel}是多余的防潮板，随手拿去阳台压咸菜坛子了，现在彻底找不回来了，请帮我补装。",
        "家里哈士奇趁我放桌上时把${partLabel}叼去窝里当磨牙棒啃得稀巴烂，老板帮我补装一个新的吧。",
        "弟弟偷偷把我的${partLabel}拆下来拿去和同学换了一套奥特曼绝版卡片，我血压都上来了，赶紧帮我补一个。",
        "上次把电脑放朋友工作室借用，拿回来拆开一看里面的${partLabel}竟然被人拆走了，麻烦帮我补上。",
        "老婆大扫除时觉得桌上那块拆下来的${partLabel}像废铁，直接当废品卖给收破烂的换了两块钱，求老板重新给我配一个。",
        "我表哥来家里做客，说帮我看看硬件，结果走的时候把${partLabel}塞包里带走说回去研究，老板先帮我补一个吧。",
        "公司年会搬主机去现场布置，回来拆箱发现${partLabel}不知道被谁顺走了，急着用电脑，麻烦老板帮我补装。",
        "邻居小孩来串门，趁我不注意打开机箱把${partLabel}拔走当变形金刚零件玩丢了，求老板帮我补配装好。",
    )

    internal fun missingPartBudgetSuffix(
        refLabel: String,
        refPrice: Int,
        specified: Boolean,
        slot: ComputerPart? = null,
    ): String =
        if (specified) {
            "我之前装的是「$refLabel」，用着一直挺顺手，麻烦帮我照着原型号补装同款就行。"
        } else {
            when (slot) {
                ComputerPart.PowerSupply -> "具体型号档次我都无所谓，只要带得动我这套配置，高配低配都行，老板帮我看着补装一个就行。"
                ComputerPart.Cooler -> "具体型号档次我都无所谓，只要压得住这颗处理器不发烫，便宜贵的都行，老板帮我看着补一个就行。"
                else -> "具体型号档次我都无所谓，高配低配我都接受，老板帮我随便补装一个能用的就行。"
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

    // 9. 3★ 盲检排障（不说原因的机器排查修复：自然人设，不提系统规则与固定检查费数字）
    internal enum class BlindPersona(val titlePrefix: String, val scripts: List<String>) {
        ParanoidDemon(
            "盲检排障 · 神秘铁盒",
            listOf(
                "这种满是电线的铁盒子有时就像活过来一样，闪烁着神奇的光芒，有时还发出嗡嗡的声音，我认为它们是魔鬼，我用扫把打它，用脏水泼它，它终于安静了。老板居然给我你的联系方式，听说你是治愈魔鬼的医生，帮我查查里面到底哪里坏了，照原样治好它，检查的辛苦费少不了你的！",
                "这个发光的方盒子每天半夜都在对我低语，里面的小风车转得像在念咒语！我往里面撒了点盐又拿拖鞋拍了三下，它总算闭嘴不动了。房东说不修好就扣押金，麻烦你自己全查一遍照原来修好，排查的费用我照给！",
                "别信这台机器！它昨天突然自己亮起彩灯，还发出一阵热浪想把我烤熟，我果断狠狠敲了几下才镇住它。现在彻底装死了，既然你是机械驱魔师，自己查清坏了哪儿照原样修好就行，辛苦费肯定足足的！",
                "我怀疑这台铁疙瘩里住着一只暴躁的小精灵，天天嗡嗡骂我，我拿鸡毛掸子捅了半天它彻底不动弹了。家里人非说我搞坏了好几个地方，你自己里外排查照原样修妥当就行，检查费我另算！",
            ),
        ),
        ElderlyNovice(
            "盲检排障 · 电子盲求助",
            listOf(
                "小伙子啊，我年纪大了实在不懂这些洋玩意儿，这是孙子放假留下的铁疙瘩，今儿怎么戳都没反应，我也说不清哪儿坏了，你费心帮大爷里外全排查一下，照原来的样子修好就行，检查的辛苦费我照给。",
                "老板你好，我是彻底的电子盲，连啥叫显卡内存都分不清。这台电脑最近突然彻底罢工了，我也讲不明白症状，全拜托你逐个检测，按原来的配置修好就行，排查费肯定不会亏待你。",
                "姑娘说电脑坏了让我抱来修，问我哪儿出了毛病我哪知道呀！你是行家，帮忙从头到尾全面排查一遍，哪里坏了照原样修妥当就行，劳务和检查费一并结给你。",
                "我一辈子没碰过几次电脑，退休了想学着炒股，结果这机子折腾半天就是开不了。你别问我啥报错，麻烦老板自己检测把毛病全按原样修好就行，检查辛苦费照付。",
            ),
        ),
        BusyExecutive(
            "盲检排障 · 甩手掌柜",
            listOf(
                "我十分钟后要登机去上海谈个大项目，没空跟你解释这台电脑出了什么毛病。机器放你这了，哪里坏了自己查、照原样修好就行，检测的辛苦费少不了你的，修完直接通知我。",
                "正在开跨国视频会，助理把这台罢工的主机送你店里了。别问我之前发生过什么！你全权负责排查所有毛病，保持原配置修妥当就行，检查费照给，完事发账单。",
                "我每天日程排到半夜，实在没精力研究电脑到底哪儿出问题了。你把里面逐个测一遍，坏的地方按原样修好，排查的费用我额外付，弄利索了我让人来取。",
                "时间就是金钱，我没工夫听一堆硬件术语。这台机器交给你了，自己全面排查把故障按原来的配置修好，检查的辛苦费另算，修好告诉我一声。",
            ),
        ),
        ArrogantClient(
            "盲检排障 · 苛刻甲方",
            listOf(
                "修电脑是你的专业不是我的，哪儿坏了你应该自己判断！我要是知道毛病在哪儿还花钱找你干嘛？机箱放这了，自己查清照原样修好，检查费我照付。",
                "别问我电脑怎么坏的，花钱请专业人士不就是为了省心吗？自己拆开逐项排查，所有故障按原来的配置修完美就行，排查的辛苦费不会少你的。",
                "我只看结果，不听过程。至于里面到底坏了哪几个地方，那是你的工作。自己检测、照原样修好，检查费照付，验收不过我可不买单。",
                "笑话，去医院看病还得病人自己写诊断书吗？机器已经搬过来了，故障清单你自己查清楚，按原样修好就行，检查费一并给你结。",
            ),
        ),
        BlameShifter(
            "盲检排障 · 疑难杂症",
            listOf(
                "老板我发誓我啥也没干啊！就昨晚照着教程折腾了一下机箱，结果彻底开不了机了。里面到底坏了哪儿我一头雾水，请你全盘排查照原来的样子修好，检测的辛苦费另给！",
                "这台电脑借给室友用了两天，拿回来就成这副鬼样子了，室友一口咬定他只用来写 PPT。里面到底烧了哪儿帮我彻彻底底排查，按原配置修妥当就行，检查费少不了你的！",
                "公司淘汰下来的老工作站，之前被好几个实习生轮流拆着玩过，现在彻底趴窝了。实在搞不清有哪些暗病，请你全面排查照原样修好，排查辛苦费额外照付。",
                "昨天搬家找了个不靠谱的搬家队，主机箱从楼梯滚下去两格，里面估计摔坏了好几个地方。我也说不清具体哪坏了，拜托全面排查按原样修好，检查费照给。",
            ),
        ),
    }

    internal val hardVagueDiagnosisPhrasings: List<String> =
        BlindPersona.entries.flatMap { it.scripts }

    // 10. 3★ 新机定制 · 指定总跑分 / 指定项跑分（不提“从0装机”、不提结算/单卡括号）
    internal fun customBuildBenchmarkPhrasings(targetText: String, budgetCap: Int = 0): List<String> = listOf(
        "我想新配一台电脑，品牌型号不限，只要实测能达到${targetText}，稳稳当当不降频就行。",
        "打算重新配一台主力机，老板按你的经验来搭，我验机就看实测能不能跑到${targetText}。",
        "麻烦帮我组装一台全新电脑，配件你自由搭配，只要跑分结果达到${targetText}就行。",
        "新工作室缺一台干活的主机，麻烦配齐装好系统，硬指标就是实测${targetText}。",
        "我不太懂具体硬件型号，老板直接帮我攒一台能跑出${targetText}的新电脑吧。",
        "准备换台新电脑玩大作兼剪辑，配置你看着搭，实测能达到${targetText}我就满意收货。",
        "想定制一台稳定好用的新主机，配件品牌随便选，只要最后实测${targetText}就行。",
        "需要一台全新组装的台式机，性能要扎实，实测跑分满足${targetText}就过关。",
        "老板帮我配一台新主机吧，装好系统测完能跑出${targetText}就直接收货。",
        "朋友介绍来的，想新配一台性能过硬的电脑，只要最终实测达到${targetText}就行。",
    )

    // 11. 3★ 新机定制 · 自由搭配（不提“从0装机”、不提“全等级无限制”、不提结算）
    internal val customBuildUnlimitedPhrasings = listOf(
        "老板帮我新配一台能正常用的台式机吧，我对硬件一窍不通，高配低配你看着搭，稳稳开机能用就行。",
        "我想配一台全新电脑，对配置高低实在没概念，便宜贵的你看着安排，装好系统能流畅开机就好。",
        "刚搬新家想添置一台台式机，不挑品牌型号也不看跑分，老板按你店里顺手的配件帮我装一台就行。",
        "给工作室新来同事配台电脑，档次高低无所谓，只要配齐装好系统、稳定能用就行。",
        "最近手头宽裕，想新攒一台电脑放书房，具体型号和跑分都没硬要求，你自由发挥帮我配一台吧。",
        "朋友推荐来你这配电脑，我就图个省心，硬件档次你随便挑，装好系统稳稳开机能用就行。",
        "需要一台全新组装主机，品牌型号和档次统统不限，老板自由搭配装好系统交给我即可。",
        "平时办公娱乐啥都沾一点，干脆全权交给老板帮我新配一台主机，什么档次我都接受。",
        "想新买一台组装台式机，实在懒得研究参数表了，从入门到旗舰你看着配就行，能稳稳用就行。",
        "帮我组装一台完整的新电脑吧，对硬件等级没任何限制，装好系统验机正常我就直接提走。",
    )

    // 12. 3★ 新机定制 · 最高配（可提及具体品牌型号参数，不提“从0装机”与结算规则）
    internal val customBuildMaxSpecPhrasings = listOf(
        "老板给我配一台全店最顶的旗舰主机！分形工艺 North 机箱、华硕 Z890 主板、英特尔 U9 285K、九州 360 水冷、英伟达 RTX 5090、海韵 2200W 白金电源、金士顿 DDR5-7200 内存、三星 990 PRO 4T 固态，全部拉满！",
        "预算彻底无上限！我要一台每一项都拉满的顶配机皇，U9 285K 配 RTX 5090、华硕 Z890、海韵 2200W、九州 LT720 360 水冷、分形工艺 North 黑箱、金士顿 DDR5-7200 和三星 990 PRO 4T，一样都不能降！",
        "刚中了大奖想圆梦一台天花板级电脑！机箱要分形工艺 North、主板华硕 Z890、CPU 要 U9 285K、显卡上 RTX 5090、电源海韵 2200W、水冷九州 360、内存金士顿 7200、硬盘三星 990 PRO 4T，全给我顶满！",
        "帮我打造一台全顶级旗舰整机，全部都要店里最顶的那一套：分形工艺 North、ROG Z890 HERO、英特尔 U9 285K、RTX 5090 32G、九州 320W 水冷 360、海韵 2200W 白金、金士顿 DDR5-7200 和三星 990 PRO 4T！",
        "我是硬核硬件发烧友，别给我省钱！新配一台机子，全套都要你店里最顶尖的型号：U9 285K、RTX 5090、华硕 Z890、360 水冷、2200W 白金电源、DDR5-7200 内存、三星 4T 固态再装进分形工艺 North 机箱里！",
        "新工作室要做门面展示机，要求配一台全套最高规格的旗舰主机，从分形工艺 North 机箱到 Z890、U9 285K、RTX 5090、360 水冷、2200W 电源、DDR5-7200 内存和三星 4T 固态全部要最顶的！",
        "老板把你店里最强最顶的配件全给我攒成一台梦中情机吧！机箱分形工艺 North、主板 Z890、处理器 U9 285K、显卡 RTX 5090、水冷 LT720、电源海韵 2200W、金士顿 DDR5-7200 内存和三星 990 PRO 4T 固态，少一件顶配都不行！",
        "十年磨一剑，这次就要一步到位全顶配！帮我装一台新主机，全部选用店里最高规格：分形工艺 North、华硕 Z890、英特尔 U9 285K、九州 360 水冷、英伟达 RTX 5090、海韵 2200W、金士顿 7200 内存、三星 4T 固态！",
        "帮我配一台全维度无短板的终极最高配电脑，机箱主板 CPU 散热显卡电源内存固态统统都要店里最顶的那款，绝不降配！",
        "不差钱只求最顶！给我攒一台天花板级旗舰主机，分形工艺 North + 华硕 Z890 + U9 285K + 九州 360 水冷 + RTX 5090 + 海韵 2200W + 金士顿 DDR5-7200 + 三星 990 PRO 4T，装好系统直接提货！",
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

    private val sameTierRepairClosings = listOf(
        "麻烦老板帮我查出毛病照原来的配置修好就行，不用花冤枉钱升级。",
        "帮我检测一下哪里坏了，按原样修好或者换个同档次的就行，别改动其他配置。",
        "老板你查查看是什么问题，照原来差不多的档次修妥当能正常用就好，不用往上折腾。",
        "麻烦排查一下修好吧，平时用着挺顺手，照原来的规格修好就行，不用换别的档次。",
        "帮忙测一下到底哪儿出状况了，照原来的样子修好或者换同款装回去就行。",
    )

    private fun symptomForBrokenSlot(slot: ComputerPart, rng: Random): String = when (slot) {
        in ComputerPart.graphicsSlots -> lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
        in ComputerPart.memorySlots -> lowDurabilityRamPhrasings[rng.nextInt(lowDurabilityRamPhrasings.size)]
        in ComputerPart.diskSlots, ComputerPart.HardDrive -> lowDurabilityDrivePhrasings[rng.nextInt(lowDurabilityDrivePhrasings.size)]
        ComputerPart.Processor -> lowDurabilityCpuPhrasings[rng.nextInt(lowDurabilityCpuPhrasings.size)]
        ComputerPart.PowerSupply -> lowDurabilityPsuPhrasings[rng.nextInt(lowDurabilityPsuPhrasings.size)]
        ComputerPart.Cooler -> lowDurabilityCoolerPhrasings[rng.nextInt(lowDurabilityCoolerPhrasings.size)]
        ComputerPart.Motherboard -> lowDurabilityBoardPhrasings[rng.nextInt(lowDurabilityBoardPhrasings.size)]
        else -> lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
    }

    private fun brokenTitleFor(slot: ComputerPart): String = when (slot) {
        in ComputerPart.graphicsSlots -> "开机黑屏无画面"
        in ComputerPart.memorySlots -> "开机无反应检修"
        in ComputerPart.diskSlots, ComputerPart.HardDrive -> "无法进入系统检修"
        ComputerPart.Processor -> "主机自检异常"
        ComputerPart.PowerSupply -> "主机不通电检修"
        ComputerPart.Cooler -> "开机秒断电检修"
        ComputerPart.Motherboard -> "主机无法开机检修"
        else -> "主机故障检修"
    }

    private fun brokenPhrasingFor(slot: ComputerPart, origProd: Product?, rng: Random): String =
        symptomForBrokenSlot(slot, rng) + sameTierRepairClosings[rng.nextInt(sameTierRepairClosings.size)]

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
                    return brokenTitleFor(slot)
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
                    val symptomPrefix = if (isBroken) symptomForBrokenSlot(slot, rng) else ""
                    return if (isBounded) {
                        val minT = (origIdx - 3).coerceAtLeast(0)
                        reqs += OrderRequirement.DowngradePart(slot, origIdx, minT, maxT)
                        clauses += symptomPrefix + downgradeBoundedPhrasings(slot.label, isBroken)
                            .let { it[rng.nextInt(it.size)] }
                        if (isBroken) "故障件降配更换" else "配置小幅降级 · ${slot.label}"
                    } else {
                        reqs += OrderRequirement.DowngradePart(slot, origIdx, 0, maxT)
                        clauses += symptomPrefix + downgradeAnyPhrasings(slot.label, isBroken)
                            .let { it[rng.nextInt(it.size)] }
                        if (isBroken) "故障件换便宜件" else "配件降配回血 · ${slot.label}"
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
                    reqs += OrderRequirement.LimitedUpgrade(slot, origIdx, maxTierOffset = 3)
                    clauses += limitedUpgradePhrasings(slot.label, isMultiCap = isMulti)
                        .let { it[rng.nextInt(it.size)] }
                    return "适度升级 · ${slot.label}"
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
                    clauses += unlimitedUpgradePhrasings(slot.label, isMultiCap = isMulti)
                        .let { it[rng.nextInt(it.size)] }
                    return "高配升级 · ${slot.label}"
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
                    clauses += upgradeRamPhrasings(targetGb).let { it[rng.nextInt(it.size)] }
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
                    clauses += upgradeStoragePhrasings(targetGb).let { it[rng.nextInt(it.size)] }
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
                    val humanModel = refProd.shopDescription.replace('-', ' ')
                    clauses += story + missingPartBudgetSuffix(humanModel, refProd.price, isSpecified, slot)
                    return if (isSpecified) "原款补件 · ${slot.label}" else "缺件补装 · ${slot.label}"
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
                            return "开机秒断电检修"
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
                            return "性能发挥异常排查"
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
                            return "满载发烫掉速排查"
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
            "开机秒断电检修"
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
     * 1) 新机定制指定总跑分 (needs SystemUsb)
     * 2) 新机定制指定项跑分 (needs SystemUsb)
     * 3) 新机定制无限制 (needs SystemUsb)
     * 4) 新机定制最高配 (needs SystemUsb)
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
            title = "新机定制 · 综合跑分 ≥ $minScore",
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
            title = "新机定制 · ${metric.label} ≥ $minScore",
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
            title = "新机定制 · 自由搭配",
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
            title = "新机定制 · 顶配机皇",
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
