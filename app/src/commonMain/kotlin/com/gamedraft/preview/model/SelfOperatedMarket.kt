package com.gamedraft.preview

import kotlin.math.roundToInt
import kotlin.random.Random

internal const val SelfSalePityStepPercent = 15

internal data class SelfOperatedListing(
    val id: Int,
    val computer: StoredComputer,
    val unsoldChecks: Int = 0,
) {
    fun effectiveSaleChance(baseChancePercent: Int): Int =
        (baseChancePercent + unsoldChecks * SelfSalePityStepPercent).coerceIn(0, 100)
}

internal sealed interface SelfOperatedSource {
    data class Bench(val benchIndex: Int) : SelfOperatedSource
    data class Inventory(val itemId: Int) : SelfOperatedSource
}

internal data class SelfOperatedPricing(
    val premiumBaseCost: Int,
    val overkillBaseCost: Int,
    val pasteFee: Int,
    val laborFee: Int,
    val finalPrice: Int,
    val saleChancePercent: Int,
    val giveawayXp: Int,
    val giveawayCappedByBudget: Boolean,
)

internal data class SelfSaleRecord(
    val name: String,
    val price: Int,
)

internal data class GiveawayResult(
    val pcName: String,
    val xpEarned: Int,
    val referencePrice: Int,
    val cappedByBudget: Boolean,
)

internal data class SelfOperatedCandidate(
    val source: SelfOperatedSource,
    val locationLabel: String,
    val pcName: String,
    val specsSummary: String,
    val computer: StoredComputer,
    val error: String?,
    val pricing: SelfOperatedPricing,
)

internal fun StoredComputer.selfOperatedName(): String {
    val caseModel = parts[ComputerPart.Chassis]?.product?.model ?: "自组整机"
    val gpu = ComputerPart.graphicsSlots.firstNotNullOfOrNull { parts[it]?.product?.model }
    val shortGpu = gpu?.removePrefix("MSI ")?.removePrefix("ASUS DUAL ")
        ?.removePrefix("ROG STRIX ")?.removePrefix("NVIDIA ")
        ?.removePrefix("Sapphire PULSE ")?.removePrefix("Sapphire PURE ")
        ?.removePrefix("Sapphire NITRO+ ")?.removePrefix("AMD Radeon ")
    return if (shortGpu != null) "$caseModel · $shortGpu" else caseModel
}

internal fun StoredComputer.selfOperatedSummary(): String {
    val cpu = parts[ComputerPart.Processor]?.product?.model
        ?.removePrefix("Intel Core ")?.removePrefix("AMD Ryzen ")?.let {
            if (parts[ComputerPart.Processor]?.product?.model?.startsWith("AMD") == true) "R$it" else it
        } ?: "无 CPU"
    val gpu = ComputerPart.graphicsSlots.firstNotNullOfOrNull { parts[it]?.product?.model }
        ?.removePrefix("MSI ")?.removePrefix("ASUS DUAL ")?.removePrefix("ROG STRIX ")
        ?.removePrefix("NVIDIA ")?.removePrefix("Sapphire PULSE ")?.removePrefix("Sapphire PURE ")
        ?.removePrefix("Sapphire NITRO+ ")?.removePrefix("AMD Radeon ") ?: "无显卡"
    val bestScore = benchmarkRecord?.bestOverall?.takeIf { it > 0 }?.let { "跑分 $it" } ?: "未跑分"
    return "$cpu / $gpu · $bestScore"
}

private fun RepairSession.simulateComputer(computer: StoredComputer): RepairSession =
    RepairSession(
        assembly = computer.assembly,
        parts = computer.parts,
        preferredDisk = computer.preferredDisk,
        reputationStars = reputationStars,
        hasSystemUsb = hasSystemUsb,
        studioLevel = studioLevel,
    )

