package com.gamedraft.preview

import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SelfOperatedMarketTest {
    private fun completeOwnerComputer(
        board: Product = Product.RogZ790A,
        cpu: Product = Product.R5_5600,
        gpu: Product = Product.Rx6600,
        psu: Product = Product.Psu500Bronze,
        cooler: Product = Product.CoolerAxp90,
        extraParts: Map<ComputerPart, HardwarePart> = emptyMap(),
        bootVerified: Boolean = true,
        benchmarked: Boolean = true,
        durability: Int = 95,
    ): StoredComputer {
        val base = linkedMapOf(
            ComputerPart.Chassis to Product.Frame4000D.newPart(),
            ComputerPart.SidePanel to Product.Frame4000D.newPart(),
            ComputerPart.Motherboard to board.newPart().copy(durability = durability),
            ComputerPart.Processor to cpu.newPart().copy(durability = durability, hasPaste = true),
            ComputerPart.Cooler to cooler.newPart().copy(durability = durability),
            ComputerPart.MemoryLeft to Product.HynixDdr5_16G_5600.newPart().copy(durability = durability),
            ComputerPart.SolidStateDrive to Product.Samsung990Evo_1T.newPart().copy(durability = durability, system = DiskSystem.Reinstalled),
            ComputerPart.PowerSupply to psu.newPart().copy(durability = durability),
            ComputerPart.GraphicsCard to gpu.newPart().copy(durability = durability),
            ComputerPart.MotherboardCable to Product.BoardLead.newPart(),
            ComputerPart.GraphicsCable to Product.VideoLead.newPart(),
        )
        base.putAll(extraParts)
        return StoredComputer(
            assembly = ComputerAssembly(installed = base.keys.toSet()),
            parts = base,
            preferredDisk = ComputerPart.SolidStateDrive,
            bootVerified = bootVerified,
            benchmarkRecord = if (benchmarked) BenchmarkRecord(12_000, 6_000, 8_000, 8_000, 4_755) else null,
        )
    }

    @Test
    fun eligibilityChecksAndAntiPaddingPricingRules() {
        val validPc = completeOwnerComputer()

        // Without System USB -> blocked with clear USB hint
        val noUsb = RepairSession(hasSystemUsb = false)
        val noUsbErr = noUsb.validateSelfOperated(validPc, isOwnerSource = true)
        assertNotNull(noUsbErr)
        assertTrue("U 盘" in noUsbErr)

        val session = RepairSession(hasSystemUsb = true)
        assertNull(session.validateSelfOperated(validPc, isOwnerSource = true))

        // Order PC blocked
        assertNotNull(session.validateSelfOperated(validPc, isOwnerSource = false))
        assertNotNull(session.validateSelfOperated(validPc.copy(ownerOrderId = 1, ownerCustomerName = "阿K"), isOwnerSource = true))
        // Unverified boot blocked
        assertNotNull(session.validateSelfOperated(completeOwnerComputer(bootVerified = false), isOwnerSource = true))
        // Unrun benchmark blocked
        assertNotNull(session.validateSelfOperated(completeOwnerComputer(benchmarked = false), isOwnerSource = true))
        // Durability < 80 blocked
        assertNotNull(session.validateSelfOperated(completeOwnerComputer(durability = 79), isOwnerSource = true))

        // Anti-padding: extra secondary GPU + unwired SATA HDD must NOT increase valuation
        val basePricing = session.calculateSelfOperatedPricing(validPc)
        val paddedPc = completeOwnerComputer(
            extraParts = mapOf(
                ComputerPart.GraphicsCard2 to Product.Rtx5090.newPart(),
                ComputerPart.GraphicsCable2 to Product.VideoLead.newPart(),
                ComputerPart.HardDrive to Product.Samsung870Evo_1T.newPart(), // No DriveCable -> unconnected!
            ),
        )
        val paddedPricing = session.calculateSelfOperatedPricing(paddedPc)
        assertEquals(basePricing.premiumBaseCost, paddedPricing.premiumBaseCost)
        assertEquals(basePricing.finalPrice, paddedPricing.finalPrice)

        // PSU & Cooler overkill priced at 1.0x (NOT multiplied by selfSaleBaseMultiplier)
        // R5_5600 (65W) + Rx6600 (132W) + RAM (3W) + NVMe (6W) = 206W -> min PSU is Psu500Bronze (¥229), min Cooler is CoolerAxp90 (¥49)
        val overkillPc = completeOwnerComputer(psu = Product.Psu2200Plat, cooler = Product.CoolerLt720)
        val overkillPricing = session.calculateSelfOperatedPricing(overkillPc)
        val expectedOverkill = (Product.Psu2200Plat.price - Product.Psu500Bronze.price) +
            (Product.CoolerLt720.price - Product.CoolerAxp90.price)
        assertEquals(basePricing.premiumBaseCost, overkillPricing.premiumBaseCost)
        assertEquals(expectedOverkill, overkillPricing.overkillBaseCost)
        assertEquals(basePricing.finalPrice + expectedOverkill, overkillPricing.finalPrice)
    }

    @Test
    fun listingFromInventoryAutoReleasesEmptyOwnerBenchAndUnlistPreservesVerification() {
        val pc = completeOwnerComputer()
        var session = RepairSession(hasSystemUsb = true, studioLevel = 2)
            .updateBench(0) {
                it.copy(
                    ownership = BenchOwnership.Owner,
                    assembly = pc.assembly,
                    parts = pc.parts,
                    preferredDisk = pc.preferredDisk,
                    bootVerified = true,
                    benchmarkRecord = pc.benchmarkRecord,
                )
            }
            .storeComputer()
        // Bench 0 is still occupied as Owner (empty surface) before listing
        assertEquals("工作台1-店主的电脑", session.benchAt(0).displayName)
        assertTrue(session.benchAt(0).isEmpty)
        val storedId = session.inventory.first { it.storedComputer != null }.id

        val (listed, err) = session.listSelfComputer(SelfOperatedSource.Inventory(storedId))
        assertNull(err)
        assertEquals(1, listed.listedComputers.size)
        // Original empty Owner bench auto-released to Idle!
        assertEquals("工作台1-空闲", listed.benchAt(0).displayName)

        // Save/restore preserves listedComputers and giveawayAvailable
        val withGiveaway = listed.copy(giveawayAvailable = true)
        val restored = RepairSession.restore(withGiveaway.save())
        assertEquals(1, restored.listedComputers.size)
        assertTrue(restored.giveawayAvailable)
        assertTrue(restored.listedComputers.first().computer.bootVerified)
        assertEquals(pc.benchmarkRecord, restored.listedComputers.first().computer.benchmarkRecord)

        // Unlist returns PC to inventory with bootVerified & benchmarkRecord intact and NO occupiedBenchIndex
        val unlisted = restored.unlistSelfComputer(restored.listedComputers.first().id)
        assertTrue(unlisted.listedComputers.isEmpty())
        val returned = unlisted.inventory.first { it.storedComputer != null }.storedComputer!!
        assertTrue(returned.bootVerified)
        assertEquals(pc.benchmarkRecord, returned.benchmarkRecord)
        assertNull(returned.occupiedBenchIndex)
    }

    @Test
    fun saleProbabilityBoundariesLiveStarRefreshAndCombinedInvoiceSummary() {
        val budgetPc = completeOwnerComputer(board = Product.PrimeH610M) // ~¥6,500 -> within 0★ ¥8,000 cap
        val ultraPc = completeOwnerComputer(
            cpu = Product.I9_14900KS,
            gpu = Product.Rtx5090,
            psu = Product.Psu2200Plat,
            cooler = Product.CoolerLt720,
            extraParts = mapOf(
                ComputerPart.MemoryRight to Product.HynixDdr5_32G_7200.newPart(),
                ComputerPart.MemoryThird to Product.HynixDdr5_32G_7200.newPart(),
                ComputerPart.MemoryFourth to Product.HynixDdr5_32G_7200.newPart(),
                ComputerPart.SolidStateDrive to Product.Pro990_4T.newPart().copy(system = DiskSystem.Reinstalled),
                ComputerPart.SolidStateDrive2 to Product.Pro990_4T.newPart(),
                ComputerPart.SolidStateDrive3 to Product.Pro990_4T.newPart(),
                ComputerPart.HardDrive to Product.Samsung870Evo_1T.newPart(),
                ComputerPart.DriveCable to Product.DriveLead.newPart(),
            ),
        ) // > ¥45,000

        val star0 = RepairSession(hasSystemUsb = true, reputationStars = 0)
        val p0Budget = star0.calculateSelfOperatedPricing(budgetPc)
        assertTrue(p0Budget.finalPrice <= 8_000)
        assertEquals(30, p0Budget.saleChancePercent)

        val p0Ultra = star0.calculateSelfOperatedPricing(ultraPc)
        assertTrue(p0Ultra.finalPrice >= 45_000)
        assertEquals(5, p0Ultra.saleChancePercent)

        val star5 = RepairSession(hasSystemUsb = true, reputationStars = 5)
        val p5Budget = star5.calculateSelfOperatedPricing(budgetPc)
        assertEquals(60, p5Budget.saleChancePercent)
        assertTrue(p5Budget.finalPrice > p0Budget.finalPrice, "Upgrading stars must immediately raise listed PC price")

        // Abandoning an order NEVER triggers self-operated sales
        val orderParts = completeOwnerComputer().parts.mapValues { (slot, part) -> part.copy(instanceId = 500L + slot.ordinal) }
        val order = WorkshopOrder(
            id = 601,
            difficulty = OrderDifficulty.Easy,
            kind = OrderKind.RepairOrUpgrade,
            customerName = "极客小满",
            title = "常规检修",
            description = "检修",
            requirements = listOf(OrderRequirement.ApplyThermalPaste),
            customerBuild = StoredComputer(ComputerAssembly(orderParts.keys), orderParts, ComputerPart.SolidStateDrive),
            originalSnapshot = OriginalBuildSnapshot.fromParts(orderParts),
        )
        val withListings = RepairSession(
            balance = 5_000,
            studioLevel = 2,
            reputationStars = 5,
            hasSystemUsb = true,
            listedComputers = listOf(
                SelfOperatedListing(1, budgetPc),
                SelfOperatedListing(2, budgetPc),
            ),
            availableOrders = listOf(order),
        ).acceptOrder(601, 0).markBootVerified()

        val (afterAbandon, _) = withListings.abandonOrderWithInvoice(601)
        assertEquals(2, afterAbandon.listedComputers.size)
        assertFalse(afterAbandon.giveawayAvailable)

        // Completing an order rolls each listed PC; using deterministic Random that always returns 0 (< 60%) sells both
        val alwaysZeroRandom = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextInt(until: Int): Int = 0
        }
        val (afterSubmit, eval) = withListings.submitOrder(601, random = alwaysZeroRandom)
        assertTrue(eval.passed, eval.feedback)
        val invoice = assertNotNull(eval.invoice)
        assertEquals(2, invoice.selfSales.size)
        assertEquals(p5Budget.finalPrice * 2, invoice.selfSalesTotal)
        assertEquals(invoice.orderTotalAmount + invoice.selfSalesTotal, invoice.totalAmount)
        assertEquals(5_000 + invoice.totalAmount, afterSubmit.balance)
        assertEquals(5, invoice.xpEarned) // Self-sales add ZERO XP!
        assertEquals(5, afterSubmit.reputationXp)
        assertTrue(afterSubmit.listedComputers.isEmpty())
        assertTrue(afterSubmit.giveawayAvailable)

        // Unsold rolls increment unsoldChecks (+15% pity per failed completed order) and persist across save/restore
        val highRollRandom = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextInt(until: Int): Int = 70 // Fails initial 60%, succeeds after 1 pity (+15% -> 75%)!
        }
        val (afterMiss, missSales) = withListings.rollSelfOperatedSales(highRollRandom)
        assertTrue(missSales.isEmpty())
        assertEquals(2, afterMiss.listedComputers.size)
        assertEquals(1, afterMiss.listedComputers.first().unsoldChecks)
        val restoredMiss = RepairSession.restore(afterMiss.save())
        assertEquals(1, restoredMiss.listedComputers.first().unsoldChecks)
        assertEquals(75, restoredMiss.listedComputers.first().effectiveSaleChance(60))
        val (afterPityHit, pitySales) = restoredMiss.rollSelfOperatedSales(highRollRandom)
        assertEquals(2, pitySales.size)
        assertTrue(afterPityHit.listedComputers.isEmpty())
    }

    @Test
    fun freeGiveawayRespectsBudgetCapRefreshLimitAndFiveStarLock() {
        val expensivePc = completeOwnerComputer(cpu = Product.I9_14900KS, gpu = Product.Rtx5090, psu = Product.Psu1200Plat, cooler = Product.CoolerLt720)
        // 0★ budget cap is ¥8,000 -> round(8000 / 150) = 53 XP
        val star0 = RepairSession(hasSystemUsb = true, reputationStars = 0, giveawayAvailable = true)
            .updateBench(0) {
                it.copy(
                    ownership = BenchOwnership.Owner,
                    assembly = expensivePc.assembly,
                    parts = expensivePc.parts,
                    preferredDisk = expensivePc.preferredDisk,
                    bootVerified = true,
                    benchmarkRecord = expensivePc.benchmarkRecord,
                )
            }
        val pricing0 = star0.calculateSelfOperatedPricing(expensivePc)
        assertTrue(pricing0.giveawayCappedByBudget)
        assertEquals((8_000 / 150.0).roundToInt(), pricing0.giveawayXp)

        val (afterGift, resPair) = star0.runSelfGiveaway(SelfOperatedSource.Bench(0))
        val (receipt, err) = resPair
        assertNull(err)
        assertNotNull(receipt)
        assertEquals(pricing0.giveawayXp, receipt.xpEarned)
        assertEquals(pricing0.giveawayXp, afterGift.reputationXp)
        assertEquals(star0.balance, afterGift.balance) // Giveaway yields 0 money
        assertFalse(afterGift.giveawayAvailable)
        assertEquals("工作台1-空闲", afterGift.benchAt(0).displayName)

        // Cannot giveaway again without completing a customer order
        val (_, secondPair) = afterGift.runSelfGiveaway(SelfOperatedSource.Bench(0))
        assertNotNull(secondPair.second)

        // 5★ locks giveaway even if giveawayAvailable == true
        val star5 = star0.copy(reputationStars = 5, giveawayAvailable = true)
        val (_, star5Pair) = star5.runSelfGiveaway(SelfOperatedSource.Bench(0))
        assertNotNull(star5Pair.second)
        assertTrue("满级" in star5Pair.second!!)
    }
}
