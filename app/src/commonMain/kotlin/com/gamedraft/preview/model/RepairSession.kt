package com.gamedraft.preview

import kotlin.math.roundToInt

private const val MinimumWorkingDurability = 50

internal data class HardwareSpecification(
    val performanceTier: Int = 1,
    val capacityGb: Int = 0,
    val memoryRateMt: Int = 0,
    val powerWatts: Int = 0,
)

internal enum class DiskSystem { Blank, Original, Reinstalled }

internal data class HardwarePart(
    val specification: HardwareSpecification,
    val durability: Int = 100,
    val system: DiskSystem = DiskSystem.Blank,
    val product: Product? = null,
    val hasPaste: Boolean = false,
    val looseContact: Boolean = false,
    val instanceId: Long = 0L,
    val costBasis: Int = 0,
) {
    val working: Boolean
        get() = durability >= MinimumWorkingDurability
}

internal enum class StartupStage(val durationMillis: Long) {
    Power(420),
    SelfTest(640),
    Video(540),
    BootDrive(900),
    SystemLoading(2100),
    Welcome(950),
    Desktop(0),
}

internal data class StoredComputer(
    val assembly: ComputerAssembly,
    val parts: Map<ComputerPart, HardwarePart>,
    val preferredDisk: ComputerPart,
    val detachedPanel: HardwarePart? = null,
    val ownerCustomerName: String? = null,
    val ownerOrderId: Int? = null,
    val occupiedBenchIndex: Int? = null,
    val bootVerified: Boolean = false,
    val benchmarkRecord: BenchmarkRecord? = null,
)

internal sealed interface BenchOwnership {
    data object Idle : BenchOwnership
    data object Owner : BenchOwnership
    data class Order(val orderId: Int, val customerName: String) : BenchOwnership

    fun encode(): String = when (this) {
        Idle -> "Idle"
        Owner -> "Owner"
        is Order -> "Order:$orderId:${customerName.replace('|', '/').replace(':', '/')}"
    }

    companion object {
        fun decode(raw: String): BenchOwnership = when {
            raw == "Idle" -> Idle
            raw == "Owner" -> Owner
            raw.startsWith("Order:") -> {
                val segs = raw.split(':', limit = 3)
                val id = segs.getOrNull(1)?.toIntOrNull()
                val name = segs.getOrNull(2).orEmpty()
                if (id != null && name.isNotBlank()) Order(id, name) else Idle
            }
            else -> Idle
        }
    }
}

internal data class WorkbenchSlot(
    val index: Int,
    val ownership: BenchOwnership = BenchOwnership.Idle,
    val assembly: ComputerAssembly = ComputerAssembly(),
    val parts: Map<ComputerPart, HardwarePart> = emptyMap(),
    val preferredDisk: ComputerPart = ComputerPart.HardDrive,
    val bootVerified: Boolean = false,
    val benchmarkRecord: BenchmarkRecord? = null,
) {
    val isIdle: Boolean get() = ownership is BenchOwnership.Idle
    val isEmpty: Boolean get() = parts.isEmpty() && assembly.installed.isEmpty()
    val displayName: String
        get() = "工作台${index + 1}-" + when (val owner = ownership) {
            BenchOwnership.Idle -> "空闲"
            BenchOwnership.Owner -> "店主的电脑"
            is BenchOwnership.Order -> "${owner.customerName}的电脑"
        }
}

