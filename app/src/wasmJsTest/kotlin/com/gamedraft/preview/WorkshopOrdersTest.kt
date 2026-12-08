package com.gamedraft.preview

import kotlin.math.roundToInt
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
            OrderPhrasings.powerShortagePhrasings,
            OrderPhrasings.coolingShortagePhrasings,
            OrderPhrasings.lowDurabilityGpuPhrasings,
            OrderPhrasings.lowDurabilityRamPhrasings,
            OrderPhrasings.lowDurabilityDrivePhrasings,
            OrderPhrasings.lowDurabilityCpuPhrasings,
            OrderPhrasings.lowDurabilityPsuPhrasings,
            OrderPhrasings.lowDurabilityCoolerPhrasings,
            OrderPhrasings.lowDurabilityBoardPhrasings,
            OrderPhrasings.looseContactPhrasings,
            OrderPhrasings.pastePhrasings,
            OrderPhrasings.reinstallOsPhrasings,
            OrderPhrasings.upgradeRamPhrasings(32, "内存-三星-DDR4-8G-2666"),
            OrderPhrasings.upgradeStoragePhrasings(2000, "硬盘-西数-NVMe-1T"),
            OrderPhrasings.limitedUpgradePhrasings("显卡", "蓝宝石-RX6600-8G", "微星-RTX3060-12G ~ 微星-RTX4060-8G"),
            OrderPhrasings.unlimitedUpgradePhrasings("显卡", "蓝宝石-RX6600-8G"),
            OrderPhrasings.downgradeBoundedPhrasings("显卡", false, "英伟达-RTX5080-16G", "蓝宝石-RX7800XT-16G ~ AMD-RX9070XT-16G"),
            OrderPhrasings.downgradeBoundedPhrasings("显卡", true, "英伟达-RTX5080-16G", "蓝宝石-RX7800XT-16G ~ AMD-RX9070XT-16G"),
            OrderPhrasings.downgradeAnyPhrasings("显卡", false, "英伟达-RTX5080-16G"),
            OrderPhrasings.downgradeAnyPhrasings("显卡", true, "英伟达-RTX5080-16G"),
            OrderPhrasings.missingPartStoryPhrasings("显卡"),
            OrderPhrasings.changeCasePhrasings(CaseStyle.White),
            OrderPhrasings.hardVagueDiagnosisPhrasings,
            OrderPhrasings.customBuildBenchmarkPhrasings("整机综合跑分 ≥ 14500", 0),
            OrderPhrasings.customBuildUnlimitedPhrasings,
            OrderPhrasings.customBuildMaxSpecPhrasings,
        )
        for (bank in banks) {
            assertTrue(bank.distinct().size >= 10, "Expected >= 10 distinct phrasings, got ${bank.distinct().size}")
            for (line in bank) {
                assertFalse(line.startsWith("顺便") || line.startsWith("顺手"), "Phrasing must not start with 顺便/顺手: $line")
                assertFalse("从0装机" in line || "从 0 装机" in line || "从零" in line, "Must not mention 从0装机/从零: $line")
                assertFalse("1~3" in line || "-1 级" in line || "+1 级" in line, "Must not expose tier offsets: $line")
                assertFalse("不结算" in line || "按实价" in line || "按实际" in line || "¥" in line, "Must not sound like billing rulebook: $line")
            }
        }
        for (line in OrderPhrasings.limitedUpgradePhrasings("显卡")) {
            assertFalse("预算不封顶" in line || "顶配随便" in line || "照单全收" in line, "Limited upgrade must not mislead: $line")
        }
    }

    @Test
    fun orderGenerationRespectsToolUnlocksUsbAndDurabilityRanges() {
        val starter = RepairSession() // balance = 2000, no USB, no meters
        var sawZeroTo49Broken = false
        var saw50To79Healthy = false
        val seenCustomers = mutableSetOf<String>()
        for (seed in 1..40) {
            val board = OrderGenerator.generateBoard(starter, seed)
            assertEquals(OrderBoardSize, board.size)
            assertEquals(EasyOrderSlots, board.count { it.difficulty == OrderDifficulty.Easy })
            assertEquals(MediumOrderSlots, board.count { it.difficulty == OrderDifficulty.Medium })
            assertEquals(HardOrderSlots, board.count { it.difficulty == OrderDifficulty.Hard })
            assertEquals(OrderBoardSize, board.map { it.customerName }.distinct().size, "Board orders must have distinct customer names")
            seenCustomers += board.map { it.customerName }
            for (order in board) {
                assertFalse(OrderRequirement.FixPowerShortage in order.requirements)
                assertFalse(OrderRequirement.FixCoolingShortage in order.requirements)
                assertFalse(OrderRequirement.ReinstallSystem in order.requirements, "No ReinstallSystem without SystemUsb")
                assertFalse(order.requirements.any { it is OrderRequirement.ReachBenchmark }, "No ReachBenchmark without SystemUsb")
                val build = order.customerBuild ?: continue
                val brokenSlots = (
                    order.requirements.filterIsInstance<OrderRequirement.FixLowDurability>().map { it.slot } +
                    order.requirements.filterIsInstance<OrderRequirement.FlexibleReplace>().map { it.slot }
                ).toSet()
                val maybeBrokenSlots = order.requirements.filterIsInstance<OrderRequirement.DowngradePart>().map { it.slot }.toSet()
                val isJustBoot = OrderRequirement.JustBoot in order.requirements
                for ((slot, part) in build.parts) {
                    if (!slot.hasDurability) {
                        assertEquals(100, part.durability)
                    } else if (slot in brokenSlots) {
                        assertTrue(part.durability in 0..49)
                        sawZeroTo49Broken = true
                    } else if (slot in maybeBrokenSlots || isJustBoot) {
                        assertTrue(part.durability in 0..100)
                    } else {
                        assertTrue(part.durability in 50..100)
                        if (part.durability in 50..79) saw50To79Healthy = true
                    }
                }
            }
        }
        assertTrue(sawZeroTo49Broken)
        assertTrue(saw50To79Healthy)
        assertTrue(seenCustomers.size >= 40)

        val unlocked = RepairSession(balance = 50_000)
            .buyTool(ShopTool.SystemUsb)
            .buyTool(ShopTool.PowerMeter)
            .buyTool(ShopTool.ThermalMeter)
        var sawPower = false
        var sawCooling = false
        var sawReinstall = false
        for (seed in 1..40) {
            for (order in OrderGenerator.generateBoard(unlocked, seed)) {
                if (OrderRequirement.FixPowerShortage in order.requirements) sawPower = true
                if (OrderRequirement.FixCoolingShortage in order.requirements) sawCooling = true
                if (OrderRequirement.ReinstallSystem in order.requirements) sawReinstall = true
            }
        }
        assertTrue(sawPower)
        assertTrue(sawCooling)
        assertTrue(sawReinstall)
    }

    @Test
    fun settlementInvoiceCalculatesNewVsRepairedTradeInPasteLaborAndCaps() {
        // Case 1: Upgrade GPU from healthy 90-durability RTX 3060 (¥1999) to RTX 4070 SUPER (¥4699),
        // player installs RTX 5090 (¥16499) -> capped at target ¥4699 * 1.1 = ¥5169!
        // Removed healthy 90-durability RTX 3060 -> 50% trade-in deduction = -¥1000!
        // Pure GPU swap -> NO thermal paste fee!
        // 1★ reputation -> Medium labor fee = 100 * 1.2 = ¥120, XP = +10!
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 101L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 102L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 95, instanceId = 103L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 72, hasPaste = true, instanceId = 104L),
            ComputerPart.Cooler to Product.CoolerAk620.newPart().copy(durability = 68, instanceId = 105L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 65, instanceId = 106L),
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
            customerName = "设计师林晚",
            title = "显卡升级",
            description = "升级显卡",
            requirements = listOf(
                OrderRequirement.UpgradeGpu(staticGraphicsScore(Product.Rtx4070Super.newPart()), "RTX 4070 SUPER", Product.Rtx4070Super.price),
            ),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = snap,
        )
        val accepted = RepairSession(balance = 5_000, reputationStars = 1, availableOrders = listOf(order))
            .acceptOrder(501, 0)

        // 100-durability RTX 4060 fails static tier check
        val with4060 = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4060.newPart().copy(durability = 100)))
        }
        assertFalse(with4060.evaluateOrder(501).passed)

        // 80-durability RTX 5090 fails before boot verification, then passes after boot verification & gets capped at RTX 4070 SUPER target price
        val with5090Unverified = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx5090.newPart().copy(durability = 80)))
        }
        assertFalse(with5090Unverified.evaluateOrder(501).passed)
        val with5090 = with5090Unverified.markBootVerified()
        val (paid, eval) = with5090.submitOrder(501)
        assertTrue(eval.passed, eval.feedback)
        val invoice = assertNotNull(eval.invoice)
        // 1★ reputation: markup 1.26× on capped RTX 4070 SUPER target price (¥3899), NO trade-in deduction, NO OS install fee, Medium labor ¥360
        val expectedParts = (Product.Rtx4070Super.price * 1.26).roundToInt()
        val expectedLabor = 360
        val expectedXp = 10 + (Product.Rtx4070Super.price / 1000) // base 10 + floor(3899 / 1000) = 13
        assertEquals(expectedParts + expectedLabor, invoice.totalAmount)
        assertTrue(invoice.lines.none { "系统安装费" in it.label })
        assertTrue(invoice.lines.none { "以旧换新" in it.label })
        assertEquals(expectedXp, invoice.xpEarned)
        assertEquals(5_000 + invoice.totalAmount, paid.balance)
        assertEquals(expectedXp, paid.reputationXp)
        assertTrue(paid.freeRefreshAvailable)
        assertTrue(paid.giveawayAvailable)

        // Free refresh is non-stacking and consumed on use
        val refreshed = paid.useFreeRefresh()
        assertFalse(refreshed.freeRefreshAvailable)
        assertEquals(refreshed, refreshed.useFreeRefresh())

        // Case 2: Repaired original broken GPU (same instanceId) stays 1.0x even at 5★ (where new parts are 1.35x!), and counts in scale XP
        val brokenParts = origParts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart().copy(durability = 20, instanceId = 109L))
        val brokenOrder = WorkshopOrder(
            id = 502,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "主播阿杰",
            title = "黑屏维修",
            description = "黑屏",
            requirements = listOf(OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)),
            customerBuild = StoredComputer(ComputerAssembly(brokenParts.keys), brokenParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(brokenParts),
        )
        val repairedSession = RepairSession(balance = 2_000, reputationStars = 5, availableOrders = listOf(brokenOrder))
            .acceptOrder(502, 0)
            .updateBench(0) {
                it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart().copy(durability = 100, instanceId = 109L)))
            }
            .markBootVerified()
        val (_, evalRepaired) = repairedSession.submitOrder(502)
        assertTrue(evalRepaired.passed, evalRepaired.feedback)
        val repInvoice = assertNotNull(evalRepaired.invoice)
        // 1.0x Rx6600 (1399) + 5★ Easy labor (400) = 1799 (no trade-in, no paste!)
        assertEquals(Product.Rx6600.price + 400, repInvoice.totalAmount)
        assertEquals(5 + (Product.Rx6600.price / 1000), repInvoice.xpEarned) // 5 + 1 = 6

        // Verify 5★ new replacement GPU bills at 1.50x
        val replacedSession = RepairSession(balance = 2_000, reputationStars = 5, availableOrders = listOf(brokenOrder))
            .acceptOrder(502, 0)
            .updateBench(0) {
                it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart().copy(durability = 100, instanceId = 9999L)))
            }
            .markBootVerified()
        val (_, evalReplaced) = replacedSession.submitOrder(502)
        assertTrue(evalReplaced.passed, evalReplaced.feedback)
        val repNewInvoice = assertNotNull(evalReplaced.invoice)
        assertEquals((Product.Rx6600.price * 1.50).roundToInt() + 400, repNewInvoice.totalAmount)

        // Verify 3★ Blind Diagnosis order adds fixed ¥500 专家检查费
        assertEquals(500, BlindDiagnosisBaseFee)
        val blindOrder = brokenOrder.copy(id = 503, difficulty = OrderDifficulty.Hard, title = "盲检排障 · 神秘铁盒")
        val blindSession = RepairSession(balance = 2_000, reputationStars = 0, availableOrders = listOf(blindOrder))
            .acceptOrder(503, 0)
            .updateBench(0) {
                it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart().copy(durability = 100, instanceId = 109L)))
            }
            .markBootVerified()
        val (_, evalBlind) = blindSession.submitOrder(503)
        assertTrue(evalBlind.passed, evalBlind.feedback)
        val blindInvoice = assertNotNull(evalBlind.invoice)
        assertTrue(blindInvoice.lines.any { "专家检查费" in it.label && it.amount == BlindDiagnosisBaseFee })
        assertEquals(Product.Rx6600.price + 400 + BlindDiagnosisBaseFee, blindInvoice.totalAmount)
    }

    @Test
    fun multiWorkbenchExpansionOwnershipSwitchingAndSimultaneousOrders() {
        var session = RepairSession(balance = 100_000)
        assertEquals(1, session.workbenchLevel)
        assertEquals("工作台1-空闲", session.currentBench.displayName)
        assertFalse(session.canBuyTool(ShopTool.WorkbenchLv2))
        session = session.buyTool(ShopTool.StudioLv2).buyTool(ShopTool.WorkbenchLv2)
        assertEquals(2, session.workbenchLevel)
        assertEquals(listOf("工作台1-空闲", "工作台2-空闲"), session.allBenches().map { it.displayName })

        // Owner bench: storing retains ownership; clearing frees bench
        session = session.buy(Product.Frame4000D)
        val caseId = session.inventory.first { it.type == ComputerPart.Chassis }.id
        session = session.install(caseId, ComputerPart.Chassis)
        assertEquals("工作台1-店主的电脑", session.benchAt(0).displayName)
        assertFalse(session.canClearCurrentBench)
        session = session.storeComputer()
        assertEquals("工作台1-店主的电脑", session.benchAt(0).displayName)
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

        // Order bench cannot be manually cleared even after storing customer computer (per Spec 6.3)
        session = session.selectBench(1)
        assertFalse(session.canClearCurrentBench)
        val storedCustomerSession = session.storeComputer()
        val storedItem = storedCustomerSession.inventory.first { it.storedComputer != null }
        assertTrue(o2.customerName in storedItem.label)
        assertEquals("工作台2-${o2.customerName}的电脑", storedCustomerSession.benchAt(1).displayName)
        assertFalse(storedCustomerSession.canClearCurrentBench)

        val restored = RepairSession.restore(storedCustomerSession.save())
        assertEquals(2, restored.workbenchLevel)
        assertEquals(1, restored.activeBenchIndex)
        assertEquals(2, restored.activeOrders.size)
        assertEquals("工作台2-${o2.customerName}的电脑", restored.benchAt(1).displayName)
    }

    @Test
    fun abandonOrderUsesLaborForfeitAnd120PercentCompensationWithZeroCostFallback() {
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 901L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 902L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 903L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 85, hasPaste = true, instanceId = 904L),
            ComputerPart.Cooler to Product.CoolerAk620.newPart().copy(durability = 80, instanceId = 905L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 75, instanceId = 906L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 85, system = DiskSystem.Original, instanceId = 907L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 90, instanceId = 908L),
            ComputerPart.GraphicsCard to Product.Rtx3060.newPart().copy(durability = 15, instanceId = 909L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 910L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 911L),
        )
        val snap = OriginalBuildSnapshot.fromParts(origParts)
        val order = WorkshopOrder(
            id = 700,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "玩家阿杰",
            title = "显卡故障",
            description = "黑屏",
            requirements = listOf(OrderRequirement.FixLowDurability(ComputerPart.GraphicsCard)),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = snap,
        )

        // Untouched original parts on bench -> 0 compensation, 100% Easy 0★ labor forfeit = ¥200
        val untouched = RepairSession(balance = 100, availableOrders = listOf(order)).acceptOrder(700, 0)
        val penaltyA = untouched.calculateAbandonPenalty(700)
        assertEquals(200, penaltyA.forfeitFee)
        assertEquals(0, penaltyA.compensationFee)
        assertEquals(listOf("需要扣除违约金 200 元"), penaltyA.confirmationLines)

        // Tampered non-compliant GPU -> 1.2x Rtx3060 purchase price compensation
        val tampered = untouched.updateBench(0) { slot ->
            slot.copy(parts = slot.parts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart().copy(durability = 70)))
        }.copy(inventory = listOf(InventoryItem(1, ComputerPart.GraphicsCard, origParts.getValue(ComputerPart.GraphicsCard))))
        val penaltyB = tampered.calculateAbandonPenalty(700)
        val expectedComp = (Product.Rtx3060.price * 1.2).roundToInt() // 2399
        assertEquals(200, penaltyB.forfeitFee)
        assertEquals(expectedComp, penaltyB.compensationFee)
        assertEquals(
            listOf("需要扣除违约金 200 元", "需要扣除赔偿金 $expectedComp 元"),
            penaltyB.confirmationLines,
        )

        val (afterAbandon, abandonInvoice) = tampered.abandonOrderWithInvoice(700)
        assertNotNull(abandonInvoice)
        assertTrue(abandonInvoice.isAbandon)
        assertEquals(-(200 + expectedComp), abandonInvoice.totalAmount)
        assertEquals(100 - 200 - expectedComp, afterAbandon.balance)
        assertTrue(afterAbandon.balance < 0)
        assertEquals("工作台1-空闲", afterAbandon.benchAt(0).displayName)
        assertEquals(1, afterAbandon.inventory.size)

        // Stored customer PC loses owner name on abandon
        val storedThenAbandoned = untouched.storeComputer().abandonOrder(700)
        val keptComputer = storedThenAbandoned.inventory.first { it.storedComputer != null }
        assertNull(keptComputer.storedComputer?.ownerCustomerName)
        assertFalse("阿杰" in keptComputer.label)

        // Negative balance no longer locks Easy orders to zero-cost loose-contact (overdraft -¥10,000 is available)
        val easyReqTypes = mutableSetOf<String>()
        for (seed in 1..30) {
            val board = OrderGenerator.generateBoard(afterAbandon, seed)
            easyReqTypes += board.first().requirements.map { it::class.simpleName.orEmpty() }
        }
        assertTrue(easyReqTypes.size >= 3, "Expected diverse Easy orders even when balance < 0, got $easyReqTypes")
    }

    @Test
    fun looseContactIsClearedByUnpluggingAndReinserting() {
        val parts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart(),
            ComputerPart.SidePanel to Product.Frame4000D.newPart(),
            ComputerPart.Motherboard to Product.RogZ790A.newPart(),
            ComputerPart.Processor to Product.I7_13700K.newPart().copy(hasPaste = true),
            ComputerPart.Cooler to Product.CoolerAk620.newPart(),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(looseContact = true),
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
    fun powerAndCoolingShortageInvoicesCapAtLowestQualifyingCatalogTier() {
        // Underpowered & undercooled build: i7-13700K (210W) + RTX 4070 Ti (285W) + 16GB RAM (3W) + NVMe (6W) = 504W
        // Lowest qualifying PSU >= 504W is Psu650Gold (650W, ¥459); lowest qualifying cooler >= 210W is CoolerAk620 (220W, ¥219).
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 1101L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 1102L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 1103L),
            ComputerPart.Processor to Product.I7_13700K.newPart().copy(durability = 90, hasPaste = true, instanceId = 1104L),
            ComputerPart.Cooler to Product.CoolerAxp90.newPart().copy(durability = 90, instanceId = 1105L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 90, instanceId = 1106L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 90, system = DiskSystem.Original, instanceId = 1107L),
            ComputerPart.PowerSupply to Product.Psu500Bronze.newPart().copy(durability = 90, instanceId = 1108L),
            ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart().copy(durability = 90, instanceId = 1109L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 1110L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 1111L),
        )
        val order = WorkshopOrder(
            id = 801,
            difficulty = OrderDifficulty.Medium,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "程序员小陈",
            title = "供电与散热整改",
            description = "跑分偏低且发烫",
            requirements = listOf(OrderRequirement.FixPowerShortage, OrderRequirement.FixCoolingShortage),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
        )
        // Overkill Psu2200Plat (¥3499) + CoolerLt720 (¥799) are REJECTED (prevents arbitrage & player loss)
        val overkillSession = RepairSession(balance = 10_000, powerMeterLevel = 1, thermalMeterLevel = 1, availableOrders = listOf(order))
            .acceptOrder(801, 0)
            .updateBench(0) { slot ->
                slot.copy(
                    parts = slot.parts +
                        (ComputerPart.PowerSupply to Product.Psu2200Plat.newPart()) +
                        (ComputerPart.Cooler to Product.CoolerLt720.newPart()),
                )
            }
            .markBootVerified()
        assertFalse(overkillSession.evaluateOrder(801).passed)

        // Installing exact lowest qualifying PSU (Psu650Gold) + Cooler (CoolerAk620) PASSES & bills at exact markup
        val session = overkillSession
            .updateBench(0) { slot ->
                slot.copy(
                    parts = slot.parts +
                        (ComputerPart.PowerSupply to Product.Psu650Gold.newPart()) +
                        (ComputerPart.Cooler to Product.CoolerAk620.newPart()),
                )
            }
            .markBootVerified()
        val (_, eval) = session.submitOrder(801)
        assertTrue(eval.passed, eval.feedback)
        val invoice = assertNotNull(eval.invoice)
        val expectedPsuBill = (Product.Psu650Gold.price * 1.2).roundToInt()
        val expectedCoolerBill = (Product.CoolerAk620.price * 1.2).roundToInt()
        val expectedTotal = expectedPsuBill + expectedCoolerBill + PasteChargePerUse + 300
        assertEquals(expectedTotal, invoice.totalAmount)
    }

    @Test
    fun replacingBrokenNvmeIntoSecondaryM2SlotPassesAndChargesOsInstallFee() {
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 1301L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 1302L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 95, instanceId = 1303L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 90, hasPaste = true, instanceId = 1304L),
            ComputerPart.Cooler to Product.CoolerAk620.newPart().copy(durability = 90, instanceId = 1305L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 90, instanceId = 1306L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 6, system = DiskSystem.Original, instanceId = 1307L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 90, instanceId = 1308L),
            ComputerPart.GraphicsCard to Product.Rtx4060.newPart().copy(durability = 90, instanceId = 1309L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 1310L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 1311L),
        )
        val order = WorkshopOrder(
            id = 950,
            difficulty = OrderDifficulty.Medium,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "程序员阿远",
            title = "固态损坏换新",
            description = "找不到启动盘",
            requirements = listOf(OrderRequirement.FixLowDurability(ComputerPart.SolidStateDrive)),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
        )
        // Install brand-new 100-durability Samsung 990 EVO 1TB into M.2_2 (SolidStateDrive2) and reinstall OS
        val replacedParts = (origParts - ComputerPart.SolidStateDrive) + (
            ComputerPart.SolidStateDrive2 to Product.Samsung990Evo_1T.newPart().copy(durability = 100, system = DiskSystem.Reinstalled)
            )
        val session = RepairSession(balance = 2_000, reputationStars = 0, hasSystemUsb = true, availableOrders = listOf(order))
            .acceptOrder(950, 0)
            .updateBench(0) {
                it.copy(
                    assembly = ComputerAssembly(installed = replacedParts.keys),
                    parts = replacedParts,
                    preferredDisk = ComputerPart.SolidStateDrive2,
                )
            }
            .markBootVerified()

        val (_, eval) = session.submitOrder(950)
        assertTrue(eval.passed, eval.feedback)
        val invoice = assertNotNull(eval.invoice)
        val expectedDriveBill = (Product.Samsung990Evo_1T.price * 1.20).roundToInt()
        assertEquals(expectedDriveBill + OsInstallBaseFee + 300, invoice.totalAmount)
        assertTrue(invoice.lines.any { "系统安装费" in it.label })
    }

    @Test
    fun storedComputerCannotOccupySecondBenchUntilOriginalReleased() {
        var session = RepairSession(balance = 50_000)
            .buyTool(ShopTool.StudioLv2)
            .buyTool(ShopTool.WorkbenchLv2)
            .buy(Product.Frame4000D)
        val caseId = session.inventory.first { it.type == ComputerPart.Chassis }.id
        session = session.install(caseId, ComputerPart.Chassis)
        session = session.storeComputer()
        val storedItem = session.inventory.first { it.storedComputer != null }
        assertEquals(0, storedItem.storedComputer?.occupiedBenchIndex)

        // Switching to idle bench 1: cannot place while bench 0 still occupied
        val onBench1 = session.selectBench(1)
        assertFalse(onBench1.canInstall(storedItem, ComputerPart.Chassis))
        assertNotNull(onBench1.installBlockerReason(storedItem, ComputerPart.Chassis))

        // Clearing bench 0 releases occupiedBenchIndex, allowing placement on bench 1
        val cleared = session.clearCurrentBench().selectBench(1)
        val releasedItem = cleared.inventory.first { it.storedComputer != null }
        assertNull(releasedItem.storedComputer?.occupiedBenchIndex)
        assertTrue(cleared.canInstall(releasedItem, ComputerPart.Chassis))
        val placedOn1 = cleared.install(releasedItem.id, ComputerPart.Chassis)
        assertEquals(Product.Frame4000D, placedOn1.chassis)
    }

    @Test
    fun bootVerificationAndBenchmarkRecordingClearBoundariesAndSubmissionGate() {
        val parts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 1201L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 1202L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 95, instanceId = 1203L),
            ComputerPart.Processor to Product.I7_13700K.newPart().copy(durability = 95, hasPaste = true, instanceId = 1204L),
            ComputerPart.Cooler to Product.CoolerLt720.newPart().copy(durability = 95, instanceId = 1205L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 95, instanceId = 1206L),
            ComputerPart.SolidStateDrive to Product.Pro990_2T.newPart().copy(durability = 95, system = DiskSystem.Original, instanceId = 1207L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 95, instanceId = 1208L),
            ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart().copy(durability = 95, instanceId = 1209L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 1210L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 1211L),
        )
        val benchOrder = WorkshopOrder(
            id = 901,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "极客老周",
            title = "显卡跑分达标",
            description = "显卡跑分需达标",
            requirements = listOf(OrderRequirement.ReachBenchmark(BenchmarkMetric.Graphics, 24_000)),
            customerBuild = StoredComputer(ComputerAssembly(parts.keys), parts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(parts),
            budgetCap = 6_000,
        )
        var session = RepairSession(balance = 5_000, hasSystemUsb = true, availableOrders = listOf(benchOrder))
            .acceptOrder(901, 0)

        // Blocked before boot verification
        assertFalse(session.evaluateOrder(901).passed)

        // Boot verified, still blocked until benchmark has run
        session = session.markBootVerified()
        assertTrue(session.bootVerified)
        assertFalse(session.evaluateOrder(901).passed)

        // Record benchmark (RTX 4070 Ti static = 26,000 >= 24,000) -> passes!
        val run1 = session.runHardwareBenchmark(random = null)
        session = session.recordBenchmark(run1)
        assertTrue(session.evaluateOrder(901).passed)

        // Exempt actions: loosening/tightening side panel screws, removing & reinstalling side panel, and store/restore do NOT clear verification/benchmark
        for (i in ComputerPart.SidePanel.screws.indices) {
            session = session.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Loosen)
        }
        session = session.remove(ComputerPart.SidePanel)
        val panelId = session.inventory.first { it.type == ComputerPart.SidePanel }.id
        session = session.install(panelId, ComputerPart.SidePanel)
        for (i in ComputerPart.SidePanel.screws.indices) {
            session = session.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Tighten)
        }
        assertTrue(session.bootVerified)
        assertNotNull(session.benchmarkRecord)

        session = session.storeComputer()
        val storedId = session.inventory.first { it.storedComputer != null }.id
        session = session.install(storedId, ComputerPart.Chassis)
        assertTrue(session.bootVerified)
        assertNotNull(session.benchmarkRecord)
        assertTrue(session.evaluateOrder(901).passed)

        // Persistence roundtrip preserves bootVerified and benchmarkRecord
        val restored = RepairSession.restore(session.save())
        assertTrue(restored.bootVerified)
        assertEquals(session.benchmarkRecord, restored.benchmarkRecord)

        // Non-exempt action: removing an internal part (RAM) immediately clears both bootVerified and benchmarkRecord
        for (i in ComputerPart.SidePanel.screws.indices) {
            session = session.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Loosen)
        }
        session = session.remove(ComputerPart.SidePanel).remove(ComputerPart.MemoryLeft)
        assertFalse(session.bootVerified)
        assertNull(session.benchmarkRecord)
    }

    @Test
    fun flexibleReplaceAcceptsSameToPlusThreeTiersAndUnlimitedUpgradeHasNoCap() {
        assertEquals(20, PasteChargePerUse)
        // Customer has a broken RTX 4070 SUPER (tier 5). FlexibleReplace accepts tier 5..8 (平级至高3级) with durability >= 80.
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 2001L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 2002L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 2003L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 85, hasPaste = true, instanceId = 2004L),
            ComputerPart.Cooler to Product.CoolerAk620.newPart().copy(durability = 85, instanceId = 2005L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 85, instanceId = 2006L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 85, system = DiskSystem.Original, instanceId = 2007L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 90, instanceId = 2008L),
            ComputerPart.GraphicsCard to Product.Rtx4070Super.newPart().copy(durability = 18, instanceId = 2009L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 2010L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 2011L),
        )
        val origTier = productTierIndex(Product.Rtx4070Super) // 5
        val flexOrder = WorkshopOrder(
            id = 950,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "玩家小张",
            title = "平价换件 · 显卡",
            description = "帮我换一个稳妥能用的就行，别太贵。",
            requirements = listOf(OrderRequirement.FlexibleReplace(ComputerPart.GraphicsCard, origTier, 3)),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
        )
        val accepted = RepairSession(balance = 1_000, availableOrders = listOf(flexOrder)).acceptOrder(950, 0)

        // 1. Lower tier RTX 4060 (tier 3 < 5) is REJECTED for FlexibleReplace (平级至高3级)
        val withLower4060 = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4060.newPart().copy(durability = 100)))
        }.markBootVerified()
        assertFalse(withLower4060.evaluateOrder(950).passed)

        // 2. Worn 65-durability RTX 4070 SUPER is REJECTED (durability must be >= 80)
        val withWorn4070S = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4070Super.newPart().copy(durability = 65)))
        }.markBootVerified()
        assertFalse(withWorn4070S.evaluateOrder(950).passed)

        // 3. Same tier 80-durability RTX 4070 SUPER (tier 5) PASSES & bills 4070S * 1.2 + Easy labor 200
        val withSame4070S = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4070Super.newPart().copy(durability = 80)))
        }.markBootVerified()
        val (_, evalSame) = withSame4070S.submitOrder(950)
        assertTrue(evalSame.passed, evalSame.feedback)
        val sameInvoice = assertNotNull(evalSame.invoice)
        assertEquals((Product.Rtx4070Super.price * 1.2).roundToInt() + 200, sameInvoice.totalAmount)
        assertTrue(OrderPhrasings.flexibleReplacePhrasings("显卡").none { "二手" in it })

        // 4. Installing RTX 5090 (tier 11 > 5 + 3 = 8) is REJECTED
        val with5090 = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx5090.newPart().copy(durability = 100)))
        }.markBootVerified()
        assertFalse(with5090.evaluateOrder(950).passed)

        // 5. Installing Rx9070Xt (tier 8 == 5 + 3) PASSES!
        val with9070Xt = accepted.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rx9070Xt.newPart().copy(durability = 100)))
        }.markBootVerified()
        assertTrue(with9070Xt.evaluateOrder(950).passed)

        // 6. UnlimitedUpgrade accepts RTX 5090 with NO price cap (full 15999 * 1.2 + 200)
        val unlimitedOrder = WorkshopOrder(
            id = 951,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "土豪阿哲",
            title = "不差钱升级 · 显卡",
            description = "老板我不差钱，随便往高了配！",
            requirements = listOf(OrderRequirement.UnlimitedUpgrade(ComputerPart.GraphicsCard, origTier)),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
        )
        val acceptedUnlim = RepairSession(balance = 1_000, availableOrders = listOf(unlimitedOrder)).acceptOrder(951, 0)
        val unlimWith5090 = acceptedUnlim.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx5090.newPart().copy(durability = 100)))
        }.markBootVerified()
        val (_, evalUnlim) = unlimWith5090.submitOrder(951)
        assertTrue(evalUnlim.passed, evalUnlim.feedback)
        assertEquals((Product.Rtx5090.price * 1.2).roundToInt() + 200, evalUnlim.invoice?.totalAmount)

        // 7. Encode/decode roundtrip preserves FlexibleReplace, UnlimitedUpgrade, and ReplaceMissingPart
        val req1 = OrderRequirement.FlexibleReplace(ComputerPart.GraphicsCard, 5, 3)
        assertEquals(req1, OrderRequirement.decode(req1.encode()))
        val req2 = OrderRequirement.ReplaceMissingPart(ComputerPart.MemoryLeft, 499)
        assertEquals(req2, OrderRequirement.decode(req2.encode()))
        val req3 = OrderRequirement.UnlimitedUpgrade(ComputerPart.GraphicsCard, 5)
        assertEquals(req3, OrderRequirement.decode(req3.encode()))
    }

    @Test
    fun missingPartOrderAndCatalogDiversityAcrossSeeds() {
        val unlocked = RepairSession(balance = 10_000)
            .buyTool(ShopTool.SystemUsb)
            .buyTool(ShopTool.PowerMeter)
            .buyTool(ShopTool.ThermalMeter)
        val seenGpus = mutableSetOf<Product>()
        var sawLimited = false
        var sawUnlimited = false
        var sawDowngradeBounded = false
        var sawDowngradeAny = false
        var sawMissingSpec = false
        var sawMissingFree = false
        var sawExpandRam = false
        var sawExpandStorage = false
        var sawCustomOverall = false
        var sawCustomMetric = false
        var sawCustomUnlimited = false
        var sawCustomMaxSpec = false
        var sawBlindPersona = false
        for (seed in 1..60) {
            for (order in OrderGenerator.generateBoard(unlocked, seed)) {
                assertFalse("预算封顶" in order.description, "Order description must not leak budget cap: ${order.description}")
                assertFalse("从0装机" in order.title || "从 0 装机" in order.title, "Order title must not contain 从0装机: ${order.title}")
                assertFalse("从0装机" in order.description || "从 0 装机" in order.description || "从零" in order.description, "Order description must not contain 从0装机/从零: ${order.description}")
                assertFalse("1~3" in order.description || "¥" in order.description || "不结算" in order.description || "500 元" in order.description, "Order description must read naturally: ${order.description}")
                assertFalse(order.description.startsWith("顺便") || order.description.startsWith("顺手"), "Description must not start with 顺便/顺手: ${order.description}")
                if (order.difficulty == OrderDifficulty.Easy) {
                    assertEquals(1, order.requirements.size, "1★ Easy order must have exactly 1 problem: ${order.requirements}")
                }
                if (order.difficulty == OrderDifficulty.Medium) {
                    assertTrue(order.requirements.size in 2..3, "2★ Medium order must have 2..3 problems: ${order.requirements}")
                }
                order.customerBuild?.parts?.get(ComputerPart.GraphicsCard)?.product?.let { seenGpus += it }
                for (req in order.requirements) {
                    if (req is OrderRequirement.LimitedUpgrade) sawLimited = true
                    if (req is OrderRequirement.UnlimitedUpgrade) sawUnlimited = true
                    if (req is OrderRequirement.DowngradePart) {
                        if (req.minTier > 0) sawDowngradeBounded = true else sawDowngradeAny = true
                    }
                    if (req is OrderRequirement.ReplaceMissingPart) {
                        if (req.targetProductName.isNotBlank()) sawMissingSpec = true else sawMissingFree = true
                    }
                    if (req is OrderRequirement.UpgradeRam && req.requiredTier >= 0) sawExpandRam = true
                    if (req is OrderRequirement.UpgradeStorage && req.requiredTier >= 0) sawExpandStorage = true
                    if (req is OrderRequirement.ReachBenchmark) {
                        if (req.metric == BenchmarkMetric.Overall) sawCustomOverall = true else sawCustomMetric = true
                    }
                    if (req == OrderRequirement.CustomBuildAny) sawCustomUnlimited = true
                    if (req == OrderRequirement.CustomBuildMaxSpec) sawCustomMaxSpec = true
                }
                if (order.difficulty == OrderDifficulty.Hard && order.title.startsWith("盲检排障")) {
                    sawBlindPersona = true
                    assertTrue(order.requirements.size in 3..4, "3★ Blind Diagnosis must have 3..4 broken parts, got ${order.requirements.size}")
                    assertTrue(order.requirements.all { it is OrderRequirement.FixLowDurability })
                }
            }
        }
        assertTrue(seenGpus.size >= 8, "Expected diverse GPUs across builds, saw $seenGpus")
        assertTrue(sawLimited, "Expected LimitedUpgrade orders to spawn")
        assertTrue(sawUnlimited, "Expected UnlimitedUpgrade orders to spawn")
        assertTrue(sawDowngradeBounded, "Expected bounded DowngradePart orders to spawn")
        assertTrue(sawDowngradeAny, "Expected unbounded DowngradePart orders to spawn")
        assertTrue(sawMissingSpec, "Expected specified ReplaceMissingPart orders to spawn")
        assertTrue(sawMissingFree, "Expected free ReplaceMissingPart orders to spawn")
        assertTrue(sawExpandRam, "Expected same-tier UpgradeRam orders to spawn")
        assertTrue(sawExpandStorage, "Expected same-tier UpgradeStorage orders to spawn")
        assertTrue(sawCustomOverall, "Expected 3★ Overall benchmark CustomBuild to spawn")
        assertTrue(sawCustomMetric, "Expected 3★ Metric benchmark CustomBuild to spawn")
        assertTrue(sawCustomUnlimited, "Expected 3★ Unlimited CustomBuild to spawn")
        assertTrue(sawCustomMaxSpec, "Expected 3★ MaxSpec CustomBuild to spawn")
        assertTrue(sawBlindPersona, "Expected BlindPersona 3★ mystery orders to spawn")
    }

    @Test
    fun supplyChannelDiscountReducesPurchaseCostWithoutReducingSellPriceAndShowsNetProfit() {
        var session = RepairSession(balance = 500_000)
        assertEquals(0, session.supplyChannelLevel)
        assertEquals(0, session.supplyDiscountPercent)
        assertEquals(Product.Rtx4060.price, session.purchasePrice(Product.Rtx4060))

        // Upgrade Studio & Supply Channel to Lv.5 (20% off)
        session = session
            .buyTool(ShopTool.SupplyLv1)
            .buyTool(ShopTool.StudioLv2).buyTool(ShopTool.SupplyLv2)
            .buyTool(ShopTool.StudioLv3).buyTool(ShopTool.SupplyLv3)
            .buyTool(ShopTool.StudioLv4).buyTool(ShopTool.SupplyLv4)
            .buyTool(ShopTool.StudioLv5).buyTool(ShopTool.SupplyLv5)
        assertEquals(5, session.supplyChannelLevel)
        assertEquals(20, session.supplyDiscountPercent)

        val discounted4070S = (Product.Rtx4070Super.price * 0.80).roundToInt()
        assertEquals(discounted4070S, session.purchasePrice(Product.Rtx4070Super))

        // Tools are NOT discounted
        val balBeforeTool = session.balance
        session = session.buyTool(ShopTool.SystemUsb)
        assertEquals(balBeforeTool - ShopTool.SystemUsb.price, session.balance)

        // Buy RTX 4070 SUPER at 20% off -> costBasis recorded as discounted price
        val balBeforeGpu = session.balance
        session = session.buy(Product.Rtx4070Super)
        assertEquals(balBeforeGpu - discounted4070S, session.balance)
        val boughtGpu = session.inventory.first { it.part.product == Product.Rtx4070Super }
        assertEquals(discounted4070S, boughtGpu.part.costBasis)

        // Save/restore preserves supplyChannelLevel and costBasis
        val restored = RepairSession.restore(session.save())
        assertEquals(5, restored.supplyChannelLevel)
        assertEquals(discounted4070S, restored.inventory.first { it.part.product == Product.Rtx4070Super }.part.costBasis)

        // Deliver in a FlexibleReplace order: revenue uses ORIGINAL base price (3899 * 1.20), expense uses discounted cost
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 3001L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 3002L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 3003L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 85, hasPaste = true, instanceId = 3004L),
            ComputerPart.Cooler to Product.CoolerAk620.newPart().copy(durability = 85, instanceId = 3005L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 85, instanceId = 3006L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 85, system = DiskSystem.Original, instanceId = 3007L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 90, instanceId = 3008L),
            ComputerPart.GraphicsCard to Product.Rtx4070Super.newPart().copy(durability = 15, instanceId = 3009L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 3010L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 3011L),
        )
        val order = WorkshopOrder(
            id = 990,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "玩家阿哲",
            title = "平价换件 · 显卡",
            description = "别太贵就行",
            requirements = listOf(OrderRequirement.FlexibleReplace(ComputerPart.GraphicsCard, productTierIndex(Product.Rtx4070Super), 3)),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
        )
        val accepted = restored.copy(availableOrders = listOf(order)).acceptOrder(990, 0)
            .updateBench(0) { it.copy(parts = it.parts + (ComputerPart.GraphicsCard to boughtGpu.part)) }
            .markBootVerified()
        val (_, eval) = accepted.submitOrder(990)
        assertTrue(eval.passed, eval.feedback)
        val invoice = assertNotNull(eval.invoice)
        val expectedRevenue = (Product.Rtx4070Super.price * 1.20).roundToInt() + 200
        assertEquals(expectedRevenue, invoice.totalAmount)
        assertEquals(discounted4070S, invoice.expenseTotal)
        assertEquals(expectedRevenue - discounted4070S, invoice.netProfit)
    }

    @Test
    fun downgradePartAndJustBootOrdersValidateBillAndDigestLowEndParts() {
        // Verify no "二手" wording in downgrade phrasings
        assertTrue(OrderPhrasings.downgradeBoundedPhrasings("显卡").none { "二手" in it })
        assertTrue(OrderPhrasings.downgradeAnyPhrasings("显卡").none { "二手" in it })
        assertTrue(OrderPhrasings.downgradeSpecificPhrasings("显卡", "RTX 4060").none { "二手" in it })

        // Verify encode/decode roundtrip for all new & legacy requirements
        val dg = OrderRequirement.DowngradePart(ComputerPart.GraphicsCard, 7, 4, 6, "")
        assertEquals(dg, OrderRequirement.decode(dg.encode()))
        val dgSpec = OrderRequirement.DowngradePart(ComputerPart.GraphicsCard, 7, 3, 3, Product.Rtx4060.name)
        assertEquals(dgSpec, OrderRequirement.decode(dgSpec.encode()))
        val limUp = OrderRequirement.LimitedUpgrade(ComputerPart.GraphicsCard, 2, 3)
        assertEquals(limUp, OrderRequirement.decode(limUp.encode()))
        val missSpec = OrderRequirement.ReplaceMissingPart(ComputerPart.GraphicsCard, 2599, Product.Rtx4060.name)
        assertEquals(missSpec, OrderRequirement.decode(missSpec.encode()))
        val expRam = OrderRequirement.UpgradeRam(32, 0)
        assertEquals(expRam, OrderRequirement.decode(expRam.encode()))
        val expDisk = OrderRequirement.UpgradeStorage(4000, 6)
        assertEquals(expDisk, OrderRequirement.decode(expDisk.encode()))
        assertEquals(OrderRequirement.CustomBuildAny, OrderRequirement.decode(OrderRequirement.CustomBuildAny.encode()))
        assertEquals(OrderRequirement.CustomBuildMaxSpec, OrderRequirement.decode(OrderRequirement.CustomBuildMaxSpec.encode()))
        assertEquals(OrderRequirement.JustBoot, OrderRequirement.decode(OrderRequirement.JustBoot.encode()))

        // 1. Bounded downgrade (RogRtx4070TiWhite tier 7 -> strictly -1..-3 = tier 4..6):
        // Same-tier (tier 7) and too-low (Rx6600 tier 0) fail; Rtx4070Super (tier 5) passes!
        val origParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 4001L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 4002L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 4003L),
            ComputerPart.Processor to Product.I7_14700K.newPart().copy(durability = 90, hasPaste = true, instanceId = 4004L),
            ComputerPart.Cooler to Product.CoolerLt720.newPart().copy(durability = 90, instanceId = 4005L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 90, instanceId = 4006L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 90, system = DiskSystem.Original, instanceId = 4007L),
            ComputerPart.PowerSupply to Product.Focus850White.newPart().copy(durability = 90, instanceId = 4008L),
            ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart().copy(durability = 85, instanceId = 4009L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 4010L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 4011L),
        )
        val dgOrder = WorkshopOrder(
            id = 995,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "玩家阿K",
            title = "有限降级 · 显卡",
            description = "低 1~3 级",
            requirements = listOf(dg),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
        )
        val acceptedDg = RepairSession(balance = 5_000, availableOrders = listOf(dgOrder)).acceptOrder(995, 0)
        // Same tier (RogRtx4070TiWhite = tier 7) -> rejected
        val sameTier = acceptedDg.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart()))
        }.markBootVerified()
        assertFalse(sameTier.evaluateOrder(995).passed)
        // Too low (Rx6600 = tier 0 < minTier 4) -> rejected
        val tooLow = acceptedDg.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rx6600.newPart()))
        }.markBootVerified()
        assertFalse(tooLow.evaluateOrder(995).passed)
        // Within tier 4..6 (Rtx4070Super = tier 5) -> passes & bills Rtx4070Super * 1.2 + 200
        val okDg = acceptedDg.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx4070Super.newPart()))
        }.markBootVerified()
        val (_, dgEval) = okDg.submitOrder(995)
        assertTrue(dgEval.passed, dgEval.feedback)
        assertEquals((Product.Rtx4070Super.price * 1.2).roundToInt() + 200, dgEval.invoice?.totalAmount)

        // 2. Legacy JustBoot order with PowerMeter & ThermalMeter unlocked still evaluates properly
        val justBootOrder = WorkshopOrder(
            id = 996,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "大鹏",
            title = "凑合开机 · 电源",
            description = "能开机就行",
            requirements = listOf(OrderRequirement.JustBoot),
            customerBuild = StoredComputer(ComputerAssembly(origParts.keys), origParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(origParts),
            budgetCap = 1_000,
        )
        val jbSession = RepairSession(
            balance = 5_000,
            powerMeterLevel = 1,
            thermalMeterLevel = 1,
            availableOrders = listOf(justBootOrder),
        ).acceptOrder(996, 0).updateBench(0) { slot ->
            slot.copy(
                parts = slot.parts +
                    (ComputerPart.PowerSupply to Product.Psu500Bronze.newPart()) +
                    (ComputerPart.Cooler to Product.CoolerAxp90.newPart()),
            )
        }.markBootVerified()
        assertFalse(jbSession.hasEnoughPower)
        assertFalse(jbSession.hasEnoughCooling)
        val (_, jbEval) = jbSession.submitOrder(996)
        assertTrue(jbEval.passed, jbEval.feedback)

        // 3. Verify PSU & Cooler never appear in LimitedUpgrade, UnlimitedUpgrade, or DowngradePart across 40 seeds
        val unlocked = RepairSession(balance = 10_000)
            .buyTool(ShopTool.SystemUsb)
            .buyTool(ShopTool.PowerMeter)
            .buyTool(ShopTool.ThermalMeter)
        var sawDowngrade = false
        for (seed in 1..40) {
            for (order in OrderGenerator.generateBoard(unlocked, seed)) {
                for (req in order.requirements) {
                    if (req is OrderRequirement.LimitedUpgrade) {
                        assertFalse(req.slot == ComputerPart.PowerSupply || req.slot == ComputerPart.Cooler)
                    }
                    if (req is OrderRequirement.UnlimitedUpgrade) {
                        assertFalse(req.slot == ComputerPart.PowerSupply || req.slot == ComputerPart.Cooler)
                    }
                    if (req is OrderRequirement.DowngradePart) {
                        sawDowngrade = true
                        assertFalse(req.slot == ComputerPart.PowerSupply || req.slot == ComputerPart.Cooler)
                    }
                }
            }
        }
        assertTrue(sawDowngrade, "Expected DowngradePart orders to spawn")
    }

    @Test
    fun ramUpgradeBudgetCovers8GbTo32GbAndEasyUpgradeHasOriginalOs() {
        val session = RepairSession(balance = 10_000)
        var saw8GbTo32Gb = false
        for (seed in 1..120) {
            for (order in OrderGenerator.generateBoard(session, seed)) {
                val ramReq = order.requirements.filterIsInstance<OrderRequirement.UpgradeRam>().firstOrNull() ?: continue
                val build = order.customerBuild ?: continue
                val origRam = build.parts[ComputerPart.MemoryLeft]?.product ?: continue
                val origGb = ComputerPart.memorySlots.mapNotNull { build.parts[it] }.sumOf { it.specification.capacityGb }
                val dimms = build.parts[ComputerPart.Motherboard]?.product?.board?.dimms ?: 4
                assertTrue(ramReq.requiredTier >= 0, "Expansion order must lock to original RAM tier")
                assertEquals(productTierIndex(origRam), ramReq.requiredTier)
                assertTrue(dimms >= 4, "Expansion order must use a 4-DIMM motherboard")
                if (origGb == 8 && ramReq.minTotalGb == 32) {
                    saw8GbTo32Gb = true
                }
                if (order.difficulty == OrderDifficulty.Easy) {
                    val disk = build.parts[build.preferredDisk]
                    assertNotNull(disk, "Easy UpgradeRam order must have a boot disk")
                    assertEquals(DiskSystem.Original, disk.system, "Easy UpgradeRam order must have DiskSystem.Original")
                }
            }
        }
        assertTrue(saw8GbTo32Gb, "Expected at least one 8GB->32GB UpgradeRam order across 120 seeds")
    }

    @Test
    fun strictTaskSettlementRulesPreventArbitrageAndMatchUserSpec() {
        val baseParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 5001L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 5002L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 5003L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 90, hasPaste = true, instanceId = 5004L),
            ComputerPart.Cooler to Product.CoolerAx120.newPart().copy(durability = 90, instanceId = 5005L), // 180W (adequate for 150W CPU)
            ComputerPart.MemoryLeft to Product.SamsungDdr4_16G_3200.newPart().copy(durability = 90, instanceId = 5006L),
            ComputerPart.MemoryRight to Product.SamsungDdr4_16G_3200.newPart().copy(durability = 90, instanceId = 5007L), // 2x16GB = 32GB
            ComputerPart.SolidStateDrive to Product.WdSn770_2T.newPart().copy(durability = 90, system = DiskSystem.Original, instanceId = 5008L),
            ComputerPart.PowerSupply to Product.Psu500Bronze.newPart().copy(durability = 90, instanceId = 5009L), // 500W (adequate for 150+115+12=277W)
            ComputerPart.GraphicsCard to Product.Rtx4060.newPart().copy(durability = 90, instanceId = 5010L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 5011L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 5012L),
        )

        // 1. Multi-GPU rejection across ALL orders (never accept 2nd GPU!)
        val twoGpuOrder = WorkshopOrder(
            id = 6001,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = "极客老郑",
            title = "从0装机 · 全等级无限制",
            description = "不限配置",
            requirements = listOf(OrderRequirement.CustomBuildAny),
        )
        val twoGpuParts = baseParts +
            (ComputerPart.GraphicsCard2 to Product.Rtx4060.newPart()) +
            (ComputerPart.GraphicsCable2 to Product.VideoLead.newPart())
        val twoGpuSession = RepairSession(balance = 50_000, hasSystemUsb = true, availableOrders = listOf(twoGpuOrder))
            .acceptOrder(6001, 0)
            .updateBench(0) { it.copy(assembly = ComputerAssembly(twoGpuParts.keys), parts = twoGpuParts) }
            .markBootVerified()
        val twoGpuEval = twoGpuSession.evaluateOrder(6001)
        assertFalse(twoGpuEval.passed)
        assertTrue("1 张显卡" in twoGpuEval.feedback, twoGpuEval.feedback)

        // 2. RAM Model Upgrade (LimitedUpgrade +1..+3): accepts multi-stick, rejects same-tier, caps billed capacity at orig 32GB!
        val ramTier2 = productTierIndex(Product.SamsungDdr4_16G_3200) // tier 2
        val ramUpgradeOrder = WorkshopOrder(
            id = 6002,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "程序员小川",
            title = "有限升级 · 内存",
            description = "升级高1~3级",
            requirements = listOf(OrderRequirement.LimitedUpgrade(ComputerPart.MemoryLeft, ramTier2, 3)),
            customerBuild = StoredComputer(ComputerAssembly(baseParts.keys), baseParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(baseParts),
        )
        val ramUpBase = RepairSession(balance = 10_000, availableOrders = listOf(ramUpgradeOrder)).acceptOrder(6002, 0)
        // Same-tier rejected
        val ramSameTier = ramUpBase.updateBench(0) {
            it.copy(
                parts = it.parts +
                    (ComputerPart.MemoryLeft to Product.SamsungDdr4_16G_3200.newPart()) +
                    (ComputerPart.MemoryRight to Product.SamsungDdr4_16G_3200.newPart()),
            )
        }.markBootVerified()
        assertFalse(ramSameTier.evaluateOrder(6002).passed)
        // +4 tier (tier 6) rejected
        val ramTooHigh = ramUpBase.updateBench(0) {
            val p = (it.parts - ComputerPart.MemoryRight) + (ComputerPart.MemoryLeft to Product.SamsungDdr5_32G_6000.newPart())
            it.copy(assembly = ComputerAssembly(p.keys), parts = p)
        }.markBootVerified()
        assertFalse(ramTooHigh.evaluateOrder(6002).passed)
        // +3 tier (tier 5, HynixDdr5_16G_5600) with 4 sticks = 64GB -> PASSES, but ONLY 32GB (2 sticks) is billed!
        val ramExcessParts = baseParts +
            (ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart()) +
            (ComputerPart.MemoryRight to Product.HynixDdr5_16G_5600.newPart()) +
            (ComputerPart.MemoryThird to Product.HynixDdr5_16G_5600.newPart()) +
            (ComputerPart.MemoryFourth to Product.HynixDdr5_16G_5600.newPart())
        val ramExcess = ramUpBase.updateBench(0) {
            it.copy(assembly = ComputerAssembly(ramExcessParts.keys), parts = ramExcessParts)
        }.markBootVerified()
        val (_, ramUpEval) = ramExcess.submitOrder(6002)
        assertTrue(ramUpEval.passed, ramUpEval.feedback)
        val expected2SticksBill = (Product.HynixDdr5_16G_5600.price * 1.2).roundToInt() * 2 + 200
        assertEquals(expected2SticksBill, ramUpEval.invoice?.totalAmount)

        // 3. RAM Expansion (UpgradeRam with requiredTier = 0): rejects upgraded model, accepts 3 added same-tier sticks (8->32GB)
        val expandParts = (baseParts - ComputerPart.MemoryRight) +
            (ComputerPart.MemoryLeft to Product.SamsungDdr4_8G_2666.newPart().copy(durability = 65, instanceId = 5006L))
        val expandOrder = WorkshopOrder(
            id = 6003,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "学生可乐",
            title = "内存扩容至 32GB",
            description = "扩到32GB",
            requirements = listOf(OrderRequirement.UpgradeRam(32, requiredTier = 0)),
            customerBuild = StoredComputer(ComputerAssembly(expandParts.keys), expandParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(expandParts),
        )
        val expBase = RepairSession(balance = 10_000, availableOrders = listOf(expandOrder)).acceptOrder(6003, 0)
        // Trying to upgrade model (tier 2) fails!
        val expUpgradedModel = expBase.updateBench(0) {
            val p = it.parts +
                (ComputerPart.MemoryRight to Product.SamsungDdr4_16G_3200.newPart()) +
                (ComputerPart.MemoryThird to Product.SamsungDdr4_16G_3200.newPart())
            it.copy(assembly = ComputerAssembly(p.keys), parts = p)
        }.markBootVerified()
        assertFalse(expUpgradedModel.evaluateOrder(6003).passed)
        // Adding 3 same-tier 8G sticks (total 32GB) passes & bills all 3 added sticks!
        val expSameTier = expBase.updateBench(0) {
            val p = it.parts +
                (ComputerPart.MemoryRight to Product.SamsungDdr4_8G_2666.newPart()) +
                (ComputerPart.MemoryThird to Product.SamsungDdr4_8G_2666.newPart()) +
                (ComputerPart.MemoryFourth to Product.SamsungDdr4_8G_2666.newPart())
            it.copy(assembly = ComputerAssembly(p.keys), parts = p)
        }.markBootVerified()
        val (_, expEval) = expSameTier.submitOrder(6003)
        assertTrue(expEval.passed, expEval.feedback)
        assertEquals((Product.SamsungDdr4_8G_2666.price * 1.2).roundToInt() * 3 + 200, expEval.invoice?.totalAmount)

        // 4. Consequential Cooler & PSU upgrade when upgrading CPU from i5-13600KF (150W) to i9-14900KS (255W):
        // Orig cooler 180W < 255W -> lowest qualifying CoolerFrozen240 (260W, ¥369) accepted & reimbursed + ¥20 paste!
        // Orig PSU 500W >= 255+115+12=382W -> PSU still adequate; upgrading GPU to RTX 5090 (575W) makes required = 255+575+12 = 842W -> lowest qualifying Focus850White (850W, ¥899)!
        val cpuTier = productTierIndex(Product.I5_13600KF)
        val gpuTier = productTierIndex(Product.Rtx4060)
        val conseqOrder = WorkshopOrder(
            id = 6004,
            difficulty = OrderDifficulty.Medium,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "主播阿明",
            title = "综合委托 · 2 项需求",
            description = "CPU和显卡无上限升级",
            requirements = listOf(
                OrderRequirement.UnlimitedUpgrade(ComputerPart.Processor, cpuTier),
                OrderRequirement.UnlimitedUpgrade(ComputerPart.GraphicsCard, gpuTier),
            ),
            customerBuild = StoredComputer(ComputerAssembly(baseParts.keys), baseParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(baseParts),
        )
        val conseqBase = RepairSession(balance = 50_000, powerMeterLevel = 1, thermalMeterLevel = 1, availableOrders = listOf(conseqOrder))
            .acceptOrder(6004, 0)
        // Installing overkill PSU (2200W) is rejected
        val conseqOverkill = conseqBase.updateBench(0) {
            it.copy(
                parts = it.parts +
                    (ComputerPart.Processor to Product.I9_14900KS.newPart().copy(hasPaste = true)) +
                    (ComputerPart.GraphicsCard to Product.Rtx5090.newPart()) +
                    (ComputerPart.Cooler to Product.CoolerFrozen240.newPart()) +
                    (ComputerPart.PowerSupply to Product.Psu2200Plat.newPart()),
            )
        }.markBootVerified()
        assertFalse(conseqOverkill.evaluateOrder(6004).passed)
        // Installing exact lowest qualifying Cooler (CoolerFrozen240) + PSU (Focus850White) PASSES & reimburses all 4 parts + paste + labor!
        val conseqOk = conseqBase.updateBench(0) {
            it.copy(
                parts = it.parts +
                    (ComputerPart.Processor to Product.I9_14900KS.newPart().copy(hasPaste = true)) +
                    (ComputerPart.GraphicsCard to Product.Rtx5090.newPart()) +
                    (ComputerPart.Cooler to Product.CoolerFrozen240.newPart()) +
                    (ComputerPart.PowerSupply to Product.Focus850White.newPart()),
            )
        }.markBootVerified()
        val (_, conseqEval) = conseqOk.submitOrder(6004)
        assertTrue(conseqEval.passed, conseqEval.feedback)
        val expectedConseqTotal =
            (Product.Rtx5090.price * 1.2).roundToInt() +
                (Product.I9_14900KS.price * 1.2).roundToInt() +
                (Product.Focus850White.price * 1.2).roundToInt() +
                (Product.CoolerFrozen240.price * 1.2).roundToInt() +
                PasteChargePerUse + 300
        assertEquals(expectedConseqTotal, conseqEval.invoice?.totalAmount)

        // 5. 3★ CustomBuildMaxSpec rejects non-top case (Frame4000D) and accepts full top-spec (NorthWalnut + HeroZ890 + U9 285K + LT720 + single RTX 5090 + 2200W + DDR5-7200 + 990 Pro 4T)
        val maxOrder = WorkshopOrder(
            id = 6005,
            difficulty = OrderDifficulty.Hard,
            kind = OrderKind.CustomBuild,
            customerName = "老板老王",
            title = "从0装机 · 全店最高配",
            description = "全店最高配",
            requirements = listOf(OrderRequirement.CustomBuildMaxSpec),
        )
        val maxParts = mapOf(
            ComputerPart.Chassis to Product.NorthWalnut.newPart(),
            ComputerPart.SidePanel to Product.NorthWalnut.newPart(),
            ComputerPart.Motherboard to Product.HeroZ890.newPart(),
            ComputerPart.Processor to Product.I9_14900KS.newPart().copy(hasPaste = true),
            ComputerPart.Cooler to Product.CoolerLt720.newPart(),
            ComputerPart.MemoryLeft to Product.HynixDdr5_32G_7200.newPart(),
            ComputerPart.SolidStateDrive to Product.Pro990_4T.newPart().copy(system = DiskSystem.Reinstalled),
            ComputerPart.PowerSupply to Product.Psu2200Plat.newPart(),
            ComputerPart.GraphicsCard to Product.Rtx5090.newPart(),
            ComputerPart.MotherboardCable to Product.BoardLeadBlack.newPart(),
            ComputerPart.GraphicsCable to Product.VideoLeadBlack.newPart(),
        )
        val maxBase = RepairSession(balance = 100_000, hasSystemUsb = true, availableOrders = listOf(maxOrder)).acceptOrder(6005, 0)
        // Wrong case (Frame4000D) fails
        val wrongCaseParts = maxParts +
            (ComputerPart.Chassis to Product.Frame4000D.newPart()) +
            (ComputerPart.SidePanel to Product.Frame4000D.newPart())
        val wrongCaseSession = maxBase.updateBench(0) {
            it.copy(assembly = ComputerAssembly(wrongCaseParts.keys), parts = wrongCaseParts, preferredDisk = ComputerPart.SolidStateDrive)
        }.markBootVerified()
        assertFalse(wrongCaseSession.evaluateOrder(6005).passed)
        // Full top-spec passes!
        val okMaxSession = maxBase.updateBench(0) {
            it.copy(assembly = ComputerAssembly(maxParts.keys), parts = maxParts, preferredDisk = ComputerPart.SolidStateDrive)
        }.markBootVerified()
        val (_, maxEval) = okMaxSession.submitOrder(6005)
        assertTrue(maxEval.passed, maxEval.feedback)
    }

    @Test
    fun mediumOrdersNeverMixConflictingPersonasOrBootStatesAndWeightsAreBalanced() {
        val starter = RepairSession()
        val unlocked = RepairSession(balance = 100_000)
            .buyTool(ShopTool.SystemUsb)
            .buyTool(ShopTool.PowerMeter)
            .buyTool(ShopTool.ThermalMeter)

        fun classifySingle(order: WorkshopOrder): String = when (val req = order.requirements.single()) {
            is OrderRequirement.FixLowDurability -> "same_tier_repair"
            is OrderRequirement.DowngradePart ->
                if ("故障件降配更换" in order.title || "配置小幅降级" in order.title) "downgrade_bounded" else "downgrade_any"
            is OrderRequirement.LimitedUpgrade -> "limited_upgrade"
            is OrderRequirement.UnlimitedUpgrade -> "unlimited_upgrade"
            is OrderRequirement.UpgradeRam -> "expand_ram"
            is OrderRequirement.UpgradeStorage -> "expand_storage"
            is OrderRequirement.ReplaceMissingPart -> if (req.targetProductName.isNotBlank()) "missing_specified" else "missing_free"
            is OrderRequirement.FixLooseContact -> "basic_loose"
            OrderRequirement.ApplyThermalPaste -> "basic_paste"
            OrderRequirement.ReinstallSystem -> "basic_reinstall"
            OrderRequirement.FixPowerShortage -> "basic_power"
            OrderRequirement.FixCoolingShortage -> "basic_cooling"
            is OrderRequirement.ChangeCase -> "basic_case"
            else -> req::class.simpleName.orEmpty()
        }

        for ((label, session) in listOf("starter" to starter, "unlocked" to unlocked)) {
            val easyCounts = mutableMapOf<String, Int>()
            var easyTotal = 0
            for (seed in 1..200) {
                val board = OrderGenerator.generateBoard(session, seed)
                for (order in board) {
                    if (order.difficulty == OrderDifficulty.Easy) {
                        assertEquals(1, order.requirements.size, "$label seed=$seed easy must have 1 req")
                        val key = classifySingle(order)
                        easyCounts[key] = (easyCounts[key] ?: 0) + 1
                        easyTotal++
                    }
                    if (order.difficulty == OrderDifficulty.Medium) {
                        val reqs = order.requirements
                        val build = assertNotNull(order.customerBuild)
                        assertTrue(reqs.size in 2..3, "$label seed=$seed medium expected 2..3 reqs, got ${reqs.size}: $reqs")

                        val hasUnlimited = reqs.any { it is OrderRequirement.UnlimitedUpgrade }
                        val hasLimited = reqs.any { it is OrderRequirement.LimitedUpgrade }
                        val hasExpand = reqs.any { it is OrderRequirement.UpgradeRam || it is OrderRequirement.UpgradeStorage }
                        val downgrades = reqs.filterIsInstance<OrderRequirement.DowngradePart>()
                        val hasDowngrade = downgrades.isNotEmpty()
                        val hasRepair = reqs.any { it is OrderRequirement.FixLowDurability }
                        val hasCase = reqs.any { it is OrderRequirement.ChangeCase }
                        val missingReqs = reqs.filterIsInstance<OrderRequirement.ReplaceMissingPart>()
                        val hasMissingFree = missingReqs.any { it.targetProductName.isBlank() }
                        val hasRunningHeavy = reqs.any { it == OrderRequirement.FixPowerShortage || it == OrderRequirement.FixCoolingShortage }

                        // 1. Wealth persona mutual exclusions
                        if (hasUnlimited) {
                            assertFalse(hasDowngrade, "Rich + Broke clash: ${order.description}")
                            assertFalse(hasLimited || hasExpand, "Rich + Moderate clash: ${order.description}")
                            assertFalse(hasRepair, "Rich + SameTierRepair clash: ${order.description}")
                        }
                        if (hasDowngrade) {
                            assertFalse(hasLimited || hasExpand, "Broke + Moderate clash: ${order.description}")
                            assertFalse(hasCase, "Broke + CaseChange clash: ${order.description}")
                            assertFalse(hasMissingFree, "Broke + MissingFree clash: ${order.description}")
                            assertFalse(hasRunningHeavy, "Broke + Power/Cooling clash: ${order.description}")
                        }

                        // 2. Backstory deduplication
                        assertTrue(downgrades.size <= 1, "Duplicate downgrade: $reqs")
                        assertTrue(missingReqs.size <= 1, "Duplicate missing: $reqs")
                        assertTrue(reqs.count { it is OrderRequirement.LimitedUpgrade } <= 1, "Duplicate limited_upgrade: $reqs")
                        assertTrue(reqs.count { it is OrderRequirement.UnlimitedUpgrade } <= 1, "Duplicate unlimited_upgrade: $reqs")

                        // 3. Physical boot-state mutual exclusion (at most 1 boot/symptom/missing problem per order)
                        val bootStateReqs = reqs.count {
                            it is OrderRequirement.FixLowDurability ||
                                it is OrderRequirement.FixLooseContact ||
                                it == OrderRequirement.ApplyThermalPaste ||
                                it == OrderRequirement.ReinstallSystem ||
                                it == OrderRequirement.FixPowerShortage ||
                                it == OrderRequirement.FixCoolingShortage ||
                                it is OrderRequirement.ReplaceMissingPart
                        }
                        assertTrue(bootStateReqs <= 1, "Conflicting boot-state/missing reqs ($bootStateReqs): $reqs")

                        // 4. Physical build integrity checks
                        for (dg in downgrades) {
                            val part = assertNotNull(build.parts[dg.slot])
                            assertTrue(part.durability >= 50, "2★ downgrade part must be healthy, got ${part.durability}")
                        }
                        for (miss in missingReqs) {
                            assertNull(build.parts[miss.slot], "Missing slot ${miss.slot} must stay removed in build: $reqs")
                        }
                        if (OrderRequirement.ApplyThermalPaste in reqs) {
                            assertFalse(build.parts[ComputerPart.Processor]?.hasPaste == true, "ApplyThermalPaste must keep CPU paste cleared")
                        }
                    }
                }
            }

            // 5. Equal-weight distribution verification on 1★ Easy (1000 orders)
            val expectedTypes = buildList {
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
            val expectedShare = 1.0 / expectedTypes.size
            for (type in expectedTypes) {
                val count = easyCounts[type] ?: 0
                val share = count.toDouble() / easyTotal
                assertTrue(
                    share in (expectedShare * 0.5)..(expectedShare * 1.6),
                    "$label task '$type' share=${(share * 1000).roundToInt() / 10.0}% (count=$count/$easyTotal) deviates from equal ${(expectedShare * 1000).roundToInt() / 10.0}%",
                )
            }
        }
    }

    @Test
    fun orderChecklistTracksDiscoveryLiveRegressionAndMatchesEvaluateOrder() {
        // 1. Broken CPU order: both CPU fault and consequential paste start as "？？？"
        val cpuBrokenParts = mapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 7101L),
            ComputerPart.SidePanel to Product.Frame4000D.newPart().copy(instanceId = 7102L),
            ComputerPart.Motherboard to Product.RogZ790A.newPart().copy(durability = 90, instanceId = 7103L),
            ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 18, hasPaste = true, instanceId = 7104L),
            ComputerPart.Cooler to Product.CoolerAx120.newPart().copy(durability = 90, instanceId = 7105L),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = 90, instanceId = 7106L),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 90, system = DiskSystem.Original, instanceId = 7107L),
            ComputerPart.PowerSupply to Product.Psu650Gold.newPart().copy(durability = 90, instanceId = 7108L),
            ComputerPart.GraphicsCard to Product.Rtx4060.newPart().copy(durability = 90, instanceId = 7109L),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart().copy(instanceId = 7110L),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart().copy(instanceId = 7111L),
        )
        val cpuOrder = WorkshopOrder(
            id = 7100,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "程序员阿K",
            title = "主机自检异常",
            description = "开机故障灯常亮黑屏。",
            requirements = listOf(OrderRequirement.FixLowDurability(ComputerPart.Processor)),
            customerBuild = StoredComputer(ComputerAssembly(cpuBrokenParts.keys), cpuBrokenParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(cpuBrokenParts),
        )
        var s = RepairSession(balance = 10_000, pasteUsesRemaining = 5, availableOrders = listOf(cpuOrder))
            .acceptOrder(7100, 0)

        val initList = s.buildOrderChecklist(7100)
        val cpuRow0 = assertNotNull(initList.firstOrNull { it.id.contains("dur_Processor") })
        val pasteRow0 = assertNotNull(initList.firstOrNull { it.id == "conseq_paste" })
        assertFalse(cpuRow0.discovered)
        assertEquals("？？？", cpuRow0.displayText)
        assertFalse(pasteRow0.discovered)
        assertEquals("？？？", pasteRow0.displayText)
        assertFalse(s.evaluateOrder(7100).passed)

        // Loosen & remove SidePanel and Cooler -> paste row reveals, CPU row still "？？？"
        for (i in ComputerPart.SidePanel.screws.indices) s = s.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Loosen)
        s = s.remove(ComputerPart.SidePanel)
        for (i in ComputerPart.Cooler.screws.indices) s = s.turnScrew(ComputerPart.Cooler, i, ScrewAction.Loosen)
        s = s.remove(ComputerPart.Cooler)
        val afterCoolerRemove = s.buildOrderChecklist(7100)
        assertFalse(afterCoolerRemove.first { it.id.contains("dur_Processor") }.discovered)
        assertTrue(afterCoolerRemove.first { it.id == "conseq_paste" }.discovered)
        assertFalse(afterCoolerRemove.first { it.id == "conseq_paste" }.completed)

        // Remove broken CPU -> CPU row reveals; save/restore preserves discovery
        s = s.remove(ComputerPart.Processor)
        val restored = RepairSession.restore(s.save())
        val afterCpuRemove = restored.buildOrderChecklist(7100)
        assertTrue(afterCpuRemove.first { it.id.contains("dur_Processor") }.discovered)
        assertTrue("处理器" in afterCpuRemove.first { it.id.contains("dur_Processor") }.displayText)
        assertTrue(afterCpuRemove.first { it.id == "conseq_paste" }.discovered)

        // Buy & install new I5_13600KF -> CPU row green, paste still pending; apply paste -> paste green!
        s = s.buy(Product.I5_13600KF)
        val newCpuItem = s.inventory.first { it.part.product == Product.I5_13600KF && it.part.durability == 100 }
        s = s.install(newCpuItem.id, ComputerPart.Processor)
        assertTrue(s.buildOrderChecklist(7100).first { it.id.contains("dur_Processor") }.completed)
        assertFalse(s.buildOrderChecklist(7100).first { it.id == "conseq_paste" }.completed)

        s = s.usePasteOnMountedCpu()
        assertTrue(s.buildOrderChecklist(7100).first { it.id == "conseq_paste" }.completed)
        // Cooler still missing -> checklist not 100% green and evaluateOrder fails!
        assertFalse(s.buildOrderChecklist(7100).all { it.discovered && it.completed })
        assertFalse(s.evaluateOrder(7100).passed)

        // Reinstall Cooler, tighten screws, reinstall SidePanel, tighten screws, verify boot -> ALL green & evaluateOrder passes!
        val coolerItem = s.inventory.first { it.type == ComputerPart.Cooler }
        s = s.install(coolerItem.id, ComputerPart.Cooler)
        for (i in ComputerPart.Cooler.screws.indices) s = s.turnScrew(ComputerPart.Cooler, i, ScrewAction.Tighten)
        val panelItem = s.inventory.first { it.type == ComputerPart.SidePanel }
        s = s.install(panelItem.id, ComputerPart.SidePanel)
        for (i in ComputerPart.SidePanel.screws.indices) s = s.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Tighten)
        s = s.markBootVerified()
        val allGreenList = s.buildOrderChecklist(7100)
        assertTrue(allGreenList.all { it.discovered && it.completed }, "Expected all green, got: $allGreenList")
        assertTrue(s.evaluateOrder(7100).passed, s.evaluateOrder(7100).feedback)

        // Regression: removing Cooler again wipes paste -> paste row & boot row un-green immediately!
        for (i in ComputerPart.SidePanel.screws.indices) s = s.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Loosen)
        s = s.remove(ComputerPart.SidePanel)
        for (i in ComputerPart.Cooler.screws.indices) s = s.turnScrew(ComputerPart.Cooler, i, ScrewAction.Loosen)
        s = s.remove(ComputerPart.Cooler)
        val afterRegression = s.buildOrderChecklist(7100)
        assertFalse(afterRegression.first { it.id == "conseq_paste" }.completed)
        assertFalse(afterRegression.first { it.id == "final_boot_verify" }.completed)
        assertFalse(s.evaluateOrder(7100).passed)

        // 2. Consequential Power Shortage on GPU Upgrade + live un-greening when upgraded further
        val gpuBaseParts = cpuBrokenParts +
            (ComputerPart.Processor to Product.I7_13700K.newPart().copy(durability = 90, hasPaste = true, instanceId = 7204L)) +
            (ComputerPart.Cooler to Product.CoolerAk620.newPart().copy(durability = 90, instanceId = 7205L)) +
            (ComputerPart.PowerSupply to Product.Psu500Bronze.newPart().copy(durability = 90, instanceId = 7208L)) +
            (ComputerPart.GraphicsCard to Product.Rx7700Xt.newPart().copy(durability = 90, instanceId = 7209L)) // 210+245+9=464W <= 500W
        val gpuUpOrder = WorkshopOrder(
            id = 7200,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "主播小七",
            title = "高配升级 · 显卡",
            description = "预算敞开花升级显卡。",
            requirements = listOf(OrderRequirement.UnlimitedUpgrade(ComputerPart.GraphicsCard, productTierIndex(Product.Rx7700Xt))),
            customerBuild = StoredComputer(ComputerAssembly(gpuBaseParts.keys), gpuBaseParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(gpuBaseParts),
        )
        var p = RepairSession(balance = 50_000, powerMeterLevel = 1, thermalMeterLevel = 1, availableOrders = listOf(gpuUpOrder))
            .acceptOrder(7200, 0)
        // Before upgrade: no power shortage row
        assertNull(p.buildOrderChecklist(7200).firstOrNull { it.id == "conseq_power" })
        // Upgrade GPU to RTX 4070 Ti (285W -> 210+285+9=504W > 500W!) -> conseq_power appears as "？？？"
        p = p.updateBench(0) { it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.RogRtx4070TiWhite.newPart())) }
        val powerUnknown = assertNotNull(p.buildOrderChecklist(7200).firstOrNull { it.id == "conseq_power" })
        assertFalse(powerUnknown.discovered)
        assertEquals("？？？", powerUnknown.displayText)
        // Run PowerMeter -> reveals exact lowest qualifying PSU (Psu650Gold)
        p = p.markPowerMeterChecked(0)
        val powerRevealed = assertNotNull(p.buildOrderChecklist(7200).firstOrNull { it.id == "conseq_power" })
        assertTrue(powerRevealed.discovered)
        assertTrue(Product.Psu650Gold.shopName in powerRevealed.displayText)
        assertFalse(powerRevealed.completed)
        // Install Psu650Gold -> turns green!
        p = p.updateBench(0) { it.copy(parts = it.parts + (ComputerPart.PowerSupply to Product.Psu650Gold.newPart())) }
        assertTrue(p.buildOrderChecklist(7200).first { it.id == "conseq_power" }.completed)
        // Upgrade GPU further to RTX 5090 (575W -> 794W > 650W!) -> conseq_power IMMEDIATELY un-greens and updates to Focus850White!
        p = p.updateBench(0) { it.copy(parts = it.parts + (ComputerPart.GraphicsCard to Product.Rtx5090.newPart())) }
        val powerRegressed = p.buildOrderChecklist(7200).first { it.id == "conseq_power" }
        assertFalse(powerRegressed.completed)
        assertTrue(Product.Focus850White.shopName in powerRegressed.displayText)

        // 3. Broken Disk + OS reinstall + live un-greening when swapped to Blank drive again
        val diskBrokenParts = cpuBrokenParts +
            (ComputerPart.Processor to Product.I5_13600KF.newPart().copy(durability = 90, hasPaste = true, instanceId = 7304L)) +
            (ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = 10, system = DiskSystem.Original, instanceId = 7307L))
        val diskOrder = WorkshopOrder(
            id = 7300,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "剪辑师大刘",
            title = "无法进入系统检修",
            description = "开机提示找不到启动设备。",
            requirements = listOf(OrderRequirement.FixLowDurability(ComputerPart.SolidStateDrive)),
            customerBuild = StoredComputer(ComputerAssembly(diskBrokenParts.keys), diskBrokenParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(diskBrokenParts),
        )
        var d = RepairSession(balance = 10_000, hasSystemUsb = true, availableOrders = listOf(diskOrder))
            .acceptOrder(7300, 0)
        // Both disk fault & OS reinstall start as "？？？"
        assertFalse(d.buildOrderChecklist(7300).first { it.id.contains("dur_SolidStateDrive") }.discovered)
        assertFalse(d.buildOrderChecklist(7300).first { it.id == "conseq_os" }.discovered)
        // Remove broken disk -> BOTH reveal!
        for (i in ComputerPart.SidePanel.screws.indices) d = d.turnScrew(ComputerPart.SidePanel, i, ScrewAction.Loosen)
        d = d.remove(ComputerPart.SidePanel)
        for (i in ComputerPart.SolidStateDrive.screws.indices) d = d.turnScrew(ComputerPart.SolidStateDrive, i, ScrewAction.Loosen)
        d = d.remove(ComputerPart.SolidStateDrive)
        assertTrue(d.buildOrderChecklist(7300).first { it.id.contains("dur_SolidStateDrive") }.discovered)
        assertTrue(d.buildOrderChecklist(7300).first { it.id == "conseq_os" }.discovered)
        // Install blank same-tier NVMe -> disk green, OS pending; install OS -> OS green!
        d = d.updateBench(0) {
            val next = it.parts + (ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(system = DiskSystem.Blank))
            it.copy(assembly = ComputerAssembly(next.keys), parts = next, preferredDisk = ComputerPart.SolidStateDrive)
        }
        assertTrue(d.buildOrderChecklist(7300).first { it.id.contains("dur_SolidStateDrive") }.completed)
        assertFalse(d.buildOrderChecklist(7300).first { it.id == "conseq_os" }.completed)
        d = d.finishInstallation(ComputerPart.SolidStateDrive, 0)
        assertTrue(d.buildOrderChecklist(7300).first { it.id == "conseq_os" }.completed)
        // Regression: swap back to another Blank drive -> OS row immediately un-greens!
        d = d.updateBench(0) {
            it.copy(parts = it.parts + (ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(system = DiskSystem.Blank)))
        }
        assertFalse(d.buildOrderChecklist(7300).first { it.id == "conseq_os" }.completed)
    }
}
