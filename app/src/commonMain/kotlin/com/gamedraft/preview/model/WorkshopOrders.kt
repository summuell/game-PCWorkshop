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

    data class UpgradeRam(val minTotalGb: Int) : OrderRequirement {
        override fun encode(): String = "UpgradeRam:$minTotalGb"
    }

    data class UpgradeStorage(val minTotalGb: Int) : OrderRequirement {
        override fun encode(): String = "UpgradeStorage:$minTotalGb"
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
     * Customer's part is broken and they ask "别太贵 / 不用太好" — accepts same tier up to originalTier + maxTierOffset (default +3).
     */
    data class FlexibleReplace(
        val slot: ComputerPart,
        val originalTier: Int,
        val maxTierOffset: Int = 3,
    ) : OrderRequirement {
        override fun encode(): String = "FlexibleReplace:${slot.name}:$originalTier:$maxTierOffset"
    }

    /**
     * Customer says "不差钱 / 要最好性能 / 升级随便" — accepts same tier or any higher tier with no price cap.
     */
    data class UnlimitedUpgrade(
        val slot: ComputerPart,
        val originalTier: Int,
    ) : OrderRequirement {
        override fun encode(): String = "UnlimitedUpgrade:${slot.name}:$originalTier"
    }

    /**
     * One or more parts are physically missing from the customer's PC (stolen, taken by family, lost, etc.).
     * Player must install a working replacement; billing is capped at referencePrice.
     */
    data class ReplaceMissingPart(
        val slot: ComputerPart,
        val referencePrice: Int,
    ) : OrderRequirement {
        override fun encode(): String = "ReplaceMissingPart:${slot.name}:$referencePrice"
    }

    /**
     * Customer wants to downgrade a high-tier part to cash out / save money.
     * Supports bounded downgrade ("别太便宜/别太差", origTier - 2 .. origTier),
     * unbounded downgrade ("降级随便", 0 .. origTier), or specific target model.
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
     * "Just make it boot into desktop" order (office/public procurement, hiding sold/broken parts from parents/roommate).
     * Bypasses power/cooling wattage checks and anti-downgrade; only requires booting cleanly with durability >= 80.
     * Ideal for digesting low-end PSUs, coolers, and budget warehouse parts.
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
                "UpgradeRam" -> parts.getOrNull(1)?.toIntOrNull()?.let(::UpgradeRam)
                "UpgradeStorage" -> parts.getOrNull(1)?.toIntOrNull()?.let(::UpgradeStorage)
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
                "UnlimitedUpgrade" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val origTier = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    UnlimitedUpgrade(slot, origTier)
                }
                "ReplaceMissingPart" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val refPrice = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    ReplaceMissingPart(slot, refPrice)
                }
                "DowngradePart" -> {
                    val slot = ComputerPart.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return null
                    val origTier = parts.getOrNull(2)?.toIntOrNull() ?: 0
                    val minTier = parts.getOrNull(3)?.toIntOrNull() ?: 0
                    val maxTier = parts.getOrNull(4)?.toIntOrNull() ?: 0
                    val targetName = parts.getOrNull(5).orEmpty()
                    DowngradePart(slot, origTier, minTier, maxTier, targetName)
                }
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
            )
        } else {
            slot.copy(
                ownership = BenchOwnership.Order(accepted.id, accepted.customerName),
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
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
        return OrderEvaluation(false, "整机供电不足（需求 ${target.requiredPowerWatts}W，当前 ${target.suppliedPowerWatts}W），请更换更高功率电源。")
    }
    if (checkCooling && !target.hasEnoughCooling) {
        return OrderEvaluation(false, "散热压制不足（CPU 发热 ${target.cpuThermalDemandWatts}W，散热器 ${target.coolerCapacityWatts}W），请更换更强散热器。")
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
        // From-scratch build: sum all mounted parts (excluding SidePanel), capped by budgetCap, billed at star markup
        val rawCost = target.parts.entries
            .filter { (slot, _) -> slot != ComputerPart.SidePanel }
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
            // Upgrade-to-benchmark or JustBoot repair: bill all parts that are NOT retained healthy originals, capped by order.budgetCap
            val healthyIds = snap.parts.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
            val brokenById = snap.parts.filter { it.wasBroken && it.instanceId != 0L }.associateBy { it.instanceId }
            var remainingCap = if (order.budgetCap > 0) order.budgetCap else Int.MAX_VALUE
            var partsTotal = 0
            for ((slot, part) in target.parts) {
                if (slot == ComputerPart.SidePanel) continue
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
            // Per-requirement billing (only required categories!)
            val brokenReqs = reqs.filterIsInstance<OrderRequirement.FixLowDurability>().map { it.slot }.toSet()
            val flexReqs = reqs.filterIsInstance<OrderRequirement.FlexibleReplace>()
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

            fun flexCapFor(req: OrderRequirement.FlexibleReplace): Int {
                val cat = shopCategoryForSlot(req.slot) ?: return 0
                val tiers = catalogTiersFor(cat)
                if (tiers.isEmpty()) return 0
                val maxIdx = (req.originalTier + req.maxTierOffset).coerceIn(0, tiers.lastIndex)
                return tiers[maxIdx].price
            }

            fun downgradeCapFor(req: OrderRequirement.DowngradePart): Int {
                if (req.targetProductName.isNotBlank()) {
                    Product.entries.firstOrNull { it.name == req.targetProductName }?.let { return it.price }
                }
                val cat = shopCategoryForSlot(req.slot) ?: return 0
                val tiers = catalogTiersFor(cat)
                if (tiers.isEmpty()) return 0
                val maxIdx = req.maxTier.coerceIn(0, tiers.lastIndex)
                return tiers[maxIdx].price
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

            // GPU
            val gpuBroken = brokenReqs.any { it in ComputerPart.graphicsSlots }
            val gpuFlex = flexReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuUnlimited = unlimitedReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuMissing = missingReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            val gpuDowngrade = downgradeReqs.firstOrNull { it.slot in ComputerPart.graphicsSlots }
            if (gpuBroken || gpuUpgrade != null || gpuFlex != null || gpuUnlimited != null || gpuMissing != null || gpuDowngrade != null) {
                val origGpu = snap.parts.firstOrNull { it.slot in ComputerPart.graphicsSlots }
                val deliveredGpu = ComputerPart.graphicsSlots.mapNotNull { target.parts[it] }.maxByOrNull(::staticGraphicsScore)
                val targetCap = gpuUpgrade?.let { ug ->
                    ug.targetPrice.takeIf { it > 0 }
                        ?: Product.entries.filter { it.category == ShopCategory.Graphics && staticGraphicsScore(it.newPart()) >= ug.minStaticScore }
                            .minOfOrNull { it.price } ?: 0
                } ?: 0
                val cap = if (gpuUnlimited != null) {
                    0
                } else {
                    maxOf(
                        if (gpuBroken) origGpu?.shopPrice ?: 0 else 0,
                        targetCap,
                        gpuFlex?.let(::flexCapFor) ?: 0,
                        gpuMissing?.referencePrice ?: 0,
                        gpuDowngrade?.let(::downgradeCapFor) ?: 0,
                    )
                }
                billSinglePart("显卡", deliveredGpu, origGpu, cap)
            }

            // CPU
            val cpuBroken = ComputerPart.Processor in brokenReqs
            val cpuFlex = flexReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuUnlimited = unlimitedReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuMissing = missingReqs.firstOrNull { it.slot == ComputerPart.Processor }
            val cpuDowngrade = downgradeReqs.firstOrNull { it.slot == ComputerPart.Processor }
            if (cpuBroken || cpuUpgrade != null || cpuFlex != null || cpuUnlimited != null || cpuMissing != null || cpuDowngrade != null) {
                val origCpu = snap.parts.firstOrNull { it.slot == ComputerPart.Processor }
                val deliveredCpu = target.parts[ComputerPart.Processor]
                val targetCap = cpuUpgrade?.let { uc ->
                    uc.targetPrice.takeIf { it > 0 }
                        ?: Product.entries.filter { it.category == ShopCategory.Cpu && staticCpuScore(it) >= uc.minCpuScore }
                            .minOfOrNull { it.price } ?: 0
                } ?: 0
                val cap = if (cpuUnlimited != null) {
                    0
                } else {
                    maxOf(
                        if (cpuBroken) origCpu?.shopPrice ?: 0 else 0,
                        targetCap,
                        cpuFlex?.let(::flexCapFor) ?: 0,
                        cpuMissing?.referencePrice ?: 0,
                        cpuDowngrade?.let(::downgradeCapFor) ?: 0,
                    )
                }
                billSinglePart("处理器", deliveredCpu, origCpu, cap)
            }

            // Motherboard
            val boardBroken = ComputerPart.Motherboard in brokenReqs
            val boardFlex = flexReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            val boardUnlimited = unlimitedReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            val boardMissing = missingReqs.firstOrNull { it.slot == ComputerPart.Motherboard }
            if (boardBroken || boardFlex != null || boardUnlimited != null || boardMissing != null) {
                val origBoard = snap.parts.firstOrNull { it.slot == ComputerPart.Motherboard }
                val cap = if (boardUnlimited != null) {
                    0
                } else {
                    maxOf(
                        if (boardBroken) origBoard?.shopPrice ?: 0 else 0,
                        boardFlex?.let(::flexCapFor) ?: 0,
                        boardMissing?.referencePrice ?: 0,
                    )
                }
                billSinglePart("主板", target.parts[ComputerPart.Motherboard], origBoard, cap)
            }

            // PSU
            val psuBroken = ComputerPart.PowerSupply in brokenReqs
            val psuFlex = flexReqs.firstOrNull { it.slot == ComputerPart.PowerSupply }
            val psuMissing = missingReqs.firstOrNull { it.slot == ComputerPart.PowerSupply }
            if (psuBroken || fixPower || psuFlex != null || psuMissing != null) {
                val origPsu = snap.parts.firstOrNull { it.slot == ComputerPart.PowerSupply }
                val neededWatts = target.requiredPowerWatts
                val targetCap = if (fixPower) {
                    Product.entries.filter { it.category == ShopCategory.Power && it.spec.powerWatts >= neededWatts }
                        .minOfOrNull { it.price }
                        ?: Product.entries.filter { it.category == ShopCategory.Power }.maxOf { it.price }
                } else 0
                val cap = maxOf(
                    if (psuBroken) origPsu?.shopPrice ?: 0 else 0,
                    targetCap,
                    psuFlex?.let(::flexCapFor) ?: 0,
                    psuMissing?.referencePrice ?: 0,
                )
                billSinglePart("电源", target.parts[ComputerPart.PowerSupply], origPsu, cap)
            }

            // Cooler
            val coolerBroken = ComputerPart.Cooler in brokenReqs
            val coolerFlex = flexReqs.firstOrNull { it.slot == ComputerPart.Cooler }
            val coolerMissing = missingReqs.firstOrNull { it.slot == ComputerPart.Cooler }
            if (coolerBroken || fixCooling || coolerFlex != null || coolerMissing != null) {
                val origCooler = snap.parts.firstOrNull { it.slot == ComputerPart.Cooler }
                val neededWatts = target.cpuThermalDemandWatts
                val targetCap = if (fixCooling) {
                    Product.entries.filter { it.category == ShopCategory.Cooling && it.coolerWatts >= neededWatts }
                        .minOfOrNull { it.price }
                        ?: Product.entries.filter { it.category == ShopCategory.Cooling }.maxOf { it.price }
                } else 0
                val cap = maxOf(
                    if (coolerBroken) origCooler?.shopPrice ?: 0 else 0,
                    targetCap,
                    coolerFlex?.let(::flexCapFor) ?: 0,
                    coolerMissing?.referencePrice ?: 0,
                )
                billSinglePart("散热器", target.parts[ComputerPart.Cooler], origCooler, cap)
            }

            // Case
            if (caseChange != null) {
                val targetCap = Product.entries.firstOrNull { it.caseStyle == caseChange.targetStyle }?.price ?: 0
                billSinglePart("机箱", target.parts[ComputerPart.Chassis], null, targetCap)
            }

            // RAM (broken, flexible replace, unlimited upgrade, missing, downgrade, or expansion)
            val ramBroken = brokenReqs.any { it in ComputerPart.memorySlots }
            val ramFlex = flexReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramUnlimited = unlimitedReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramMissing = missingReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            val ramDowngrade = downgradeReqs.firstOrNull { it.slot in ComputerPart.memorySlots }
            if (ramBroken || ramUpgrade != null || ramFlex != null || ramUnlimited != null || ramMissing != null || ramDowngrade != null) {
                val origRams = snap.parts.filter { it.slot in ComputerPart.memorySlots }
                val healthyIds = origRams.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val brokenIds = origRams.filter { it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val billableSticks = ComputerPart.memorySlots.mapNotNull { target.parts[it] }
                    .filter { it.instanceId == 0L || it.instanceId !in healthyIds }
                val cap = when {
                    ramUnlimited != null -> Int.MAX_VALUE
                    ramMissing != null && ramMissing.referencePrice <= 0 -> Int.MAX_VALUE
                    ramUpgrade != null && order.budgetCap > 0 -> order.budgetCap
                    ramUpgrade != null -> {
                        val addedGb = (ramUpgrade.minTotalGb - snap.ramTotalGb).coerceAtLeast(16)
                        ((addedGb / 16).coerceAtLeast(1) * Product.HynixDdr5_16G_5600.price * 1.2).roundToInt()
                    }
                    else -> maxOf(
                        origRams.filter { it.wasBroken }.sumOf { it.shopPrice },
                        ramFlex?.let(::flexCapFor) ?: 0,
                        ramMissing?.referencePrice ?: 0,
                        ramDowngrade?.let(::downgradeCapFor) ?: 0,
                    )
                }
                var remainingCap = cap
                var ramTotal = 0
                for (stick in billableSticks) {
                    val raw = stick.product?.price ?: 0
                    val allowed = minOf(raw, remainingCap).coerceAtLeast(0)
                    remainingCap -= allowed
                    effectivePartsBaseCost += allowed
                    val isRepaired = stick.instanceId != 0L && stick.instanceId in brokenIds
                    ramTotal += if (isRepaired) allowed else (allowed * markup).roundToInt()
                }
                if (ramTotal > 0) lines += InvoiceLine("配件费 · 内存", ramTotal)
            }

            // Storage (broken, flexible replace, unlimited upgrade, missing, downgrade, or expansion)
            val diskSlots = ComputerPart.diskSlots + ComputerPart.HardDrive
            val diskBroken = brokenReqs.any { it in diskSlots }
            val diskFlex = flexReqs.firstOrNull { it.slot in diskSlots }
            val diskUnlimited = unlimitedReqs.firstOrNull { it.slot in diskSlots }
            val diskMissing = missingReqs.firstOrNull { it.slot in diskSlots }
            val diskDowngrade = downgradeReqs.firstOrNull { it.slot in diskSlots }
            if (diskBroken || storageUpgrade != null || diskFlex != null || diskUnlimited != null || diskMissing != null || diskDowngrade != null) {
                val origDisks = snap.parts.filter { it.slot in diskSlots }
                val healthyIds = origDisks.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val brokenIds = origDisks.filter { it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val billableDisks = diskSlots.mapNotNull { target.parts[it] }
                    .filter { it.instanceId == 0L || it.instanceId !in healthyIds }
                val cap = when {
                    diskUnlimited != null -> Int.MAX_VALUE
                    diskMissing != null && diskMissing.referencePrice <= 0 -> Int.MAX_VALUE
                    storageUpgrade != null && order.budgetCap > 0 -> order.budgetCap
                    storageUpgrade != null -> (Product.Pro990_2T.price * 1.2).roundToInt()
                    else -> maxOf(
                        origDisks.filter { it.wasBroken }.sumOf { it.shopPrice },
                        diskFlex?.let(::flexCapFor) ?: 0,
                        diskMissing?.referencePrice ?: 0,
                        diskDowngrade?.let(::downgradeCapFor) ?: 0,
                    )
                }
                var remainingCap = cap
                var diskTotal = 0
                for (disk in billableDisks) {
                    val raw = disk.product?.price ?: 0
                    val allowed = minOf(raw, remainingCap).coerceAtLeast(0)
                    remainingCap -= allowed
                    effectivePartsBaseCost += allowed
                    val isRepaired = disk.instanceId != 0L && disk.instanceId in brokenIds
                    diskTotal += if (isRepaired) allowed else (allowed * markup).roundToInt()
                }
                if (diskTotal > 0) lines += InvoiceLine("配件费 · 硬盘", diskTotal)
            }

            // Newly installed cables required by missing parts (e.g., GraphicsCable / MotherboardCable / DriveCable)
            if (missingReqs.isNotEmpty()) {
                val cableSlots = listOf(ComputerPart.MotherboardCable, ComputerPart.DriveCable) + ComputerPart.graphicsLeads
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

        // Replaced/retired customer parts belong to the shopkeeper at no trade-in cost.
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

    // Expert diagnosis bonus for 3★ Blind Mystery Diagnosis orders
    if (order.title.startsWith("盲检排障")) {
        val diagFee = (BlindDiagnosisBaseFee * ReputationTier.forStars(reputationStars).laborMultiplier).roundToInt()
        lines += InvoiceLine("专家诊断费 (${reputationStars}★)", diagFee)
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
    val pasteSlots = setOf(ComputerPart.Processor, ComputerPart.Cooler, ComputerPart.Motherboard)
    for (req in order.requirements) {
        when (req) {
            OrderRequirement.ApplyThermalPaste,
            OrderRequirement.FixCoolingShortage,
            is OrderRequirement.UpgradeCpu,
            is OrderRequirement.ChangeCase -> return true
            is OrderRequirement.FixLowDurability -> if (req.slot in pasteSlots) return true
            is OrderRequirement.FlexibleReplace -> if (req.slot in pasteSlots) return true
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
    val upgradedCpu = reqs.any { it is OrderRequirement.UpgradeCpu }
    val upgradedGpu = reqs.any { it is OrderRequirement.UpgradeGpu }
    val upgradedRam = reqs.any { it is OrderRequirement.UpgradeRam }
    val upgradedStorage = reqs.any { it is OrderRequirement.UpgradeStorage }
    val upgradedPsu = reqs.any { it is OrderRequirement.FixPowerShortage }
    val upgradedCooler = reqs.any { it is OrderRequirement.FixCoolingShortage }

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
        isUpgradeAll = false,
        isExpansion = upgradedRam,
    )?.let { return it }

    checkMultiSlotDurability(
        label = "硬盘",
        curParts = (ComputerPart.diskSlots + ComputerPart.HardDrive).mapNotNull { parts[it] },
        origRecords = snap.parts.filter { it.slot in ComputerPart.diskSlots || it.slot == ComputerPart.HardDrive },
        isUpgradeAll = false,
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

private fun RepairSession.satisfiesRequirement(
    req: OrderRequirement,
    record: BenchmarkRecord?,
    snap: OriginalBuildSnapshot? = null,
): Boolean = when (req) {
    OrderRequirement.FixPowerShortage -> suppliedPowerWatts > 0 && hasEnoughPower
    OrderRequirement.FixCoolingShortage -> coolerCapacityWatts > 0 && hasEnoughCooling
    is OrderRequirement.FixLowDurability -> {
        val group = if (req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive) {
            ComputerPart.diskSlots + ComputerPart.HardDrive
        } else req.slot.compatibleSlots
        val workingParts = group.mapNotNull(::detectedPart)
        workingParts.isNotEmpty() && workingParts.all { part ->
            val orig = snap?.parts?.firstOrNull { it.instanceId != 0L && it.instanceId == part.instanceId }
            val minDur = if (orig != null && !orig.wasBroken) minOf(80, orig.originalDurability) else 80
            part.durability >= minDur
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
        val totalRam = ComputerPart.memorySlots.mapNotNull(::detectedPart).sumOf { it.specification.capacityGb }
        totalRam >= req.minTotalGb
    }
    is OrderRequirement.UpgradeStorage -> {
        val totalStorage = availableDisks.sumOf { parts[it]?.specification?.capacityGb ?: 0 }
        totalStorage >= req.minTotalGb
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
        val workingParts = when {
            req.slot in ComputerPart.graphicsSlots ->
                ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
            req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive ->
                availableDisks.mapNotNull { parts[it] }
            else -> req.slot.compatibleSlots.mapNotNull(::detectedPart)
        }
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
    is OrderRequirement.UnlimitedUpgrade -> {
        val workingParts = when {
            req.slot in ComputerPart.graphicsSlots ->
                ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
            req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive ->
                availableDisks.mapNotNull { parts[it] }
            else -> req.slot.compatibleSlots.mapNotNull(::detectedPart)
        }
        val healthyOrigIds = snap?.parts
            ?.filter { !it.wasBroken && it.instanceId != 0L }
            ?.map { it.instanceId }?.toSet().orEmpty()
        val checkedParts = workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
        workingParts.isNotEmpty() &&
            checkedParts.isNotEmpty() &&
            checkedParts.all { part ->
                val prod = part.product ?: return@all false
                part.durability >= 80 && productTierIndex(prod) >= req.originalTier
            }
    }
    is OrderRequirement.ReplaceMissingPart -> {
        val workingParts = when {
            req.slot in ComputerPart.graphicsSlots ->
                ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
            req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive ->
                availableDisks.mapNotNull { parts[it] }
            else -> req.slot.compatibleSlots.mapNotNull(::detectedPart)
        }
        workingParts.isNotEmpty()
    }
    is OrderRequirement.DowngradePart -> {
        val workingParts = when {
            req.slot in ComputerPart.graphicsSlots ->
                ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
            req.slot in ComputerPart.diskSlots || req.slot == ComputerPart.HardDrive ->
                availableDisks.mapNotNull { parts[it] }
            else -> req.slot.compatibleSlots.mapNotNull(::detectedPart)
        }
        val healthyOrigIds = snap?.parts
            ?.filter { !it.wasBroken && it.instanceId != 0L }
            ?.map { it.instanceId }?.toSet().orEmpty()
        val checkedParts = workingParts.filter { it.instanceId == 0L || it.instanceId !in healthyOrigIds }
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
                durOk && tierOk
            }
    }
    OrderRequirement.JustBoot -> firstStartupFailure() == null && coolingAvailable
}

private fun failureFeedbackFor(req: OrderRequirement, order: WorkshopOrder): String = when (req) {
    OrderRequirement.FixPowerShortage -> "客户实测满载跑分依然明显偏低，建议开机复查整机供电情况。"
    OrderRequirement.FixCoolingShortage -> "客户反映高负载下温度和降频问题仍未解决，建议开机复查散热表现。"
    is OrderRequirement.FixLowDurability -> "客户试机后表示故障隐患还在，请检查老化或耐久过低的部件（需 ≥ 80）。"
    is OrderRequirement.FixLooseContact -> "客户反馈仍有部件识别异常，请确认接触不良的位置已重新插牢。"
    OrderRequirement.ApplyThermalPaste -> "处理器导热仍有问题，请确认已涂好硅脂并装稳散热器。"
    OrderRequirement.ReinstallSystem -> "客户开机发现系统尚未重新安装完成。"
    is OrderRequirement.UpgradeRam -> "客户查看系统配置发现内存容量还未达到 ${req.minTotalGb} GB 要求。"
    is OrderRequirement.UpgradeStorage -> "客户查看硬盘空间发现总容量还未达到 ${req.minTotalGb / 1000} TB 要求。"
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
    is OrderRequirement.UnlimitedUpgrade ->
        "客户需要平级或更高档次的${req.slot.label}（耐久 ≥ 80）。"
    is OrderRequirement.ReplaceMissingPart ->
        "缺失的${req.slot.label}尚未补装到位或未正常识别。"
    is OrderRequirement.DowngradePart -> {
        if (req.targetProductName.isNotBlank()) {
            val targetModel = Product.entries.firstOrNull { it.name == req.targetProductName }?.shopName ?: req.targetProductName
            "客户指定将${req.slot.label}更换为 $targetModel（耐久 ≥ 80）。"
        } else {
            "客户觉得更换的${req.slot.label}档次不合要求（耐久 ≥ 80）。"
        }
    }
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
        "我跑了个分，结果跟网上查到的同配置分数差了一大截，帮我查下原因，预算有限，按刚好够用的实惠规格修好就行。",
        "打游戏画面明显卡顿，甚至比朋友那台几年前的低配电脑还要卡，排查后帮我换个刚好够用的实惠件解决就行。",
        "总觉得这台机器没发挥出应有的实力，一进大型 3D 场景帧率就掉得离谱，麻烦查清原因，按够用的实惠规格处理，别买太贵的。",
        "前阵子自己折腾换了硬件，结果现在跑测试分数低得吓人，帮我排查补齐短板，挑够用的性价比型号就行。",
        "朋友同款显卡跑分比我高出好多，我这台用起来软绵绵的使不上劲，帮我查查咋回事，按刚好达标的实惠件修好就行。",
        "开高画质玩游戏卡成幻灯片，但也不死机不黑屏，就是慢得让人抓狂，修的时候按够用的实惠款来，不用上高价旗舰。",
        "明明花了不少钱配的电脑，实测性能和网上的评测数据差了快一半，帮我排查处理下，配件选刚好够用的实惠款就行。",
        "渲染画面和玩游戏时总感觉被什么东西拖了后腿，性能发挥不出来，排查完按够用的平价规格换掉短板就行。",
        "电脑倒是能正常开机进桌面，就是一干重活就卡顿，跑分低得离谱，帮我修好，预算有限不用买太贵的件。",
        "感觉整台机器被限速了一样，不管跑啥软件分数都远低于正常水平，麻烦查下毛病，按刚好够用的实惠件解决就行。",
    )

    internal val coolingShortagePhrasings = listOf(
        "风扇一跑起来呜呜狂转，机箱吹出来的风烫手，干重活时卡得不行，帮我查查，换个刚好压得住的实惠款就行。",
        "电脑能正常开机也不关机，但剪视频导出慢得离谱，跑分比同款低太多，麻烦排查处理，按够用的性价比规格换就行。",
        "打一会游戏感觉整机都在发烫，帧率越掉越狠，像被热傻了一样，帮我修好，预算有限挑刚好够压的实惠件就行。",
        "处理器一满载就觉得特别卡，跑分结果跟网上评测差了老大一截，查出问题后按刚好达标的实惠型号处理就行。",
        "机箱里面热烘烘的，开大型软件非常迟钝，感觉压不住这颗芯片，帮我换个刚好够压的实惠款，不用上太贵的。",
        "平时看网页还行，一开渲染或游戏就明显掉速，噪音还特别大，麻烦排查下，选刚好够用的性价比型号解决就行。",
        "前阵子换了颗性能强的处理器，结果实际跑分反而没怎么涨，还特别烫，帮我查下原因，按刚好压得住的实惠件换上就行。",
        "感觉机器一干重活就喘不过气来，越用越卡，帮我检查下是不是太热了，换件按够压的实惠规格来，别超太多预算。",
        "测了一下处理器分数低得不正常，风扇转得像起飞一样还是卡，麻烦帮我排查，换个刚好够用的实惠件就行。",
        "这电脑满载时候性能掉得太厉害了，摸着机箱侧板都发烫，帮我处理一下，按刚好压得住的平价规格换就行。",
    )

    internal val lowDurabilityGpuPhrasings = listOf(
        "开机主机风扇都在转，就是显示器一直黑屏没信号，怀疑显示出毛病了，修好或按原档次平级换新就行，不用买更贵的。",
        "昨天玩游戏玩着玩着突然花屏黑掉了，今天再开机屏幕彻底点不亮，帮我修好或平级换一块同档的就行。",
        "显示器线换了好几根还是提示无信号，主机灯亮着就是不出画面，帮我排查修复，需要换件的话按原档次换就行。",
        "电脑能通电，但屏幕一点反应都没有，怀疑里面负责画面的零件坏了，麻烦修好或者按同规格平级更换。",
        "早上开机屏幕一片漆黑，显示器接笔记本是好的，肯定是主机里面出问题了，修好或按原价位同级换新即可。",
        "最近玩游戏经常闪退，今天直接彻底没画面了，帮我检修一下，换件按原档次平级换就行，别买太贵的。",
        "主机按下开关风扇正常转，可屏幕一直待机黑屏，进不去系统，帮我把坏件修好或同级换新吧。",
        "这台电脑之前画面偶尔闪烁，现在彻底点不亮显示器了，麻烦按原配置档次修好或平级替换。",
        "帮我看看主机，通电正常但怎么折腾显示器都不亮，急着用，能修就修，要换的话按原档次平级换就行。",
        "昨天还好好的，今天开机画面彻底没了，麻烦老板查查哪坏了，修好或平级换个同档的就行。",
    )

    internal val lowDurabilityRamPhrasings = listOf(
        "按下开机键风扇转了两下就卡住，屏幕黑着完全进不去，感觉自检都过不了，修好或按原档次平级换新就行。",
        "电脑开不了机了，通电后黑屏没反应，之前还经常莫名其妙蓝屏死机，帮我修好或同规格平级换掉坏件。",
        "最近开机越来越费劲，今天直接点不亮了，主板自检好像卡死了，麻烦排查修好或按原档次换新。",
        "主机通电风扇在转，但键盘灯都不亮，屏幕也一直黑着，查出坏件修好或平级换同档就行，不用升级。",
        "这台机器用得有点久了，现在开机根本进不去，怀疑里面有零件老化坏了，按原档次修好或平级换新就行。",
        "早上想开电脑写材料，按了开关除了风扇响啥反应都没有，帮我修好，要换件的话按原规格平级换即可。",
        "电脑突然彻底趴窝了，通电后既没画面也没动静，帮我排查一下，按原档次修好或换新就行。",
        "之前运行软件老报错，今天开机直接卡死黑屏，麻烦老板看看，坏了就按原档次平级更换。",
        "开机黑屏进不去，键盘鼠标都不通电，感觉是核心件出问题了，修好或按原价位同级换新就行。",
        "老机器突然点不亮了，通电有声音但屏幕一直是黑的，帮我修好或按原档次平级换掉坏件。",
    )

    internal val lowDurabilityDrivePhrasings = listOf(
        "开机半天进不去桌面，一直提示找不到启动设备，感觉存储出问题了，修好或按原档次平级换新并装好系统就行。",
        "昨天拷贝文件特别慢，今天开机直接认不到硬盘，进不了系统了，麻烦修好或按同规格平级换新。",
        "电脑通电有画面，但卡在启动界面说找不到盘，麻烦帮我修好，若需换盘按原档次平级换就行。",
        "老硬盘用了好几年，今天开机直接识别不到了，帮我修好或按原档次平级换块盘并装好系统。",
        "开机报错说没有可启动的存储，里面本来有系统的，突然就读不出来了，麻烦按原规格修好或平级替换。",
        "系统彻底进不去，自检完就提示缺启动盘，估计盘挂了，帮我修好或按同档次换新并重装系统。",
        "电脑亮屏了但一直停在报错画面，说检测不到系统盘，修好或按原价位平级换一块就行，不用买更贵的。",
        "之前读取文件老卡顿，今天直接彻底读不到盘了，帮我修一下，要换盘按原档次平级换即可。",
        "开机找不到系统，感觉是存资料的那块盘寿终正寝了，麻烦修好或按同档规格换新并装好系统。",
        "能亮屏但进不了桌面，提示没有可用启动盘，老板帮我修好或按原档次平级换盘就行。",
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

    private fun budgetHint(budgetCap: Int, prefix: String = "配件预算最多"): String =
        if (budgetCap > 0) "，${prefix} ${yuan(budgetCap)}，别超预算" else ""

    internal fun upgradeRamPhrasings(gb: Int, budgetCap: Int = 0): List<String> {
        val cap = budgetHint(budgetCap)
        return listOf(
            "平时开十几个网页加办公软件就卡顿，帮我把内存扩到 ${gb}GB 就行${cap}。",
            "剪辑视频素材一多就提示内存不足，想按常规价位把内存升级到 ${gb}GB${cap}。",
            "打大型网游后台挂个语音和浏览器就爆内存，帮我加到 ${gb}GB 够用就行${cap}。",
            "最近多开软件总觉得内存捉襟见肘，帮我把总内存加到 ${gb}GB 就够流畅了${cap}。",
            "现在内存太小动不动就卡死，麻烦帮我扩充到 ${gb}GB，选实惠常规条子就行${cap}。",
            "做设计开大图特别吃内存，希望整机内存升级到 ${gb}GB，不用买太贵的顶配${cap}。",
            "电脑多开几个程序就转圈圈，帮我把内存升到 ${gb}GB 吧，按平价规格配就行${cap}。",
            "想让机器多任务更顺滑些，帮我把内存加到 ${gb}GB，挑性价比高的就行${cap}。",
            "最近要跑虚拟机，原有内存不太够，请帮我补齐到 ${gb}GB，控制下花销${cap}。",
            "平时办公和玩游戏内存总飙红，帮我升级到 ${gb}GB 刚好够用就行${cap}。",
        )
    }

    internal fun upgradeStoragePhrasings(gb: Int, budgetCap: Int = 0): List<String> {
        val tb = gb / 1000
        val cap = budgetHint(budgetCap)
        return listOf(
            "硬盘空间全红了，新游戏更新包都下不了，帮我扩到 ${tb}TB 就行${cap}。",
            "平时拍的照片和视频太多，存不下啦，总硬盘容量想扩到 ${tb}TB，挑实惠点的盘${cap}。",
            "电脑天天弹窗提示磁盘空间不足，麻烦帮我把存储升到 ${tb}TB 够用就行${cap}。",
            "装了三个大型游戏盘就满了，帮我把总硬盘容量扩充到 ${tb}TB，不用上旗舰高价盘${cap}。",
            "工作素材越攒越多，想把硬盘总容量加到 ${tb}TB，按常规价位补盘就行${cap}。",
            "原来的硬盘太小根本不够存东西，帮我扩容到 ${tb}TB，性价比高点就行${cap}。",
            "懒得老是删文件腾空间了，请帮我把整机硬盘升到 ${tb}TB 刚好够用${cap}。",
            "最近要存不少资料，帮我加点硬盘空间，总容量凑够 ${tb}TB 就安心了${cap}。",
            "下载电影和游戏总提示空间不够，希望总容量达到 ${tb}TB，别买太贵的型号${cap}。",
            "硬盘快塞爆了，老板帮忙扩容一下，凑够 ${tb}TB 实惠够用就行${cap}。",
        )
    }

    internal fun upgradeGpuPhrasings(label: String, budgetCap: Int = 0): List<String> {
        val cap = if (budgetCap > 0) "（预算按 ${yuan(budgetCap)} 封顶）" else ""
        return listOf(
            "最近想玩新出的 3A 大作，旧显卡带不动，预算刚好够换一块 ${label} 级别的显卡，按这档换就行，不用买更贵的${cap}。",
            "高画质游戏帧率太低了，手头预算只够升到 ${label} 档次的独显，麻烦按这个档位配一块，别超预算${cap}。",
            "原来那块显卡玩游戏糊得不行，帮我换一张 ${label} 级别的显卡吧，预算就按这个档次算，超了不报销${cap}。",
            "朋友拉我开黑，我这显卡进图慢还掉帧，请帮我升到 ${label} 这档就行，手头紧别买更贵的${cap}。",
            "准备换高刷显示器，显卡得跟上，帮我配一块 ${label} 档次的显卡，按这档预算来就好${cap}。",
            "做 3D 渲染和玩游戏都嫌旧显卡太弱，想升级到 ${label} 级别，预算就够这一档，别上更高价的${cap}。",
            "攒了点钱想把显卡换强一点，预算刚好够 ${label} 这个档次，按这档帮我换上就行${cap}。",
            "旧显卡已经跟不上新游戏节奏了，帮我换一张 ${label} 档次的显卡就行，预算有限不用买更贵的${cap}。",
            "画质开高就卡成狗，求老板帮我升级一块 ${label} 级别的显卡，预算按这一档封顶，别买超了${cap}。",
            "想畅玩主流大作，预算算好了刚好换到 ${label} 档次，麻烦按这个级别装，不用额外加钱上高配${cap}。",
        )
    }

    internal fun upgradeCpuPhrasings(label: String, budgetCap: Int = 0): List<String> {
        val cap = if (budgetCap > 0) "（预算按 ${yuan(budgetCap)} 封顶）" else ""
        return listOf(
            "平时剪视频和多开软件处理太慢，预算刚好够把处理器升到 ${label} 档次，按这档换就行，不用买更贵的${cap}。",
            "感觉现在这颗处理器拖后腿了，帮我换一颗 ${label} 级别的处理器，预算有限按这一档封顶${cap}。",
            "编译代码和导出视频等得花儿都谢了，麻烦升级到 ${label} 档次的处理器，手头预算就够这一档${cap}。",
            "网游团战人一多帧率就暴跌，朋友说换颗 ${label} 档次的处理器就够了，别买超预算的${cap}。",
            "想让整机运算速度提个档次，处理器请帮我换到 ${label} 级别，预算按这一档算就行${cap}。",
            "原来这颗处理器多任务太吃力，帮我升级到 ${label} 档次吧，不用挑更贵的型号${cap}。",
            "干重活时处理器老是跑满卡顿，老板帮忙换颗 ${label} 级别的处理器，按这档预算来，别超支${cap}。",
            "处理器用着明显力不从心了，想升级成 ${label} 档次的型号，预算刚好够这档，别买更贵的${cap}。",
            "想解决下算力瓶颈，请帮我把处理器换到 ${label} 级别就行，预算按这一档封顶${cap}。",
            "这台电脑处理器太老了，帮我升级到 ${label} 档次即可，不用上更高价的型号${cap}。",
        )
    }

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

    internal val lowDurabilityCpuPhrasings = listOf(
        "开机主板故障灯常亮，屏幕一片黑，找懂行的朋友看了一眼说多半是处理器挂了，修好或按原档次平级换新就行。",
        "前两天超频折腾过头，啪一下黑屏后再也点不亮了，怀疑是芯片烧坏了，麻烦修好或按同档次换新。",
        "按下开关风扇狂转但完全不过自检，拆下来闻着 CPU 附近还有点焦糊味，修好或按原规格平级换一颗就行。",
        "这颗老处理器用了好几年，最近频繁蓝屏死机，今天彻底罢工点不亮了，按原档次修好或平级换新即可。",
        "主机通电没画面，内存显卡都换别的机器试过是好的，八成是处理器出问题了，麻烦按同规格修或换。",
        "剪片子渲染到一半突然死机，之后怎么按开关都黑屏进不去自检，查出坏件按原档次修好或换新就行。",
        "老机子跑满载时突然黑屏，现在通电风扇转两下就停，麻烦查查处理器，坏了就按原档次平级换。",
        "朋友帮我排查说主板和内存都没事，大概率是处理器老化损坏了，帮我修好或按原价位平级换一颗。",
        "开机键盘灯都不亮，屏幕一直无信号，感觉核心运算芯片彻底歇菜了，按原规格修好或平级换新就行。",
        "昨天还好好的，今天开机自检直接卡死，怀疑处理器寿终正寝了，修好或按同档次换新就行，不用升级。",
    )

    internal val lowDurabilityPsuPhrasings = listOf(
        "按下开机键主机一点动静都没有，连风扇都不转，怀疑是供电电源彻底坏了，修好或按原功率档次平级换新就行。",
        "昨天打雷跳闸之后，主机啪的一声响再也通不上电了，麻烦帮我修好或按原规格平级换个电源。",
        "电源线换了好几根、插座也是好的，但主机彻底没电，估计里面电源烧了，按原档次平级换新就行，不用买更贵的。",
        "最近开机偶尔要按好几次才通电，今天彻底按不亮了，多半是电源老化了，麻烦按原档次修好或换新。",
        "玩游戏玩到一半突然啪一下全机断电，闻着机箱下面有股焦味，电源肯定挂了，按同档次平级换一个就行。",
        "主机插上电毫无反应，指示灯都不亮，老板帮我检查下是不是电源报废了，修好或按原规格换新即可。",
        "老电源嗡嗡响了好几个月，今天终于彻底罢工，电脑一点电都通不进去，按原档次平级换个新电源吧。",
        "早上开机听到机箱底下轻微爆了一声，之后就再也没反应了，帮我修一下供电，要换就按原档次换。",
        "通电瞬间风扇抽搐一下就彻底没气了，朋友说是电源坏了让我找你按原档次修或换。",
        "这台主机完全开不了机，电源开关拨来拨去也没动静，麻烦检修下电源，按同规格修好或换新就行。",
    )

    internal val lowDurabilityCoolerPhrasings = listOf(
        "开机没几秒就嗡嗡怪响然后直接过热断电，看了一眼散热器风扇好像彻底卡死坏了，修好或按原档次平级换新就行。",
        "机箱里散热器发出咯吱咯吱的异响，刚进桌面温度就飙红关机，散热器多半废了，按原规格修好或平级换一个吧。",
        "这台电脑的散热器彻底停转了，开机撑不过十秒就保护性黑屏，帮我修修或按原档次平级换一个。",
        "昨天散热器好像彻底罢工了，开机温度一路狂飙直接断电，麻烦老板按原规格修好或平级换新。",
        "散热风扇轴断了歪在一边，现在一开机就过热熄火，帮我修好或按原档次换个散热器就行。",
        "前阵子觉得风扇越来越吵，今天干脆彻底不转了，开机几秒就热关机，麻烦按原档次修好或平级换新。",
        "一通电散热器就发出拖拉机一样的怪声，马上温度报警自动关机了，按同档次修好或换一个就行。",
        "拆开侧板摸了一下散热器底座烫得吓人，风扇一动不动，肯定是散热器坏了，按原规格平级换新即可。",
        "电脑一开机就因为过热强制断电，硅脂之前刚涂过，多半是散热器本身坏了，按原档次修好或换新就行。",
        "老散热器彻底罢工了，开机撑不到进系统就黑屏，麻烦帮我修好或按原档次平级换新，不用买太贵的。",
    )

    internal val lowDurabilityBoardPhrasings = listOf(
        "主机通电后接口全失灵，屏幕也点不亮，懂行的朋友说主板彻底老化坏掉了，修好或按原档次平级换新就行。",
        "前两天不小心洒了半杯可乐进机箱，擦干后彻底开不了机，多半是主板烧了，按原规格修好或平级换一块吧。",
        "电脑反复重启黑屏，内存显卡插别家机子都正常，看来是我这块主板寿终正寝了，按原档次平级换新就行。",
        "开机主板指示灯乱闪然后直接熄火，完全进不去自检，麻烦帮我查查主板，坏了就按同规格换新。",
        "USB 和网卡前阵子就时好时坏，今天直接彻底点不亮，估计主板彻底挂了，修好或按原档次平级换板就行。",
        "老主板电容好像鼓包了，现在按开关毫无反应，老板帮我修一下或者按原档次换块同级板子。",
        "雷雨天没拔网线，早上起来主机直接变砖，朋友帮测说大概率是主板击穿了，麻烦按原档次修或换。",
        "通电后风扇转一会儿就停，什么硬件都识别不到，感觉是主板彻底趴窝了，按原规格修好或平级换新就行。",
        "自己拆机时螺丝刀手滑划到板子，现在彻底点不亮了，麻烦修好或者按原档次平级换一块主板。",
        "这台机器核心配件应该都还行，就是主板彻底失灵开不了机，麻烦按原档次修好或平级换新。",
    )

    internal fun flexibleReplacePhrasings(partLabel: String): List<String> = listOf(
        "我这台电脑的${partLabel}彻底坏了，帮我换个同档或者稍好一两档的就行，不能比原来差，但也别太贵啊！",
        "里面的${partLabel}老化挂了，帮我换个不低于原规格、同级或小升一两档的${partLabel}顶上就行，千万别上顶配。",
        "老板我预算有限，坏掉的${partLabel}至少别比原来差，换个同档或者稍贵一点的就行，别给我上太贵的旗舰货。",
        "这台机器的${partLabel}报废了，换个同级或稍微好一点（高一两档）的稳稳用就行，千万别降级也别整太贵的。",
        "${partLabel}出毛病点不亮了，老板看着换个同级或者高一两档的高性价比型号就行，别降级、也别太贵。",
        "旧${partLabel}坏得修不好了，我不挑牌子，换个同档或者稍好一点的${partLabel}就行，别比原来弱，也别太贵。",
        "家里主力机，${partLabel}挂了，帮我换个同级或小幅升级一点的${partLabel}吧，不能降级，也别买太贵的顶级货。",
        "老板救急！${partLabel}彻底歇菜了，换一个不低于原档次、同级或稍好一两档的就行，别给我上天价货。",
        "我也不懂什么性能天梯图，坏了的${partLabel}只要不比原来差、同级或稍好一点我就认，但预算有限别买太贵的。",
        "原来的${partLabel}老化寿终正寝了，手头不算宽裕，帮我换个同档或高一两档的${partLabel}，别降级也别太贵就行。",
        "这机子平时还得流畅干活，${partLabel}坏了，换个同级或稍好一两档的稳妥用就行，千万别买太贵的顶配。",
        "${partLabel}罢工了，我对品牌没执念，店里有同级或稍好一点的现成${partLabel}直接换上就行，别降级、别太贵。",
    )

    internal fun unlimitedUpgradePhrasings(partLabel: String): List<String> = listOf(
        "老板我不差钱！这台电脑的${partLabel}用久了老化掉性能，换个全新的同级或者直接往顶配升都行，预算不封顶，越强越好！",
        "刚拿了年终奖，预算随便花！旧${partLabel}老化跟不上节奏了，换全新的同档或者直接往高配拉满我都接受，越猛越好！",
        "这台机器的${partLabel}老化性能下降明显，换个全新同级或者帮我一路往高配升级都行，预算无上限，越强越好！",
        "钱不是问题，我就图个痛快！旧${partLabel}用久了状态大不如前，换新同级或者直接上顶配我都照单全收，预算不封顶！",
        "刚谈成一笔大单心情好，电脑的${partLabel}老化卡顿了，换全新同级或随便往高配升级都行，预算无上限，别替我省钱！",
        "平时剪 8K 视频加玩顶级大作，旧${partLabel}老化拖后腿了，至少换全新同级，最好直接往顶级拉满，预算不封顶！",
        "老板放开手脚配！我这${partLabel}老化得厉害，换新同档或者往上挑最强型号都行，不用考虑价格，预算随便花！",
        "家里拆迁款刚到账，旧${partLabel}用久了性能衰减，换全新同级或直接往高配升都行，预算无上限，性能越高我越满意！",
        "我对价格不敏感，只在乎体验！${partLabel}老化跟不上游戏节奏了，换新同级或直接换顶级强力型号都行，预算不封顶！",
        "老板别客气，这台主机的${partLabel}老化掉速了，换个全新同级或者直接往高配升级都行，预算无上限，贵点完全无所谓！",
        "旧${partLabel}用久了明显衰减，想趁机换掉，全新同级能接受，直接往顶配高配换更欢迎，不差钱、预算不封顶！",
        "老${partLabel}老化用着不够爽，换个全新同档或者往更高性能升级都行，预算随便你发挥，不封顶，越强越好！",
    )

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

    internal fun missingPartBudgetSuffix(refLabel: String, cap: Int, mode: String): String = when (mode) {
        "unlimited" -> "我不差钱，型号随便你挑高配补上，预算不封顶！"
        "any_capped" -> "型号我不挑，能正常开机用就行，但这件预算最多 ${yuan(cap)}，别超预算。"
        else -> "原来装的是 $refLabel，麻烦照这个档次上下帮我补装，预算最多 ${yuan(cap)}。"
    }

    internal fun downgradeBoundedPhrasings(partLabel: String, isBroken: Boolean = false): List<String> = if (isBroken) {
        listOf(
            "高配${partLabel}坏了实在修不起同款，手头周转不开，帮我往下稍微降一两档换个实惠点的，但也别太差啊，平时还得用。",
            "最近炒股亏麻了，原来的高配${partLabel}又坏了，想稍微降一两档省点钱，不过别太便宜，性能够用别太拉胯就行。",
            "房东突然涨房租还要押一付三，高配${partLabel}坏了扛不住原价，老板帮我往下换个低一两档的，别太差就行。",
            "刚交完驾校和演唱会门票彻底吃土了，高配${partLabel}又坏了，帮我换个低一两档的便宜点的，但别太便宜太弱了。",
            "欠了朋友一笔钱月底得还，趁这次修坏掉的${partLabel}稍微降一两档，别太差，日常流畅不卡就行。",
            "家里猫主子做绝育加体检花了好几千，坏掉的${partLabel}想换个低一两档实惠点的省省钱，不过别太差，稳妥点就行。",
            "前阵子冲动消费刷爆了卡，坏掉的高配${partLabel}换个低一两档的顶上吧，但别太便宜，不能太掉档次。",
            "结婚凑彩礼到处抠预算，这台机器坏了的${partLabel}帮我稍微降一两档吧，别太差，能流畅干活就行。",
            "车蹭了别人保险杠赔了一笔，手头紧得很，坏掉的${partLabel}帮我换个稍低一两档的型号，别太便宜太老就行。",
            "毕业找工作还没发工资，高配${partLabel}坏了修不起原档，换个低一两档实惠点的就行，千万别太差。",
        )
    } else {
        listOf(
            "女朋友过生日看上一个限量包包，我手头周转不开，想把高配${partLabel}往下稍降一两档回点血，但别太差啊，平时还得用。",
            "最近炒股亏麻了，想把原来的高配${partLabel}降一两档省点钱，不过别太便宜，性能够用别太拉胯就行。",
            "房东突然涨房租还要押一付三，高配${partLabel}实在扛不住了，老板帮我往下换个低一两档的，别太差就行。",
            "刚交完驾校和演唱会门票彻底吃土了，高配${partLabel}用着也浪费，帮我换个低一两档便宜点的，但别太便宜太弱了。",
            "欠了朋友一笔钱月底得还，趁这次整理电脑把${partLabel}稍微降一两档，别太差，日常流畅不卡就行。",
            "家里猫主子做绝育加体检花了好几千，${partLabel}想换个低一两档实惠点的省省钱，不过别太差，稳妥点就行。",
            "前阵子冲动消费刷爆了卡，高配${partLabel}换个低一两档的顶上吧，但别太便宜，不能太掉档次。",
            "结婚凑彩礼到处抠预算，这台机器的${partLabel}帮我稍微降一两档吧，别太差，能流畅干活就行。",
            "车蹭了别人保险杠赔了一笔，手头紧得很，${partLabel}帮我换个稍低一两档的型号，别太便宜太老就行。",
            "毕业找工作还没发工资，高配${partLabel}用不着那么猛，换个低一两档实惠点的就行，千万别太差。",
        )
    }

    internal fun downgradeAnyPhrasings(partLabel: String, isBroken: Boolean = false): List<String> = if (isBroken) {
        listOf(
            "老板救急！打牌欠了一屁股债，机箱里高配${partLabel}又坏了，随便帮我降级换个便宜能用的就行，多低我都接受！",
            "炒币爆仓了实在没钱，高配${partLabel}坏了换不起原款，老板随便帮我降级换个能用的就行，越省钱越好！",
            "为了给对象凑纪念日礼物把积蓄花光了，${partLabel}又坏了，帮我降级随便换个便宜能亮机的就行！",
            "急着交下季度房租，坏掉的高配${partLabel}原款太奢侈了，老板降级随便换，哪怕入门级我也完全接受！",
            "家里急用钱周转，把这台机子里坏掉的${partLabel}降级换成便宜型号吧，随便换，能正常开机就行！",
            "高配${partLabel}坏了我也早就不当游戏主播了，直接降级随便换个便宜能用的就行，多低配都行！",
            "创业失败回来躺平了，坏掉的高配${partLabel}不修原档了，帮我降级随便换一个，档次多低都没关系。",
            "刚还完花呗白条口袋比脸还干净，坏掉的${partLabel}直接降级随便换个便宜能用的，能开网页就行！",
            "手头实在吃紧，坏了的高配${partLabel}换不起同档，老板帮我降级随便换个低配型号，越便宜越好。",
            "准备考研戒游戏了，高配${partLabel}正好坏了，麻烦降级随便换，入门级我都乐意！",
        )
    } else {
        listOf(
            "老板救急！打牌欠了一屁股债急着变现，我机箱里这块高配${partLabel}随便帮我降级换个便宜的就行，多低我都接受！",
            "炒币爆仓了实在没钱，高配${partLabel}留不住了，老板随便帮我降级换个能用的就行，越省钱越好！",
            "为了给对象凑纪念日礼物把积蓄花光了，${partLabel}帮我降级吧，随便换个便宜能亮机的就行！",
            "急着交下季度房租，高配${partLabel}对我来说太奢侈了，老板降级随便换，哪怕入门级我也完全接受！",
            "家里急用钱周转，把这台机子里的${partLabel}降级换成便宜型号吧，随便换，能正常开机就行！",
            "本来买高配${partLabel}想当游戏主播，结果播了一周只有两个观众……算了，降级随便换个便宜的就行！",
            "创业失败回来躺平了，高配${partLabel}完全不想再留了，帮我降级随便换一个，档次多低都没关系。",
            "刚还完花呗白条口袋比脸还干净，${partLabel}直接降级随便换个便宜能用的，能开网页就行！",
            "老婆查私房钱查得紧，高配${partLabel}留不住了，老板帮我降级随便换个低配型号，越便宜越好。",
            "准备考研戒游戏了，高配${partLabel}留在机箱里纯属诱惑我，麻烦降级随便换，入门级我都乐意！",
        )
    }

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

    internal fun justBootBuildPhrasings(budgetCap: Int = 0): List<String> {
        val cap = if (budgetCap > 0) "，总预算最多 ${yuan(budgetCap)}" else ""
        return listOf(
            "给公家单位配一台交差用的办公主机，领导只看能不能通电开机进桌面，跑分、供电、散热压不压得住全无所谓，越省钱越好${cap}！",
            "单位财务批的采购单抠门得很，只需要从零凑一台能亮机进桌面的电脑放前台撑场面，不用管供电散热够不够，能运行就行${cap}。",
            "趁爸妈出差我把家里老电脑偷偷卖了买装备，眼看明天他们就回家了！老板赶紧随便凑一台能开机进桌面的顶包，别被发现就行${cap}！",
            "展厅明天开业急需一台能点亮进桌面的展示机摆台面，压根不跑任何软件，低端电源小散热随便往上装，能开机运行就结账${cap}！",
            "公司报废清点要求每张工位都得有台能开机的电脑应付检查，性能跑分散热供电统统不管，帮我从零凑一台最省钱能进桌面的${cap}！",
            "物业值班室需要一台能亮屏进桌面的主机摆着应付验收，啥低端配件都能用，不用操心供电散热够不够，开机不关机就行${cap}。",
            "把室友放假留宿舍的备用机偷偷卖了还债，明天他提前返校！求老板火速帮我凑一台能开机进桌面的顶上，别的我全不管${cap}！",
            "街道办活动中心要摆一台电脑走流程验收，只要按下开关能正常进桌面就合格，跑分和功耗散热压根没人看，越便宜越好${cap}。",
            "网吧转让清点台数差一台，老板随便用便宜配件帮我装一台能通电进桌面的凑数，供电散热够不够无所谓，能亮机就行${cap}！",
            "剧组拍戏需要一台真能开机进桌面的道具电脑，预算低得可怜，啥便宜电源散热随便怼，能正常点亮运行就行${cap}！",
        )
    }

    internal val justBootBuildPhrasings: List<String> = justBootBuildPhrasings(0)

    internal fun justBootRepairPhrasings(partLabel: String, budgetCap: Int = 0, isMissing: Boolean? = null): List<String> {
        val cap = if (budgetCap > 0) "（预算最多 ${yuan(budgetCap)}）" else ""
        val missingList = listOf(
            "趁爸妈出门旅游，我把他们电脑里的${partLabel}偷偷卖了抽卡，明天他们就回来了！求老板随便装个能开机的顶上别被发现，供电散热够不够我都无所谓${cap}！",
            "给单位修这台公家老电脑，里面的${partLabel}没了，上面只要求能开机运行交差，跑分受不受影响、供电散热压不压得住全不管，越便宜越好${cap}！",
            "我把老爸书房电脑的${partLabel}拆去卖了换球鞋，老爸平时只用来看新闻根本不懂配置，老板随便装个便宜能开机的${partLabel}糊弄过去就行${cap}！",
            "单位仓库翻出来的公用机缺了${partLabel}，月底要迎接检查，只要能通电开机进桌面就行，什么低端件都能装，供电散热够不够压根没人测${cap}！",
            "趁姐姐出差把她电脑的${partLabel}拿去变现了，她只会看剧完全看不懂硬件，麻烦老板随便配个能开机运行的${partLabel}，别管跑分散热${cap}！",
            "把家里备用机的${partLabel}偷偷拿去换钱了，怕家里人发现赶紧补个最便宜能亮机的，能正常开机进桌面就算大功告成${cap}！",
        )
        val brokenList = listOf(
            "完蛋了！室友回老家，我把人家电脑里的${partLabel}搞坏了，他后天返校，赶紧随便给我换个便宜能亮机的${partLabel}应付过去，能开机进桌面就行${cap}！",
            "帮公司行政处理这台坏了${partLabel}的电脑，反正是公家的机器，随便找个便宜能用的${partLabel}装上让它能开机进桌面就行，不用管性能散热${cap}！",
            "不小心把合租室友的${partLabel}弄废了，赔不起原装高配，求老板随便塞个便宜能亮机的${partLabel}，只要能开机进桌面不被当场抓包就行${cap}！",
            "帮亲戚公司修前台电脑，${partLabel}彻底寄了，老板抠门只要求能点亮进桌面，不管供电散热和跑分，有便宜能用的直接装上就行${cap}！",
        )
        return when (isMissing) {
            true -> missingList
            false -> brokenList
            null -> missingList + brokenList
        }
    }

    internal enum class BlindPersona(val titlePrefix: String, val scripts: List<String>) {
        ParanoidDemon(
            "盲检排障 · 神秘铁盒",
            listOf(
                "这种满是电线的铁盒子有时就像活过来一样，闪烁着神奇的光芒，有时还发出嗡嗡的声音，我认为它们是魔鬼，我用扫把打它，用脏水泼它，它终于安静了，但是老板居然对我发火并给我你的联系方式，听说你是治愈魔鬼的医生，你来处理烂摊子吧。",
                "这个发光的方盒子每天半夜都在对我低语，里面的小风车转得像在念咒语！我往里面撒了点盐又拿拖鞋拍了三下，它总算闭嘴不动了。房东说不修好就扣我押金，听说你专治这种电子妖怪，交给你了！",
                "别信这台机器！它昨天突然自己亮起彩灯，还发出一阵热浪想把我烤熟，我果断拔了它几根肠子又摇晃了几下才镇住它。现在彻底装死了，既然你是机械驱魔师，赶紧让它恢复听话吧！",
                "我怀疑这台铁疙瘩里住着一只暴躁的小精灵，天天嗡嗡骂我，我拿鸡毛掸子捅了半天它彻底不动弹了。家里人非说我搞坏了贵重物品，你懂它们的语言，快帮我把它治好！",
            ),
        ),
        ElderlyNovice(
            "盲检排障 · 电子盲求助",
            listOf(
                "小伙子啊，我年纪大了实在不懂这些洋玩意儿，这是孙子放假留下的铁疙瘩，昨天按那个圆按钮还亮灯，今儿怎么戳都没反应，我也说不清哪儿坏了，你费心帮大爷里外全瞧瞧修好吧。",
                "老板你好，我是彻底的电子盲，连啥叫显卡内存都分不清。这台电脑平时用来看戏曲和跟闺女视频的，最近突然彻底罢工了，我也讲不明白症状，全拜托你帮我查清楚修妥当。",
                "姑娘说电脑坏了让我抱来修，问我哪儿出了毛病我哪知道呀！反正一会儿黑屏一会儿响得吓人，有时候还自动熄火。你是行家，帮忙从头到尾检查一遍弄好就行，该多少钱我照付。",
                "我一辈子没碰过几次电脑，退休了想学着炒股，结果这机子折腾半天就是进不去画面。你别问我啥型号啥报错，我一个字也看不懂，麻烦老板自己检测把所有毛病都治好。",
            ),
        ),
        BusyExecutive(
            "盲检排障 · 甩手掌柜",
            listOf(
                "我十分钟后要登机去上海谈个千万级项目，没空跟你解释这台电脑出了什么毛病。机器放你这了，哪里坏了缺了你自己查、自己修，修到能稳稳开机干活直接发结算单就行，别给我打电话。",
                "正在开跨国视频会，助理把这台罢工的主机顺路送你店里了。别问我之前发生过什么，我哪记得清！你全权负责排查修复，确保所有隐患清零，修好直接通知我付款。",
                "我每天日程排到半夜，实在没精力研究电脑为啥开不了机。总之现在完全没法办公，你把能查的都查一遍，该换的换、该装的装，弄利索了我让人来取。",
                "时间就是金钱，我没工夫听一堆硬件术语。这台机器交给你了，不管是硬件坏了、线松了还是系统崩了，你一次性彻底搞定，完事直接结账。",
            ),
        ),
        ArrogantClient(
            "盲检排障 · 苛刻甲方",
            listOf(
                "修电脑是你的专业不是我的，哪里出问题你应该自己判断！我要是知道哪儿坏了还花钱找你干嘛？机箱放这了，别废话，赶紧把所有毛病查出来修好，修不好我可不客气。",
                "别问我电脑怎么坏的，花钱请专业人士不就是为了省心吗？反正现在开不了机也用不了，你们开维修店的连全面排查都要问客户？自己拆开看，所有问题必须一次修完美。",
                "我只看结果，不听过程。这台电脑以前好好的，现在彻底瘫痪，至于里面是坏了一样还是坏了三样，那是你的工作。自己检测自己修，验收不过我绝不买单。",
                "笑话，去医院看病还得病人自己写诊断书吗？机器已经搬到你工作台了，故障清单你自己查清楚，少跟我讨价还价，修到彻底恢复正常再叫我。",
            ),
        ),
        BlameShifter(
            "盲检排障 · 疑难杂症",
            listOf(
                "老板我发誓我啥也没干啊！就昨晚照着短视频教程给机箱来了个“深度清灰加性能解放”，拆了几个看着多余的零件，怎么装回去就彻底动不了了？你帮我全盘查查救救它吧！",
                "这台电脑我借给室友用了两天，拿回来就成这副鬼样子了，室友一口咬定他只用来写 PPT。现在里面到底少了啥坏了啥我一头雾水，老板帮我彻彻底底体检修好吧。",
                "公司淘汰下来的老工作站，之前被好几个实习生轮流拆着玩过，现在开机、供电、散热、系统全是一笔糊涂账。实在搞不清有多少暗病，请你里里外外全排查干净。",
                "昨天搬家找了个不靠谱的搬家队，主机箱从楼梯滚下去两格，外面看着还行，里面估计摔得五劳七伤了。我也说不清坏了几个地方，拜托老板全面排查全部修好。",
            ),
        ),
    }

    internal val hardVagueDiagnosisPhrasings: List<String> =
        BlindPersona.entries.flatMap { it.scripts }

    internal fun customBuildBenchmarkPhrasings(targetText: String, budgetCap: Int = 0): List<String> {
        val cap = if (budgetCap > 0) "，配件总预算控制在 ${yuan(budgetCap)} 以内" else ""
        return listOf(
            "我想从零配一台新主机，品牌不限，只要实测${targetText}，供电散热稳妥就行${cap}。",
            "打算重新装一台主力电脑，老板按你经验搭配，验收标准就看${targetText}${cap}。",
            "帮我从头组装一台高性价比整机，硬指标是跑分达到${targetText}${cap}。",
            "新工作室缺一台干活的机器，请从零配齐装好，要求跑分满足${targetText}${cap}。",
            "我不太懂具体型号，直接从零帮我攒一台能跑出${targetText}的整机吧${cap}。",
            "准备换新电脑玩大作兼剪辑，从零装一台，测试时能达到${targetText}就立刻结账${cap}。",
            "想定制一台稳定不降频的新机，配件你自由发挥，只要实测${targetText}${cap}。",
            "需要一台全新组装机，不做冤大头但性能要扎实，验机标准是${targetText}${cap}。",
            "老板帮我从零配一台主机吧，装好系统测完能跑出${targetText}就收货${cap}。",
            "朋友介绍来的，想从头装一台强力电脑，最终跑分达成${targetText}即可${cap}。",
        )
    }

    internal fun upgradeBenchmarkPhrasings(targetText: String, budgetCap: Int = 0): List<String> {
        val cap = if (budgetCap > 0) "，升级配件预算最多 ${yuan(budgetCap)}" else ""
        return listOf(
            "这台旧电脑我不想整台扔掉，帮我针对性升级排查一下，让它实测达到${targetText}${cap}。",
            "原有主机性能不够用了，老板帮我升级改造，验收时能跑出${targetText}就行${cap}。",
            "想给手头这台机器续命提速，配件怎么换你定，最终跑分满足${targetText}就行${cap}。",
            "这台老机器现在跑分太低，麻烦帮我把瓶颈补齐并升级，目标达到${targetText}${cap}。",
            "想把这台旧机改造升级，不限更换哪些零件，确保实测稳定达到${targetText}${cap}。",
            "工作需求涨了，想在现有主机基础上升级，跑分测试达到${targetText}就完美${cap}。",
            "帮我看看这台电脑怎么升级最合适，把隐患修好并且跑分冲到${targetText}${cap}。",
            "不想重新买整套，就在我这台机器上升级部件，验收要求是${targetText}${cap}。",
            "这台主机底子还在，麻烦帮我升级并调校好，实测跑分达到${targetText}${cap}。",
            "旧机卡顿跟不上新软件了，请你帮我改造升级到实测${targetText}的水平${cap}。",
        )
    }

    private fun caseStyleLabel(style: CaseStyle): String = when (style) {
        CaseStyle.White -> "纯白"
        CaseStyle.North -> "胡桃木炭黑"
        CaseStyle.Blue -> "海蓝网孔"
        CaseStyle.Gold -> "黑金"
        CaseStyle.Gray -> "深灰简约"
    }

    private fun gpuShortLabel(product: Product): String =
        product.shopDescription.substringAfter('-').substringBeforeLast('-')

    private fun cpuShortLabel(product: Product): String =
        product.model.removePrefix("Intel Core ").removePrefix("AMD ")

    private fun blindMissingCapFor(refProd: Product): Int {
        val tiers = catalogTiersFor(refProd.category)
        return tiers.getOrElse((productTierIndex(refProd) + 3).coerceAtMost(tiers.lastIndex)) { refProd }.price
    }

    private fun brokenPhrasingFor(slot: ComputerPart, rng: Random): String = when (slot) {
        in ComputerPart.graphicsSlots -> lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
        in ComputerPart.memorySlots -> lowDurabilityRamPhrasings[rng.nextInt(lowDurabilityRamPhrasings.size)]
        in ComputerPart.diskSlots, ComputerPart.HardDrive -> lowDurabilityDrivePhrasings[rng.nextInt(lowDurabilityDrivePhrasings.size)]
        ComputerPart.Processor -> lowDurabilityCpuPhrasings[rng.nextInt(lowDurabilityCpuPhrasings.size)]
        ComputerPart.PowerSupply -> lowDurabilityPsuPhrasings[rng.nextInt(lowDurabilityPsuPhrasings.size)]
        ComputerPart.Cooler -> lowDurabilityCoolerPhrasings[rng.nextInt(lowDurabilityCoolerPhrasings.size)]
        ComputerPart.Motherboard -> lowDurabilityBoardPhrasings[rng.nextInt(lowDurabilityBoardPhrasings.size)]
        else -> lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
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
        var budgetCap = 0
        val title: String

        val roll = rng.nextInt(100)
        val chosen = when {
            roll < 20 -> "broken_part"
            roll < 36 -> "flexible_replace"
            roll < 54 -> "single_upgrade"
            roll < 62 -> "downgrade_bounded"
            roll < 68 -> "missing_single"
            roll < 78 -> {
                val basics = buildList {
                    add("loose")
                    add("paste")
                    if (session.hasSystemUsb) add("reinstall")
                    if (session.hasPowerMeter) add("power")
                    if (session.hasThermalMeter) add("cooling")
                }
                basics[rng.nextInt(basics.size)]
            }
            roll < 85 -> "downgrade_any"
            roll < 92 -> "just_boot"
            else -> "unlimited_upgrade"
        }

        when (chosen) {
            "flexible_replace" -> {
                val slotPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.MemoryLeft)
                    add(ComputerPart.Processor)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = slotPool[rng.nextInt(slotPool.size)]
                val origProduct = builder.productAt(slot) ?: Product.Rtx4060
                builder.breakExistingPart(slot)
                val origTier = productTierIndex(origProduct)
                reqs += OrderRequirement.FlexibleReplace(slot, origTier, maxTierOffset = 3)
                clauses += flexibleReplacePhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                title = "平价换件 · ${slot.label}"
            }
            "unlimited_upgrade" -> {
                val slotPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.Processor)
                    add(ComputerPart.MemoryLeft)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = slotPool[rng.nextInt(slotPool.size)]
                val cat = shopCategoryForSlot(slot) ?: ShopCategory.Graphics
                val tiers = catalogTiersFor(cat)
                val origIdx = rng.nextInt(0, (tiers.size - 2).coerceAtLeast(1))
                val origProd = tiers[origIdx]
                if (slot == ComputerPart.Processor) {
                    builder.setPart(slot, origProd, hasPaste = true)
                    builder.ensureAdequateCoolingFor(tiers.last())
                    builder.ensureAdequatePowerFor(extraCpu = tiers.last())
                } else {
                    builder.setPart(slot, origProd, system = if (slot == builder.preferredDisk) DiskSystem.Original else DiskSystem.Blank)
                    if (slot == ComputerPart.GraphicsCard) builder.ensureAdequatePowerFor(extraGpu = tiers.last())
                }
                reqs += OrderRequirement.UnlimitedUpgrade(slot, origIdx)
                clauses += unlimitedUpgradePhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                title = "不差钱升级 · ${slot.label}"
            }
            "downgrade_bounded", "downgrade_any" -> {
                val slotPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.Processor)
                    add(ComputerPart.MemoryLeft)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = slotPool[rng.nextInt(slotPool.size)]
                val cat = shopCategoryForSlot(slot) ?: ShopCategory.Graphics
                val tiers = catalogTiersFor(cat)
                val origIdx = rng.nextInt(3, (tiers.size - 1).coerceAtLeast(4))
                val origProd = tiers[origIdx]
                if (slot == ComputerPart.Processor) {
                    builder.setPart(slot, origProd, hasPaste = true)
                    builder.ensureAdequateCoolingFor(origProd)
                    builder.ensureAdequatePowerFor(extraCpu = origProd)
                } else {
                    builder.setPart(slot, origProd, system = if (slot == builder.preferredDisk) DiskSystem.Original else DiskSystem.Blank)
                    if (slot == ComputerPart.GraphicsCard) builder.ensureAdequatePowerFor(extraGpu = origProd)
                }
                val isBroken = rng.nextBoolean()
                if (isBroken) builder.breakExistingPart(slot)
                if (chosen == "downgrade_bounded") {
                    val minT = (origIdx - 2).coerceAtLeast(0)
                    reqs += OrderRequirement.DowngradePart(slot, origIdx, minT, origIdx)
                    clauses += downgradeBoundedPhrasings(slot.label, isBroken).let { it[rng.nextInt(it.size)] }
                    title = "小幅降级 · ${slot.label}"
                } else {
                    reqs += OrderRequirement.DowngradePart(slot, origIdx, 0, origIdx)
                    clauses += downgradeAnyPhrasings(slot.label, isBroken).let { it[rng.nextInt(it.size)] }
                    title = "低配降级 · ${slot.label}"
                }
            }
            "just_boot" -> {
                val slotPool = listOf(
                    ComputerPart.PowerSupply, ComputerPart.PowerSupply,
                    ComputerPart.Cooler, ComputerPart.Cooler,
                    ComputerPart.GraphicsCard, ComputerPart.MemoryLeft,
                )
                val slot = slotPool[rng.nextInt(slotPool.size)]
                val refProd = builder.productAt(slot) ?: Product.Psu650Gold
                val isMissing = rng.nextBoolean()
                if (isMissing) {
                    builder.removePart(slot)
                    if (slot == ComputerPart.Cooler) builder.clearCpuPaste()
                } else {
                    builder.breakExistingPart(slot)
                }
                budgetCap = (refProd.price * 1.15).roundToInt().coerceAtLeast(350)
                reqs += OrderRequirement.JustBoot
                clauses += justBootRepairPhrasings(slot.label, budgetCap, isMissing).let { it[rng.nextInt(it.size)] }
                title = "凑合开机 · ${slot.label}"
            }
            "broken_part" -> {
                val slotPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.MemoryLeft)
                    add(ComputerPart.PowerSupply)
                    add(ComputerPart.Cooler)
                    add(ComputerPart.Processor)
                    add(ComputerPart.Motherboard)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = slotPool[rng.nextInt(slotPool.size)]
                builder.breakExistingPart(slot)
                reqs += OrderRequirement.FixLowDurability(slot)
                clauses += brokenPhrasingFor(slot, rng)
                title = "${slot.label}故障维修"
            }
            "single_upgrade" -> {
                when (rng.nextInt(5)) {
                    0 -> {
                        val gpus = catalogTiersFor(ShopCategory.Graphics)
                        val origIdx = rng.nextInt(0, 6)
                        val targetIdx = (origIdx + 1 + rng.nextInt(2)).coerceAtMost(gpus.lastIndex)
                        val origGpu = gpus[origIdx]
                        val targetGpu = gpus[targetIdx]
                        builder.setPart(ComputerPart.GraphicsCard, origGpu)
                        builder.ensureAdequatePowerFor(extraGpu = targetGpu)
                        val label = gpuShortLabel(targetGpu)
                        reqs += OrderRequirement.UpgradeGpu(staticGraphicsScore(targetGpu.newPart()), label, targetGpu.price)
                        clauses += upgradeGpuPhrasings(label, targetGpu.price).let { it[rng.nextInt(it.size)] }
                        title = "显卡升级 · $label"
                    }
                    1 -> {
                        val cpus = catalogTiersFor(ShopCategory.Cpu)
                        val origIdx = rng.nextInt(0, 6)
                        val targetIdx = (origIdx + 1 + rng.nextInt(2)).coerceAtMost(cpus.lastIndex)
                        val origCpu = cpus[origIdx]
                        val targetCpu = cpus[targetIdx]
                        builder.setPart(ComputerPart.Processor, origCpu, hasPaste = true)
                        builder.ensureAdequateCoolingFor(targetCpu)
                        builder.ensureAdequatePowerFor(extraCpu = targetCpu)
                        val label = cpuShortLabel(targetCpu)
                        reqs += OrderRequirement.UpgradeCpu(staticCpuScore(targetCpu), label, targetCpu.price)
                        clauses += upgradeCpuPhrasings(label, targetCpu.price).let { it[rng.nextInt(it.size)] }
                        title = "处理器升级 · $label"
                    }
                    2 -> {
                        val curGb = builder.totalRamGb()
                        val targetGb = if (curGb >= 32) 64 else 32
                        reqs += OrderRequirement.UpgradeRam(targetGb)
                        val addSticks = ((targetGb - curGb).coerceAtLeast(16) / 16).coerceAtLeast(1)
                        val refStick = builder.productAt(ComputerPart.MemoryLeft) ?: Product.SamsungDdr4_16G_3200
                        budgetCap = (refStick.price * addSticks * 1.3).roundToInt()
                        clauses += upgradeRamPhrasings(targetGb, budgetCap).let { it[rng.nextInt(it.size)] }
                        title = "内存扩容至 ${targetGb}GB"
                    }
                    3 -> {
                        val curGb = builder.totalStorageGb()
                        val targetGb = if (curGb >= 2000) 4000 else 2000
                        reqs += OrderRequirement.UpgradeStorage(targetGb)
                        val refDrive = if (targetGb >= 4000) Product.WdSn850x_4T else Product.WdSn770_2T
                        budgetCap = (refDrive.price * 1.25).roundToInt()
                        clauses += upgradeStoragePhrasings(targetGb, budgetCap).let { it[rng.nextInt(it.size)] }
                        title = "硬盘扩容至 ${targetGb / 1000}TB"
                    }
                    else -> {
                        val targetStyle = CaseStyle.entries.filterNot { it == builder.caseStyle }.let { it[rng.nextInt(it.size)] }
                        reqs += OrderRequirement.ChangeCase(targetStyle)
                        clauses += changeCasePhrasings(targetStyle).let { it[rng.nextInt(it.size)] }
                        title = "机箱换壳 · ${caseStyleLabel(targetStyle)}"
                    }
                }
            }
            "missing_single" -> {
                val missingPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.MemoryLeft)
                    add(ComputerPart.Cooler)
                    add(ComputerPart.PowerSupply)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = missingPool[rng.nextInt(missingPool.size)]
                val refProduct = builder.productAt(slot) ?: Product.Rtx4060
                builder.removePart(slot)
                if (slot == ComputerPart.Cooler) builder.clearCpuPaste()
                val modeRoll = rng.nextInt(100)
                val (missingMode, cap) = when {
                    modeRoll < 50 -> "spec" to (refProduct.price * 1.25).roundToInt()
                    modeRoll < 85 -> "any_capped" to (refProduct.price * 1.25).roundToInt()
                    else -> "unlimited" to 0
                }
                reqs += OrderRequirement.ReplaceMissingPart(slot, cap)
                val story = missingPartStoryPhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                clauses += story + missingPartBudgetSuffix(refProduct.shopDescription, cap, missingMode)
                title = when (missingMode) {
                    "unlimited" -> "不差钱补装 · ${slot.label}"
                    "any_capped" -> "随意补装 · ${slot.label}"
                    else -> "指定档位补装 · ${slot.label}"
                }
            }
            "power" -> {
                val highCpus = listOf(Product.I7_13700K, Product.I7_14700K, Product.R9_9950X)
                val highGpus = listOf(Product.Rx7800Xt, Product.RogRtx4070TiWhite, Product.Rx9070Xt)
                val cpu = highCpus[rng.nextInt(highCpus.size)]
                val gpu = highGpus[rng.nextInt(highGpus.size)]
                builder.setPart(ComputerPart.Processor, cpu, hasPaste = true)
                builder.ensureAdequateCoolingFor(cpu)
                builder.setPart(ComputerPart.GraphicsCard, gpu)
                builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                reqs += OrderRequirement.FixPowerShortage
                clauses += powerShortagePhrasings[rng.nextInt(powerShortagePhrasings.size)]
                title = "供电不足性能排查"
            }
            "cooling" -> {
                val hotCpus = listOf(Product.I5_13600KF, Product.I7_13700K, Product.I7_14700K, Product.R9_9950X)
                val cpu = hotCpus[rng.nextInt(hotCpus.size)]
                builder.setPart(ComputerPart.Processor, cpu, hasPaste = true)
                builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                builder.ensureAdequatePowerFor(extraCpu = cpu)
                reqs += OrderRequirement.FixCoolingShortage
                clauses += coolingShortagePhrasings[rng.nextInt(coolingShortagePhrasings.size)]
                title = "高负载过热掉速排查"
            }
            "paste" -> {
                builder.clearCpuPaste()
                reqs += OrderRequirement.ApplyThermalPaste
                clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                title = "开机秒断电保养"
            }
            "reinstall" -> {
                builder.setDiskBlank()
                reqs += OrderRequirement.ReinstallSystem
                clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                title = "无法进入系统修复"
            }
            else -> {
                val looseCandidates = listOf(
                    ComputerPart.GraphicsCard, ComputerPart.MemoryLeft,
                    ComputerPart.GraphicsCable, ComputerPart.MotherboardCable,
                )
                val looseSlot = looseCandidates[rng.nextInt(looseCandidates.size)]
                builder.setLoose(looseSlot)
                reqs += OrderRequirement.FixLooseContact(looseSlot)
                clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                title = "开机无响应检修"
            }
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
            budgetCap = budgetCap,
        )
    }

    private fun generateMedium(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val band = if (rng.nextInt(100) < 70) BuildBand.Mid else BuildBand.High
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        var budgetCap = 0

        val modeRoll = rng.nextInt(100)
        return when {
            // ~14%: Absurd-story missing 1-2 parts (+ optional secondary fault)
            modeRoll < 14 -> {
                val missingPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.MemoryLeft)
                    add(ComputerPart.Cooler)
                    add(ComputerPart.PowerSupply)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }.shuffled(rng)
                val missingCount = if (rng.nextInt(100) < 45) 2 else 1
                val chosenMissing = missingPool.take(missingCount)
                for (slot in chosenMissing) {
                    val refProd = builder.productAt(slot) ?: Product.Rtx4060
                    builder.removePart(slot)
                    if (slot == ComputerPart.Cooler) builder.clearCpuPaste()
                    val mRoll = rng.nextInt(100)
                    val (missingMode, cap) = when {
                        mRoll < 50 -> "spec" to (refProd.price * 1.25).roundToInt()
                        mRoll < 85 -> "any_capped" to (refProd.price * 1.25).roundToInt()
                        else -> "unlimited" to 0
                    }
                    reqs += OrderRequirement.ReplaceMissingPart(slot, cap)
                    val story = missingPartStoryPhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                    clauses += story + missingPartBudgetSuffix(refProd.shopDescription, cap, missingMode)
                }
                if (missingCount == 1) {
                    val secPool = buildList {
                        if (ComputerPart.Cooler !in chosenMissing) add("paste")
                        if (ComputerPart.GraphicsCard !in chosenMissing && ComputerPart.PowerSupply !in chosenMissing) add("loose")
                        if (session.hasSystemUsb && builder.preferredDisk !in chosenMissing) add("reinstall")
                    }
                    if (secPool.isNotEmpty()) {
                        when (secPool[rng.nextInt(secPool.size)]) {
                            "paste" -> {
                                builder.clearCpuPaste()
                                reqs += OrderRequirement.ApplyThermalPaste
                                clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                            }
                            "reinstall" -> {
                                builder.setDiskBlank()
                                reqs += OrderRequirement.ReinstallSystem
                                clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                            }
                            else -> {
                                val looseSlot = if (ComputerPart.MemoryLeft !in chosenMissing) ComputerPart.MemoryLeft else ComputerPart.MotherboardCable
                                builder.setLoose(looseSlot)
                                reqs += OrderRequirement.FixLooseContact(looseSlot)
                                clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                            }
                        }
                    }
                }
                val (stored, snap) = builder.buildWithSnapshot()
                WorkshopOrder(
                    id = id,
                    difficulty = OrderDifficulty.Medium,
                    kind = OrderKind.RepairOrUpgrade,
                    customerName = customer,
                    title = if (missingCount == 2) "离奇失窃多件补装" else "奇葩缺件抢修",
                    description = clauses.joinToString(" 另外，"),
                    requirements = reqs,
                    customerBuild = stored,
                    originalSnapshot = snap,
                )
            }
            // ~17%: Downgrade (10% bounded -2..0 "别太差", 7% unlimited 0..orig "随便") + secondary fault
            modeRoll < 31 -> {
                val isBounded = modeRoll < 24
                val slotPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.Processor)
                    add(ComputerPart.MemoryLeft)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = slotPool[rng.nextInt(slotPool.size)]
                val cat = shopCategoryForSlot(slot) ?: ShopCategory.Graphics
                val tiers = catalogTiersFor(cat)
                val origIdx = rng.nextInt(4, (tiers.size - 1).coerceAtLeast(5))
                val origProd = tiers[origIdx]
                if (slot == ComputerPart.Processor) {
                    builder.setPart(slot, origProd, hasPaste = true)
                    builder.ensureAdequateCoolingFor(origProd)
                    builder.ensureAdequatePowerFor(extraCpu = origProd)
                } else {
                    builder.setPart(slot, origProd, system = if (slot == builder.preferredDisk) DiskSystem.Original else DiskSystem.Blank)
                    if (slot == ComputerPart.GraphicsCard) builder.ensureAdequatePowerFor(extraGpu = origProd)
                }
                val isBroken = rng.nextBoolean()
                if (isBroken) builder.breakExistingPart(slot)
                val title = if (isBounded) {
                    val minT = (origIdx - 2).coerceAtLeast(0)
                    reqs += OrderRequirement.DowngradePart(slot, origIdx, minT, origIdx)
                    clauses += downgradeBoundedPhrasings(slot.label, isBroken).let { it[rng.nextInt(it.size)] }
                    "小幅降级回血"
                } else {
                    reqs += OrderRequirement.DowngradePart(slot, origIdx, 0, origIdx)
                    clauses += downgradeAnyPhrasings(slot.label, isBroken).let { it[rng.nextInt(it.size)] }
                    "低配降级回血"
                }
                if (slot != ComputerPart.Processor && rng.nextBoolean()) {
                    builder.clearCpuPaste()
                    reqs += OrderRequirement.ApplyThermalPaste
                    clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                } else {
                    val looseSlot = if (slot != ComputerPart.MemoryLeft) ComputerPart.MemoryLeft else ComputerPart.MotherboardCable
                    builder.setLoose(looseSlot)
                    reqs += OrderRequirement.FixLooseContact(looseSlot)
                    clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                }
                val (stored, snap) = builder.buildWithSnapshot()
                WorkshopOrder(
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
            // ~7%: JustBoot order (digests low-end PSUs/Coolers/parts)
            modeRoll < 38 -> {
                if (session.hasSystemUsb && rng.nextBoolean()) {
                    val cap = 4_800
                    val desc = justBootBuildPhrasings(cap).let { it[rng.nextInt(it.size)] }
                    WorkshopOrder(
                        id = id,
                        difficulty = OrderDifficulty.Medium,
                        kind = OrderKind.CustomBuild,
                        customerName = customer,
                        title = "公家/凑数亮机装机",
                        description = desc,
                        requirements = listOf(OrderRequirement.JustBoot),
                        customerBuild = null,
                        originalSnapshot = null,
                        budgetCap = cap,
                    )
                } else {
                    val primarySlot = if (rng.nextBoolean()) ComputerPart.PowerSupply else ComputerPart.Cooler
                    val secondarySlot = if (rng.nextBoolean()) ComputerPart.GraphicsCard else ComputerPart.MemoryLeft
                    val pRef = builder.productAt(primarySlot) ?: Product.Psu650Gold
                    val sRef = builder.productAt(secondarySlot) ?: Product.Rtx4060
                    builder.removePart(primarySlot)
                    if (primarySlot == ComputerPart.Cooler) builder.clearCpuPaste()
                    builder.breakExistingPart(secondarySlot)
                    val cap = ((pRef.price + sRef.price) * 1.1).roundToInt()
                    val desc = justBootRepairPhrasings("${primarySlot.label}和${secondarySlot.label}", cap, null)
                        .let { it[rng.nextInt(it.size)] }
                    val (stored, snap) = builder.buildWithSnapshot()
                    WorkshopOrder(
                        id = id,
                        difficulty = OrderDifficulty.Medium,
                        kind = OrderKind.RepairOrUpgrade,
                        customerName = customer,
                        title = "应急凑合亮机",
                        description = desc,
                        requirements = listOf(OrderRequirement.JustBoot),
                        customerBuild = stored,
                        originalSnapshot = snap,
                        budgetCap = cap,
                    )
                }
            }
            // ~8%: UnlimitedUpgrade ("不差钱 / 升级随便", 0..∞) + secondary fault
            modeRoll < 46 -> {
                val upPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.Processor)
                    add(ComputerPart.MemoryLeft)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val slot = upPool[rng.nextInt(upPool.size)]
                val cat = shopCategoryForSlot(slot) ?: ShopCategory.Graphics
                val tiers = catalogTiersFor(cat)
                val origIdx = rng.nextInt(1, (tiers.size - 2).coerceAtLeast(2))
                val origProd = tiers[origIdx]
                if (slot == ComputerPart.Processor) {
                    builder.setPart(slot, origProd, hasPaste = true)
                    builder.ensureAdequateCoolingFor(tiers.last())
                    builder.ensureAdequatePowerFor(extraCpu = tiers.last())
                } else {
                    builder.setPart(slot, origProd, system = if (slot == builder.preferredDisk) DiskSystem.Original else DiskSystem.Blank)
                    if (slot == ComputerPart.GraphicsCard) builder.ensureAdequatePowerFor(extraGpu = tiers.last())
                }
                reqs += OrderRequirement.UnlimitedUpgrade(slot, origIdx)
                clauses += unlimitedUpgradePhrasings(slot.label).let { it[rng.nextInt(it.size)] }
                if (slot != ComputerPart.Processor && rng.nextBoolean()) {
                    builder.clearCpuPaste()
                    reqs += OrderRequirement.ApplyThermalPaste
                    clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                } else {
                    val looseSlot = if (slot != ComputerPart.MemoryLeft) ComputerPart.MemoryLeft else ComputerPart.MotherboardCable
                    builder.setLoose(looseSlot)
                    reqs += OrderRequirement.FixLooseContact(looseSlot)
                    clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                }
                val (stored, snap) = builder.buildWithSnapshot()
                WorkshopOrder(
                    id = id,
                    difficulty = OrderDifficulty.Medium,
                    kind = OrderKind.RepairOrUpgrade,
                    customerName = customer,
                    title = "不差钱性能拉满",
                    description = clauses.joinToString(" 另外，"),
                    requirements = reqs,
                    customerBuild = stored,
                    originalSnapshot = snap,
                )
            }
            // ~18%: Flexible budget replacement ("别太贵 / 不用太好", 0..+3) + secondary fault/upgrade
            modeRoll < 64 -> {
                val flexPool = buildList {
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.GraphicsCard)
                    add(ComputerPart.Processor)
                    add(ComputerPart.MemoryLeft)
                    if (session.hasSystemUsb) add(builder.preferredDisk)
                }
                val flexSlot = flexPool[rng.nextInt(flexPool.size)]
                val origProd = builder.productAt(flexSlot) ?: Product.Rtx4060
                builder.breakExistingPart(flexSlot)
                reqs += OrderRequirement.FlexibleReplace(flexSlot, productTierIndex(origProd), maxTierOffset = 3)
                clauses += flexibleReplacePhrasings(flexSlot.label).let { it[rng.nextInt(it.size)] }

                val extraOptions = buildList {
                    if (flexSlot != ComputerPart.Cooler && flexSlot != ComputerPart.Processor) add("paste")
                    add("loose")
                    if (flexSlot !in ComputerPart.memorySlots) add("ram_up")
                    if (flexSlot != builder.preferredDisk) add("storage_up")
                    if (session.hasSystemUsb && flexSlot != builder.preferredDisk) add("reinstall")
                }
                when (extraOptions[rng.nextInt(extraOptions.size)]) {
                    "paste" -> {
                        builder.clearCpuPaste()
                        reqs += OrderRequirement.ApplyThermalPaste
                        clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                    }
                    "reinstall" -> {
                        builder.setDiskBlank()
                        reqs += OrderRequirement.ReinstallSystem
                        clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                    }
                    "ram_up" -> {
                        val targetGb = if (builder.totalRamGb() >= 32) 64 else 32
                        reqs += OrderRequirement.UpgradeRam(targetGb)
                        budgetCap = ((builder.productAt(ComputerPart.MemoryLeft)?.price ?: 399) * 2 * 1.25).roundToInt()
                        clauses += upgradeRamPhrasings(targetGb, budgetCap).let { it[rng.nextInt(it.size)] }
                    }
                    "storage_up" -> {
                        val targetGb = if (builder.totalStorageGb() >= 2000) 4000 else 2000
                        reqs += OrderRequirement.UpgradeStorage(targetGb)
                        budgetCap = ((if (targetGb >= 4000) Product.WdSn850x_4T.price else Product.Pro990_2T.price) * 1.2).roundToInt()
                        clauses += upgradeStoragePhrasings(targetGb, budgetCap).let { it[rng.nextInt(it.size)] }
                    }
                    else -> {
                        val looseSlot = listOf(ComputerPart.MotherboardCable, ComputerPart.GraphicsCable, ComputerPart.MemoryLeft)
                            .firstOrNull { it != flexSlot } ?: ComputerPart.MotherboardCable
                        builder.setLoose(looseSlot)
                        reqs += OrderRequirement.FixLooseContact(looseSlot)
                        clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                    }
                }
                val (stored, snap) = builder.buildWithSnapshot()
                WorkshopOrder(
                    id = id,
                    difficulty = OrderDifficulty.Medium,
                    kind = OrderKind.RepairOrUpgrade,
                    customerName = customer,
                    title = "平价换件与检修",
                    description = clauses.joinToString(" 另外，"),
                    requirements = reqs,
                    customerBuild = stored,
                    originalSnapshot = snap,
                    budgetCap = budgetCap,
                )
            }
            // ~36%: Diverse faults + dynamic multi-tier upgrade across ALL catalog hardware
            else -> {
                val faultCandidates = mutableListOf("paste", "loose", "dead_ram", "dead_cooler", "dead_psu").apply {
                    if (session.hasSystemUsb) {
                        add("reinstall")
                        add("dead_drive")
                    }
                    if (session.hasPowerMeter) add("power")
                    if (session.hasThermalMeter) add("cooling")
                }
                val faultCount = if (rng.nextBoolean()) 2 else 1
                val chosenFaults = faultCandidates.shuffled(rng).take(faultCount)
                for (fault in chosenFaults) {
                    when (fault) {
                        "paste" -> {
                            builder.clearCpuPaste()
                            reqs += OrderRequirement.ApplyThermalPaste
                            clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                        }
                        "loose" -> {
                            val slot = if ("dead_ram" !in chosenFaults && rng.nextBoolean()) ComputerPart.MemoryLeft else ComputerPart.MotherboardCable
                            builder.setLoose(slot)
                            reqs += OrderRequirement.FixLooseContact(slot)
                            clauses += looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
                        }
                        "reinstall" -> {
                            if ("dead_drive" !in chosenFaults) {
                                builder.setDiskBlank()
                                reqs += OrderRequirement.ReinstallSystem
                                clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                            }
                        }
                        "dead_ram" -> {
                            builder.breakExistingPart(ComputerPart.MemoryLeft)
                            reqs += OrderRequirement.FixLowDurability(ComputerPart.MemoryLeft)
                            clauses += lowDurabilityRamPhrasings[rng.nextInt(lowDurabilityRamPhrasings.size)]
                        }
                        "dead_drive" -> {
                            builder.breakExistingPart(builder.preferredDisk)
                            reqs += OrderRequirement.FixLowDurability(builder.preferredDisk)
                            clauses += lowDurabilityDrivePhrasings[rng.nextInt(lowDurabilityDrivePhrasings.size)]
                        }
                        "dead_cooler" -> {
                            if ("cooling" !in chosenFaults) {
                                builder.breakExistingPart(ComputerPart.Cooler)
                                reqs += OrderRequirement.FixLowDurability(ComputerPart.Cooler)
                                clauses += lowDurabilityCoolerPhrasings[rng.nextInt(lowDurabilityCoolerPhrasings.size)]
                            }
                        }
                        "dead_psu" -> {
                            if ("power" !in chosenFaults) {
                                builder.breakExistingPart(ComputerPart.PowerSupply)
                                reqs += OrderRequirement.FixLowDurability(ComputerPart.PowerSupply)
                                clauses += lowDurabilityPsuPhrasings[rng.nextInt(lowDurabilityPsuPhrasings.size)]
                            }
                        }
                        "power" -> {
                            builder.setPart(ComputerPart.Processor, Product.I7_13700K, hasPaste = builder.cpuHasPaste)
                            builder.ensureAdequateCoolingFor(Product.I7_13700K)
                            builder.setPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                            builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                            reqs += OrderRequirement.FixPowerShortage
                            clauses += powerShortagePhrasings[rng.nextInt(powerShortagePhrasings.size)]
                        }
                        "cooling" -> {
                            builder.setPart(ComputerPart.Processor, Product.I7_14700K, hasPaste = builder.cpuHasPaste)
                            builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                            builder.ensureAdequatePowerFor(extraCpu = Product.I7_14700K)
                            reqs += OrderRequirement.FixCoolingShortage
                            clauses += coolingShortagePhrasings[rng.nextInt(coolingShortagePhrasings.size)]
                        }
                    }
                }

                val upgradeRoll = if ("power" in chosenFaults) listOf(0, 1, 3, 4)[rng.nextInt(4)] else rng.nextInt(5)
                when (upgradeRoll) {
                    0 -> {
                        val curGb = builder.totalRamGb()
                        val targetGb = if (curGb >= 32) 64 else 32
                        reqs += OrderRequirement.UpgradeRam(targetGb)
                        val stickPrice = builder.productAt(ComputerPart.MemoryLeft)?.price ?: Product.HynixDdr5_16G_5600.price
                        val neededSticks = if ("dead_ram" in chosenFaults) 2 else 1
                        budgetCap = (stickPrice * neededSticks * 1.3).roundToInt()
                        clauses += upgradeRamPhrasings(targetGb, budgetCap).let { it[rng.nextInt(it.size)] }
                    }
                    1 -> {
                        val curGb = builder.totalStorageGb()
                        val targetGb = if (curGb >= 2000) 4000 else 2000
                        reqs += OrderRequirement.UpgradeStorage(targetGb)
                        val refPrice = if (targetGb >= 4000) Product.Pro990_4T.price else Product.Pro990_2T.price
                        budgetCap = (refPrice * 1.2).roundToInt()
                        clauses += upgradeStoragePhrasings(targetGb, budgetCap).let { it[rng.nextInt(it.size)] }
                    }
                    2 -> {
                        val gpus = catalogTiersFor(ShopCategory.Graphics)
                        val curGpu = builder.productAt(ComputerPart.GraphicsCard) ?: Product.Rtx4060
                        val curIdx = productTierIndex(curGpu).coerceAtMost(gpus.lastIndex - 1)
                        val step = 1 + rng.nextInt(3)
                        val targetGpu = gpus[(curIdx + step).coerceAtMost(gpus.lastIndex)]
                        if (!session.hasPowerMeter) builder.ensureAdequatePowerFor(extraGpu = targetGpu)
                        val label = gpuShortLabel(targetGpu)
                        reqs += OrderRequirement.UpgradeGpu(staticGraphicsScore(targetGpu.newPart()), label, targetGpu.price)
                        clauses += upgradeGpuPhrasings(label, targetGpu.price).let { it[rng.nextInt(it.size)] }
                    }
                    3 -> {
                        val cpus = catalogTiersFor(ShopCategory.Cpu)
                        val curCpu = builder.productAt(ComputerPart.Processor) ?: Product.I5_13600KF
                        val curIdx = productTierIndex(curCpu).coerceAtMost(cpus.lastIndex - 1)
                        val step = 1 + rng.nextInt(3)
                        val targetCpu = cpus[(curIdx + step).coerceAtMost(cpus.lastIndex)]
                        if (!session.hasPowerMeter) builder.ensureAdequatePowerFor(extraCpu = targetCpu)
                        if (!session.hasThermalMeter && "cooling" !in chosenFaults) builder.ensureAdequateCoolingFor(targetCpu)
                        val label = cpuShortLabel(targetCpu)
                        reqs += OrderRequirement.UpgradeCpu(staticCpuScore(targetCpu), label, targetCpu.price)
                        clauses += upgradeCpuPhrasings(label, targetCpu.price).let { it[rng.nextInt(it.size)] }
                    }
                    else -> {
                        val targetStyle = CaseStyle.entries.filterNot { it == builder.caseStyle }.let { it[rng.nextInt(it.size)] }
                        reqs += OrderRequirement.ChangeCase(targetStyle)
                        clauses += changeCasePhrasings(targetStyle).let { it[rng.nextInt(it.size)] }
                    }
                }

                val (stored, snap) = builder.buildWithSnapshot()
                WorkshopOrder(
                    id = id,
                    difficulty = OrderDifficulty.Medium,
                    kind = OrderKind.RepairOrUpgrade,
                    customerName = customer,
                    title = "综合检修与升级",
                    description = clauses.joinToString(" 另外，"),
                    requirements = reqs,
                    customerBuild = stored,
                    originalSnapshot = snap,
                    budgetCap = budgetCap,
                )
            }
        }
    }

    private fun generateHard(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val modes = buildList {
            add("vague")
            add("vague")
            add("vague")
            add("hard_flexible")
            add("hard_unlimited")
            if (session.hasSystemUsb) {
                add("custom_build")
                add("upgrade_bench")
            }
        }
        return when (modes[rng.nextInt(modes.size)]) {
            "custom_build" -> generateHardCustomBuild(id, customer, rng)
            "upgrade_bench" -> generateHardUpgradeBenchmark(session, id, customer, rng)
            "hard_flexible" -> generateHardFlexibleOverhaul(session, id, customer, rng)
            "hard_unlimited" -> generateHardUnlimitedUpgrade(session, id, customer, rng)
            else -> generateHardVagueDiagnosis(session, id, customer, rng)
        }
    }

    private fun generateHardUnlimitedUpgrade(
        session: RepairSession,
        id: Int,
        customer: String,
        rng: Random,
    ): WorkshopOrder {
        val builder = BuildComposer.diverseBuild(id, rng, BuildBand.Mid)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()

        val primarySlot = if (rng.nextInt(100) < 65) ComputerPart.GraphicsCard else ComputerPart.Processor
        val cat = shopCategoryForSlot(primarySlot) ?: ShopCategory.Graphics
        val tiers = catalogTiersFor(cat)
        val origProd = builder.productAt(primarySlot) ?: tiers[2]
        val origIdx = productTierIndex(origProd)
        if (primarySlot == ComputerPart.Processor) {
            builder.ensureAdequateCoolingFor(tiers.last())
            builder.ensureAdequatePowerFor(extraCpu = tiers.last())
        } else {
            builder.ensureAdequatePowerFor(extraGpu = tiers.last())
        }
        reqs += OrderRequirement.UnlimitedUpgrade(primarySlot, origIdx)
        clauses += unlimitedUpgradePhrasings(primarySlot.label).let { it[rng.nextInt(it.size)] }

        val secondarySlot = listOf(ComputerPart.MemoryLeft, ComputerPart.Cooler, ComputerPart.PowerSupply)
            .filterNot { it == primarySlot }[rng.nextInt(2)]
        builder.breakExistingPart(secondarySlot)
        reqs += OrderRequirement.FixLowDurability(secondarySlot)
        clauses += brokenPhrasingFor(secondarySlot, rng)

        if (session.hasSystemUsb && rng.nextBoolean()) {
            builder.setDiskBlank()
            reqs += OrderRequirement.ReinstallSystem
            clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
        }

        val (stored, snap) = builder.buildWithSnapshot()
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = "不差钱顶配大修",
            description = clauses.joinToString(" 另外，"),
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }

    private fun generateHardFlexibleOverhaul(
        session: RepairSession,
        id: Int,
        customer: String,
        rng: Random,
    ): WorkshopOrder {
        val builder = BuildComposer.diverseBuild(id, rng, BuildBand.High)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()

        val primarySlot = if (rng.nextInt(100) < 65) ComputerPart.GraphicsCard else ComputerPart.Processor
        val origProd = builder.productAt(primarySlot) ?: Product.Rtx4070Super
        builder.breakExistingPart(primarySlot)
        reqs += OrderRequirement.FlexibleReplace(primarySlot, productTierIndex(origProd), maxTierOffset = 3)
        clauses += flexibleReplacePhrasings(primarySlot.label).let { it[rng.nextInt(it.size)] }

        val secondarySlot = listOf(ComputerPart.MemoryLeft, ComputerPart.Cooler, ComputerPart.PowerSupply)
            .filterNot { it == primarySlot }[rng.nextInt(2)]
        val secProd = builder.productAt(secondarySlot) ?: Product.HynixDdr5_16G_5600
        if (rng.nextBoolean()) {
            builder.removePart(secondarySlot)
            if (secondarySlot == ComputerPart.Cooler) builder.clearCpuPaste()
            val secCap = (secProd.price * 1.25).roundToInt()
            val secMode = if (rng.nextBoolean()) "spec" else "any_capped"
            reqs += OrderRequirement.ReplaceMissingPart(secondarySlot, secCap)
            val story = missingPartStoryPhrasings(secondarySlot.label).let { it[rng.nextInt(it.size)] }
            clauses += story + missingPartBudgetSuffix(secProd.shopDescription, secCap, secMode)
        } else {
            builder.breakExistingPart(secondarySlot)
            reqs += OrderRequirement.FixLowDurability(secondarySlot)
            clauses += brokenPhrasingFor(secondarySlot, rng)
        }
        if (session.hasSystemUsb && rng.nextBoolean()) {
            builder.setDiskBlank()
            reqs += OrderRequirement.ReinstallSystem
            clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
        }

        val (stored, snap) = builder.buildWithSnapshot()
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = "高配机大修换件",
            description = clauses.joinToString(" 另外，"),
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }

    private fun generateHardCustomBuild(id: Int, customer: String, rng: Random): WorkshopOrder {
        val reqs = mutableListOf<OrderRequirement>()
        val targetParts = mutableListOf<String>()
        val referenceCost: Int

        when (rng.nextInt(4)) {
            0 -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Overall, 14_500)
                targetParts += "整机综合跑分 ≥ 14500"
                referenceCost = 9_500
            }
            1 -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Graphics, 22_000)
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Processor, 18_500)
                targetParts += "显卡跑分 ≥ 22000 且处理器跑分 ≥ 18500"
                referenceCost = 13_500
            }
            2 -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Overall, 20_000)
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Storage, 4_200)
                targetParts += "整机综合跑分 ≥ 20000 且硬盘跑分 ≥ 4200"
                referenceCost = 15_500
            }
            else -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Processor, 23_000)
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Memory, 11_000)
                targetParts += "处理器跑分 ≥ 23000 且内存跑分 ≥ 11000"
                referenceCost = 14_000
            }
        }
        val extraStyle = if (rng.nextBoolean()) {
            val style = CaseStyle.entries[rng.nextInt(CaseStyle.entries.size)]
            reqs += OrderRequirement.ChangeCase(style)
            " 另外，新机箱外观请选${caseStyleLabel(style)}款式的。"
        } else ""

        val budgetCap = (referenceCost * 1.2).roundToInt()
        val desc = customBuildBenchmarkPhrasings(targetParts.joinToString("、"), budgetCap).let { it[rng.nextInt(it.size)] } + extraStyle
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = customer,
            title = "高端定制装机",
            description = desc,
            requirements = reqs,
            customerBuild = null,
            originalSnapshot = null,
            budgetCap = budgetCap,
        )
    }

    private fun generateHardUpgradeBenchmark(session: RepairSession, id: Int, customer: String, rng: Random): WorkshopOrder {
        val builder = BuildComposer.diverseBuild(id, rng, BuildBand.Mid)
        val reqs = mutableListOf<OrderRequirement>()
        val targetText: String
        var referenceCost = 0

        if (!session.hasPowerMeter) builder.setPart(ComputerPart.PowerSupply, Product.Focus850White)
        if (!session.hasThermalMeter) builder.setPart(ComputerPart.Cooler, Product.CoolerFrozen240)

        when (rng.nextInt(3)) {
            0 -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Graphics, 22_000)
                targetText = "显卡跑分 ≥ 22000"
                referenceCost += Product.RogRtx4070TiWhite.price
            }
            1 -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Processor, 19_000)
                targetText = "处理器跑分 ≥ 19000"
                referenceCost += Product.I7_14700K.price
            }
            else -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Overall, 17_500)
                targetText = "整机综合跑分 ≥ 17500"
                referenceCost += Product.Rtx4070Super.price + Product.I7_13700K.price
            }
        }
        if (session.hasPowerMeter && rng.nextBoolean()) {
            builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
            reqs += OrderRequirement.FixPowerShortage
            referenceCost += Product.Psu750Gold.price
        } else if (session.hasThermalMeter && rng.nextBoolean()) {
            builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
            reqs += OrderRequirement.FixCoolingShortage
            referenceCost += Product.CoolerFrozen240.price
        }

        val (stored, snap) = builder.buildWithSnapshot()
        val budgetCap = (referenceCost * 1.2).roundToInt()
        val desc = upgradeBenchmarkPhrasings(targetText, budgetCap).let { it[rng.nextInt(it.size)] }
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = "性能达标深度升级",
            description = desc,
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
            budgetCap = budgetCap,
        )
    }

    private fun generateHardVagueDiagnosis(session: RepairSession, id: Int, customer: String, rng: Random): WorkshopOrder {
        val band = if (rng.nextBoolean()) BuildBand.Mid else BuildBand.High
        val builder = BuildComposer.diverseBuild(id, rng, band)
        val reqs = mutableListOf<OrderRequirement>()

        val pool = mutableListOf("paste", "loose", "dead_gpu", "dead_ram", "missing_part")
        if (session.hasSystemUsb) pool += "reinstall"
        if (session.hasPowerMeter) pool += "power"
        if (session.hasThermalMeter) pool += "cooling"
        val count = (2 + rng.nextInt(3)).coerceAtMost(pool.size)
        val chosen = pool.shuffled(rng).take(count)

        val touchedSlots = mutableSetOf<ComputerPart>()
        for (fault in chosen) {
            when (fault) {
                "paste" -> {
                    builder.clearCpuPaste()
                    reqs += OrderRequirement.ApplyThermalPaste
                }
                "loose" -> {
                    val slot = listOf(ComputerPart.MemoryLeft, ComputerPart.GraphicsCable, ComputerPart.MotherboardCable)
                        .firstOrNull { it !in touchedSlots && builder.hasPart(it) }
                    if (slot != null) {
                        builder.setLoose(slot)
                        reqs += OrderRequirement.FixLooseContact(slot)
                        touchedSlots += slot
                    }
                }
                "reinstall" -> {
                    if (builder.preferredDisk !in touchedSlots && builder.hasPart(builder.preferredDisk)) {
                        builder.setDiskBlank()
                        reqs += OrderRequirement.ReinstallSystem
                        touchedSlots += builder.preferredDisk
                    }
                }
                "dead_gpu" -> {
                    if ("power" !in chosen && ComputerPart.GraphicsCard !in touchedSlots && builder.hasPart(ComputerPart.GraphicsCard)) {
                        builder.breakExistingPart(ComputerPart.GraphicsCard)
                        reqs += OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)
                        touchedSlots += ComputerPart.GraphicsCard
                    }
                }
                "dead_ram" -> {
                    if (ComputerPart.MemoryLeft !in touchedSlots && builder.hasPart(ComputerPart.MemoryLeft)) {
                        builder.breakExistingPart(ComputerPart.MemoryLeft)
                        reqs += OrderRequirement.FixLowDurability(ComputerPart.MemoryLeft)
                        touchedSlots += ComputerPart.MemoryLeft
                    }
                }
                "missing_part" -> {
                    val mSlot = listOf(ComputerPart.Cooler, ComputerPart.MemoryLeft, ComputerPart.GraphicsCard)
                        .firstOrNull { it !in touchedSlots && builder.hasPart(it) && !(it == ComputerPart.GraphicsCard && "power" in chosen) && !(it == ComputerPart.Cooler && "cooling" in chosen) }
                    if (mSlot != null) {
                        val refProd = builder.productAt(mSlot) ?: Product.HynixDdr5_16G_5600
                        builder.removePart(mSlot)
                        if (mSlot == ComputerPart.Cooler) builder.clearCpuPaste()
                        reqs += OrderRequirement.ReplaceMissingPart(mSlot, blindMissingCapFor(refProd))
                        touchedSlots += mSlot
                        if (mSlot == ComputerPart.GraphicsCard) touchedSlots += ComputerPart.GraphicsCable
                    }
                }
                "power" -> {
                    builder.setPart(ComputerPart.Processor, Product.I7_13700K, hasPaste = builder.cpuHasPaste)
                    if ("cooling" !in chosen && ComputerPart.Cooler !in touchedSlots) {
                        builder.ensureAdequateCoolingFor(Product.I7_13700K)
                    }
                    if ("dead_gpu" in chosen && ComputerPart.GraphicsCard !in touchedSlots) {
                        builder.setBrokenPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                        reqs += OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)
                        touchedSlots += ComputerPart.GraphicsCard
                    } else {
                        builder.setPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                    }
                    builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                    reqs += OrderRequirement.FixPowerShortage
                    touchedSlots += ComputerPart.PowerSupply
                }
                "cooling" -> {
                    builder.setPart(ComputerPart.Processor, Product.I7_14700K, hasPaste = builder.cpuHasPaste)
                    builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                    if ("power" !in chosen) builder.ensureAdequatePowerFor(extraCpu = Product.I7_14700K)
                    reqs += OrderRequirement.FixCoolingShortage
                    touchedSlots += ComputerPart.Cooler
                }
            }
        }
        // Safety fallback: ensure at least 2 requirements
        if (reqs.isEmpty()) {
            builder.clearCpuPaste()
            reqs += OrderRequirement.ApplyThermalPaste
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
    val preferredDisk: ComputerPart,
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