internal fun RepairSession.validateSelfOperated(
    computer: StoredComputer,
    isOwnerSource: Boolean,
): String? {
    if (!isOwnerSource || computer.ownerOrderId != null || computer.ownerCustomerName != null) {
        return "仅支持提交店主自营主机，不可提交进行中的客户订单主机。"
    }
    if (!hasSystemUsb) {
        return "需先在「商城 → 工具」购买系统 U 盘，安装系统并完成跑分后方可提交。"
    }
    val sim = simulateComputer(computer)
    if (sim.chassis == null) {
        return "主机缺少机箱，无法提交。"
    }
    if (!sim.assembly.isInstalled(ComputerPart.SidePanel)) {
        return "机箱侧板尚未装回，请先装好配套侧板并拧紧螺丝。"
    }
    if (sim.assembly.installed.any { sim.assembly.screwsRemaining(it) < it.screws.size }) {
        return "还有部件或侧板的螺丝未拧紧固定。"
    }
    if (sim.parts.values.any { it.looseContact }) {
        return "存在接触不良部件，请重新拔插后再提交。"
    }
    for ((slot, part) in sim.parts) {
        if (slot.hasDurability && part.durability < 80) {
            return "所有带耐久属性的配件均须达到 80 及以上（当前 ${slot.label} 耐久 ${part.durability}）。"
        }
    }
    if (sim.firstStartupFailure() != null) {
        return "主机无法正常开机进入桌面，请先检查连接并安装系统。"
    }
    if (!sim.coolingAvailable) {
        return "散热器或 CPU 硅脂尚未安装妥当，存在过热断电隐患。"
    }
    if (!sim.hasEnoughPower) {
        return "整机供电不足（需求 ${sim.requiredPowerWatts}W，当前 ${sim.suppliedPowerWatts}W），无法提交。"
    }
    if (!sim.hasEnoughCooling) {
        return "散热压制不足（CPU 发热 ${sim.cpuThermalDemandWatts}W，散热器 ${sim.coolerCapacityWatts}W），无法提交。"
    }
    if (!computer.bootVerified) {
        return "请先进入「开机检测」完成一次有效开机验机后再提交。"
    }
    if (computer.benchmarkRecord == null || !computer.benchmarkRecord.hasRun) {
        return "请先在虚拟桌面至少运行一次硬件跑分测试后再提交。"
    }
    return null
}

