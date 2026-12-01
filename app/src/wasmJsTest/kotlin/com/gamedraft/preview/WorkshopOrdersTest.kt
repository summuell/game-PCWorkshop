package com.gamedraft.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkshopOrdersTest {
    @Test
    fun allPhrasingBanksHaveAtLeastTenDistinctVariations() {
        val banks = listOf(
            OrderGenerator.powerShortagePhrasings,
            OrderGenerator.coolingShortagePhrasings,
            OrderGenerator.lowDurabilityGpuPhrasings,
            OrderGenerator.lowDurabilityRamPhrasings,
            OrderGenerator.lowDurabilityDrivePhrasings,
            OrderGenerator.looseContactPhrasings,
            OrderGenerator.pastePhrasings,
            OrderGenerator.reinstallOsPhrasings,
            OrderGenerator.upgradeRamPhrasings(32),
            OrderGenerator.upgradeStoragePhrasings(2000),
            OrderGenerator.upgradeGpuPhrasings("RTX 4070 SUPER"),
            OrderGenerator.upgradeCpuPhrasings("i7-13700K"),
            OrderGenerator.changeCasePhrasings(CaseStyle.White),
            OrderGenerator.hardVagueDiagnosisPhrasings,
            OrderGenerator.customBuildBenchmarkPhrasings("整机综合跑分 ≥ 14500"),
            OrderGenerator.upgradeBenchmarkPhrasings("显卡跑分 ≥ 22000"),
        )
        for (bank in banks) {
            assertTrue(bank.distinct().size >= 10, "Expected >= 10 distinct phrasings, got ${bank.distinct().size}")
        }
    }

    @Test
    fun orderGenerationRespectsToolUnlocksAndDurabilityRanges() {
        val starter = RepairSession()
        var sawZeroTo49Broken = false
        var saw50To79Healthy = false
        for (seed in 1..40) {
            val board = OrderGenerator.generateBoard(starter, seed)
            assertEquals(listOf(OrderDifficulty.Easy, OrderDifficulty.Medium, OrderDifficulty.Hard), board.map { it.difficulty })
            for (order in board) {
                assertFalse(OrderRequirement.FixPowerShortage in order.requirements)
                assertFalse(OrderRequirement.FixCoolingShortage in order.requirements)
                val build = order.customerBuild ?: continue
                val brokenSlots = order.requirements.filterIsInstance<OrderRequirement.FixLowDurability>().map { it.slot }.toSet()
                for ((slot, part) in build.parts) {
                    if (!slot.hasDurability) {
                        assertEquals(100, part.durability, "Non-durability part $slot must stay 100")
                    } else if (slot in brokenSlots) {
                        assertTrue(part.durability in 0..49, "Broken part $slot durability ${part.durability} out of 0..49")
                        sawZeroTo49Broken = true
                    } else {
                        assertTrue(part.durability in 50..100, "Healthy/loose part $slot durability ${part.durability} out of 50..100")
                        if (part.durability in 50..79) saw50To79Healthy = true
                    }
                }
            }
        }
        assertTrue(sawZeroTo49Broken, "Expected broken parts in 0..49 range")
        assertTrue(saw50To79Healthy, "Expected healthy parts spanning 50..79 range")

        val withMeters = starter.buyTool(ShopTool.PowerMeter).buyTool(ShopTool.ThermalMeter)
        var sawPower = false
        var sawCooling = false
        for (seed in 1..40) {
            val board = OrderGenerator.generateBoard(withMeters, seed)
            for (order in board) {
                if (OrderRequirement.FixPowerShortage in order.requirements) sawPower = true
                if (OrderRequirement.FixCoolingShortage in order.requirements) sawCooling = true
            }
        }
        assertTrue(sawPower, "Expected power shortage orders once PowerMeter is unlocked")
        assertTrue(sawCooling, "Expected cooling shortage orders once ThermalMeter is unlocked")
    }

    @Test
    fun upgradeValidationUsesStaticTheoryAndExemptsHealthy50To79Originals() {
        // Original PC has 65-durability RAM, 95-durability motherboard, 62-durability SSD, and RTX 3060 GPU.
        // Order asks to upgrade GPU to RTX 4070 SUPER (static score 19_800).
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 101L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 102L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 95, instanceId = 103L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 72, hasPaste = true, instanceId = 104L),
            ComputerPart.Cooler to Product.WhiteCooler.newPart().copy(durability = 68, instanceId = 105L),
            ComputerPart.MemoryLeft to Product.SamsungDdr5_16G_5600.newPart().copy(durability = 65, instanceId = 106L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 62, system = DiskSystem.Original, instanceId = 107L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 75, instanceId = 108L),
            ComputerPart.GraphicsCard to Product.Rtx3060.newPart().copy(durability = 90, instanceId = 109L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 110L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 111L),
        )
        val snap = OriginalBuildSnapshot.fromParts(origParts)
        val order = WorkshopOrder(
            id = 501,
            difficulty = OrderDifficulty.Medium,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "林晚",
            title = "显卡升级",
            description = "升级显卡",
            reward = 5_500,
            requirements = listOf(OrderRequirement.UpgradeGpu(staticGraphicsScore(Product.Rtx4070Super.newPart()), "RTX 4070 SUPER")),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = snap,
        )
        val accepted = RepairSession(availableOrders = listOf(order)).acceptOrder(501, 0)

        // 1. Installing 100-durability RTX 4060 (lower static tier) MUST FAIL
        val with4060 = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4060.newPart().copy(durability = 100)))
        }
        assertFalse(with4060.evaluateOrder(501).passed)

        // 2. Installing 80-durability RTX 4070 SUPER (static score meets target, durability == 80) MUST PASS
        //    even though original RAM (65), CPU (72), Cooler (68), SSD (62), PSU (75) remain untouched in 50..79!
        val with4070Super80 = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4070Super.newPart().copy(durability = 80)))
        }
        val evalOk = with4070Super80.evaluateOrder(501)
        assertTrue(evalOk.passed, "Expected 80-durability RTX 4070 SUPER + 50-79 exempted originals to pass, got: ${evalOk.feedback}")

        // 3. Replacing 95-durability Motherboard with 82-durability same-model board MUST PASS (>= min(80, 95) == 80)
        val withSwappedBoard82 = with4070Super80.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 82)))
        }
        assertTrue(withSwappedBoard82.evaluateOrder(501).passed)

        // 4. Replacing 2x8GB DDR4-3200 with 1x16GB DDR4-3200 (80+ durability) MUST PASS (fewer-sticks-higher-capacity)
        val twoStickParts = origParts + mapOf(
            ComputerPart.MemoryLeft to Product.HynixDdr4_8G_3200.newPart().copy(durability = 60, instanceId = 201L),
            ComputerPart.MemoryRight to Product.HynixDdr4_8G_3200.newPart().copy(durability = 70, instanceId = 202L),
        )
        val twoStickOrder = order.copy(
            id = 502,
            requirements = listOf(OrderRequirement.ApplyThermalPaste),
            customerBuild = StoredComputer(ComputerAssembly(twoStickParts.keys), twoStickParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(twoStickParts),
        )
        val consolidated = RepairSession(availableOrders = listOf(twoStickOrder))
            .acceptOrder(502, 0)
            .updateBench(0) { slot ->
                val newParts = slot.parts - ComputerPart.MemoryRight +
                    (ComputerPart.MemoryLeft to Product.SamsungDdr4_16G_3200.newPart().copy(durability = 85))
                slot.copy(assembly = ComputerAssembly(newParts.keys), parts = newParts)
            }
        val evalConsolidated = consolidated.evaluateOrder(502)
        assertTrue(evalConsolidated.passed, "Expected 2x8GB -> 1x16GB consolidation to pass, got: ${evalConsolidated.feedback}")
    }

    @Test
    fun multiWorkbenchExpansionOwnershipSwitchingAndSimultaneousOrders() {
        var session = RepairSession()
        assertEquals(1, session.workbenchLevel)
        assertEquals("工作台1-空闲", session.currentBench.displayName)
        // Workbench Lv.2 requires Studio Lv.2
        assertFalse(session.canBuyTool(ShopTool.WorkbenchLv2))
        session = session.buyTool(ShopTool.StudioLv2).buyTool(ShopTool.WorkbenchLv2)
        assertEquals(2, session.workbenchLevel)
        assertEquals(listOf("工作台1-空闲", "工作台2-空闲"), session.allBenches().map { it.displayName })

        // Install owner's case on bench 0 -> becomes 店主的电脑; storing keeps ownership; clearing frees bench 0
        session = session.buy(Product.Frame4000D)
        val caseId = session.inventory.first { it.type == ComputerPart.Chassis }.id
        session = session.install(caseId, ComputerPart.Chassis)
        assertEquals("工作台1-店主的电脑", session.benchAt(0).displayName)
        assertFalse(session.canClearCurrentBench)
        session = session.storeComputer()
        assertEquals("工作台1-店主的电脑", session.benchAt(0).displayName) // Ownership retained after store!
        assertTrue(session.canClearCurrentBench)
        session = session.clearCurrentBench()
        assertEquals("工作台1-空闲", session.benchAt(0).displayName)

        // Accept 2 orders simultaneously on bench 0 and bench 1
        session = session.ensureOrderBoard()
        val o1 = session.availableOrders[0]
        val o2 = session.availableOrders[1]
        session = session.acceptOrder(o1.id, 0).acceptOrder(o2.id, 1)
        assertEquals(2, session.activeOrders.size)
        assertEquals("工作台1-${o1.customerName}的电脑", session.benchAt(0).displayName)
        assertEquals("工作台2-${o2.customerName}的电脑", session.benchAt(1).displayName)

        // Switch to bench 1 and verify selection persists across save/restore
        session = session.selectBench(1)
        assertEquals(1, session.activeBenchIndex)
        assertFalse(session.canClearCurrentBench) // Order bench cannot be manually cleared

        // Store customer computer on bench 1: stored item carries customer name, bench keeps Order ownership
        val storedCustomerSession = session.storeComputer()
        val storedItem = storedCustomerSession.inventory.first { it.storedComputer != null }
        assertTrue(o2.customerName in storedItem.label, "Stored order computer label should include customer name: ${storedItem.label}")
        assertEquals("工作台2-${o2.customerName}的电脑", storedCustomerSession.benchAt(1).displayName)
        assertFalse(storedCustomerSession.canClearCurrentBench)

        val restored = RepairSession.restore(storedCustomerSession.save())
        assertEquals(2, restored.workbenchLevel)
        assertEquals(1, restored.activeBenchIndex)
        assertEquals(2, restored.activeOrders.size)
        assertEquals("工作台2-${o2.customerName}的电脑", restored.benchAt(1).displayName)
    }

    @Test
    fun abandonOrderPenaltiesKeepInventoryAllowDebtAndTriggerZeroCostFallback() {
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 901L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 902L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 903L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 85, hasPaste = true, instanceId = 904L),
            ComputerPart.Cooler to Product.WhiteCooler.newPart().copy(durability = 80, instanceId = 905L),
            ComputerPart.MemoryLeft to Product.SamsungDdr5_16G_5600.newPart().copy(durability = 75, instanceId = 906L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 85, system = DiskSystem.Original, instanceId = 907L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 90, instanceId = 908L),
            ComputerPart.GraphicsCard to Product.Rtx3060.newPart().copy(durability = 15, instanceId = 909L), // Broken original
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 910L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 911L),
        )
        val snap = OriginalBuildSnapshot.fromParts(origParts)
        val order = WorkshopOrder(
            id = 700,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "阿杰",
            title = "显卡故障",
            description = "黑屏",
            reward = 2_500,
            requirements = listOf(OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = snap,
        )

        // Case A: All original parts untouched on bench (even broken GPU!) -> 0 compensation, only 10% forfeit (250)
        val untouched = RepairSession(balance = 100, availableOrders = listOf(order)).acceptOrder(700, 0)
        val penaltyA = untouched.calculateAbandonPenalty(700)
        assertEquals(250, penaltyA.forfeitFee)
        assertEquals(0, penaltyA.compensationFee)
        assertEquals(listOf("需要扣除违约金 250 元"), penaltyA.confirmationLines)

        // Case B: Remove broken GPU to inventory and put a downgraded/low-durability non-original GPU on bench
        val tampered = untouched.updateBench(0) { slot ->
            slot.copy(parts = slot.parts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart().copy(durability = 70)))
        }.copy(inventory = listOf(InventoryItem(1, ComputerPart.GraphicsCard, origParts.getValue(ComputerPart.GraphicsCard))))
        val penaltyB = tampered.calculateAbandonPenalty(700)
        val expectedComp = (Product.Rtx3060.price * 110 + 50) / 100
        assertEquals(250, penaltyB.forfeitFee)
        assertEquals(expectedComp, penaltyB.compensationFee)
        assertEquals(
            listOf("需要扣除违约金 250 元", "需要扣除赔偿金 $expectedComp 元"),
            penaltyB.confirmationLines,
        )

        // Confirm abandon: balance goes negative, bench cleared (tampered GPU NOT returned), inventory UNTOUCHED!
        val afterAbandon = tampered.abandonOrder(700)
        assertEquals(100 - 250 - expectedComp, afterAbandon.balance)
        assertTrue(afterAbandon.balance < 0)
        assertEquals("工作台1-空闲", afterAbandon.benchAt(0).displayName)
        assertTrue(afterAbandon.benchAt(0).isEmpty)
        assertEquals(1, afterAbandon.inventory.size) // Inventory completely preserved!
        assertEquals(909L, afterAbandon.inventory.single().part.instanceId)

        // Negative balance persists through save/restore
        val restoredDebt = RepairSession.restore(afterAbandon.save())
        assertEquals(afterAbandon.balance, restoredDebt.balance)

        // Debt zero-cost fallback: Easy order must be executable at zero cost (no paste if pasteUsesRemaining == 0)
        for (seed in 1..20) {
            val board = OrderGenerator.generateBoard(afterAbandon, seed)
            val easyReqs = board.first().requirements
            assertTrue(
                easyReqs.all { it is OrderRequirement.FixLooseContact || it is OrderRequirement.ReinstallSystem },
                "When balance < 0 and paste == 0, Easy order must be loose-contact or reinstall, got $easyReqs",
            )
        }
    }

    @Test
    fun looseContactIsClearedByUnpluggingAndReinserting() {
        val parts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart(),
            ComputerPart.SidePanel to Product.Frame4000D.newPart(),
            ComputerPart.Motherboard to Product.RogZ790A.newPart(),
            ComputerPart.Processor to Product.I7_13700K.newPart().copy(hasPaste = true),
            ComputerPart.Cooler to Product.WhiteCooler.newPart(),
            ComputerPart.MemoryLeft to Product.VengeanceRgbWhite.newPart().copy(looseContact = true),
            ComputerPart.SolidStateDrive to Product.Pro990_2T.newPart().copy(system = DiskSystem.Original),
            ComputerPart.PowerSupply to Product.Focus850White.newPart(),
            ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart(),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart(),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart(),
        )
        var session = RepairSession(
            assembly = ComputerAssembly(installed = parts.keys),
            parts = parts,
            preferredDisk = ComputerPart.SolidStateDrive,
        )
        assertNull(session.detectedPart(ComputerPart.MemoryLeft))
        assertEquals(StartupStage.SelfTest, session.firstStartupFailure())

        for (i in ComputerPart.SidePanel.screws.indices) {
            session = session.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Loosen)
        }
        session = session.remove(ComputerPart.SidePanel)
        session = session.remove(ComputerPart.MemoryLeft)
        val ramItem = session.inventory.first { it.type == ComputerPart.MemoryLeft }
        assertFalse(ramItem.part.looseContact)
        session = session.install(ramItem.id, ComputerPart.MemoryLeft)
        assertNotNull(session.detectedPart(ComputerPart.MemoryLeft))
        assertNull(session.firstStartupFailure())
    }

    @Test
    fun acceptSolveSubmitAndPersistOrderLifecycle() {
        val parts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 1L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 2L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(instanceId = 3L),
            ComputerPart.Processor to Product.I7_13700K.newPart().copy(hasPaste = true, instanceId = 4L),
            ComputerPart.Cooler to Product.WhiteCooler.newPart().copy(instanceId = 5L),
            ComputerPart.MemoryLeft to Product.VengeanceRgbWhite.newPart().copy(instanceId = 6L),
            ComputerPart.SolidStateDrive to Product.Pro990_2T.newPart().copy(system = DiskSystem.Blank, instanceId = 7L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(instanceId = 8L),
            ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart().copy(instanceId = 9L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 10L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 11L),
        )
        val order = WorkshopOrder(
            id = 99,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "阿杰",
            title = "重装系统",
            description = OrderGenerator.reinstallOsPhrasings.first(),
            reward = 800,
            requirements = listOf(OrderRequirement.ReinstallSystem),
            customerBuild = StoredComputer(ComputerAssembly(parts.keys), parts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(parts),
        )
        var session = RepairSession(availableOrders = listOf(order)).acceptOrder(99, 0)
        assertEquals(99, session.activeOrder?.id)
        assertNotNull(session.chassis)
        assertEquals("工作台1-阿杰的电脑", session.benchAt(0).displayName)

        // Persist & restore active order with snapshot
        val restored = RepairSession.restore(session.save())
        assertEquals(99, restored.activeOrder?.id)
        assertEquals(listOf(OrderRequirement.ReinstallSystem), restored.activeOrder?.requirements)
        assertNotNull(restored.activeOrder?.originalSnapshot)

        val (_, failEval) = session.submitOrder(99)
        assertFalse(failEval.passed)

        val balanceBefore = session.balance
        session = session.finishInstallation(ComputerPart.SolidStateDrive)
        val (paid, okEval) = session.submitOrder(99)
        assertTrue(okEval.passed, okEval.feedback)
        assertEquals(balanceBefore + 800, paid.balance)
        assertEquals(1, paid.completedOrders)
        assertTrue(paid.activeOrders.isEmpty())
        assertEquals("工作台1-空闲", paid.benchAt(0).displayName)
        assertNull(paid.chassis)
        assertEquals(3, paid.availableOrders.size)
    }
}