internal data class RepairSession(
    val assembly: ComputerAssembly = ComputerAssembly(),
    val preferredDisk: ComputerPart = ComputerPart.HardDrive,
    val parts: Map<ComputerPart, HardwarePart> = emptyMap(),
    val warehouse: List<InventoryItem> = emptyList(),
    val inventory: List<InventoryItem> = emptyList(),
    val balance: Int = StartingBalance,
    val studioLevel: Int = 1,
    val reputationStars: Int = 0,
    val reputationXp: Int = 0,
    val workbenchLevel: Int = 1,
    val supplyChannelLevel: Int = 0,
    val activeBenchIndex: Int = 0,
    val benches: List<WorkbenchSlot> = defaultBenches(workbenchLevel, assembly, parts, preferredDisk),
    val screwdriver: ScrewdriverTier = ScrewdriverTier.Starter,
    val pasteUsesRemaining: Int = 0,
    val hasSystemUsb: Boolean = false,
    val powerMeterLevel: Int = 0,
    val thermalMeterLevel: Int = 0,
    val repairLevel: Int = 0,
    val mergeLevel: Int = 0,
    val freeRefreshAvailable: Boolean = false,
    val giveawayAvailable: Boolean = false,
    val listedComputers: List<SelfOperatedListing> = emptyList(),
    val secondhandMarket: List<SecondhandListing> = emptyList(),
    val secondhandSeed: Int = 1,
    val secondhandInitialized: Boolean = false,
    val activeOrders: List<WorkshopOrder> = emptyList(),
    val availableOrders: List<WorkshopOrder> = emptyList(),
    val completedOrders: Int = 0,
    val nextOrderSeed: Int = 1,
) {
    val activeOrder: WorkshopOrder? get() = activeOrders.firstOrNull()
    val maxSelfSaleSlots: Int get() = studioLevel
    val boardLayout: BoardLayout get() = parts[ComputerPart.Motherboard]?.product?.board ?: BoardLayout.RogZ790A
    val chassis: Product? get() = parts[ComputerPart.Chassis]?.product
    val hasPowerMeter: Boolean get() = powerMeterLevel > 0
    val hasThermalMeter: Boolean get() = thermalMeterLevel > 0
    val hasRepairBench: Boolean get() = repairLevel > 0 || mergeLevel > 0
    val powerMeterDurationMillis: Int get() = MeterTier.forLevel(powerMeterLevel).durationMillis
    val thermalMeterDurationMillis: Int get() = MeterTier.forLevel(thermalMeterLevel).durationMillis

    val currentBench: WorkbenchSlot
        get() = benchAt(activeBenchIndex)

    val bootVerified: Boolean get() = currentBench.bootVerified
    val benchmarkRecord: BenchmarkRecord? get() = currentBench.benchmarkRecord

    fun markBootVerified(benchIndex: Int = activeBenchIndex): RepairSession {
        val target = forBench(benchIndex)
        if (target.firstStartupFailure() != null || !target.coolingAvailable) return this
        if (target.currentBench.bootVerified) return this
        return updateBench(benchIndex) { it.copy(bootVerified = true) }
    }

    fun recordBenchmark(report: BenchmarkReport, benchIndex: Int = activeBenchIndex): RepairSession {
        val targetBench = benchAt(benchIndex)
        val merged = (targetBench.benchmarkRecord ?: BenchmarkRecord()).mergeWith(report)
        return updateBench(benchIndex) { it.copy(benchmarkRecord = merged) }
    }

    fun benchAt(index: Int): WorkbenchSlot {
        val safe = index.coerceIn(0, (workbenchLevel - 1).coerceAtLeast(0))
        val stored = benches.getOrNull(safe) ?: WorkbenchSlot(safe)
        return if (safe == activeBenchIndex) {
            stored.copy(assembly = assembly, parts = parts, preferredDisk = preferredDisk)
        } else {
            stored
        }
    }

    fun allBenches(): List<WorkbenchSlot> = (0 until workbenchLevel).map(::benchAt)

    fun idleBenches(): List<WorkbenchSlot> = allBenches().filter { it.isIdle }

    fun selectBench(index: Int): RepairSession {
        if (index !in 0 until workbenchLevel || index == activeBenchIndex) return this
        val synced = allBenches()
        val target = synced[index]
        return copy(
            benches = synced,
            activeBenchIndex = index,
            assembly = target.assembly,
            parts = target.parts,
            preferredDisk = target.preferredDisk,
        )
    }

    fun forBench(index: Int): RepairSession {
        if (index !in 0 until workbenchLevel) return this
        val target = benchAt(index)
        return copy(
            benches = allBenches(),
            activeBenchIndex = index,
            assembly = target.assembly,
            parts = target.parts,
            preferredDisk = target.preferredDisk,
        )
    }

    fun updateBench(index: Int, transform: (WorkbenchSlot) -> WorkbenchSlot): RepairSession {
        if (index !in 0 until workbenchLevel) return this
        val synced = allBenches().toMutableList()
        val updated = transform(synced[index])
        synced[index] = updated
        return if (index == activeBenchIndex) {
            copy(
                benches = synced,
                assembly = updated.assembly,
                parts = updated.parts,
                preferredDisk = updated.preferredDisk,
            )
        } else {
            copy(benches = synced)
        }
    }

    val canClearCurrentBench: Boolean
        get() = currentBench.ownership is BenchOwnership.Owner && currentBench.isEmpty

    fun clearCurrentBench(): RepairSession {
        if (!canClearCurrentBench) return this
        val releasedIdx = activeBenchIndex
        fun List<InventoryItem>.releaseBench(): List<InventoryItem> = map { item ->
            val stored = item.storedComputer
            if (stored != null && stored.occupiedBenchIndex == releasedIdx) {
                item.copy(storedComputer = stored.copy(occupiedBenchIndex = null))
            } else item
        }
        return updateBench(releasedIdx) {
            it.copy(
                ownership = BenchOwnership.Idle,
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
                bootVerified = false,
                benchmarkRecord = null,
            )
        }.copy(
            inventory = inventory.releaseBench(),
            warehouse = warehouse.releaseBench(),
        )
    }

    fun recycleInventoryItem(id: Int): RepairSession = sellInventoryToSecondhand(id)

    fun recycleWarehouseItem(id: Int): RepairSession = sellWarehouseToSecondhand(id)

    val supplyDiscountPercent: Int
        get() = SupplyChannelTier.forLevel(supplyChannelLevel).discountPercent

    fun purchasePrice(product: Product): Int {
        val discount = supplyDiscountPercent
        return if (discount <= 0) product.price else (product.price * (100 - discount) / 100.0).roundToInt()
    }

    fun canBuy(product: Product): Boolean = (balance - purchasePrice(product)) >= MaxDebtLimit

    fun buy(product: Product): RepairSession {
        if (!canBuy(product)) return this
        val paid = purchasePrice(product)
        return receive(product, paid).copy(balance = balance - paid)
    }

    fun visibleUpgrades(): List<ShopTool> = buildList {
        add(
            when (studioLevel) {
                1 -> ShopTool.StudioLv2
                2 -> ShopTool.StudioLv3
                3 -> ShopTool.StudioLv4
                else -> ShopTool.StudioLv5
            },
        )
        add(
            when (reputationStars) {
                0 -> ShopTool.ReputationStar1
                1 -> ShopTool.ReputationStar2
                2 -> ShopTool.ReputationStar3
                3 -> ShopTool.ReputationStar4
                else -> ShopTool.ReputationStar5
            },
        )
        add(
            when (workbenchLevel) {
                1 -> ShopTool.WorkbenchLv2
                2 -> ShopTool.WorkbenchLv3
                3 -> ShopTool.WorkbenchLv4
                else -> ShopTool.WorkbenchLv5
            },
        )
        add(
            when (supplyChannelLevel) {
                0 -> ShopTool.SupplyLv1
                1 -> ShopTool.SupplyLv2
                2 -> ShopTool.SupplyLv3
                3 -> ShopTool.SupplyLv4
                else -> ShopTool.SupplyLv5
            },
        )
        add(
            when (screwdriver.level) {
                1 -> ShopTool.AdvancedDriver
                2 -> ShopTool.ElectricDriver
                3 -> ShopTool.ProElectricDriver
                else -> ShopTool.FlagshipDriver
            },
        )
        if (powerMeterLevel >= 1) {
            add(
                when (powerMeterLevel) {
                    1 -> ShopTool.PowerMeterLv2
                    2 -> ShopTool.PowerMeterLv3
                    3 -> ShopTool.PowerMeterLv4
                    else -> ShopTool.PowerMeterLv5
                },
            )
        }
        if (thermalMeterLevel >= 1) {
            add(
                when (thermalMeterLevel) {
                    1 -> ShopTool.ThermalMeterLv2
                    2 -> ShopTool.ThermalMeterLv3
                    3 -> ShopTool.ThermalMeterLv4
                    else -> ShopTool.ThermalMeterLv5
                },
            )
        }
        add(
            when (repairLevel) {
                0, 1 -> ShopTool.RepairLv2
                2 -> ShopTool.RepairLv3
                3 -> ShopTool.RepairLv4
                else -> ShopTool.RepairLv5
            },
        )
        add(
            when (mergeLevel) {
                0, 1 -> ShopTool.MergeLv2
                2 -> ShopTool.MergeLv3
                3 -> ShopTool.MergeLv4
                else -> ShopTool.MergeLv5
            },
        )
    }

    fun canBuyTool(tool: ShopTool): Boolean {
        if (tool.isUpgrade) {
            if (balance < tool.price) return false
        } else {
            if (balance - tool.price < MaxDebtLimit) return false
        }
        if (tool.isUpgrade && tool.studioTier == null && studioLevel < tool.requiredStudioLevel) return false
        return when {
            tool == ShopTool.ThermalPaste -> pasteUsesRemaining <= 0
            tool.unlocksSystemUsb -> !hasSystemUsb
            tool.unlocksRepairBench -> !hasRepairBench
            tool.studioTier != null -> studioLevel == tool.studioTier.level - 1
            tool.reputationTier != null ->
                reputationStars == tool.reputationTier.stars - 1 && reputationXp >= tool.reputationTier.requiredXp
            tool.workbenchTier != null -> workbenchLevel == tool.workbenchTier.level - 1
            tool.supplyTier != null -> supplyChannelLevel == tool.supplyTier.level - 1
            tool.driverTier != null -> screwdriver.level == tool.driverTier.level - 1
            tool.powerMeterTier != null -> powerMeterLevel == tool.powerMeterTier.level - 1
            tool.thermalMeterTier != null -> thermalMeterLevel == tool.thermalMeterTier.level - 1
            tool.repairTier != null -> hasRepairBench && repairLevel == tool.repairTier.level - 1
            tool.mergeTier != null -> hasRepairBench && mergeLevel == tool.mergeTier.level - 1
            else -> false
        }
    }

    fun buyTool(tool: ShopTool): RepairSession {
        if (!canBuyTool(tool)) return this
        val nextBalance = balance - tool.price
        return when {
            tool == ShopTool.ThermalPaste -> copy(balance = nextBalance, pasteUsesRemaining = PasteTubeUses)
            tool.unlocksSystemUsb -> copy(balance = nextBalance, hasSystemUsb = true)
            tool.unlocksRepairBench -> copy(balance = nextBalance, repairLevel = 1, mergeLevel = 1)
            tool.studioTier != null -> copy(balance = nextBalance, studioLevel = tool.studioTier.level)
            tool.reputationTier != null -> copy(balance = nextBalance, reputationStars = tool.reputationTier.stars)
            tool.workbenchTier != null -> {
                val newLevel = tool.workbenchTier.level
                val expanded = allBenches() + (workbenchLevel until newLevel).map { WorkbenchSlot(it) }
                copy(balance = nextBalance, workbenchLevel = newLevel, benches = expanded)
            }
            tool.supplyTier != null -> copy(balance = nextBalance, supplyChannelLevel = tool.supplyTier.level)
            tool.driverTier != null -> copy(balance = nextBalance, screwdriver = tool.driverTier)
            tool.powerMeterTier != null -> copy(balance = nextBalance, powerMeterLevel = tool.powerMeterTier.level)
            tool.thermalMeterTier != null -> copy(balance = nextBalance, thermalMeterLevel = tool.thermalMeterTier.level)
            tool.repairTier != null -> copy(balance = nextBalance, repairLevel = tool.repairTier.level)
            tool.mergeTier != null -> copy(balance = nextBalance, mergeLevel = tool.mergeTier.level)
            else -> this
        }
    }

    private fun receive(product: Product, costBasis: Int = product.price): RepairSession =
        copy(inventory = listOf(newItem(product.slot, product.newPart().copy(costBasis = costBasis))) + inventory)

    private fun newItem(type: ComputerPart, part: HardwarePart): InventoryItem {
        val largest = maxOf(inventory.maxOfOrNull { it.id } ?: 0, warehouse.maxOfOrNull { it.id } ?: 0)
        return InventoryItem(largest + 1, type, part)
    }

    fun deposit(id: Int): RepairSession {
        val item = inventory.firstOrNull { it.id == id } ?: return this
        return copy(inventory = inventory - item, warehouse = listOf(item) + warehouse)
    }

    fun withdraw(id: Int): RepairSession {
        val item = warehouse.firstOrNull { it.id == id } ?: return this
        return copy(inventory = listOf(item) + inventory, warehouse = warehouse - item)
    }

    fun remove(part: ComputerPart): RepairSession {
        if (!assembly.canRemove(part)) return this
        if (part == ComputerPart.Chassis) return storeComputer()
        val instance = parts[part] ?: return this
        val remaining = parts - part
        val cpu = remaining[ComputerPart.Processor]
        val nextParts = if (part == ComputerPart.Cooler && cpu != null) {
            remaining + (ComputerPart.Processor to cpu.copy(hasPaste = false))
        } else remaining
        val nextAssembly = assembly.remove(part)
        val clearVerification = part != ComputerPart.SidePanel
        val updated = updateBench(activeBenchIndex) {
            it.copy(
                assembly = nextAssembly,
                parts = nextParts,
                bootVerified = if (clearVerification) false else it.bootVerified,
                benchmarkRecord = if (clearVerification) null else it.benchmarkRecord,
            )
        }.copy(
            inventory = listOf(newItem(part.compatibleSlots.first(), instance.copy(looseContact = false))) + inventory,
        )
        val orderOwner = currentBench.ownership as? BenchOwnership.Order
        return if (orderOwner != null && part != ComputerPart.SidePanel) {
            updated.recordOrderPartRemoved(orderOwner.orderId, part)
        } else {
            updated
        }
    }

    fun storeComputer(): RepairSession {
        val case = parts[ComputerPart.Chassis] ?: return this
        val panel = if (assembly.isInstalled(ComputerPart.SidePanel)) null else inventory.firstOrNull {
            it.type == ComputerPart.SidePanel && it.part.product == case.product
        }
        val orderOwner = currentBench.ownership as? BenchOwnership.Order
        val snapshot = StoredComputer(
            assembly = assembly,
            parts = parts,
            preferredDisk = preferredDisk,
            detachedPanel = panel?.part,
            ownerCustomerName = orderOwner?.customerName,
            ownerOrderId = orderOwner?.orderId,
            occupiedBenchIndex = activeBenchIndex,
            bootVerified = currentBench.bootVerified,
            benchmarkRecord = currentBench.benchmarkRecord,
        )
        val item = newItem(ComputerPart.Chassis, case).copy(storedComputer = snapshot)
        // Storing computer clears the bench surface, but preserves bench ownership (Owner stays Owner, Order stays Order)
        return updateBench(activeBenchIndex) {
            it.copy(
                assembly = ComputerAssembly(),
                parts = emptyMap(),
                preferredDisk = ComputerPart.HardDrive,
                bootVerified = false,
                benchmarkRecord = null,
            )
        }.copy(
            inventory = listOf(item) + inventory.filterNot { it.id == panel?.id },
        )
    }

    fun installBlockerReason(item: InventoryItem, slot: ComputerPart): String? {
        val stored = item.storedComputer ?: return null
        if (slot != ComputerPart.Chassis) return null
        val occupied = stored.occupiedBenchIndex
            ?: stored.ownerOrderId?.let { oid -> activeOrders.firstOrNull { it.id == oid }?.assignedBenchIndex }
        if (occupied != null && occupied != activeBenchIndex && occupied in 0 until workbenchLevel) {
            val occupiedBench = benchAt(occupied)
            if (!occupiedBench.isIdle) {
                return if (occupiedBench.ownership is BenchOwnership.Order) {
                    "该订单主机仍绑定在工作台${occupied + 1}，请切换回工作台${occupied + 1}放回。"
                } else {
                    "该主机仍占用工作台${occupied + 1}，请先在工作台${occupied + 1}点击「清空工位」后再放入其他工位。"
                }
            }
        }
        return null
    }

    fun canInstall(item: InventoryItem, slot: ComputerPart): Boolean =
        slot in item.type.compatibleSlots && boardLayout.supports(slot) && assembly.canInstall(slot) &&
            installBlockerReason(item, slot) == null &&
            (slot != ComputerPart.SidePanel || item.part.product == chassis) &&
            (slot !in ComputerPart.graphicsLeads || needsGraphicsLead(ComputerPart.graphicsLeads.indexOf(slot)))

    fun install(itemId: Int, slot: ComputerPart): RepairSession {
        val item = inventory.firstOrNull { it.id == itemId } ?: return this
        if (!canInstall(item, slot)) return this
        val remaining = inventory.filterNot { it.id == itemId }
        item.storedComputer?.let { stored ->
            val matchedOrder = if (currentBench.isIdle) {
                activeOrders.firstOrNull { order ->
                    (stored.ownerOrderId != null && order.id == stored.ownerOrderId) ||
                        (stored.ownerOrderId == null && stored.ownerCustomerName != null &&
                            order.customerName == stored.ownerCustomerName && order.assignedBenchIndex == null)
                }
            } else null
            val nextOwnership = when {
                !currentBench.isIdle -> currentBench.ownership
                matchedOrder != null -> BenchOwnership.Order(matchedOrder.id, matchedOrder.customerName)
                else -> BenchOwnership.Owner
            }
            val nextOrders = if (matchedOrder != null) {
                activeOrders.map { if (it.id == matchedOrder.id) it.copy(assignedBenchIndex = activeBenchIndex) else it }
            } else {
                activeOrders
            }
            val panel = stored.detachedPanel?.let { listOf(newItem(ComputerPart.SidePanel, it)) }.orEmpty()
            return updateBench(activeBenchIndex) {
                it.copy(
                    ownership = nextOwnership,
                    assembly = stored.assembly,
                    parts = stored.parts,
                    preferredDisk = stored.preferredDisk,
                    bootVerified = stored.bootVerified,
                    benchmarkRecord = stored.benchmarkRecord,
                )
            }.copy(inventory = panel + remaining, activeOrders = nextOrders)
        }
        val nextOwnership = if (currentBench.isIdle) BenchOwnership.Owner else currentBench.ownership
        val loosePanel = if (slot == ComputerPart.Chassis) listOf(newItem(ComputerPart.SidePanel, item.part)) else emptyList()
        val clearVerification = slot != ComputerPart.SidePanel
        return updateBench(activeBenchIndex) {
            it.copy(
                ownership = nextOwnership,
                assembly = assembly.install(slot),
                parts = parts + (slot to item.part),
                bootVerified = if (clearVerification) false else it.bootVerified,
                benchmarkRecord = if (clearVerification) null else it.benchmarkRecord,
            )
        }.copy(inventory = loosePanel + remaining)
    }

    fun turnScrew(part: ComputerPart, index: Int, action: ScrewAction): RepairSession {
        val nextAssembly = if (screwdriver.allScrewsAtOnce) {
            assembly.turnAllScrews(part, action)
        } else {
            assembly.turnScrew(part, index, action)
        }
        return updateBench(activeBenchIndex) { it.copy(assembly = nextAssembly) }
    }

    fun firstStartupFailure(): StartupStage? = when {
        !hasWorkingPart(ComputerPart.PowerSupply) ||
            !hasWorkingPart(ComputerPart.MotherboardCable) -> StartupStage.Power
        !hasWorkingPart(ComputerPart.Motherboard) ||
            !hasWorkingPart(ComputerPart.Processor) ||
            ComputerPart.memorySlots.none(::hasWorkingPart) -> StartupStage.SelfTest
        ComputerPart.graphicsSlots.indices.none(::graphicsPowered) -> StartupStage.Video
        bootDisk == null -> StartupStage.BootDrive
        else -> null
    }

    private fun needsGraphicsLead(index: Int): Boolean =
        parts[ComputerPart.graphicsSlots[index]]?.product?.graphics?.powerPins != 0

    fun graphicsPowered(index: Int): Boolean =
        hasWorkingPart(ComputerPart.graphicsSlots[index]) &&
            (!needsGraphicsLead(index) || hasWorkingPart(ComputerPart.graphicsLeads[index]))

    val requiredPowerWatts: Int
        get() {
            val cpuWatts = parts[ComputerPart.Processor]?.product?.cpuHeatWatts?.takeIf { it > 0 } ?: 110
            val baseLoad = if (hasWorkingPart(ComputerPart.Processor)) cpuWatts else 45
            val graphicsLoad = ComputerPart.graphicsSlots.indices.filter(::graphicsPowered).sumOf {
                parts[ComputerPart.graphicsSlots[it]]?.product?.graphics?.boardWatts ?: 125
            }
            val memoryLoad = ComputerPart.memorySlots.count(::hasWorkingPart) * 3
            val diskLoad = availableDisks.sumOf { disk ->
                val connection = parts[disk]?.product?.drive?.connection
                if (connection == DriveInterface.SataHdd || (connection == null && disk == ComputerPart.HardDrive)) 10 else 6
            }
            return baseLoad + graphicsLoad + memoryLoad + diskLoad
        }

    val suppliedPowerWatts: Int
        get() = detectedPart(ComputerPart.PowerSupply)?.specification?.powerWatts ?: 0

    val powerThrottleRatio: Double
        get() {
            val required = requiredPowerWatts
            val supplied = suppliedPowerWatts
            if (required <= 0 || supplied <= 0 || supplied >= required) return 1.0
            return (supplied.toDouble() / required.toDouble()) * 0.5
        }

    val hasEnoughPower: Boolean
        get() = suppliedPowerWatts <= 0 || suppliedPowerWatts >= requiredPowerWatts

    val cpuThermalDemandWatts: Int
        get() = detectedPart(ComputerPart.Processor)?.product?.cpuHeatWatts?.takeIf { it > 0 } ?: 0

    val coolerCapacityWatts: Int
        get() = detectedPart(ComputerPart.Cooler)?.product?.coolerWatts ?: 0

    val thermalThrottleRatio: Double
        get() {
            val demand = cpuThermalDemandWatts
            val capacity = coolerCapacityWatts
            if (demand <= 0 || capacity <= 0 || capacity >= demand) return 1.0
            return (capacity.toDouble() / demand.toDouble()) * 0.5
        }

    val hasEnoughCooling: Boolean
        get() = cpuThermalDemandWatts <= 0 || coolerCapacityWatts <= 0 || coolerCapacityWatts >= cpuThermalDemandWatts

    val availableDisks: List<ComputerPart>
        get() = (ComputerPart.diskSlots + ComputerPart.HardDrive).filter {
            hasWorkingPart(it) && (it != ComputerPart.HardDrive || hasWorkingPart(ComputerPart.DriveCable))
        }

    val bootDisk: ComputerPart?
        get() = (listOf(preferredDisk) + availableDisks).firstOrNull {
            it in availableDisks && parts.getValue(it).system != DiskSystem.Blank
        }

    fun finishInstallation(disk: ComputerPart, benchIndex: Int = activeBenchIndex): RepairSession {
        val target = forBench(benchIndex)
        if (disk !in target.availableDisks || !target.coolingAvailable ||
            target.firstStartupFailure()?.let { it != StartupStage.BootDrive } == true) return this
        val nextParts = target.parts + (disk to target.parts.getValue(disk).copy(system = DiskSystem.Reinstalled))
        return updateBench(benchIndex) {
            it.copy(parts = nextParts, preferredDisk = disk, bootVerified = false, benchmarkRecord = null)
        }
    }

    fun usePasteOnItem(id: Int): RepairSession {
        if (pasteUsesRemaining <= 0) return this
        val updated = applyPasteToItem(id)
        return if (updated === this) this else updated.copy(pasteUsesRemaining = pasteUsesRemaining - 1)
    }

    fun usePasteOnMountedCpu(): RepairSession {
        if (pasteUsesRemaining <= 0) return this
        val updated = applyPasteToMountedCpu()
        return if (updated === this) this else updated.copy(pasteUsesRemaining = pasteUsesRemaining - 1)
    }

    fun applyPasteToItem(id: Int): RepairSession {
        val cpu = inventory.firstOrNull { it.id == id && it.type == ComputerPart.Processor && !it.part.hasPaste } ?: return this
        return copy(inventory = inventory.map { if (it.id == id) cpu.copy(part = cpu.part.copy(hasPaste = true)) else it })
    }

    fun applyPasteToMountedCpu(): RepairSession {
        val slot = ComputerPart.Processor
        val cpu = parts[slot] ?: return this
        if (!assembly.isVisible(slot) || cpu.hasPaste) return this
        val nextParts = parts + (slot to cpu.copy(hasPaste = true))
        val updated = updateBench(activeBenchIndex) {
            it.copy(parts = nextParts, bootVerified = false, benchmarkRecord = null)
        }
        val orderOwner = currentBench.ownership as? BenchOwnership.Order
        return if (orderOwner != null) updated.recordOrderPasteTouched(orderOwner.orderId) else updated
    }

    val thermalShutdownMillis: Long?
        get() = when {
            !hasWorkingPart(ComputerPart.Cooler) -> 5_000L
            parts[ComputerPart.Processor]?.hasPaste != true -> 10_000L
            else -> null
        }

    val coolingAvailable: Boolean get() = thermalShutdownMillis == null

    fun detectedPart(slot: ComputerPart): HardwarePart? =
        parts[slot]?.takeIf { assembly.isInstalled(slot) && (!slot.hasDurability || it.working) && !it.looseContact }

    private fun hasWorkingPart(slot: ComputerPart): Boolean = detectedPart(slot) != null

    fun save(): List<String> = buildList {
        val synced = allBenches()
        add("FreeBuild")
        add("Balance=$balance")
        add("StudioLevel=$studioLevel")
        add("ReputationStars=$reputationStars")
        add("ReputationXp=$reputationXp")
        add("WorkbenchLevel=$workbenchLevel")
        add("SupplyChannelLevel=$supplyChannelLevel")
        add("ActiveBench=$activeBenchIndex")
        add("Screwdriver=${screwdriver.name}")
        add("PasteUses=$pasteUsesRemaining")
        add("SystemUsb=$hasSystemUsb")
        add("PowerMeterLevel=$powerMeterLevel")
        add("ThermalMeterLevel=$thermalMeterLevel")
        add("RepairLevel=$repairLevel")
        add("MergeLevel=$mergeLevel")
        add("FreeRefresh=$freeRefreshAvailable")
        add("GiveawayAvailable=$giveawayAvailable")
        add("CompletedOrders=$completedOrders")
        add("NextOrderSeed=$nextOrderSeed")
        add("SecondhandSeed=$secondhandSeed")
        add("SecondhandInit=$secondhandInitialized")
        for (order in activeOrders) {
            addAll(order.encode("OrderSlot|${order.id}"))
        }
        for (listing in listedComputers) {
            if (listing.unsoldChecks > 0) add("Listed|${listing.id}|UnsoldChecks=${listing.unsoldChecks}")
            listing.computer.encode().forEach { add("Listed|${listing.id}|$it") }
        }
        for (sh in secondhandMarket) {
            add("Secondhand|${sh.id}|${sh.type.name}|${sh.isPlayerSold}|${sh.part.encode()}")
        }
        // Save each bench explicitly
        for (bench in synced) {
            add("Bench|${bench.index}|Owner|${bench.ownership.encode()}")
            StoredComputer(
                bench.assembly,
                bench.parts,
                bench.preferredDisk,
                bootVerified = bench.bootVerified,
                benchmarkRecord = bench.benchmarkRecord,
            ).encode().forEach {
                add("Bench|${bench.index}|$it")
            }
        }
        // Also keep top-level active bench encoding for legacy compatibility
        addAll(
            StoredComputer(
                assembly,
                parts,
                preferredDisk,
                bootVerified = bootVerified,
                benchmarkRecord = benchmarkRecord,
            ).encode(),
        )
        for ((location, items) in listOf("Item" to inventory, "Warehouse" to warehouse)) {
            for (item in items) {
                add("$location|${item.id}|${item.type.name}|${item.part.encode()}")
                item.storedComputer?.encode()?.forEach { add("Stored|${item.id}|$it") }
            }
        }
    }

    companion object {
        fun restore(entries: List<String>): RepairSession {
            val freeBuild = entries.firstOrNull() == "FreeBuild"
            val pending = mutableListOf<Product>()
            val warehouse = mutableListOf<InventoryItem>()
            val inventory = mutableListOf<InventoryItem>()
            val secondhandMarket = mutableListOf<SecondhandListing>()
            val stored = mutableMapOf<Int, MutableList<String>>()
            val listedLines = linkedMapOf<Int, MutableList<String>>()
            val benchLines = mutableMapOf<Int, MutableList<String>>()
            val benchOwners = mutableMapOf<Int, BenchOwnership>()
            val orderGroups = linkedMapOf<String, MutableList<String>>()

            for (entry in entries) {
                val fields = entry.split('|')
                when (fields.first()) {
                    "Purchase" -> if (!fields[3].toBoolean()) Product.entries.firstOrNull { it.name == fields[2] }?.let { pending += it }
                    "Item", "Warehouse" -> {
                        val type = ComputerPart.entries.firstOrNull { it.name == fields[2] } ?: continue
                        if (freeBuild || type != ComputerPart.SidePanel) {
                            val destination = if (fields.first() == "Item") inventory else warehouse
                            destination += InventoryItem(fields[1].toInt(), type, decodePart(fields, 3))
                        }
                    }
                    "Secondhand" -> if (freeBuild && fields.size >= 11) {
                        val sid = fields[1].toIntOrNull() ?: continue
                        val type = ComputerPart.entries.firstOrNull { it.name == fields[2] } ?: continue
                        val isPlayerSold = fields[3].toBooleanStrictOrNull() ?: false
                        secondhandMarket += SecondhandListing(sid, type, decodePart(fields, 4), isPlayerSold)
                    }
                    "Stored" -> if (freeBuild) stored.getOrPut(fields[1].toInt()) { mutableListOf() }
                        .add(entry.substringAfter('|').substringAfter('|'))
                    "Listed" -> if (freeBuild && fields.size >= 3) {
                        val lid = fields[1].toIntOrNull() ?: continue
                        listedLines.getOrPut(lid) { mutableListOf() }
                            .add(entry.substringAfter('|').substringAfter('|'))
                    }
                    "Bench" -> if (freeBuild && fields.size >= 3) {
                        val idx = fields[1].toIntOrNull() ?: continue
                        val rest = entry.substringAfter('|').substringAfter('|')
                        if (rest.startsWith("Owner|")) {
                            benchOwners[idx] = BenchOwnership.decode(rest.removePrefix("Owner|"))
                        } else {
                            benchLines.getOrPut(idx) { mutableListOf() }.add(rest)
                        }
                    }
                    "OrderSlot" -> if (freeBuild && fields.size >= 3) {
                        val prefix = "OrderSlot|${fields[1]}"
                        orderGroups.getOrPut(prefix) { mutableListOf() }.add(entry)
                    }
                }
            }

            val workbenchLevel = entries.firstOrNull { it.startsWith("WorkbenchLevel=") }
                ?.substringAfter('=')?.toIntOrNull()?.coerceIn(1, 5) ?: 1
            val activeBenchIndex = entries.firstOrNull { it.startsWith("ActiveBench=") }
                ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, workbenchLevel - 1) ?: 0

            val legacyActive = decodeComputer(if (freeBuild) entries else emptyList())
            val hasExplicitBenches = benchOwners.isNotEmpty() || benchLines.isNotEmpty()
            val restoredBenches = if (hasExplicitBenches) {
                (0 until workbenchLevel).map { idx ->
                    val comp = decodeComputer(benchLines[idx].orEmpty())
                    val owner = benchOwners[idx] ?: if (comp.parts.isNotEmpty()) BenchOwnership.Owner else BenchOwnership.Idle
                    WorkbenchSlot(idx, owner, comp.assembly, comp.parts, comp.preferredDisk, comp.bootVerified, comp.benchmarkRecord)
                }
            } else {
                val firstOwner = if (legacyActive.parts.isNotEmpty()) BenchOwnership.Owner else BenchOwnership.Idle
                (0 until workbenchLevel).map { idx ->
                    if (idx == 0) WorkbenchSlot(0, firstOwner, legacyActive.assembly, legacyActive.parts, legacyActive.preferredDisk, legacyActive.bootVerified, legacyActive.benchmarkRecord)
                    else WorkbenchSlot(idx)
                }
            }

            val decodedOrders = buildList {
                for ((prefix, lines) in orderGroups) {
                    decodeWorkshopOrder(lines, prefix)?.let(::add)
                }
                if (isEmpty()) {
                    decodeWorkshopOrder(entries, "ActiveOrder")?.let { legacyOrder ->
                        add(legacyOrder.copy(assignedBenchIndex = legacyOrder.assignedBenchIndex ?: 0))
                    }
                }
            }

            val currentBench = restoredBenches[activeBenchIndex]
            fun restoreItem(item: InventoryItem) = item.copy(storedComputer = stored[item.id]?.let(::decodeComputer))
            val session = RepairSession(
                assembly = currentBench.assembly,
                preferredDisk = currentBench.preferredDisk,
                parts = currentBench.parts,
                inventory = inventory.map(::restoreItem),
                warehouse = warehouse.map(::restoreItem),
                // Allow negative balance for debt system
                balance = entries.firstOrNull { it.startsWith("Balance=") }
                    ?.substringAfter('=')?.toIntOrNull() ?: StartingBalance,
                studioLevel = entries.firstOrNull { it.startsWith("StudioLevel=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(1, 5) ?: 1,
                reputationStars = entries.firstOrNull { it.startsWith("ReputationStars=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, 5) ?: 0,
                reputationXp = entries.firstOrNull { it.startsWith("ReputationXp=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                workbenchLevel = workbenchLevel,
                supplyChannelLevel = entries.firstOrNull { it.startsWith("SupplyChannelLevel=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, 5) ?: 0,
                activeBenchIndex = activeBenchIndex,
                benches = restoredBenches,
                screwdriver = entries.firstOrNull { it.startsWith("Screwdriver=") }
                    ?.substringAfter('=')?.let { name -> ScrewdriverTier.entries.firstOrNull { it.name == name } }
                    ?: ScrewdriverTier.Starter,
                pasteUsesRemaining = entries.firstOrNull { it.startsWith("PasteUses=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, PasteTubeUses) ?: 0,
                hasSystemUsb = entries.firstOrNull { it.startsWith("SystemUsb=") }
                    ?.substringAfter('=')?.toBooleanStrictOrNull() ?: false,
                powerMeterLevel = entries.firstOrNull { it.startsWith("PowerMeterLevel=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, 5)
                    ?: if (entries.firstOrNull { it.startsWith("PowerMeter=") }?.substringAfter('=')?.toBooleanStrictOrNull() == true) 1 else 0,
                thermalMeterLevel = entries.firstOrNull { it.startsWith("ThermalMeterLevel=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, 5)
                    ?: if (entries.firstOrNull { it.startsWith("ThermalMeter=") }?.substringAfter('=')?.toBooleanStrictOrNull() == true) 1 else 0,
                repairLevel = entries.firstOrNull { it.startsWith("RepairLevel=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, 5) ?: 0,
                mergeLevel = entries.firstOrNull { it.startsWith("MergeLevel=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceIn(0, 5) ?: 0,
                freeRefreshAvailable = entries.firstOrNull { it.startsWith("FreeRefresh=") }
                    ?.substringAfter('=')?.toBooleanStrictOrNull() ?: false,
                giveawayAvailable = entries.firstOrNull { it.startsWith("GiveawayAvailable=") }
                    ?.substringAfter('=')?.toBooleanStrictOrNull() ?: false,
                listedComputers = listedLines.map { (id, lines) ->
                    val unsold = lines.firstOrNull { it.startsWith("UnsoldChecks=") }
                        ?.substringAfter('=')?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    SelfOperatedListing(id, decodeComputer(lines), unsold)
                },
                secondhandMarket = secondhandMarket,
                secondhandSeed = entries.firstOrNull { it.startsWith("SecondhandSeed=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                secondhandInitialized = entries.firstOrNull { it.startsWith("SecondhandInit=") }
                    ?.substringAfter('=')?.toBooleanStrictOrNull() ?: secondhandMarket.isNotEmpty(),
                activeOrders = decodedOrders,
                completedOrders = entries.firstOrNull { it.startsWith("CompletedOrders=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                nextOrderSeed = entries.firstOrNull { it.startsWith("NextOrderSeed=") }
                    ?.substringAfter('=')?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            )
            return pending.fold(session) { current, product -> current.receive(product) }
        }
    }
}

private fun defaultBenches(
    workbenchLevel: Int,
    assembly: ComputerAssembly,
    parts: Map<ComputerPart, HardwarePart>,
    preferredDisk: ComputerPart,
): List<WorkbenchSlot> = (0 until workbenchLevel.coerceIn(1, 5)).map { idx ->
    if (idx == 0) {
        val owner = if (parts.isNotEmpty() || assembly.installed.isNotEmpty()) BenchOwnership.Owner else BenchOwnership.Idle
        WorkbenchSlot(0, owner, assembly, parts, preferredDisk)
    } else {
        WorkbenchSlot(idx)
    }
}

private fun StoredComputer.encode(): List<String> = buildList {
    add("Preferred=" + preferredDisk.name)
    ownerCustomerName?.let { add("OwnerCustomer=" + it.replace('|', '/')) }
    ownerOrderId?.let { add("OwnerOrderId=$it") }
    occupiedBenchIndex?.let { add("OccupiedBench=$it") }
    if (bootVerified) add("BootVerified=true")
    benchmarkRecord?.takeIf { it.hasRun }?.let { add("BenchRecord=${it.encode()}") }
    for ((slot, part) in parts) add("Mounted|${slot.name}|${part.encode()}")
    addAll(assembly.saveScrews())
    detachedPanel?.let { add("Panel|${it.encode()}") }
}

private fun decodeComputer(entries: List<String>): StoredComputer {
    val parts = mutableMapOf<ComputerPart, HardwarePart>()
    val screws = mutableMapOf<ComputerPart, MutableSet<Int>>()
    var detachedPanel: HardwarePart? = null
    var ownerCustomerName: String? = null
    var ownerOrderId: Int? = null
    var occupiedBenchIndex: Int? = null
    var bootVerified = false
    var benchmarkRecord: BenchmarkRecord? = null
    for (entry in entries) {
        val fields = entry.split('|')
        when (fields.first()) {
            "Mounted" -> parts[ComputerPart.valueOf(fields[1])] = decodePart(fields, 2)
            "Screw" -> screws.getOrPut(ComputerPart.valueOf(fields[1])) { mutableSetOf() }.add(fields[2].toInt())
            "Panel" -> detachedPanel = decodePart(fields, 1)
            else -> when {
                entry.startsWith("OwnerCustomer=") ->
                    ownerCustomerName = entry.removePrefix("OwnerCustomer=").takeIf { it.isNotBlank() }
                entry.startsWith("OwnerOrderId=") ->
                    ownerOrderId = entry.removePrefix("OwnerOrderId=").toIntOrNull()
                entry.startsWith("OccupiedBench=") ->
                    occupiedBenchIndex = entry.removePrefix("OccupiedBench=").toIntOrNull()
                entry == "BootVerified=true" -> bootVerified = true
                entry.startsWith("BenchRecord=") ->
                    benchmarkRecord = BenchmarkRecord.decode(entry.removePrefix("BenchRecord="))
            }
        }
    }
    val preferred = ComputerPart.entries.firstOrNull { "Preferred=" + it.name in entries } ?: ComputerPart.HardDrive
    return StoredComputer(
        ComputerAssembly(parts.keys.toSet(), screws),
        parts,
        preferred,
        detachedPanel,
        ownerCustomerName,
        ownerOrderId,
        occupiedBenchIndex,
        bootVerified,
        benchmarkRecord,
    )
}

private fun HardwarePart.encode(): String = with(specification) {
    listOf(product?.name.orEmpty(), durability, system.name, performanceTier, capacityGb, memoryRateMt, powerWatts, hasPaste, looseContact, instanceId, costBasis).joinToString("|")
}

private fun decodePart(fields: List<String>, start: Int): HardwarePart {
    val spec = HardwareSpecification(fields[start+3].toInt(), fields[start+4].toInt(), fields[start+5].toInt(), fields[start+6].toInt())
    return HardwarePart(
        spec,
        fields[start+1].toInt(),
        DiskSystem.valueOf(fields[start+2]),
        Product.entries.firstOrNull { it.name == fields[start] },
        fields.getOrNull(start+7)?.toBoolean() ?: false,
        fields.getOrNull(start+8)?.toBoolean() ?: false,
        fields.getOrNull(start+9)?.toLongOrNull() ?: 0L,
        fields.getOrNull(start+10)?.toIntOrNull() ?: 0,
    )
}
