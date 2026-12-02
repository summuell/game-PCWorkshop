package com.gamedraft.preview

import kotlin.math.roundToInt
import kotlin.random.Random

internal enum class OrderDifficulty(
    val stars: Int,
    val label: String,
    val baseLaborFee: Int,
    val xpReward: Int,
) {
    Easy(1, "1★ 简单", 50, 5),
    Medium(2, "2★ 进阶", 100, 10),
    Hard(3, "3★ 困难", 200, 20),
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
) {
    val selfSalesTotal: Int get() = selfSales.sumOf { it.price }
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

internal fun RepairSession.laborFeeFor(difficulty: OrderDifficulty): Int =
    (difficulty.baseLaborFee * ReputationTier.forStars(reputationStars).laborMultiplier).roundToInt()

internal fun RepairSession.ensureOrderBoard(): RepairSession {
    if (availableOrders.size == 3) return this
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
    val replacementBoard = OrderGenerator.generateBoard(updated, nextSeed)
    val replacement = replacementBoard.firstOrNull { it.difficulty == order.difficulty }
    val nextAvailable = updated.availableOrders.map { existing ->
        if (existing.id == orderId && replacement != null) replacement else existing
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

    val checkPower = hasPowerMeter || OrderRequirement.FixPowerShortage in order.requirements
    val checkCooling = hasThermalMeter || OrderRequirement.FixCoolingShortage in order.requirements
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
        val tradeInSlots = mutableSetOf<ComputerPart>()

        if (hasBenchmarkUpgrade) {
            // Upgrade-to-benchmark: bill all parts that are NOT retained healthy originals, capped by order.budgetCap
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
            if (partsTotal > 0) lines += InvoiceLine("配件费 · 性能升级", partsTotal)
            // Any healthy original removed for the upgrade counts as trade-in
            tradeInSlots += snap.parts.filter { !it.wasBroken }.map { it.slot }
        } else {
            // Per-requirement billing (only required categories!)
            val brokenReqs = reqs.filterIsInstance<OrderRequirement.FixLowDurability>().map { it.slot }.toSet()
            val gpuUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeGpu>().firstOrNull()
            val cpuUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeCpu>().firstOrNull()
            val ramUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeRam>().firstOrNull()
            val storageUpgrade = reqs.filterIsInstance<OrderRequirement.UpgradeStorage>().firstOrNull()
            val caseChange = reqs.filterIsInstance<OrderRequirement.ChangeCase>().firstOrNull()
            val fixPower = OrderRequirement.FixPowerShortage in reqs
            val fixCooling = OrderRequirement.FixCoolingShortage in reqs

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
            if (gpuBroken || gpuUpgrade != null) {
                val origGpu = snap.parts.firstOrNull { it.slot in ComputerPart.graphicsSlots }
                val deliveredGpu = ComputerPart.graphicsSlots.mapNotNull { target.parts[it] }.maxByOrNull(::staticGraphicsScore)
                val targetCap = gpuUpgrade?.let { ug ->
                    ug.targetPrice.takeIf { it > 0 }
                        ?: Product.entries.filter { it.category == ShopCategory.Graphics && staticGraphicsScore(it.newPart()) >= ug.minStaticScore }
                            .minOfOrNull { it.price } ?: 0
                } ?: 0
                val cap = maxOf(if (gpuBroken) origGpu?.shopPrice ?: 0 else 0, targetCap)
                billSinglePart("显卡", deliveredGpu, origGpu, cap)
                if (gpuUpgrade != null) tradeInSlots += ComputerPart.graphicsSlots
            }

            // CPU
            val cpuBroken = ComputerPart.Processor in brokenReqs
            if (cpuBroken || cpuUpgrade != null) {
                val origCpu = snap.parts.firstOrNull { it.slot == ComputerPart.Processor }
                val deliveredCpu = target.parts[ComputerPart.Processor]
                val targetCap = cpuUpgrade?.let { uc ->
                    uc.targetPrice.takeIf { it > 0 }
                        ?: Product.entries.filter { it.category == ShopCategory.Cpu && staticCpuScore(it) >= uc.minCpuScore }
                            .minOfOrNull { it.price } ?: 0
                } ?: 0
                val cap = maxOf(if (cpuBroken) origCpu?.shopPrice ?: 0 else 0, targetCap)
                billSinglePart("处理器", deliveredCpu, origCpu, cap)
                if (cpuUpgrade != null) tradeInSlots += ComputerPart.Processor
            }

            // Motherboard
            if (ComputerPart.Motherboard in brokenReqs) {
                val origBoard = snap.parts.firstOrNull { it.slot == ComputerPart.Motherboard }
                billSinglePart("主板", target.parts[ComputerPart.Motherboard], origBoard, origBoard?.shopPrice ?: 0)
            }

            // PSU
            val psuBroken = ComputerPart.PowerSupply in brokenReqs
            if (psuBroken || fixPower) {
                val origPsu = snap.parts.firstOrNull { it.slot == ComputerPart.PowerSupply }
                val neededWatts = target.requiredPowerWatts
                val targetCap = if (fixPower) {
                    Product.entries.filter { it.category == ShopCategory.Power && it.spec.powerWatts >= neededWatts }
                        .minOfOrNull { it.price }
                        ?: Product.entries.filter { it.category == ShopCategory.Power }.maxOf { it.price }
                } else 0
                val cap = maxOf(if (psuBroken) origPsu?.shopPrice ?: 0 else 0, targetCap)
                billSinglePart("电源", target.parts[ComputerPart.PowerSupply], origPsu, cap)
                if (fixPower) tradeInSlots += ComputerPart.PowerSupply
            }

            // Cooler
            val coolerBroken = ComputerPart.Cooler in brokenReqs
            if (coolerBroken || fixCooling) {
                val origCooler = snap.parts.firstOrNull { it.slot == ComputerPart.Cooler }
                val neededWatts = target.cpuThermalDemandWatts
                val targetCap = if (fixCooling) {
                    Product.entries.filter { it.category == ShopCategory.Cooling && it.coolerWatts >= neededWatts }
                        .minOfOrNull { it.price }
                        ?: Product.entries.filter { it.category == ShopCategory.Cooling }.maxOf { it.price }
                } else 0
                val cap = maxOf(if (coolerBroken) origCooler?.shopPrice ?: 0 else 0, targetCap)
                billSinglePart("散热器", target.parts[ComputerPart.Cooler], origCooler, cap)
                if (fixCooling) tradeInSlots += ComputerPart.Cooler
            }

            // Case
            if (caseChange != null) {
                val targetCap = Product.entries.firstOrNull { it.caseStyle == caseChange.targetStyle }?.price ?: 0
                billSinglePart("机箱", target.parts[ComputerPart.Chassis], null, targetCap)
                tradeInSlots += ComputerPart.Chassis
            }

            // RAM (broken or expansion)
            val ramBroken = brokenReqs.any { it in ComputerPart.memorySlots }
            if (ramBroken || ramUpgrade != null) {
                val origRams = snap.parts.filter { it.slot in ComputerPart.memorySlots }
                val healthyIds = origRams.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val brokenIds = origRams.filter { it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val billableSticks = ComputerPart.memorySlots.mapNotNull { target.parts[it] }
                    .filter { it.instanceId == 0L || it.instanceId !in healthyIds }
                val cap = when {
                    ramUpgrade != null && order.budgetCap > 0 -> order.budgetCap
                    ramUpgrade != null -> {
                        val addedGb = (ramUpgrade.minTotalGb - snap.ramTotalGb).coerceAtLeast(16)
                        ((addedGb / 16).coerceAtLeast(1) * Product.HynixDdr5_16G_5600.price * 1.2).roundToInt()
                    }
                    else -> origRams.filter { it.wasBroken }.sumOf { it.shopPrice }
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
                if (ramUpgrade != null) tradeInSlots += ComputerPart.memorySlots
            }

            // Storage (broken or expansion)
            val diskSlots = ComputerPart.diskSlots + ComputerPart.HardDrive
            val diskBroken = brokenReqs.any { it in diskSlots }
            if (diskBroken || storageUpgrade != null) {
                val origDisks = snap.parts.filter { it.slot in diskSlots }
                val healthyIds = origDisks.filter { !it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val brokenIds = origDisks.filter { it.wasBroken && it.instanceId != 0L }.map { it.instanceId }.toSet()
                val billableDisks = diskSlots.mapNotNull { target.parts[it] }
                    .filter { it.instanceId == 0L || it.instanceId !in healthyIds }
                val cap = when {
                    storageUpgrade != null && order.budgetCap > 0 -> order.budgetCap
                    storageUpgrade != null -> (Product.Pro990_2T.price * 1.2).roundToInt()
                    else -> origDisks.filter { it.wasBroken }.sumOf { it.shopPrice }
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
                if (storageUpgrade != null) tradeInSlots += diskSlots
            }
        }

        // Replaced/retired customer parts belong to the shopkeeper at no trade-in cost.
    }

    // Thermal paste consumable charge (¥6) only when order requirements inevitably disturb CPU/Cooler/Board
    if (orderRequiresThermalPaste(order, target)) {
        lines += InvoiceLine("耗材费 · CPU 硅脂", PasteChargePerUse)
    }

    // OS installation fee only when the order genuinely requires installing the OS (reinstall, custom build, replaced boot disk)
    if (orderRequiresOsInstall(order, target)) {
        val osFee = osInstallFee()
        lines += InvoiceLine("系统安装费 (${reputationStars}★)", osFee)
    }

    // Labor fee scaled by current reputation star multiplier
    val labor = laborFeeFor(order.difficulty)
    lines += InvoiceLine("工时费 (${order.difficulty.label} · ${reputationStars}★)", labor)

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
            is OrderRequirement.UpgradeStorage -> true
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
            is OrderRequirement.FixLooseContact -> if (req.slot in pasteSlots) return true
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
    val cpuScore = detectedPart(ComputerPart.Processor)?.let { staticCpuScore(it.product) } ?: 0
    if (cpuScore < snap.cpuStaticScore) return "处理器配置低于原机基线，请勿降级替换。"

    val gpuTotal = ComputerPart.graphicsSlots.indices
        .filter(::graphicsPowered)
        .mapNotNull { parts[ComputerPart.graphicsSlots[it]] }
        .sumOf(::staticGraphicsScore)
    if (gpuTotal < snap.gpuStaticTotalScore) return "显卡配置低于原机基线，请勿降级替换。"

    val ramModules = ComputerPart.memorySlots.mapNotNull(::detectedPart)
    val ramGb = ramModules.sumOf { it.specification.capacityGb }
    val ramScore = staticMemoryScore(ramModules)
    if (ramGb < snap.ramTotalGb || ramScore < snap.ramStaticScore) {
        return "内存总容量或规格低于原机基线（原机 ${snap.ramTotalGb}GB），请勿降级替换。"
    }

    val drives = availableDisks.mapNotNull { slot -> parts[slot]?.let { slot to it } }
    val storageGb = drives.sumOf { it.second.specification.capacityGb }
    val storageScore = staticStorageSummaryScore(drives)
    if (storageGb < snap.storageTotalGb || storageScore < snap.storageStaticScore) {
        return "硬盘总容量或规格低于原机基线，请勿降级替换。"
    }

    if (suppliedPowerWatts < snap.psuWatts) {
        return "电源功率低于原机基线（原机 ${snap.psuWatts}W），请勿降级替换。"
    }
    if (coolerCapacityWatts < snap.coolerWatts) {
        return "散热器压制能力低于原机基线（原机 ${snap.coolerWatts}W），请勿降级替换。"
    }
    val boardPrice = detectedPart(ComputerPart.Motherboard)?.product?.price ?: 0
    if (boardPrice < snap.boardPrice) {
        return "主板档次低于原机基线，请勿降级替换。"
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
        "我跑了个分，结果跟网上查到的同配置分数差了一大截，帮我看看咋回事。",
        "打游戏画面明显卡顿，甚至比朋友那台几年前的低配电脑还要卡。",
        "总觉得这台机器没发挥出应有的实力，一进大型 3D 场景帧率就掉得离谱。",
        "前阵子自己折腾换了硬件，结果现在跑测试分数低得吓人，完全不对劲。",
        "朋友同款显卡跑分比我高出好多，我这台用起来软绵绵的使不上劲。",
        "开高画质玩游戏卡成幻灯片，但也不死机不黑屏，就是慢得让人抓狂。",
        "明明花了不少钱配的电脑，实测性能和网上的评测数据差了快一半。",
        "渲染画面和玩游戏时总感觉被什么东西拖了后腿，性能发挥不出来。",
        "电脑倒是能正常开机进桌面，就是一干重活就卡顿，跑分低得离谱。",
        "感觉整台机器被限速了一样，不管跑啥软件分数都远低于正常水平。",
    )

    internal val coolingShortagePhrasings = listOf(
        "风扇一跑起来呜呜狂转，机箱吹出来的风烫手，干重活时卡得不行。",
        "电脑能正常开机也不关机，但剪视频导出慢得离谱，跑分比同款低太多。",
        "打一会游戏感觉整机都在发烫，帧率越掉越狠，像被热傻了一样。",
        "处理器一满载就觉得特别卡，跑分结果跟网上评测差了老大一截。",
        "机箱里面热烘烘的，开大型软件非常迟钝，感觉压不住这颗芯片。",
        "平时看网页还行，一开渲染或游戏就明显掉速，噪音还特别大。",
        "前阵子换了颗性能强的处理器，结果实际跑分反而没怎么涨，还特别烫。",
        "感觉机器一干重活就喘不过气来，越用越卡，帮我检查下是不是太热了。",
        "测了一下处理器分数低得不正常，风扇转得像起飞一样还是卡。",
        "这电脑满载时候性能掉得太厉害了，摸着机箱侧板都发烫。",
    )

    internal val lowDurabilityGpuPhrasings = listOf(
        "开机主机风扇都在转，就是显示器一直黑屏没信号，不知道是不是显示出毛病了。",
        "昨天玩游戏玩着玩着突然花屏黑掉了，今天再开机屏幕彻底点不亮。",
        "显示器线换了好几根还是提示无信号，主机灯亮着就是不出画面。",
        "电脑能通电，但屏幕一点反应都没有，怀疑里面负责画面的零件坏了。",
        "早上开机屏幕一片漆黑，显示器接笔记本是好的，肯定是主机里面出问题了。",
        "最近玩游戏经常闪退，今天直接彻底没画面了，帮我检修一下。",
        "主机按下开关风扇正常转，可屏幕一直待机黑屏，进不去系统。",
        "这台电脑之前画面偶尔闪烁，现在彻底点不亮显示器了。",
        "帮我看看主机，通电正常但怎么折腾显示器都不亮，急着用。",
        "昨天还好好的，今天开机画面彻底没了，麻烦老板查查哪坏了。",
    )

    internal val lowDurabilityRamPhrasings = listOf(
        "按下开机键风扇转了两下就卡住，屏幕黑着完全进不去，感觉自检都过不了。",
        "电脑开不了机了，通电后黑屏没反应，之前还经常莫名其妙蓝屏死机。",
        "最近开机越来越费劲，今天直接点不亮了，主板自检好像卡死了。",
        "主机通电风扇在转，但键盘灯都不亮，屏幕也一直黑着。",
        "这台机器用得有点久了，现在开机根本进不去，怀疑里面有零件老化坏了。",
        "早上想开电脑写材料，按了开关除了风扇响啥反应都没有。",
        "电脑突然彻底趴窝了，通电后既没画面也没动静，帮我排查一下。",
        "之前运行软件老报错，今天开机直接卡死黑屏，麻烦老板看看。",
        "开机黑屏进不去，键盘鼠标都不通电，感觉是核心件出问题了。",
        "老机器突然点不亮了，通电有声音但屏幕一直是黑的。",
    )

    internal val lowDurabilityDrivePhrasings = listOf(
        "开机半天进不去桌面，一直提示找不到启动设备，感觉存储出问题了。",
        "昨天拷贝文件特别慢，今天开机直接认不到硬盘，进不了系统了。",
        "电脑通电有画面，但卡在启动界面说找不到盘，麻烦帮我修好。",
        "老硬盘用了好几年，今天开机直接识别不到了，帮我处理一下顺便装好系统。",
        "开机报错说没有可启动的存储，里面本来有系统的，突然就读不出来了。",
        "系统彻底进不去，自检完就提示缺启动盘，估计盘挂了。",
        "电脑亮屏了但一直停在报错画面，说检测不到系统盘。",
        "之前读取文件老卡顿，今天直接彻底读不到盘了，帮我修一下。",
        "开机找不到系统，感觉是存资料的那块盘寿终正寝了。",
        "能亮屏但进不了桌面，提示没有可用启动盘，老板帮我看看。",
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

    internal fun upgradeRamPhrasings(gb: Int): List<String> = listOf(
        "平时开十几个网页加办公软件就卡顿，想把内存扩到至少 ${gb}GB。",
        "剪辑视频素材一多就提示内存不足，帮我升级到 ${gb}GB 以上。",
        "打大型网游后台挂个语音和浏览器就爆内存，想要至少 ${gb}GB 内存。",
        "顺便帮我加点内存，总容量达到 ${gb}GB 就够我流畅多开了。",
        "现在内存太小动不动就卡死，麻烦帮我扩充到至少 ${gb}GB。",
        "做设计开大图特别吃内存，希望整机内存能升级到 ${gb}GB 以上。",
        "电脑多开几个程序就转圈圈，帮我把内存升到 ${gb}GB 吧。",
        "想让机器多任务更顺滑些，顺手把内存加到至少 ${gb}GB。",
        "最近要跑虚拟机，原有内存捉襟见肘，请帮我加到 ${gb}GB 以上。",
        "朋友说我这台电脑内存太寒酸了，帮我一步到位升到 ${gb}GB。",
    )

    internal fun upgradeStoragePhrasings(gb: Int): List<String> = listOf(
        "硬盘空间全红了，新游戏更新包都下不了，帮我扩到至少 ${gb / 1000}TB。",
        "平时拍的照片和视频太多，存不下啦，总硬盘容量想扩到 ${gb / 1000}TB 以上。",
        "电脑天天弹窗提示磁盘空间不足，麻烦帮我把存储升到至少 ${gb / 1000}TB。",
        "装了三个大型游戏盘就满了，帮我把总硬盘容量扩充到 ${gb / 1000}TB。",
        "工作素材越攒越多，想顺便把硬盘总容量加到 ${gb / 1000}TB 以上。",
        "原来的硬盘太小根本不够存东西，帮我扩容到至少 ${gb / 1000}TB。",
        "懒得老是删文件腾空间了，请帮我把整机硬盘升到 ${gb / 1000}TB。",
        "顺手加点硬盘空间吧，总容量够 ${gb / 1000}TB 就安心了。",
        "下载电影和游戏总提示空间不够，希望总容量能达到 ${gb / 1000}TB 以上。",
        "硬盘快塞爆了，老板帮忙扩容一下，至少凑够 ${gb / 1000}TB。",
    )

    internal fun upgradeGpuPhrasings(label: String): List<String> = listOf(
        "最近想玩新出的 3A 大作，旧显卡带不动，帮我换张至少 ${label} 级别的显卡。",
        "高画质游戏帧率太低了，想升级一块性能至少达到 ${label} 档次的独显。",
        "原来那块显卡玩游戏糊得不行，顺便帮我换张 ${label} 或更强的显卡吧。",
        "朋友拉我开黑，我这显卡进图慢还掉帧，请帮我升到 ${label} 以上级别。",
        "准备换高刷显示器，显卡得跟上，帮我配一块不低于 ${label} 档次的。",
        "做 3D 渲染和玩游戏都嫌显卡太弱，想升级到至少 ${label} 级别。",
        "预算够用，麻烦帮我把显卡换强一点，至少要 ${label} 这个档次。",
        "旧显卡已经跟不上新游戏节奏了，帮我换一张 ${label} 或更高规格的。",
        "画质开高就卡成狗，求老板帮我升级一块至少 ${label} 级别的显卡。",
        "想畅玩主流大作，显卡至少得升级到 ${label} 档次才行。",
    )

    internal fun upgradeCpuPhrasings(label: String): List<String> = listOf(
        "平时剪视频和多开软件处理太慢，想把处理器升到至少 ${label} 档次。",
        "感觉现在这颗处理器拖后腿了，帮我换一颗至少 ${label} 级别以上的。",
        "编译代码和导出视频等得花儿都谢了，麻烦升级到 ${label} 或更强的处理器。",
        "网游团战人一多帧率就暴跌，朋友说该换颗好点的处理器，至少 ${label} 档次吧。",
        "想让整机运算速度提个档次，处理器请帮我换到 ${label} 以上水平。",
        "原来这颗处理器多任务太吃力，顺便帮我升级到至少 ${label} 级别。",
        "干重活时处理器老是跑满卡顿，老板帮忙换颗 ${label} 或更强的。",
        "处理器用着明显力不从心了，想升级成至少 ${label} 档次的型号。",
        "想一步到位解决算力瓶颈，请帮我把处理器换到 ${label} 以上级别。",
        "顺手给处理器升个级吧，性能别低于 ${label} 档次就行。",
    )

    internal fun changeCasePhrasings(style: CaseStyle): List<String> {
        val styleName = caseStyleLabel(style)
        return listOf(
            "旧机箱看腻了，想换个${styleName}机箱摆桌面上看着舒服。",
            "刚重新布置了书桌，顺便帮我把整机挪到一个${styleName}机箱里。",
            "原来机箱颜值实在太普通，麻烦帮我换成${styleName}那款。",
            "喜欢${styleName}的质感，老板帮忙把这套配置搬进${styleName}机箱吧。",
            "想给电脑换个新造型，机箱请帮我换成${styleName}风格的。",
            "朋友推荐了${styleName}机箱，麻烦顺便帮我更换一下外壳。",
            "家里装修偏简约，旧箱子太违和了，想换个${styleName}机箱。",
            "顺手做个机箱迁徙，把里面的配件全装到${styleName}机箱里就行。",
            "旧机箱划痕太多不好看，帮我换成全新的${styleName}机箱吧。",
            "看中了${styleName}机箱的外观，麻烦老板帮忙换壳装好。",
        )
    }

    internal val hardVagueDiagnosisPhrasings = listOf(
        "这台电脑最近彻底没法用了，毛病一堆干啥都不顺，麻烦老板里里外外全查一遍修好。",
        "朋友送我的旧主机，听说问题不少，我也搞不清哪坏了，请你全面体检彻底弄好。",
        "前阵子折腾完就各种出状况，开机、性能、温度感觉都不对劲，老板帮我全盘排查修复。",
        "公司淘汰下来的工作站，一直没人维护，现在完全用不了，麻烦彻底检修恢复满血状态。",
        "我实在看不懂电脑硬件，反正现在又不好开又卡，拜托老板帮我从头到尾排查解决。",
        "这机器最近越来越不对劲，各种小毛病攒一块了，麻烦做个深度体检全部修妥。",
        "搬完工作室之后这台主力机就彻底罢工了，不知道坏了几个地方，请帮我全部查清修好。",
        "买回来自己乱改了一通，现在彻底整不明白了，交给你全权排查恢复正常。",
        "电脑状态一塌糊涂，既进不去也不流畅，麻烦专业排查一下把所有隐患都清掉。",
        "这台主机以前很好用，最近突然毛病全爆发了，请你仔细检测把问题一次解决干净。",
    )

    internal fun customBuildBenchmarkPhrasings(targetText: String): List<String> = listOf(
        "我想从零配一台新主机，品牌不限，只要实测${targetText}，供电散热稳妥就行。",
        "打算重新装一台主力电脑，老板按你经验搭配，验收标准就看${targetText}。",
        "帮我从头组装一台高性价比整机，唯一硬指标是跑分达到${targetText}。",
        "新工作室缺一台干活的机器，请从零配齐装好，要求跑分满足${targetText}。",
        "我不太懂具体型号，直接从零帮我攒一台能跑出${targetText}的整机吧。",
        "准备换新电脑玩大作兼剪辑，从零装一台，测试时能达到${targetText}就立刻结账。",
        "想定制一台稳定不降频的新机，配件你自由发挥，只要实测${targetText}。",
        "需要一台全新组装机，不做冤大头但性能要扎实，验机标准是${targetText}。",
        "老板帮我从零配一台主机吧，装好系统测完能跑出${targetText}就收货。",
        "朋友介绍来的，想从头装一台强力电脑，只要最终跑分达成${targetText}。",
    )

    internal fun upgradeBenchmarkPhrasings(targetText: String): List<String> = listOf(
        "这台旧电脑我不想整台扔掉，帮我针对性升级排查一下，让它实测达到${targetText}。",
        "原有主机性能不够用了，老板帮我升级改造，验收时只要能跑出${targetText}。",
        "想给手头这台机器续命提速，配件怎么换你定，最终跑分满足${targetText}就行。",
        "这台老机器现在跑分太低，麻烦帮我把瓶颈补齐并升级，目标达到${targetText}。",
        "客户发来旧机要求魔改升级，不限更换哪些零件，确保实测稳定达到${targetText}。",
        "工作需求涨了，想在现有主机基础上升级，跑分测试达到${targetText}就完美。",
        "帮我看看这台电脑怎么升级最合适，把隐患修好并且跑分冲到${targetText}。",
        "不想重新买整套，就在我这台机器上升级部件，验收要求是${targetText}。",
        "这台主机底子还在，麻烦帮我升级并调校好，实测跑分达到${targetText}。",
        "旧机卡顿跟不上新软件了，请你帮我改造升级到实测${targetText}的水平。",
    )

    private fun caseStyleLabel(style: CaseStyle): String = when (style) {
        CaseStyle.White -> "纯白"
        CaseStyle.North -> "胡桃木炭黑"
        CaseStyle.Blue -> "海蓝网孔"
        CaseStyle.Gold -> "黑金"
        CaseStyle.Gray -> "深灰简约"
    }

    fun generateBoard(session: RepairSession, seed: Int): List<WorkshopOrder> {
        val baseId = seed * 10
        val usedCustomers = (session.activeOrders.map { it.customerName } +
            session.availableOrders.map { it.customerName }).toMutableSet()
        val easy = if (session.balance < 0) {
            generateZeroCostFallback(session, baseId + 1, Random(seed * 997 + 11), usedCustomers)
        } else {
            generateEasy(session, baseId + 1, Random(seed * 997 + 11), usedCustomers)
        }
        return listOf(
            easy,
            generateMedium(session, baseId + 2, Random(seed * 997 + 37), usedCustomers),
            generateHard(session, baseId + 3, Random(seed * 997 + 73), usedCustomers),
        )
    }

    /**
     * When balance < 0, guarantees a zero-cost executable order:
     * 1. Loose contact re-seat (always executable with starter screwdriver; highest priority)
     * 2. Reinstall OS (ONLY if player hasSystemUsb)
     * 3. Thermal paste (ONLY if pasteUsesRemaining > 0)
     */
    private fun generateZeroCostFallback(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val builder = BuildComposer.entryBuild(id, rng)
        val options = mutableListOf("loose")
        if (session.hasSystemUsb) options += "reinstall"
        if (session.pasteUsesRemaining > 0) options += "paste"
        val choice = if (options.size == 1 || rng.nextInt(100) < 55) "loose" else options[rng.nextInt(options.size)]
        val reqs = mutableListOf<OrderRequirement>()
        val desc: String
        val title: String
        when (choice) {
            "paste" -> {
                builder.clearCpuPaste()
                reqs += OrderRequirement.ApplyThermalPaste
                desc = pastePhrasings[rng.nextInt(pastePhrasings.size)]
                title = "开机秒断电排查"
            }
            "reinstall" -> {
                builder.setDiskBlank()
                reqs += OrderRequirement.ReinstallSystem
                desc = reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                title = "无法进入系统修复"
            }
            else -> {
                val looseSlot = listOf(ComputerPart.GraphicsCard, ComputerPart.MemoryLeft, ComputerPart.GraphicsCable)[rng.nextInt(3)]
                builder.setLoose(looseSlot)
                reqs += OrderRequirement.FixLooseContact(looseSlot)
                desc = looseContactPhrasings[rng.nextInt(looseContactPhrasings.size)]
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
            description = desc,
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }

    private fun generateEasy(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val builder = BuildComposer.entryBuild(id, rng)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        var budgetCap = 0
        val title: String

        val pasteCost = if (session.pasteUsesRemaining > 0) 0 else ShopTool.ThermalPaste.price
        val candidates = buildList {
            add("loose")
            if (session.hasSystemUsb) add("reinstall")
            if (session.balance >= pasteCost) add("paste")
            if (session.balance >= pasteCost + Product.SamsungDdr4_16G_3200.price) add("paste_ram")
            if (session.balance >= Product.Rx6600.price) add("broken_gpu")
            if (session.balance >= Product.Rx7700Xt.price) add("broken_upgrade_gpu")
            if (session.hasPowerMeter && session.balance >= Product.Psu650Gold.price) add("power")
            if (session.hasThermalMeter && session.balance >= Product.CoolerAk620.price) add("cooling")
        }
        val chosen = candidates[rng.nextInt(candidates.size)]

        when (chosen) {
            "power" -> {
                builder.setPart(ComputerPart.Processor, Product.I7_13700K, hasPaste = true)
                builder.setPart(ComputerPart.Cooler, Product.CoolerAk620)
                builder.setPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                reqs += OrderRequirement.FixPowerShortage
                clauses += powerShortagePhrasings[rng.nextInt(powerShortagePhrasings.size)]
                title = "性能异常排查"
            }
            "cooling" -> {
                builder.setPart(ComputerPart.Processor, Product.I7_13700K, hasPaste = true)
                builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                builder.setPart(ComputerPart.PowerSupply, Product.Psu750Gold)
                reqs += OrderRequirement.FixCoolingShortage
                clauses += coolingShortagePhrasings[rng.nextInt(coolingShortagePhrasings.size)]
                title = "高负载掉速排查"
            }
            "broken_upgrade_gpu" -> {
                if (!session.hasPowerMeter) builder.setPart(ComputerPart.PowerSupply, Product.Psu750Gold)
                builder.setBrokenPart(ComputerPart.GraphicsCard, Product.Rx6600)
                reqs += OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)
                reqs += OrderRequirement.UpgradeGpu(staticGraphicsScore(Product.Rx7700Xt.newPart()), "RX 7700 XT", Product.Rx7700Xt.price)
                clauses += lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
                clauses += upgradeGpuPhrasings("RX 7700 XT").let { it[rng.nextInt(it.size)] }
                title = "黑屏检修与显卡升级"
            }
            "paste_ram" -> {
                builder.setPart(ComputerPart.Processor, Product.I5_12400F, hasPaste = false)
                reqs += OrderRequirement.ApplyThermalPaste
                reqs += OrderRequirement.UpgradeRam(32)
                clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                clauses += upgradeRamPhrasings(32).let { it[rng.nextInt(it.size)] }
                budgetCap = (Product.SamsungDdr4_16G_3200.price * 1.2).roundToInt()
                title = "自动断电与内存升级"
            }
            "paste" -> {
                builder.setPart(ComputerPart.Processor, Product.I5_12400F, hasPaste = false)
                reqs += OrderRequirement.ApplyThermalPaste
                clauses += pastePhrasings[rng.nextInt(pastePhrasings.size)]
                title = "开机秒断电排查"
            }
            "reinstall" -> {
                builder.setDiskBlank()
                reqs += OrderRequirement.ReinstallSystem
                clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                title = "无法进入系统修复"
            }
            "broken_gpu" -> {
                builder.setBrokenPart(ComputerPart.GraphicsCard, Product.Rx6600)
                reqs += OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)
                clauses += lowDurabilityGpuPhrasings[rng.nextInt(lowDurabilityGpuPhrasings.size)]
                title = "黑屏点不亮维修"
            }
            else -> {
                val looseSlot = listOf(ComputerPart.GraphicsCard, ComputerPart.MemoryLeft, ComputerPart.GraphicsCable)[rng.nextInt(3)]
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
        val builder = BuildComposer.midBuild(id, rng)
        val reqs = mutableListOf<OrderRequirement>()
        val clauses = mutableListOf<String>()
        var budgetCap = 0

        val faultCandidates = mutableListOf<String>().apply {
            add("paste")
            add("loose")
            add("dead_ram")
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
                    builder.setDiskBlank()
                    reqs += OrderRequirement.ReinstallSystem
                    clauses += reinstallOsPhrasings[rng.nextInt(reinstallOsPhrasings.size)]
                }
                "dead_ram" -> {
                    builder.setBrokenPart(ComputerPart.MemoryLeft, Product.SamsungDdr5_16G_4800)
                    reqs += OrderRequirement.FixLowDurability(ComputerPart.MemoryLeft)
                    clauses += lowDurabilityRamPhrasings[rng.nextInt(lowDurabilityRamPhrasings.size)]
                }
                "dead_drive" -> {
                    builder.setBrokenPart(ComputerPart.SolidStateDrive, Product.Samsung990Evo_1T, system = DiskSystem.Original)
                    reqs += OrderRequirement.FixLowDurability(ComputerPart.SolidStateDrive)
                    clauses += lowDurabilityDrivePhrasings[rng.nextInt(lowDurabilityDrivePhrasings.size)]
                }
                "power" -> {
                    builder.setPart(ComputerPart.Processor, Product.I7_13700K, hasPaste = builder.cpuHasPaste)
                    builder.setPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                    builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                    reqs += OrderRequirement.FixPowerShortage
                    clauses += powerShortagePhrasings[rng.nextInt(powerShortagePhrasings.size)]
                }
                "cooling" -> {
                    builder.setPart(ComputerPart.Processor, Product.I7_14700K, hasPaste = builder.cpuHasPaste)
                    builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                    reqs += OrderRequirement.FixCoolingShortage
                    clauses += coolingShortagePhrasings[rng.nextInt(coolingShortagePhrasings.size)]
                }
            }
        }

        val upgradeRoll = if ("power" in chosenFaults) listOf(0, 1, 3, 4)[rng.nextInt(4)] else rng.nextInt(5)
        when (upgradeRoll) {
            0 -> {
                reqs += OrderRequirement.UpgradeRam(32)
                clauses += upgradeRamPhrasings(32).let { it[rng.nextInt(it.size)] }
                val base = if ("dead_ram" in chosenFaults) Product.HynixDdr5_16G_5600.price * 2 else Product.HynixDdr5_16G_5600.price
                budgetCap = (base * 1.2).roundToInt()
            }
            1 -> {
                reqs += OrderRequirement.UpgradeStorage(2000)
                clauses += upgradeStoragePhrasings(2000).let { it[rng.nextInt(it.size)] }
                budgetCap = (Product.Pro990_2T.price * 1.2).roundToInt()
            }
            2 -> {
                if (!session.hasPowerMeter) builder.setPart(ComputerPart.PowerSupply, Product.Focus850White)
                reqs += OrderRequirement.UpgradeGpu(staticGraphicsScore(Product.Rtx4070Super.newPart()), "RTX 4070 SUPER", Product.Rtx4070Super.price)
                clauses += upgradeGpuPhrasings("RTX 4070 SUPER").let { it[rng.nextInt(it.size)] }
            }
            3 -> {
                if (!session.hasPowerMeter) builder.setPart(ComputerPart.PowerSupply, Product.Focus850White)
                if (!session.hasThermalMeter) builder.setPart(ComputerPart.Cooler, Product.CoolerFrozen240)
                reqs += OrderRequirement.UpgradeCpu(staticCpuScore(Product.I7_13700K), "i7-13700K", Product.I7_13700K.price)
                clauses += upgradeCpuPhrasings("i7-13700K").let { it[rng.nextInt(it.size)] }
            }
            else -> {
                val targetStyle = CaseStyle.entries.filterNot { it == builder.caseStyle }.let { it[rng.nextInt(it.size)] }
                reqs += OrderRequirement.ChangeCase(targetStyle)
                clauses += changeCasePhrasings(targetStyle).let { it[rng.nextInt(it.size)] }
            }
        }

        val (stored, snap) = builder.buildWithSnapshot()
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Medium,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = "综合检修与升级",
            description = clauses.joinToString(" "),
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
            budgetCap = budgetCap,
        )
    }

    private fun generateHard(
        session: RepairSession,
        id: Int,
        rng: Random,
        usedCustomers: MutableSet<String>,
    ): WorkshopOrder {
        val customer = pickCustomer(rng, usedCustomers)
        val modes = buildList {
            if (session.hasSystemUsb) {
                add("custom_build")
                add("upgrade_bench")
            }
            add("vague")
        }
        return when (modes[rng.nextInt(modes.size)]) {
            "custom_build" -> generateHardCustomBuild(id, customer, rng)
            "upgrade_bench" -> generateHardUpgradeBenchmark(session, id, customer, rng)
            else -> generateHardVagueDiagnosis(session, id, customer, rng)
        }
    }

    private fun generateHardCustomBuild(id: Int, customer: String, rng: Random): WorkshopOrder {
        val reqs = mutableListOf<OrderRequirement>()
        val targetParts = mutableListOf<String>()
        val referenceCost: Int

        when (rng.nextInt(3)) {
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
            else -> {
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Overall, 20_000)
                reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Storage, 4_200)
                targetParts += "整机综合跑分 ≥ 20000 且硬盘跑分 ≥ 4200"
                referenceCost = 15_500
            }
        }
        val extraStyle = if (rng.nextBoolean()) {
            val style = CaseStyle.entries[rng.nextInt(CaseStyle.entries.size)]
            reqs += OrderRequirement.ChangeCase(style)
            " " + changeCasePhrasings(style).let { it[rng.nextInt(it.size)] }
        } else ""

        val desc = customBuildBenchmarkPhrasings(targetParts.joinToString("、")).let { it[rng.nextInt(it.size)] } + extraStyle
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
            budgetCap = (referenceCost * 1.2).roundToInt(),
        )
    }

    private fun generateHardUpgradeBenchmark(session: RepairSession, id: Int, customer: String, rng: Random): WorkshopOrder {
        val builder = BuildComposer.midBuild(id, rng)
        val reqs = mutableListOf<OrderRequirement>()
        val targetText: String
        var referenceCost = 0

        if (!session.hasPowerMeter) builder.setPart(ComputerPart.PowerSupply, Product.Focus850White)
        if (!session.hasThermalMeter) builder.setPart(ComputerPart.Cooler, Product.CoolerFrozen240)

        if (rng.nextBoolean()) {
            reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Graphics, 22_000)
            targetText = "显卡跑分 ≥ 22000"
            referenceCost += Product.RogRtx4070TiWhite.price
        } else {
            reqs += OrderRequirement.ReachBenchmark(BenchmarkMetric.Overall, 17_500)
            targetText = "整机综合跑分 ≥ 17500"
            referenceCost += Product.Rtx4070Super.price + Product.I7_13700K.price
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
        val desc = upgradeBenchmarkPhrasings(targetText).let { it[rng.nextInt(it.size)] }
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
            budgetCap = (referenceCost * 1.2).roundToInt(),
        )
    }

    private fun generateHardVagueDiagnosis(session: RepairSession, id: Int, customer: String, rng: Random): WorkshopOrder {
        val builder = BuildComposer.midBuild(id, rng)
        val reqs = mutableListOf<OrderRequirement>()

        val pool = mutableListOf("paste", "loose", "dead_gpu")
        if (session.hasSystemUsb) pool += "reinstall"
        if (session.hasPowerMeter) pool += "power"
        if (session.hasThermalMeter) pool += "cooling"
        val count = (2 + rng.nextInt(3)).coerceAtMost(pool.size)
        val chosen = pool.shuffled(rng).take(count)
        for (fault in chosen) {
            when (fault) {
                "paste" -> {
                    builder.clearCpuPaste()
                    reqs += OrderRequirement.ApplyThermalPaste
                }
                "loose" -> {
                    val slot = if (rng.nextBoolean()) ComputerPart.MemoryLeft else ComputerPart.GraphicsCable
                    builder.setLoose(slot)
                    reqs += OrderRequirement.FixLooseContact(slot)
                }
                "reinstall" -> {
                    builder.setDiskBlank()
                    reqs += OrderRequirement.ReinstallSystem
                }
                "dead_gpu" -> {
                    if ("power" !in chosen) {
                        builder.setBrokenPart(ComputerPart.GraphicsCard, Product.Rtx3060)
                    }
                    reqs += OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)
                }
                "power" -> {
                    builder.setPart(ComputerPart.Processor, Product.I7_13700K, hasPaste = builder.cpuHasPaste)
                    if ("dead_gpu" in chosen) {
                        builder.setBrokenPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                    } else {
                        builder.setPart(ComputerPart.GraphicsCard, Product.RogRtx4070TiWhite)
                    }
                    builder.setPart(ComputerPart.PowerSupply, Product.Psu500Bronze)
                    reqs += OrderRequirement.FixPowerShortage
                }
                "cooling" -> {
                    builder.setPart(ComputerPart.Processor, Product.I7_14700K, hasPaste = builder.cpuHasPaste)
                    builder.setPart(ComputerPart.Cooler, Product.CoolerAxp90)
                    reqs += OrderRequirement.FixCoolingShortage
                }
            }
        }

        val (stored, snap) = builder.buildWithSnapshot()
        val desc = hardVagueDiagnosisPhrasings[rng.nextInt(hardVagueDiagnosisPhrasings.size)]
        return WorkshopOrder(
            id = id,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.RepairOrUpgrade,
            customerName = customer,
            title = "疑难杂症全盘排查",
            description = desc,
            requirements = reqs,
            customerBuild = stored,
            originalSnapshot = snap,
        )
    }
}

