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
    val discoveredSlots: Set<ComputerPart> = emptySet(),
    val discoveredPaste: Boolean = false,
    val discoveredPower: Boolean = false,
    val discoveredCooling: Boolean = false,
) {
    fun encode(prefix: String): List<String> = buildList {
        val safeTitle = title.replace('|', '/').replace('\n', ' ')
        val safeDesc = description.replace('|', '/').replace('\n', ' ')
        val benchStr = assignedBenchIndex?.toString() ?: "-1"
        add("$prefix|Meta|$id|${difficulty.name}|${kind.name}|$customerName|$safeTitle|$safeDesc|$reward|$benchStr|$budgetCap")
        for (req in requirements) {
            add("$prefix|Req|${req.encode()}")
        }
        if (discoveredSlots.isNotEmpty() || discoveredPaste || discoveredPower || discoveredCooling) {
            val slotCsv = discoveredSlots.joinToString(",") { it.name }
            add("$prefix|Disc|$slotCsv|$discoveredPaste|$discoveredPower|$discoveredCooling")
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
    val discLine = entries.firstOrNull { it.startsWith("$prefix|Disc|") }?.removePrefix("$prefix|Disc|")
    val discFields = discLine?.split('|').orEmpty()
    val discSlots = discFields.getOrNull(0).orEmpty()
        .split(',')
        .filter { it.isNotBlank() }
        .mapNotNull { name -> ComputerPart.entries.firstOrNull { it.name == name } }
        .toSet()
    val discPaste = discFields.getOrNull(1)?.toBooleanStrictOrNull() ?: false
    val discPower = discFields.getOrNull(2)?.toBooleanStrictOrNull() ?: false
    val discCooling = discFields.getOrNull(3)?.toBooleanStrictOrNull() ?: false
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
        discoveredSlots = discSlots,
        discoveredPaste = discPaste,
        discoveredPower = discPower,
        discoveredCooling = discCooling,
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

internal data class OrderChecklistItem(
    val id: String,
    val label: String,
    val discovered: Boolean,
    val completed: Boolean,
    val category: String = "",
) {
    val displayText: String get() = if (discovered) label else "？？？"
}

internal fun RepairSession.updateOrderDiscovery(
    orderId: Int,
    transform: (WorkshopOrder) -> WorkshopOrder,
): RepairSession {
    if (activeOrders.none { it.id == orderId }) return this
    return copy(
        activeOrders = activeOrders.map { order ->
            if (order.id == orderId) transform(order) else order
        },
    )
}

internal fun RepairSession.recordOrderPartRemoved(orderId: Int, slot: ComputerPart): RepairSession =
    updateOrderDiscovery(orderId) { order ->
        val nextSlots = order.discoveredSlots + slot
        val nextPaste = order.discoveredPaste || slot == ComputerPart.Cooler || slot == ComputerPart.Processor
        if (nextSlots == order.discoveredSlots && nextPaste == order.discoveredPaste) order
        else order.copy(discoveredSlots = nextSlots, discoveredPaste = nextPaste)
    }

internal fun RepairSession.recordOrderPasteTouched(orderId: Int): RepairSession =
    updateOrderDiscovery(orderId) { order ->
        if (order.discoveredPaste) order else order.copy(discoveredPaste = true)
    }

internal fun RepairSession.markPowerMeterChecked(benchIndex: Int = activeBenchIndex): RepairSession {
    val owner = benchAt(benchIndex).ownership as? BenchOwnership.Order ?: return this
    return updateOrderDiscovery(owner.orderId) { order ->
        if (order.discoveredPower) order else order.copy(discoveredPower = true)
    }
}

internal fun RepairSession.markThermalMeterChecked(benchIndex: Int = activeBenchIndex): RepairSession {
    val owner = benchAt(benchIndex).ownership as? BenchOwnership.Order ?: return this
    return updateOrderDiscovery(owner.orderId) { order ->
        if (order.discoveredCooling) order else order.copy(discoveredCooling = true)
    }
}

/**
 * Builds the Car-Mechanic-Simulator-style per-line checklist for an active order.
 * Invariant: all items discovered && completed <=> evaluateOrder(orderId).passed == true.
 */
internal fun RepairSession.buildOrderChecklist(orderId: Int): List<OrderChecklistItem> {
    val order = activeOrders.firstOrNull { it.id == orderId } ?: return emptyList()
    val benchIdx = order.assignedBenchIndex
    if (benchIdx == null || benchIdx !in 0 until workbenchLevel) {
        return listOf(
            OrderChecklistItem("bench_missing", "将客户主机放回空闲工作台", discovered = true, completed = false, category = "工位"),
        )
    }
    val target = forBench(benchIdx)
    val snap = order.originalSnapshot
    val record = target.benchmarkRecord
    val hasChassis = target.chassis != null
    val isJustBoot = OrderRequirement.JustBoot in order.requirements
    val checkPower = !isJustBoot && (hasPowerMeter || OrderRequirement.FixPowerShortage in order.requirements)
    val checkCooling = !isJustBoot && (hasThermalMeter || OrderRequirement.FixCoolingShortage in order.requirements)

    val items = mutableListOf<OrderChecklistItem>()
    if (!hasChassis) {
        items += OrderChecklistItem(
            id = "bench_chassis",
            label = "将客户主机放回工作台${benchIdx + 1}",
            discovered = true,
            completed = false,
            category = "工位",
        )
    }

    val hasExplicitPasteReq = OrderRequirement.ApplyThermalPaste in order.requirements
    val hasExplicitOsReq = OrderRequirement.ReinstallSystem in order.requirements
    val hasExplicitPowerReq = OrderRequirement.FixPowerShortage in order.requirements
    val hasExplicitCoolingReq = OrderRequirement.FixCoolingShortage in order.requirements
    val explicitPsuSlotReq = order.requirements.any { req ->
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
    val explicitCoolerSlotReq = order.requirements.any { req ->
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

    var needsConseqPaste = false
    var conseqPasteDiscovered = false
    var conseqPasteSwapDone = true
    var needsConseqOs = false
    var conseqOsDiscovered = false
    var conseqOsSwapDone = true
    var hasUncompletedCoolerReq = false

    fun origRecordFor(slot: ComputerPart): OriginalPartRecord? =
        snap?.parts?.firstOrNull { it.slot == slot }
            ?: snap?.parts?.firstOrNull {
                (slot in ComputerPart.graphicsSlots && it.slot in ComputerPart.graphicsSlots) ||
                    (slot in ComputerPart.memorySlots && it.slot in ComputerPart.memorySlots) ||
                    ((slot in ComputerPart.diskSlots || slot == ComputerPart.HardDrive) &&
                        (it.slot in ComputerPart.diskSlots || it.slot == ComputerPart.HardDrive))
            }

    for ((idx, req) in order.requirements.withIndex()) {
        when (req) {
            OrderRequirement.FixPowerShortage -> {
                val lowestPsu = Product.entries
                    .filter { it.category == ShopCategory.Power && it.spec.powerWatts >= target.requiredPowerWatts }
                    .minByOrNull { it.price }
                val deliveredPsu = target.parts[ComputerPart.PowerSupply]
                val done = hasChassis &&
                    target.suppliedPowerWatts > 0 &&
                    target.hasEnoughPower &&
                    deliveredPsu != null &&
                    deliveredPsu.durability >= 80 &&
                    (lowestPsu == null || deliveredPsu.product == lowestPsu)
                val discovered = order.discoveredPower || done
                val label = if (lowestPsu != null) {
                    "供电不足：更换最低达标电源 ${lowestPsu.shopName}（整机需 ${target.requiredPowerWatts}W）"
                } else {
                    "供电不足：更换满足 ${target.requiredPowerWatts}W 的电源"
                }
                items += OrderChecklistItem("req_${idx}_power", label, discovered, done, "供电")
            }
            OrderRequirement.FixCoolingShortage -> {
                val lowestCooler = Product.entries
                    .filter { it.category == ShopCategory.Cooling && it.coolerWatts >= target.cpuThermalDemandWatts }
                    .minByOrNull { it.price }
                val deliveredCooler = target.parts[ComputerPart.Cooler]
                val done = hasChassis &&
                    target.coolerCapacityWatts > 0 &&
                    target.hasEnoughCooling &&
                    deliveredCooler != null &&
                    deliveredCooler.durability >= 80 &&
                    (lowestCooler == null || deliveredCooler.product == lowestCooler)
                val discovered = order.discoveredCooling || done
                val label = if (lowestCooler != null) {
                    "散热不足：更换最低达标散热器 ${lowestCooler.shopName}（CPU 发热 ${target.cpuThermalDemandWatts}W）"
                } else {
                    "散热不足：更换满足 ${target.cpuThermalDemandWatts}W 的散热器"
                }
                items += OrderChecklistItem("req_${idx}_cooling", label, discovered, done, "散热")
                needsConseqPaste = true
                if (!done) {
                    conseqPasteSwapDone = false
                    hasUncompletedCoolerReq = true
                }
            }
            is OrderRequirement.FixLowDurability -> {
                val origRec = origRecordFor(req.slot)
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val discovered = (req.slot in order.discoveredSlots) || done
                val modelNote = origRec?.product?.shopName?.let { "（原 $it）" }.orEmpty()
                val capNote = when {
                    req.slot in ComputerPart.memorySlots && snap != null -> "，保持 ${snap.ramTotalGb}GB"
                    (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) && snap != null ->
                        "，保持 ${snap.storageTotalGb / 1000}TB"
                    else -> ""
                }
                val label = "修复或同档换新：${req.slot.label}$modelNote$capNote"
                items += OrderChecklistItem("req_${idx}_dur_${req.slot.name}", label, discovered, done, "故障")
                if (req.slot == ComputerPart.Processor || req.slot == ComputerPart.Cooler || req.slot == ComputerPart.Motherboard) {
                    needsConseqPaste = true
                    if (!done) conseqPasteSwapDone = false
                }
                if (req.slot == ComputerPart.Cooler && !done) hasUncompletedCoolerReq = true
                if (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) {
                    needsConseqOs = true
                    if (discovered) conseqOsDiscovered = true
                    if (!done) conseqOsSwapDone = false
                }
            }
            is OrderRequirement.FixLooseContact -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val discovered = (req.slot in order.discoveredSlots) || done
                val label = "重新插牢接触不良部件：${req.slot.label}"
                items += OrderChecklistItem("req_${idx}_loose_${req.slot.name}", label, discovered, done, "排障")
            }
            OrderRequirement.ApplyThermalPaste -> {
                val done = hasChassis && target.parts[ComputerPart.Processor]?.hasPaste == true
                val discovered = order.discoveredPaste || done
                items += OrderChecklistItem("req_${idx}_paste", "为处理器涂抹硅脂", discovered, done, "硅脂")
            }
            OrderRequirement.ReinstallSystem -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                items += OrderChecklistItem("req_${idx}_os", "使用系统 U 盘重装操作系统", discovered = true, completed = done, category = "系统")
            }
            is OrderRequirement.DowngradePart -> {
                val origRec = origRecordFor(req.slot)
                val wasBroken = origRec?.wasBroken == true
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val discovered = if (wasBroken) (req.slot in order.discoveredSlots || done) else true
                val origName = origRec?.product?.shopName?.let { "原 $it，" }.orEmpty()
                val label = when {
                    req.targetProductName.isNotBlank() -> {
                        val targetName = Product.entries.firstOrNull { it.name == req.targetProductName }?.shopName
                            ?: req.targetProductName
                        "降级更换指定型号${req.slot.label}：$targetName"
                    }
                    req.minTier > 0 -> "小幅降级：${req.slot.label}（${origName}降 1~3 档）"
                    else -> "任意降级：${req.slot.label}（${origName}低于原档即可）"
                }
                items += OrderChecklistItem("req_${idx}_down_${req.slot.name}", label, discovered, done, "降级")
                if (req.slot == ComputerPart.Processor) {
                    needsConseqPaste = true
                    if (!wasBroken) conseqPasteDiscovered = true
                    if (!done) conseqPasteSwapDone = false
                }
                if (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) {
                    needsConseqOs = true
                    if (!wasBroken || discovered) conseqOsDiscovered = true
                    if (!done) conseqOsSwapDone = false
                }
            }
            is OrderRequirement.LimitedUpgrade -> {
                val origRec = origRecordFor(req.slot)
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val origName = origRec?.product?.shopName?.let { "原 $it，" }.orEmpty()
                val capHint = when {
                    req.slot in ComputerPart.memorySlots && snap != null -> "，容量 ≥ ${snap.ramTotalGb}GB"
                    (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) && snap != null ->
                        "，容量 ≥ ${snap.storageTotalGb / 1000}TB"
                    else -> ""
                }
                val label = "适度升级：${req.slot.label}（${origName}升 1~${req.maxTierOffset} 档$capHint）"
                items += OrderChecklistItem("req_${idx}_limup_${req.slot.name}", label, discovered = true, completed = done, category = "升级")
                if (req.slot == ComputerPart.Processor) {
                    needsConseqPaste = true
                    conseqPasteDiscovered = true
                    if (!done) conseqPasteSwapDone = false
                }
                if (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) {
                    needsConseqOs = true
                    conseqOsDiscovered = true
                    if (!done) conseqOsSwapDone = false
                }
            }
            is OrderRequirement.UnlimitedUpgrade -> {
                val origRec = origRecordFor(req.slot)
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val origName = origRec?.product?.shopName?.let { "原 $it，" }.orEmpty()
                val capHint = when {
                    req.slot in ComputerPart.memorySlots && snap != null -> "，容量 ≥ ${snap.ramTotalGb}GB"
                    (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) && snap != null ->
                        "，容量 ≥ ${snap.storageTotalGb / 1000}TB"
                    else -> ""
                }
                val label = "高配升级：${req.slot.label}（${origName}高于原档，顶配不限$capHint）"
                items += OrderChecklistItem("req_${idx}_unlimup_${req.slot.name}", label, discovered = true, completed = done, category = "升级")
                if (req.slot == ComputerPart.Processor) {
                    needsConseqPaste = true
                    conseqPasteDiscovered = true
                    if (!done) conseqPasteSwapDone = false
                }
                if (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) {
                    needsConseqOs = true
                    conseqOsDiscovered = true
                    if (!done) conseqOsSwapDone = false
                }
            }
            is OrderRequirement.UpgradeRam -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val tierModel = req.requiredTier.takeIf { it >= 0 }
                    ?.let { catalogTiersFor(ShopCategory.Ram).getOrNull(it)?.shopName }
                val label = if (tierModel != null) {
                    "同档内存扩容至 ${req.minTotalGb}GB（限同档：$tierModel）"
                } else {
                    "内存扩容至 ${req.minTotalGb}GB"
                }
                items += OrderChecklistItem("req_${idx}_ram", label, discovered = true, completed = done, category = "扩容")
            }
            is OrderRequirement.UpgradeStorage -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val tierModel = req.requiredTier.takeIf { it >= 0 }
                    ?.let { catalogTiersFor(ShopCategory.Drives).getOrNull(it)?.shopName }
                val label = if (tierModel != null) {
                    "同档硬盘扩容至 ${req.minTotalGb / 1000}TB（限同档：$tierModel）"
                } else {
                    "硬盘扩容至 ${req.minTotalGb / 1000}TB"
                }
                items += OrderChecklistItem("req_${idx}_storage", label, discovered = true, completed = done, category = "扩容")
            }
            is OrderRequirement.ReplaceMissingPart -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val targetProd = req.targetProductName.takeIf { it.isNotBlank() }
                    ?.let { n -> Product.entries.firstOrNull { it.name == n } }
                val label = if (targetProd != null) {
                    "补装指定型号${req.slot.label}：${targetProd.shopName}"
                } else {
                    "补装缺失${req.slot.label}（任意型号，耐久 ≥ 80）"
                }
                items += OrderChecklistItem("req_${idx}_miss_${req.slot.name}", label, discovered = true, completed = done, category = "补件")
                if (req.slot == ComputerPart.Cooler) {
                    needsConseqPaste = true
                    conseqPasteDiscovered = true
                    if (!done) {
                        conseqPasteSwapDone = false
                        hasUncompletedCoolerReq = true
                    }
                }
                if (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) {
                    needsConseqOs = true
                    conseqOsDiscovered = true
                    if (!done) conseqOsSwapDone = false
                }
            }
            is OrderRequirement.ChangeCase -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                val label = "更换机箱为：${OrderPhrasings.caseStyleLabel(req.targetStyle)}机箱"
                items += OrderChecklistItem("req_${idx}_case", label, discovered = true, completed = done, category = "换壳")
                needsConseqPaste = true
                conseqPasteDiscovered = true
                if (!done) conseqPasteSwapDone = false
            }
            is OrderRequirement.ReachBenchmark -> {
                val done = hasChassis && record != null && record.hasRun && target.satisfiesRequirement(req, record, snap)
                val label = "虚拟桌面跑分达标：${req.metric.label} ≥ ${req.minScore} 分"
                items += OrderChecklistItem("req_${idx}_bench_${req.metric.name}", label, discovered = true, completed = done, category = "跑分")
                if (snap == null) {
                    needsConseqPaste = true
                    conseqPasteDiscovered = true
                    needsConseqOs = true
                    conseqOsDiscovered = true
                }
            }
            OrderRequirement.CustomBuildAny -> {
                val gpus = ComputerPart.graphicsSlots.indices.filter(target::graphicsPowered)
                val allDur80 = target.parts.entries.all { (s, p) -> !s.hasDurability || p.durability >= 80 }
                val hwReady = hasChassis &&
                    target.detectedPart(ComputerPart.Motherboard) != null &&
                    target.detectedPart(ComputerPart.Processor) != null &&
                    target.detectedPart(ComputerPart.Cooler) != null &&
                    target.detectedPart(ComputerPart.PowerSupply) != null &&
                    target.detectedPart(ComputerPart.MotherboardCable) != null &&
                    ComputerPart.memorySlots.any { target.detectedPart(it) != null } &&
                    gpus.size == 1 &&
                    target.availableDisks.isNotEmpty() &&
                    allDur80
                items += OrderChecklistItem(
                    id = "req_${idx}_custom_any",
                    label = "配齐整机全部硬件（任意档次，仅限单显卡，耐久 ≥ 80）",
                    discovered = true,
                    completed = hwReady,
                    category = "装机",
                )
                needsConseqPaste = true
                conseqPasteDiscovered = true
                needsConseqOs = true
                conseqOsDiscovered = true
            }
            OrderRequirement.CustomBuildMaxSpec -> {
                val topCase = catalogTiersFor(ShopCategory.Cases).maxBy { it.price }
                val topBoard = catalogTiersFor(ShopCategory.Board).maxBy { it.price }
                val topCpu = catalogTiersFor(ShopCategory.Cpu).maxBy { it.price }
                val topCooler = catalogTiersFor(ShopCategory.Cooling).maxBy { it.price }
                val topGpu = catalogTiersFor(ShopCategory.Graphics).maxBy { it.price }
                val topPsu = catalogTiersFor(ShopCategory.Power).maxBy { it.price }
                val topRam = catalogTiersFor(ShopCategory.Ram).maxBy { it.price }
                val topDrive = catalogTiersFor(ShopCategory.Drives).maxBy { it.price }
                val rams = ComputerPart.memorySlots.mapNotNull(target::detectedPart)
                val drives = target.availableDisks.mapNotNull { target.parts[it] }
                val gpus = ComputerPart.graphicsSlots.indices.filter(target::graphicsPowered)
                    .mapNotNull { target.parts[ComputerPart.graphicsSlots[it]] }
                items += OrderChecklistItem("req_${idx}_max_case", "顶配机箱：${topCase.shopName}", true, hasChassis && target.chassis == topCase, "装机")
                items += OrderChecklistItem("req_${idx}_max_board", "顶配主板：${topBoard.shopName}", true, target.detectedPart(ComputerPart.Motherboard)?.let { it.product == topBoard && it.durability >= 80 } == true, "装机")
                items += OrderChecklistItem("req_${idx}_max_cpu", "顶配处理器：${topCpu.shopName}", true, target.detectedPart(ComputerPart.Processor)?.let { it.product == topCpu && it.durability >= 80 } == true, "装机")
                items += OrderChecklistItem("req_${idx}_max_cooler", "顶配散热器：${topCooler.shopName}", true, target.detectedPart(ComputerPart.Cooler)?.let { it.product == topCooler && it.durability >= 80 } == true, "装机")
                items += OrderChecklistItem("req_${idx}_max_gpu", "顶配显卡（单卡）：${topGpu.shopName}", true, gpus.size == 1 && gpus.single().product == topGpu && gpus.single().durability >= 80, "装机")
                items += OrderChecklistItem("req_${idx}_max_psu", "顶配电源：${topPsu.shopName}", true, target.detectedPart(ComputerPart.PowerSupply)?.let { it.product == topPsu && it.durability >= 80 } == true, "装机")
                items += OrderChecklistItem("req_${idx}_max_ram", "顶配内存：${topRam.shopName}（1~4 条）", true, rams.isNotEmpty() && rams.all { it.product == topRam && it.durability >= 80 }, "装机")
                items += OrderChecklistItem("req_${idx}_max_drive", "顶配硬盘：${topDrive.shopName}（1~3 块）", true, drives.isNotEmpty() && drives.all { it.product == topDrive && it.durability >= 80 }, "装机")
                needsConseqPaste = true
                conseqPasteDiscovered = true
                needsConseqOs = true
                conseqOsDiscovered = true
            }
            is OrderRequirement.UpgradeGpu -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                items += OrderChecklistItem("req_${idx}_ugpu", "升级显卡至 ${req.minLabel} 或更高", true, done, "升级")
            }
            is OrderRequirement.UpgradeCpu -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                items += OrderChecklistItem("req_${idx}_ucpu", "升级处理器至 ${req.hintLabel} 或更高", true, done, "升级")
                needsConseqPaste = true
                conseqPasteDiscovered = true
                if (!done) conseqPasteSwapDone = false
            }
            is OrderRequirement.FlexibleReplace -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                items += OrderChecklistItem("req_${idx}_flex_${req.slot.name}", "更换${req.slot.label}（平级至高 ${req.maxTierOffset} 档）", true, done, "更换")
            }
            OrderRequirement.JustBoot -> {
                val done = hasChassis && target.satisfiesRequirement(req, record, snap)
                items += OrderChecklistItem("req_${idx}_boot", "修复至可正常开机进入桌面", true, done, "排障")
            }
        }
    }

    // Consequential Power Shortage (triggered by upgrading parts or inadequate custom build PSU)
    val showConseqPower = hasChassis && checkPower && !hasExplicitPowerReq && !explicitPsuSlotReq && (
        if (snap != null) {
            (target.suppliedPowerWatts > 0 && !target.hasEnoughPower) ||
                (snap.psuWatts > 0 && target.requiredPowerWatts > snap.psuWatts)
        } else {
            target.suppliedPowerWatts > 0 && !target.hasEnoughPower
        }
        )
    if (showConseqPower) {
        val lowestPsu = Product.entries
            .filter { it.category == ShopCategory.Power && it.spec.powerWatts >= target.requiredPowerWatts }
            .minByOrNull { it.price }
        val deliveredPsu = target.parts[ComputerPart.PowerSupply]
        val done = if (snap != null) {
            target.suppliedPowerWatts > 0 &&
                target.hasEnoughPower &&
                deliveredPsu != null &&
                deliveredPsu.durability >= 80 &&
                (lowestPsu == null || deliveredPsu.product == lowestPsu)
        } else {
            target.suppliedPowerWatts > 0 && target.hasEnoughPower
        }
        val discovered = order.discoveredPower || done
        val label = if (snap != null && lowestPsu != null) {
            "供电补强：更换最低达标电源 ${lowestPsu.shopName}（整机需 ${target.requiredPowerWatts}W）"
        } else {
            "供电不足：更换更高瓦数电源（整机需 ${target.requiredPowerWatts}W，当前 ${target.suppliedPowerWatts}W）"
        }
        items += OrderChecklistItem("conseq_power", label, discovered, done, "供电")
    }

    // Consequential Cooling Shortage (triggered by upgrading CPU or inadequate custom build Cooler)
    val showConseqCooling = hasChassis && checkCooling && !hasExplicitCoolingReq && !explicitCoolerSlotReq && (
        if (snap != null) {
            (target.coolerCapacityWatts > 0 && !target.hasEnoughCooling) ||
                (snap.coolerWatts > 0 && target.cpuThermalDemandWatts > snap.coolerWatts)
        } else {
            target.coolerCapacityWatts > 0 && !target.hasEnoughCooling
        }
        )
    if (showConseqCooling) {
        val lowestCooler = Product.entries
            .filter { it.category == ShopCategory.Cooling && it.coolerWatts >= target.cpuThermalDemandWatts }
            .minByOrNull { it.price }
        val deliveredCooler = target.parts[ComputerPart.Cooler]
        val done = if (snap != null) {
            target.coolerCapacityWatts > 0 &&
                target.hasEnoughCooling &&
                deliveredCooler != null &&
                deliveredCooler.durability >= 80 &&
                (lowestCooler == null || deliveredCooler.product == lowestCooler)
        } else {
            target.coolerCapacityWatts > 0 && target.hasEnoughCooling
        }
        val discovered = order.discoveredCooling || done
        val label = if (snap != null && lowestCooler != null) {
            "散热补强：更换最低达标散热器 ${lowestCooler.shopName}（CPU 发热 ${target.cpuThermalDemandWatts}W）"
        } else {
            "散热不足：更换更高解热散热器（CPU 发热 ${target.cpuThermalDemandWatts}W，当前 ${target.coolerCapacityWatts}W）"
        }
        items += OrderChecklistItem("conseq_cooling", label, discovered, done, "散热")
        needsConseqPaste = true
        if (!done) {
            conseqPasteSwapDone = false
            hasUncompletedCoolerReq = true
        }
    }

    // Consequential / Dynamic Thermal Paste row (always live: un-greens immediately if Cooler is removed!)
    if (!hasExplicitPasteReq) {
        val cpuPresentAndDry = hasChassis && target.parts[ComputerPart.Processor]?.let { !it.hasPaste } == true
        if (cpuPresentAndDry) {
            needsConseqPaste = true
            conseqPasteDiscovered = true
        }
        if (needsConseqPaste) {
            val pasteDone = hasChassis && conseqPasteSwapDone && target.parts[ComputerPart.Processor]?.hasPaste == true
            val pasteDiscovered = conseqPasteDiscovered || order.discoveredPaste || pasteDone
            items += OrderChecklistItem("conseq_paste", "为处理器涂抹硅脂", pasteDiscovered, pasteDone, "硅脂")
        }
    }

    // Consequential / Dynamic OS Install row (always live: un-greens immediately if swapped to a Blank disk!)
    if (!hasExplicitOsReq) {
        val blankDriveMounted = hasChassis && target.availableDisks.isNotEmpty() && target.bootDisk == null
        if (blankDriveMounted) {
            needsConseqOs = true
            conseqOsDiscovered = true
        }
        if (needsConseqOs) {
            val osDone = hasChassis && conseqOsSwapDone && target.bootDisk != null
            val osDiscovered = conseqOsDiscovered || osDone
            val osLabel = if (snap == null) "使用系统 U 盘安装操作系统" else "确保系统盘已安装操作系统"
            items += OrderChecklistItem("conseq_os", osLabel, osDiscovered, osDone, "系统")
        }
    }

    // Dynamic single-GPU guard and missing-cooler guard (never spoil hidden faults)
    if (hasChassis) {
        val gpuCount = ComputerPart.graphicsSlots.count { target.parts[it] != null }
        if (gpuCount > 1) {
            items += OrderChecklistItem("guard_gpu_count", "拆下多余显卡（客户订单仅支持单卡）", true, false, "异常")
        }
        if (snap != null && target.parts[ComputerPart.Cooler] == null && !hasUncompletedCoolerReq) {
            items += OrderChecklistItem("guard_cooler_missing", "装回处理器散热器", true, false, "装机")
        }
    }

    // Standard completion rows: side panel + screws, and boot verification
    val looseScrews = hasChassis && target.assembly.installed.any {
        target.assembly.screwsRemaining(it) < it.screws.size
    }
    val panelAndScrewsDone = hasChassis && target.assembly.isInstalled(ComputerPart.SidePanel) && !looseScrews
    items += OrderChecklistItem("final_panel_screws", "装回机箱侧板并拧紧全部螺丝", true, panelAndScrewsDone, "收尾")
    items += OrderChecklistItem("final_boot_verify", "完成一次「开机检测」并成功进入桌面", true, hasChassis && target.bootVerified, "验机")

    // Final invariant guarantee: if every row so far is discovered & completed, verify evaluateOrder()
    // so the checklist can NEVER show 100% green when submission would still be rejected (e.g., unrelated
    // part downgraded, missing cable, or worn part swapped into a healthy slot).
    if (items.all { it.discovered && it.completed }) {
        val eval = evaluateOrder(orderId)
        if (!eval.passed) {
            items += OrderChecklistItem("final_eval_blocker", eval.feedback, true, false, "异常")
        }
    }
    return items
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
    paid = paid.refreshSecondhandMarket()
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
    // 客户称谓、人设、症状标题与全套话术库已拆至独立纯文案文件 OrderPhrasings.kt。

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

    private enum class WealthPersona { None, Rich, Moderate, Broke }

    private enum class BootState { None, CannotBoot, RunningHeavy, MissingPart }

    private class OrderCompatibilityState {
        var wealth: WealthPersona = WealthPersona.None
        var bootState: BootState = BootState.None
        val usedGroups: MutableSet<String> = mutableSetOf()
        var hasSameTierRepair: Boolean = false
        var hasCaseChange: Boolean = false
        var hasMissingFree: Boolean = false
    }

    /**
     * Unified 1★/2★ task problem generator with equal weights across all unlocked task types.
     * Adds 1 logically and linguistically compatible problem to [builder], appending to [reqs] and [clauses].
     * Returns the short title label for this problem, or null if no compatible problem remains.
     */
    private fun addStandardProblem(
        session: RepairSession,
        builder: BuildComposer,
        rng: Random,
        lockedCategories: MutableSet<String>,
        compat: OrderCompatibilityState,
        reqs: MutableList<OrderRequirement>,
        clauses: MutableList<String>,
        isMultiProblem: Boolean = false,
    ): String? {
        val availableTypes = buildList {
            add("same_tier_repair")
            add("downgrade_bounded")
            add("downgrade_any")
            add("limited_upgrade")
            add("unlimited_upgrade")
            add("expand_ram")
            add("expand_storage")
            add("missing_specified")
            add("missing_free")
            add("basic_loose")
            add("basic_paste")
            if (session.hasSystemUsb) add("basic_reinstall")
            if (session.hasPowerMeter) add("basic_power")
            if (session.hasThermalMeter) add("basic_cooling")
            add("basic_case")
        }
        for (chosenType in availableTypes.shuffled(rng)) {
            when (chosenType) {
                "same_tier_repair" -> {
                    if (compat.bootState != BootState.None || compat.wealth == WealthPersona.Rich) continue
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
                    if (slotPool.isEmpty()) continue
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val origProd = builder.productAt(slot) ?: continue
                    builder.breakExistingPart(slot)
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    compat.bootState = BootState.CannotBoot
                    compat.hasSameTierRepair = true
                    reqs += OrderRequirement.FixLowDurability(slot)
                    clauses += OrderPhrasings.brokenPhrasingFor(slot, origProd, rng)
                    return OrderPhrasings.brokenTitleFor(slot)
                }
                "downgrade_bounded", "downgrade_any" -> {
                    if (compat.wealth != WealthPersona.None ||
                        "downgrade" in compat.usedGroups ||
                        compat.hasCaseChange ||
                        compat.hasMissingFree ||
                        compat.bootState == BootState.RunningHeavy
                    ) {
                        continue
                    }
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
                    if (slotPool.isEmpty()) continue
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val cat = shopCategoryForSlot(slot) ?: continue
                    val tiers = catalogTiersFor(cat)
                    val minStart = if (catKey == "disk") 6 else 3
                    val origIdx = rng.nextInt(minStart, tiers.size)
                    val origProd = tiers[origIdx]
                    when (catKey) {
                        "cpu" -> {
                            builder.setPart(slot, origProd, hasPaste = builder.cpuHasPaste)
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
                    // On 2★ multi-problem orders, downgrade always uses healthy parts so it never introduces
                    // a second non-booting fault or leaves the order without compatible partners.
                    val isBroken = if (isMultiProblem) false else rng.nextBoolean()
                    if (isBroken) builder.breakExistingPart(slot)
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    compat.wealth = WealthPersona.Broke
                    compat.usedGroups += "downgrade"
                    if (isBroken) compat.bootState = BootState.CannotBoot
                    val maxT = (origIdx - 1).coerceAtLeast(0)
                    val symptomPrefix = if (isBroken) OrderPhrasings.symptomForBrokenSlot(slot, rng) else ""
                    return if (isBounded) {
                        val minT = (origIdx - 3).coerceAtLeast(0)
                        reqs += OrderRequirement.DowngradePart(slot, origIdx, minT, maxT)
                        clauses += symptomPrefix + OrderPhrasings.downgradeBoundedPhrasings(slot.label, isBroken)
                            .let { it[rng.nextInt(it.size)] }
                        if (isBroken) "故障件降配更换" else "配置小幅降级 · ${slot.label}"
                    } else {
                        reqs += OrderRequirement.DowngradePart(slot, origIdx, 0, maxT)
                        clauses += symptomPrefix + OrderPhrasings.downgradeAnyPhrasings(slot.label, isBroken)
                            .let { it[rng.nextInt(it.size)] }
                        if (isBroken) "故障件换便宜件" else "配件降配回血 · ${slot.label}"
                    }
                }
                "limited_upgrade" -> {
                    if ((compat.wealth != WealthPersona.None && compat.wealth != WealthPersona.Moderate) ||
                        "limited_upgrade" in compat.usedGroups
                    ) {
                        continue
                    }
                    val slotPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("cpu" !in lockedCategories) add(ComputerPart.Processor to "cpu")
                        if ("ram" !in lockedCategories && "board" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories && "board" !in lockedCategories) {
                            add(ComputerPart.SolidStateDrive to "disk")
                        }
                    }
                    if (slotPool.isEmpty()) continue
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val cat = shopCategoryForSlot(slot) ?: continue
                    val tiers = catalogTiersFor(cat)
                    val origIdx = when (catKey) {
                        "ram" -> rng.nextInt(0, 7) // 0..6
                        "disk" -> rng.nextInt(4, 10) // NVMe 4..9
                        else -> rng.nextInt(0, (tiers.size - 3).coerceAtLeast(1))
                    }
                    val origProd = tiers[origIdx]
                    when (catKey) {
                        "cpu" -> {
                            builder.setPart(slot, origProd, hasPaste = builder.cpuHasPaste)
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
                            val count = 2 // 2x1T=2T (tier 4..5), 2x2T=4T (tier 6..9)
                            builder.setNvmeConfig(origProd, count)
                        }
                    }
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    compat.wealth = WealthPersona.Moderate
                    compat.usedGroups += "limited_upgrade"
                    val isMulti = catKey == "ram" || catKey == "disk"
                    reqs += OrderRequirement.LimitedUpgrade(slot, origIdx, maxTierOffset = 3)
                    clauses += OrderPhrasings.limitedUpgradePhrasings(slot.label, isMultiCap = isMulti)
                        .let { it[rng.nextInt(it.size)] }
                    return "适度升级 · ${slot.label}"
                }
                "unlimited_upgrade" -> {
                    if (compat.wealth != WealthPersona.None ||
                        "unlimited_upgrade" in compat.usedGroups ||
                        compat.hasSameTierRepair
                    ) {
                        continue
                    }
                    val slotPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("cpu" !in lockedCategories) add(ComputerPart.Processor to "cpu")
                        if ("ram" !in lockedCategories && "board" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories && "board" !in lockedCategories) {
                            add(ComputerPart.SolidStateDrive to "disk")
                        }
                    }
                    if (slotPool.isEmpty()) continue
                    val (slot, catKey) = slotPool[rng.nextInt(slotPool.size)]
                    val cat = shopCategoryForSlot(slot) ?: continue
                    val tiers = catalogTiersFor(cat)
                    val origIdx = when (catKey) {
                        "ram" -> rng.nextInt(0, 8) // 0..7 -> total 32GB divides 8/16/32G evenly
                        "disk" -> rng.nextInt(6, 11) // 6..10 -> total 4TB divides 2T/4T evenly
                        else -> rng.nextInt(0, (tiers.size - 2).coerceAtLeast(1))
                    }
                    val origProd = tiers[origIdx]
                    when (catKey) {
                        "cpu" -> {
                            builder.setPart(slot, origProd, hasPaste = builder.cpuHasPaste)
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
                    compat.wealth = WealthPersona.Rich
                    compat.usedGroups += "unlimited_upgrade"
                    val isMulti = catKey == "ram" || catKey == "disk"
                    reqs += OrderRequirement.UnlimitedUpgrade(slot, origIdx)
                    clauses += OrderPhrasings.unlimitedUpgradePhrasings(slot.label, isMultiCap = isMulti)
                        .let { it[rng.nextInt(it.size)] }
                    return "高配升级 · ${slot.label}"
                }
                "expand_ram" -> {
                    if ((compat.wealth != WealthPersona.None && compat.wealth != WealthPersona.Moderate) ||
                        "ram" in lockedCategories ||
                        "board" in lockedCategories
                    ) {
                        continue
                    }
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
                    compat.wealth = WealthPersona.Moderate
                    reqs += OrderRequirement.UpgradeRam(targetGb, requiredTier = origIdx)
                    clauses += OrderPhrasings.upgradeRamPhrasings(targetGb).let { it[rng.nextInt(it.size)] }
                    return "内存扩容至 ${targetGb}GB"
                }
                "expand_storage" -> {
                    if ((compat.wealth != WealthPersona.None && compat.wealth != WealthPersona.Moderate) ||
                        "disk" in lockedCategories ||
                        "board" in lockedCategories
                    ) {
                        continue
                    }
                    builder.ensureBoardMinM2(2)
                    val drives = catalogTiersFor(ShopCategory.Drives)
                    val origIdx = rng.nextInt(4, drives.size) // NVMe 4..11 (1T / 2T / 4T)
                    val origProd = drives[origIdx]
                    builder.setNvmeConfig(origProd, 1)
                    val targetGb = origProd.spec.capacityGb * 2 // 1T->2T, 2T->4T, 4T->8T
                    lockedCategories += "disk"
                    compat.wealth = WealthPersona.Moderate
                    reqs += OrderRequirement.UpgradeStorage(targetGb, requiredTier = origIdx)
                    clauses += OrderPhrasings.upgradeStoragePhrasings(targetGb).let { it[rng.nextInt(it.size)] }
                    return "硬盘扩容至 ${targetGb / 1000}TB"
                }
                "missing_specified", "missing_free" -> {
                    val isSpecified = chosenType == "missing_specified"
                    if (compat.bootState != BootState.None || "missing" in compat.usedGroups) continue
                    if (!isSpecified && compat.wealth == WealthPersona.Broke) continue
                    val missingPool = buildList {
                        if ("gpu" !in lockedCategories) add(ComputerPart.GraphicsCard to "gpu")
                        if ("ram" !in lockedCategories) add(ComputerPart.MemoryLeft to "ram")
                        if ("cooler" !in lockedCategories && "paste" !in lockedCategories) add(ComputerPart.Cooler to "cooler")
                        if ("psu" !in lockedCategories) add(ComputerPart.PowerSupply to "psu")
                        if (session.hasSystemUsb && "disk" !in lockedCategories && "os" !in lockedCategories) {
                            add(builder.preferredDisk to "disk")
                        }
                    }
                    if (missingPool.isEmpty()) continue
                    val (slot, catKey) = missingPool[rng.nextInt(missingPool.size)]
                    val refProd = builder.productAt(slot) ?: continue
                    builder.removePart(slot)
                    if (slot == ComputerPart.Cooler) {
                        builder.clearCpuPaste()
                        lockedCategories += "paste"
                        if (isSpecified) lockedCategories += "cpu"
                    }
                    if (slot == ComputerPart.PowerSupply && isSpecified) {
                        lockedCategories += "cpu"
                        lockedCategories += "gpu"
                    }
                    lockedCategories += catKey
                    if (catKey == "disk") lockedCategories += "os"
                    compat.bootState = BootState.MissingPart
                    compat.usedGroups += "missing"
                    if (!isSpecified) compat.hasMissingFree = true
                    val req = if (isSpecified) {
                        OrderRequirement.ReplaceMissingPart(slot, refProd.price, refProd.name)
                    } else {
                        OrderRequirement.ReplaceMissingPart(slot, 0, "")
                    }
                    reqs += req
                    val story = OrderPhrasings.missingPartStoryPhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                    val humanModel = refProd.shopDescription.replace('-', ' ')
                    clauses += story + OrderPhrasings.missingPartBudgetSuffix(humanModel, refProd.price, isSpecified, slot)
                    return if (isSpecified) "原款补件 · ${slot.label}" else "缺件补装 · ${slot.label}"
                }
                "basic_loose" -> {
                    if (compat.bootState != BootState.None || "loose" in lockedCategories) continue
                    val looseCandidates = buildList {
                        if ("gpu" !in lockedCategories && builder.hasPart(ComputerPart.GraphicsCard)) {
                            add(ComputerPart.GraphicsCard to setOf("gpu"))
                        }
                        if ("ram" !in lockedCategories && builder.hasPart(ComputerPart.MemoryLeft)) {
                            add(ComputerPart.MemoryLeft to setOf("ram"))
                        }
                        if ("gpu" !in lockedCategories && builder.hasPart(ComputerPart.GraphicsCable)) {
                            add(ComputerPart.GraphicsCable to setOf("gpu"))
                        }
                        if ("board" !in lockedCategories && "psu" !in lockedCategories && builder.hasPart(ComputerPart.MotherboardCable)) {
                            add(ComputerPart.MotherboardCable to setOf("board", "psu"))
                        }
                    }
                    if (looseCandidates.isEmpty()) continue
                    val (looseSlot, lockSet) = looseCandidates[rng.nextInt(looseCandidates.size)]
                    builder.setLoose(looseSlot)
                    lockedCategories += "loose"
                    lockedCategories += lockSet
                    compat.bootState = BootState.CannotBoot
                    reqs += OrderRequirement.FixLooseContact(looseSlot)
                    clauses += OrderPhrasings.looseContactPhrasings[rng.nextInt(OrderPhrasings.looseContactPhrasings.size)]
                    return "开机无响应检修"
                }
                "basic_paste" -> {
                    if (compat.bootState != BootState.None ||
                        "paste" in lockedCategories ||
                        "cooler" in lockedCategories ||
                        "cpu" in lockedCategories
                    ) {
                        continue
                    }
                    builder.clearCpuPaste()
                    lockedCategories += setOf("paste", "cpu", "cooler")
                    compat.bootState = BootState.CannotBoot
                    reqs += OrderRequirement.ApplyThermalPaste
                    clauses += OrderPhrasings.pastePhrasings[rng.nextInt(OrderPhrasings.pastePhrasings.size)]
                    return "开机秒断电检修"
                }
                "basic_reinstall" -> {
                    if (compat.bootState != BootState.None || "os" in lockedCategories || "disk" in lockedCategories) continue
                    builder.setDiskBlank()
                    lockedCategories += setOf("os", "disk")
                    compat.bootState = BootState.CannotBoot
                    reqs += OrderRequirement.ReinstallSystem
                    clauses += OrderPhrasings.reinstallOsPhrasings[rng.nextInt(OrderPhrasings.reinstallOsPhrasings.size)]
                    return "无法进入系统修复"
                }
                "basic_power" -> {
                    if (compat.bootState != BootState.None ||
                        compat.wealth == WealthPersona.Broke ||
                        "psu" in lockedCategories ||
                        "gpu" in lockedCategories ||
                        "cpu" in lockedCategories
                    ) {
                        continue
                    }
                    val highCpus = listOf(Product.I7_13700K, Product.I7_14700K, Product.R9_9950X)
                    val highGpus = listOf(Product.Rx7800Xt, Product.RogRtx4070TiWhite, Product.Rx9070Xt)
                    val cpu = highCpus[rng.nextInt(highCpus.size)]
                    val gpu = highGpus[rng.nextInt(highGpus.size)]
                    builder.setPart(ComputerPart.Processor, cpu, hasPaste = builder.cpuHasPaste)
                    builder.ensureAdequateCoolingFor(cpu)
                    builder.setPart(ComputerPart.GraphicsCard, gpu)
                    builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                    lockedCategories += setOf("psu", "cpu", "gpu")
                    compat.bootState = BootState.RunningHeavy
                    reqs += OrderRequirement.FixPowerShortage
                    clauses += OrderPhrasings.powerShortagePhrasings[rng.nextInt(OrderPhrasings.powerShortagePhrasings.size)]
                    return "性能发挥异常排查"
                }
                "basic_cooling" -> {
                    if (compat.bootState != BootState.None ||
                        compat.wealth == WealthPersona.Broke ||
                        "cooler" in lockedCategories ||
                        "cpu" in lockedCategories
                    ) {
                        continue
                    }
                    val hotCpus = listOf(Product.I5_13600KF, Product.I7_13700K, Product.I7_14700K, Product.R9_9950X)
                    val cpu = hotCpus[rng.nextInt(hotCpus.size)]
                    builder.setPart(ComputerPart.Processor, cpu, hasPaste = builder.cpuHasPaste)
                    builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                    builder.ensureAdequatePowerFor(extraCpu = cpu)
                    lockedCategories += setOf("cooler", "cpu")
                    compat.bootState = BootState.RunningHeavy
                    reqs += OrderRequirement.FixCoolingShortage
                    clauses += OrderPhrasings.coolingShortagePhrasings[rng.nextInt(OrderPhrasings.coolingShortagePhrasings.size)]
                    return "满载发烫掉速排查"
                }
                "basic_case" -> {
                    if ("case" in lockedCategories || compat.wealth == WealthPersona.Broke) continue
                    val targetStyle = CaseStyle.entries.filterNot { it == builder.caseStyle }.let { it[rng.nextInt(it.size)] }
                    lockedCategories += "case"
                    compat.hasCaseChange = true
                    reqs += OrderRequirement.ChangeCase(targetStyle)
                    clauses += OrderPhrasings.changeCasePhrasings(targetStyle).let { it[rng.nextInt(it.size)] }
                    return "机箱换壳 · ${OrderPhrasings.caseStyleLabel(targetStyle)}"
                }
            }
        }
        return null
    }

    /**
     * 1★ Easy: fixed 1 problem drawn with equal weight from the unified standard task pool.
     */
    private fun generateEasy(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = OrderPhrasings.pickCustomer(rng, usedCustomers)
        val band = if (rng.nextInt(100) < 60) BuildBand.Entry else BuildBand.Mid
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        val locked = mutableSetOf<String>()
        val compat = OrderCompatibilityState()
        val title = addStandardProblem(session, builder, rng, locked, compat, reqs, clauses, isMultiProblem = false) ?: run {
            builder.clearCpuPaste()
            reqs += OrderRequirement.ApplyThermalPaste
            clauses += OrderPhrasings.pastePhrasings[rng.nextInt(OrderPhrasings.pastePhrasings.size)]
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
     * 2★ Medium: same unified equal-weight task pool as 1★, with 2~3 logically & linguistically compatible problems.
     */
    private fun generateMedium(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = OrderPhrasings.pickCustomer(rng, usedCustomers)
        val band = if (rng.nextInt(100) < 65) BuildBand.Mid else BuildBand.High
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        val locked = mutableSetOf<String>()
        val compat = OrderCompatibilityState()
        val titles = mutableListOf<String>()
        val problemCount = 2 + rng.nextInt(2) // 2 or 3 problems
        repeat(problemCount) {
            addStandardProblem(session, builder, rng, locked, compat, reqs, clauses, isMultiProblem = true)?.let { titles += it }
        }
        if (reqs.isEmpty()) {
            builder.clearCpuPaste()
            reqs += OrderRequirement.ApplyThermalPaste
            clauses += OrderPhrasings.pastePhrasings[rng.nextInt(OrderPhrasings.pastePhrasings.size)]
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
        val customer = OrderPhrasings.pickCustomer(rng, usedCustomers)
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
        val desc = OrderPhrasings.customBuildBenchmarkPhrasings(targetText, budgetCap = 0).let { it[rng.nextInt(it.size)] }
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
        val desc = OrderPhrasings.customBuildBenchmarkPhrasings(targetText, budgetCap = 0).let { it[rng.nextInt(it.size)] }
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
        val desc = OrderPhrasings.customBuildUnlimitedPhrasings[rng.nextInt(OrderPhrasings.customBuildUnlimitedPhrasings.size)]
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
        val desc = OrderPhrasings.customBuildMaxSpecPhrasings[rng.nextInt(OrderPhrasings.customBuildMaxSpecPhrasings.size)]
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
        val persona = OrderPhrasings.BlindPersona.entries[rng.nextInt(OrderPhrasings.BlindPersona.entries.size)]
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
        val cur = parts[ComputerPart.Cooler] ?: return
        val curCooler = cur.product
        if (curCooler != null && curCooler.coolerWatts >= cpu.cpuHeatWatts) return
        val cooler = catalogTiersFor(ShopCategory.Cooling)
            .firstOrNull { it.coolerWatts >= cpu.cpuHeatWatts }
            ?: Product.CoolerLt720
        setPart(ComputerPart.Cooler, cooler, durability = cur.durability)
    }

    fun ensureAdequatePowerFor(extraCpu: Product? = null, extraGpu: Product? = null) {
        val cur = parts[ComputerPart.PowerSupply] ?: return
        val cpuW = (extraCpu ?: parts[ComputerPart.Processor]?.product)?.cpuHeatWatts ?: 65
        val gpuW = (extraGpu ?: parts[ComputerPart.GraphicsCard]?.product)?.graphics?.boardWatts ?: 150
        val needed = cpuW + gpuW + 60
        val curPsuW = cur.specification.powerWatts
        if (curPsuW >= needed) return
        val psu = catalogTiersFor(ShopCategory.Power)
            .firstOrNull { it.spec.powerWatts >= needed }
            ?: Product.Psu2200Plat
        setPart(ComputerPart.PowerSupply, psu, durability = cur.durability)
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