internal fun RepairSession.calculateSelfOperatedPricing(computer: StoredComputer): SelfOperatedPricing {
    val sim = simulateComputer(computer)
    var premiumBase = 0
    var overkillBase = 0

    // Chassis (SidePanel comes with Chassis, never double-counted)
    sim.detectedPart(ComputerPart.Chassis)?.product?.price?.let { premiumBase += it }

    // Motherboard
    val boardWorking = sim.detectedPart(ComputerPart.Motherboard)
    boardWorking?.product?.price?.let { premiumBase += it }

    // Processor
    sim.detectedPart(ComputerPart.Processor)?.product?.price?.let { premiumBase += it }

    // Working RAM modules
    for (slot in ComputerPart.memorySlots) {
        sim.detectedPart(slot)?.product?.price?.let { premiumBase += it }
    }

    // Connected working storage drives only (unwired SATA drives excluded)
    val connectedDisks = sim.availableDisks
    for (slot in connectedDisks) {
        sim.parts[slot]?.product?.price?.let { premiumBase += it }
    }

    // Single primary powered GPU only (extra secondary GPUs and unpowered GPUs excluded)
    val primaryGpuIndex = ComputerPart.graphicsSlots.indices.firstOrNull { sim.graphicsPowered(it) }
    if (primaryGpuIndex != null) {
        sim.parts[ComputerPart.graphicsSlots[primaryGpuIndex]]?.product?.price?.let { premiumBase += it }
    }

    // Connected cables only (for counted devices)
    val psuWorking = sim.detectedPart(ComputerPart.PowerSupply)
    if (boardWorking != null && psuWorking != null) {
        sim.detectedPart(ComputerPart.MotherboardCable)?.product?.price?.let { premiumBase += it }
    }
    if (primaryGpuIndex != null && psuWorking != null) {
        sim.detectedPart(ComputerPart.graphicsLeads[primaryGpuIndex])?.product?.price?.let { premiumBase += it }
    }
    if (ComputerPart.HardDrive in connectedDisks) {
        sim.detectedPart(ComputerPart.DriveCable)?.product?.price?.let { premiumBase += it }
    }

    // PSU: only up to lowest qualifying catalog tier enjoys premium multiplier; excess priced at 1.0x
    if (psuWorking != null) {
        val psuPrice = psuWorking.product?.price ?: 0
        val neededWatts = sim.requiredPowerWatts
        val minQualifyingPsu = Product.entries
            .filter { it.category == ShopCategory.Power && it.spec.powerWatts >= neededWatts }
            .minOfOrNull { it.price }
            ?: Product.entries.filter { it.category == ShopCategory.Power }.maxOf { it.price }
        val eligible = minOf(psuPrice, minQualifyingPsu)
        premiumBase += eligible
        overkillBase += (psuPrice - eligible).coerceAtLeast(0)
    }

    // Cooler: only up to lowest qualifying catalog tier enjoys premium multiplier; excess priced at 1.0x
    val coolerWorking = sim.detectedPart(ComputerPart.Cooler)
    if (coolerWorking != null) {
        val coolerPrice = coolerWorking.product?.price ?: 0
        val neededHeat = sim.cpuThermalDemandWatts
        val minQualifyingCooler = Product.entries
            .filter { it.category == ShopCategory.Cooling && it.coolerWatts >= neededHeat }
            .minOfOrNull { it.price }
            ?: Product.entries.filter { it.category == ShopCategory.Cooling }.maxOf { it.price }
        val eligible = minOf(coolerPrice, minQualifyingCooler)
        premiumBase += eligible
        overkillBase += (coolerPrice - eligible).coerceAtLeast(0)
    }

    val tier = ReputationTier.forStars(reputationStars)
    val pasteFee = PasteChargePerUse
    val laborFee = laborFeeFor(OrderDifficulty.Medium)
    val finalPrice = (premiumBase * tier.selfSaleBaseMultiplier).roundToInt() + overkillBase + pasteFee + laborFee

    val overBudget = (finalPrice - tier.selfSaleBudgetCap).coerceAtLeast(0)
    val baseChance = maxOf(5.0, 30.0 - 25.0 * (overBudget.toDouble() / 37_000.0))
    val finalChance = (baseChance * tier.selfSaleChanceMultiplier).roundToInt()

    val cappedForGiveaway = minOf(finalPrice, tier.selfSaleBudgetCap)
    val giveawayXp = maxOf(10, (cappedForGiveaway / 150.0).roundToInt())
    val giveawayCapped = finalPrice > tier.selfSaleBudgetCap

    return SelfOperatedPricing(
        premiumBaseCost = premiumBase,
        overkillBaseCost = overkillBase,
        pasteFee = pasteFee,
        laborFee = laborFee,
        finalPrice = finalPrice,
        saleChancePercent = finalChance,
        giveawayXp = giveawayXp,
        giveawayCappedByBudget = giveawayCapped,
    )
}

internal fun RepairSession.selfOperatedCandidates(): List<SelfOperatedCandidate> = buildList {
    for (bench in allBenches()) {
        if (bench.ownership is BenchOwnership.Owner && !bench.isEmpty) {
            val comp = StoredComputer(
                assembly = bench.assembly,
                parts = bench.parts,
                preferredDisk = bench.preferredDisk,
                occupiedBenchIndex = bench.index,
                bootVerified = bench.bootVerified,
                benchmarkRecord = bench.benchmarkRecord,
            )
            add(
                SelfOperatedCandidate(
                    source = SelfOperatedSource.Bench(bench.index),
                    locationLabel = "工作台${bench.index + 1}",
                    pcName = comp.selfOperatedName(),
                    specsSummary = comp.selfOperatedSummary(),
                    computer = comp,
                    error = validateSelfOperated(comp, isOwnerSource = true),
                    pricing = calculateSelfOperatedPricing(comp),
                ),
            )
        }
    }
    for (item in inventory) {
        val comp = item.storedComputer ?: continue
        val isOwner = comp.ownerOrderId == null && comp.ownerCustomerName == null
        if (!isOwner) continue
        add(
            SelfOperatedCandidate(
                source = SelfOperatedSource.Inventory(item.id),
                locationLabel = "物品栏",
                pcName = comp.selfOperatedName(),
                specsSummary = comp.selfOperatedSummary(),
                computer = comp,
                error = validateSelfOperated(comp, isOwnerSource = true),
                pricing = calculateSelfOperatedPricing(comp),
            ),
        )
    }
}