private class BuildComposer(
    private val orderId: Int,
    private val rng: Random,
    val caseStyle: CaseStyle,
    private val parts: MutableMap<ComputerPart, HardwarePart>,
    private val preferredDisk: ComputerPart,
) {
    val cpuHasPaste: Boolean get() = parts[ComputerPart.Processor]?.hasPaste == true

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
        private val cases = listOf(
            Product.Frame4000D, Product.NorthWalnut, Product.Air903Blue, Product.H5FlowGold, Product.PureBaseGray,
        )

        private fun makePart(orderId: Int, rng: Random, slot: ComputerPart, product: Product, system: DiskSystem = DiskSystem.Blank, hasPaste: Boolean = false): HardwarePart =
            product.newPart().copy(
                durability = if (slot.hasDurability) rng.nextInt(50, 101) else 100,
                system = system,
                hasPaste = hasPaste,
                instanceId = orderId * 100L + slot.ordinal + 1L,
            )

        fun entryBuild(orderId: Int, rng: Random): BuildComposer {
            val caseProduct = cases[rng.nextInt(cases.size)]
            val map = linkedMapOf(
                ComputerPart.Chassis to makePart(orderId, rng, ComputerPart.Chassis, caseProduct),
                ComputerPart.SidePanel to makePart(orderId, rng, ComputerPart.SidePanel, caseProduct),
                ComputerPart.Motherboard to makePart(orderId, rng, ComputerPart.Motherboard, Product.MortarB760M),
                ComputerPart.Processor to makePart(orderId, rng, ComputerPart.Processor, Product.I5_12400F, hasPaste = true),
                ComputerPart.Cooler to makePart(orderId, rng, ComputerPart.Cooler, Product.CoolerAx120),
                ComputerPart.MemoryLeft to makePart(orderId, rng, ComputerPart.MemoryLeft, Product.SamsungDdr4_16G_3200),
                ComputerPart.SolidStateDrive to makePart(orderId, rng, ComputerPart.SolidStateDrive, Product.WdSn580_1T, system = DiskSystem.Original),
                ComputerPart.PowerSupply to makePart(orderId, rng, ComputerPart.PowerSupply, Product.Psu650Gold),
                ComputerPart.GraphicsCard to makePart(orderId, rng, ComputerPart.GraphicsCard, Product.Rtx3060),
                ComputerPart.MotherboardCable to makePart(orderId, rng, ComputerPart.MotherboardCable, Product.BoardLeadBlack),
                ComputerPart.GraphicsCable to makePart(orderId, rng, ComputerPart.GraphicsCable, Product.VideoLeadBlack),
            )
            return BuildComposer(orderId, rng, caseProduct.caseStyle ?: CaseStyle.White, map, ComputerPart.SolidStateDrive)
        }

        fun midBuild(orderId: Int, rng: Random): BuildComposer {
            val caseProduct = cases[rng.nextInt(cases.size)]
            val map = linkedMapOf(
                ComputerPart.Chassis to makePart(orderId, rng, ComputerPart.Chassis, caseProduct),
                ComputerPart.SidePanel to makePart(orderId, rng, ComputerPart.SidePanel, caseProduct),
                ComputerPart.Motherboard to makePart(orderId, rng, ComputerPart.Motherboard, Product.RogZ790A),
                ComputerPart.Processor to makePart(orderId, rng, ComputerPart.Processor, Product.I5_13600KF, hasPaste = true),
                ComputerPart.Cooler to makePart(orderId, rng, ComputerPart.Cooler, Product.CoolerAk620),
                ComputerPart.MemoryLeft to makePart(orderId, rng, ComputerPart.MemoryLeft, Product.HynixDdr5_16G_5600),
                ComputerPart.SolidStateDrive to makePart(orderId, rng, ComputerPart.SolidStateDrive, Product.Samsung990Evo_1T, system = DiskSystem.Original),
                ComputerPart.PowerSupply to makePart(orderId, rng, ComputerPart.PowerSupply, Product.Psu750Gold),
                ComputerPart.GraphicsCard to makePart(orderId, rng, ComputerPart.GraphicsCard, Product.Rtx4060),
                ComputerPart.MotherboardCable to makePart(orderId, rng, ComputerPart.MotherboardCable, Product.BoardLead),
                ComputerPart.GraphicsCable to makePart(orderId, rng, ComputerPart.GraphicsCable, Product.VideoLead),
            )
            return BuildComposer(orderId, rng, caseProduct.caseStyle ?: CaseStyle.White, map, ComputerPart.SolidStateDrive)
        }
    }
}