private fun RepairSession.extractAndRemoveSelfComputer(
    source: SelfOperatedSource,
): Pair<RepairSession, StoredComputer>? {
    return when (source) {
    is SelfOperatedSource.Bench -> {
        val bench = allBenches().getOrNull(source.benchIndex) ?: return null
        if (bench.ownership !is BenchOwnership.Owner || bench.isEmpty) return null
        val comp = StoredComputer(
            assembly = bench.assembly,
            parts = bench.parts,
            preferredDisk = bench.preferredDisk,
            ownerCustomerName = null,
            ownerOrderId = null,
            occupiedBenchIndex = null,
            bootVerified = bench.bootVerified,
            benchmarkRecord = bench.benchmarkRecord,
        )
        val cleared = updateBench(source.benchIndex) {
            it.copy(
                ownership = BenchOwnership.Idle,
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
                bootVerified = false,
                benchmarkRecord = null,
            )
        }
        cleared to comp
    }
    is SelfOperatedSource.Inventory -> {
        val item = inventory.firstOrNull { it.id == source.itemId } ?: return null
        val stored = item.storedComputer ?: return null
        val occupiedIdx = stored.occupiedBenchIndex
        var next = copy(inventory = inventory.filterNot { it.id == source.itemId })
        // Auto-release an empty Owner bench previously occupied by this stored PC to prevent bench softlock
        if (occupiedIdx != null && occupiedIdx in 0 until next.workbenchLevel) {
            val origBench = next.benchAt(occupiedIdx)
            if (origBench.ownership is BenchOwnership.Owner && origBench.isEmpty) {
                next = next.updateBench(occupiedIdx) {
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
        }
        next to stored.copy(ownerCustomerName = null, ownerOrderId = null, occupiedBenchIndex = null)
    }
}
}

internal fun RepairSession.listSelfComputer(source: SelfOperatedSource): Pair<RepairSession, String?> {
    if (listedComputers.size >= maxSelfSaleSlots) {
        return this to "货架已满（当前工作室 Lv.$studioLevel 最多同时挂售 $maxSelfSaleSlots 台）。"
    }
    val (computer, isOwnerSource) = when (source) {
        is SelfOperatedSource.Bench -> {
            val bench = allBenches().getOrNull(source.benchIndex) ?: return this to "无效的工作台。"
            val comp = StoredComputer(
                assembly = bench.assembly,
                parts = bench.parts,
                preferredDisk = bench.preferredDisk,
                ownerCustomerName = (bench.ownership as? BenchOwnership.Order)?.customerName,
                ownerOrderId = (bench.ownership as? BenchOwnership.Order)?.orderId,
                bootVerified = bench.bootVerified,
                benchmarkRecord = bench.benchmarkRecord,
            )
            comp to (bench.ownership is BenchOwnership.Owner)
        }
        is SelfOperatedSource.Inventory -> {
            val item = inventory.firstOrNull { it.id == source.itemId } ?: return this to "物品栏中未找到该主机。"
            val stored = item.storedComputer ?: return this to "该物品不是已收纳的整机。"
            stored to (stored.ownerOrderId == null && stored.ownerCustomerName == null)
        }
    }
    validateSelfOperated(computer, isOwnerSource)?.let { return this to it }
    val (afterRemove, extracted) = extractAndRemoveSelfComputer(source) ?: return this to "提交主机失败。"
    val nextId = (afterRemove.listedComputers.maxOfOrNull { it.id } ?: 0) + 1
    val updated = afterRemove.copy(
        listedComputers = afterRemove.listedComputers + SelfOperatedListing(nextId, extracted),
    )
    return updated to null
}

internal fun RepairSession.unlistSelfComputer(listingId: Int): RepairSession {
    val listing = listedComputers.firstOrNull { it.id == listingId } ?: return this
    val casePart = listing.computer.parts[ComputerPart.Chassis] ?: return this
    val largestId = maxOf(
        inventory.maxOfOrNull { it.id } ?: 0,
        warehouse.maxOfOrNull { it.id } ?: 0,
    )
    val cleanStored = listing.computer.copy(
        ownerCustomerName = null,
        ownerOrderId = null,
        occupiedBenchIndex = null,
    )
    val restoredItem = InventoryItem(
        id = largestId + 1,
        type = ComputerPart.Chassis,
        part = casePart,
        storedComputer = cleanStored,
    )
    return copy(
        listedComputers = listedComputers.filterNot { it.id == listingId },
        inventory = listOf(restoredItem) + inventory,
    )
}

internal fun RepairSession.runSelfGiveaway(
    source: SelfOperatedSource,
): Pair<RepairSession, Pair<GiveawayResult?, String?>> {
    if (reputationStars >= 5) {
        return this to (null to "声望已满级，无需再举办免费抽奖赠送活动。")
    }
    if (!giveawayAvailable) {
        return this to (null to "暂无活动机会，请先成功交付 1 笔客户订单。")
    }
    val (computer, isOwnerSource) = when (source) {
        is SelfOperatedSource.Bench -> {
            val bench = allBenches().getOrNull(source.benchIndex) ?: return this to (null to "无效的工作台。")
            val comp = StoredComputer(
                assembly = bench.assembly,
                parts = bench.parts,
                preferredDisk = bench.preferredDisk,
                ownerCustomerName = (bench.ownership as? BenchOwnership.Order)?.customerName,
                ownerOrderId = (bench.ownership as? BenchOwnership.Order)?.orderId,
                bootVerified = bench.bootVerified,
                benchmarkRecord = bench.benchmarkRecord,
            )
            comp to (bench.ownership is BenchOwnership.Owner)
        }
        is SelfOperatedSource.Inventory -> {
            val item = inventory.firstOrNull { it.id == source.itemId } ?: return this to (null to "物品栏中未找到该主机。")
            val stored = item.storedComputer ?: return this to (null to "该物品不是已收纳的整机。")
            stored to (stored.ownerOrderId == null && stored.ownerCustomerName == null)
        }
    }
    validateSelfOperated(computer, isOwnerSource)?.let { return this to (null to it) }
    val pricing = calculateSelfOperatedPricing(computer)
    val (afterRemove, extracted) = extractAndRemoveSelfComputer(source) ?: return this to (null to "提交主机失败。")
    val next = afterRemove.copy(
        reputationXp = afterRemove.reputationXp + pricing.giveawayXp,
        giveawayAvailable = false,
    )
    val result = GiveawayResult(
        pcName = extracted.selfOperatedName(),
        xpEarned = pricing.giveawayXp,
        referencePrice = pricing.finalPrice,
        cappedByBudget = pricing.giveawayCappedByBudget,
    )
    return next to (result to null)
}

internal fun RepairSession.rollSelfOperatedSales(
    random: Random = Random.Default,
): Pair<RepairSession, List<SelfSaleRecord>> {
    if (listedComputers.isEmpty()) return this to emptyList()
    val remaining = mutableListOf<SelfOperatedListing>()
    val sold = mutableListOf<SelfSaleRecord>()
    for (listing in listedComputers) {
        val pricing = calculateSelfOperatedPricing(listing.computer)
        val effectiveChance = listing.effectiveSaleChance(pricing.saleChancePercent)
        val roll = random.nextInt(100)
        if (roll < effectiveChance) {
            sold += SelfSaleRecord(listing.computer.selfOperatedName(), pricing.finalPrice)
        } else {
            remaining += listing.copy(unsoldChecks = listing.unsoldChecks + 1)
        }
    }
    if (sold.isEmpty()) {
        return copy(listedComputers = remaining) to emptyList()
    }
    val revenue = sold.sumOf { it.price }
    return copy(
        balance = balance + revenue,
        listedComputers = remaining,
    ) to sold
}
