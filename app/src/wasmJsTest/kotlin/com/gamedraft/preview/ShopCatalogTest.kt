package com.gamedraft.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ShopCatalogTest {
    @Test
    fun chargesEachPurchaseOnceAndPersistsTheWallet() {
        val starter = RepairSession()
        assertEquals(2_000, starter.balance)
        assertEquals(StartingBalance, starter.balance)
        assertTrue(Product.entries.all { it.price > 0 })

        val fresh = RepairSession(balance = 200_000)
        assertTrue(Product.entries.sumOf { it.price } < fresh.balance)

        val cart = Product.entries.fold(fresh, RepairSession::buy)
        assertEquals(Product.entries.size, cart.inventory.size)
        assertEquals(fresh.balance - Product.entries.sumOf { it.price }, cart.balance)

        val case = cart.inventory.first { it.type == ComputerPart.Chassis }
        val stored = cart.install(case.id, ComputerPart.Chassis).storeComputer()
        assertEquals(cart.balance, stored.balance)
        val saved = GameSave("today", stored)
        assertEquals(saved, GameSave.decode(saved.encode()))
        assertEquals(StartingBalance, RepairSession.restore(stored.save().filterNot { it.startsWith("Balance=") }).balance)
        val legacy = RepairSession.restore(listOf("Available", "ShopInventory", "Purchase|1|Frame4000D|false"))
        assertEquals(StartingBalance, legacy.balance)
        assertEquals(Product.Frame4000D, legacy.inventory.single().part.product)

        // Shop allows overdraft down to MaxDebtLimit (-10,000), blocks beyond -10,000
        val empty = fresh.copy(balance = Product.I7_13700K.price).buy(Product.I7_13700K)
        assertEquals(0, empty.balance)
        val overdraft = empty.buy(Product.BoardLead)
        assertEquals(-Product.BoardLead.price, overdraft.balance)
        assertEquals(-Product.BoardLead.price, RepairSession.restore(overdraft.save()).balance)

        // Base shop tool can overdraft down to -10,000
        val nearLimit = RepairSession(balance = -9_950)
        assertTrue(nearLimit.canBuyTool(ShopTool.ThermalPaste)) // -9950 - 49 = -9999 >= -10000
        assertEquals(-9_999, nearLimit.buyTool(ShopTool.ThermalPaste).balance)
        assertTrue(!nearLimit.canBuyTool(ShopTool.SystemUsb)) // -9950 - 99 = -10049 < -10000
        assertSame(nearLimit, nearLimit.buy(Product.Frame4000D)) // -9950 - 599 < -10000

        // All upgrades forbid overdraft (must have balance >= price)
        val noOverdraftForUpgrades = RepairSession(balance = 500, studioLevel = 2, reputationXp = 200)
        assertTrue(!noOverdraftForUpgrades.canBuyTool(ShopTool.StudioLv3))
        assertTrue(!noOverdraftForUpgrades.canBuyTool(ShopTool.WorkbenchLv2))
        assertTrue(!noOverdraftForUpgrades.canBuyTool(ShopTool.ReputationStar1))
        assertTrue(noOverdraftForUpgrades.canBuyTool(ShopTool.AdvancedDriver)) // 399 <= 500
        assertTrue(!noOverdraftForUpgrades.copy(balance = 398).canBuyTool(ShopTool.AdvancedDriver))

        // Verify new 5-level economy prices & XP thresholds (v0.5.8)
        assertEquals(499, ShopTool.RepairBench.price)
        assertEquals(listOf(3_500, 18_000, 60_000, 140_000),
            listOf(ShopTool.StudioLv2, ShopTool.StudioLv3, ShopTool.StudioLv4, ShopTool.StudioLv5).map { it.price })
        assertEquals(listOf(600, 2_500, 9_000, 24_000, 55_000),
            listOf(ShopTool.ReputationStar1, ShopTool.ReputationStar2, ShopTool.ReputationStar3, ShopTool.ReputationStar4, ShopTool.ReputationStar5).map { it.price })
        assertEquals(listOf(0, 35, 160, 420, 1_000, 1_900), ReputationTier.entries.map { it.requiredXp })
        assertEquals(listOf(1.20, 1.26, 1.32, 1.38, 1.44, 1.50), ReputationTier.entries.map { it.partMarkupMultiplier })
        assertEquals(listOf(1.30, 1.36, 1.42, 1.48, 1.54, 1.60), ReputationTier.entries.map { it.selfSaleBaseMultiplier })
        assertEquals(listOf(1_200, 6_500, 18_000, 40_000),
            listOf(ShopTool.WorkbenchLv2, ShopTool.WorkbenchLv3, ShopTool.WorkbenchLv4, ShopTool.WorkbenchLv5).map { it.price })
        assertEquals(listOf(1_000, 4_000, 15_000, 38_000, 85_000),
            listOf(ShopTool.SupplyLv1, ShopTool.SupplyLv2, ShopTool.SupplyLv3, ShopTool.SupplyLv4, ShopTool.SupplyLv5).map { it.price })
        assertEquals(listOf(399, 1_099, 2_999, 5_999),
            listOf(ShopTool.AdvancedDriver, ShopTool.ElectricDriver, ShopTool.ProElectricDriver, ShopTool.FlagshipDriver).map { it.price })
        assertEquals(listOf(399, 899, 1_999, 3_999),
            listOf(ShopTool.PowerMeterLv2, ShopTool.PowerMeterLv3, ShopTool.PowerMeterLv4, ShopTool.PowerMeterLv5).map { it.price })
        assertEquals(listOf(599, 1_499, 3_499, 6_999),
            listOf(ShopTool.RepairLv2, ShopTool.RepairLv3, ShopTool.RepairLv4, ShopTool.RepairLv5).map { it.price })
        assertEquals(listOf(599, 1_499, 3_499, 6_999),
            listOf(ShopTool.MergeLv2, ShopTool.MergeLv3, ShopTool.MergeLv4, ShopTool.MergeLv5).map { it.price })
    }

    @Test
    fun bootsCleanlyWithFullWhiteShowcaseBuild() {
        var session = RepairSession(balance = 100_000)
            .withPart(Product.Frame4000D)
            .withPart(Product.RogZ790A)
            .withPart(Product.I7_13700K)
            .withPart(Product.Focus850White)
            .withPart(Product.BoardLead)
            .withPart(Product.RogRtx4070TiWhite)
            .withPart(Product.VideoLead)
            .withPart(Product.HynixDdr5_16G_5600)
            .withPart(Product.HynixDdr5_16G_5600, ComputerPart.MemoryThird)
            .withPart(Product.Pro990_2T)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerAk620)
        assertEquals(StartupStage.BootDrive, session.firstStartupFailure())
        session = session.finishInstallation(ComputerPart.SolidStateDrive)
        assertEquals(ComputerPart.SolidStateDrive, session.bootDisk)
        assertNull(session.firstStartupFailure())
        assertTrue(session.hardwareReport().any { "32 GB DDR5 · 5600 MT/s · 已用插槽 2/4" in it.second })
        assertTrue(session.hardwareReport().any { "GDDR6X 12 GB" in it.second })
    }

    @Test
    fun poweredGpuLoadDeterminesWhetherSupplyCanStartBuild() {
        var session = RepairSession(balance = 100_000)
            .withPart(Product.Frame4000D)
            .withPart(Product.RogZ790A)
            .withPart(Product.Focus850White)
            .withPart(Product.BoardLead)
            .withPart(Product.I7_13700K)
            .withPart(Product.HynixDdr5_16G_5600)
            .withPart(Product.RogRtx4070TiWhite)
            .withPart(Product.RogRtx4070TiWhite, ComputerPart.GraphicsCard2)
            .withPart(Product.RogRtx4070TiWhite, ComputerPart.GraphicsCard3)
        assertEquals(StartupStage.Video, session.firstStartupFailure())
        session = session.withPart(Product.VideoLead)
        assertEquals(StartupStage.BootDrive, session.firstStartupFailure())
        session = session.withPart(Product.VideoLead, ComputerPart.GraphicsCable2)
        assertEquals(StartupStage.BootDrive, session.firstStartupFailure())
        // 3x 285W + 210W CPU + 3W RAM = 1068W > 850W PSU: still boots, but reports insufficient power & throttles benchmarks
        session = session.withPart(Product.VideoLead, ComputerPart.GraphicsCable3)
        assertEquals(StartupStage.BootDrive, session.firstStartupFailure())
        assertTrue(!session.hasEnoughPower)
        assertTrue(session.requiredPowerWatts > session.suppliedPowerWatts)
        assertTrue(session.powerThrottleRatio < 1.0)
    }

    @Test
    fun upgradesScrewdriverConsumesPasteAndMeasuresPower() {
        var session = RepairSession(balance = 500_000, reputationXp = 2_000)
        assertEquals(ScrewdriverTier.Starter, session.screwdriver)
        assertEquals(900, session.screwdriver.holdMillis)
        assertEquals(0, session.pasteUsesRemaining)
        assertTrue(!session.hasPowerMeter)
        assertTrue(!session.hasSystemUsb)

        // Buy System USB (¥99) once
        assertTrue(session.canBuyTool(ShopTool.SystemUsb))
        session = session.buyTool(ShopTool.SystemUsb)
        assertTrue(session.hasSystemUsb)
        assertTrue(!session.canBuyTool(ShopTool.SystemUsb))

        // Studio Lv.1 blocks Lv.2 tool upgrades; Studio upgrade is always first in visibleUpgrades()
        assertEquals(ShopTool.StudioLv2, session.visibleUpgrades().first())
        assertTrue(!session.canBuyTool(ShopTool.AdvancedDriver))
        // Reputation 1★ only needs Studio Lv.1 + 30 XP + ¥1000
        assertTrue(session.canBuyTool(ShopTool.ReputationStar1))
        session = session.buyTool(ShopTool.ReputationStar1)
        assertEquals(1, session.reputationStars)
        assertTrue(!session.canBuyTool(ShopTool.ReputationStar2)) // Needs Studio Lv.2

        // Upgrade Studio & screwdriver through Lv.2 (650ms) -> Lv.3 (400ms) -> Lv.4 (300ms + all screws) -> Lv.5 (150ms)
        session = session.buyTool(ShopTool.StudioLv2).buyTool(ShopTool.AdvancedDriver)
        assertEquals(2, session.studioLevel)
        assertEquals(ScrewdriverTier.Advanced, session.screwdriver)
        assertEquals(650, session.screwdriver.holdMillis)
        assertTrue(!session.canBuyTool(ShopTool.AdvancedDriver))
        assertTrue(!session.canBuyTool(ShopTool.ElectricDriver))

        session = session.buyTool(ShopTool.StudioLv3).buyTool(ShopTool.ElectricDriver)
        assertEquals(3, session.studioLevel)
        assertEquals(ScrewdriverTier.Electric, session.screwdriver)
        assertEquals(400, session.screwdriver.holdMillis)
        assertTrue(!session.canBuyTool(ShopTool.ProElectricDriver))

        session = session.buyTool(ShopTool.StudioLv4).buyTool(ShopTool.ProElectricDriver)
        assertEquals(4, session.studioLevel)
        assertEquals(ScrewdriverTier.ProElectric, session.screwdriver)
        assertEquals(300, session.screwdriver.holdMillis)
        assertTrue(session.screwdriver.allScrewsAtOnce)

        session = session.buyTool(ShopTool.StudioLv5).buyTool(ShopTool.FlagshipDriver)
        assertEquals(5, session.studioLevel)
        assertEquals(ScrewdriverTier.FlagshipElectric, session.screwdriver)
        assertEquals(150, session.screwdriver.holdMillis)
        assertTrue(session.screwdriver.allScrewsAtOnce)

        // Upgrade Reputation 2★ -> 5★
        session = session.buyTool(ShopTool.ReputationStar2)
            .buyTool(ShopTool.ReputationStar3)
            .buyTool(ShopTool.ReputationStar4)
            .buyTool(ShopTool.ReputationStar5)
        assertEquals(5, session.reputationStars)

        // Lv.5 tightens and loosens all 4 motherboard screws in a single turnScrew call
        session = session.withPart(Product.Frame4000D).withPart(Product.RogZ790A)
        assertEquals(0, session.assembly.screwsRemaining(ComputerPart.Motherboard))
        session = session.turnScrew(ComputerPart.Motherboard, 0, ScrewAction.Tighten)
        assertEquals(4, session.assembly.screwsRemaining(ComputerPart.Motherboard))
        session = session.turnScrew(ComputerPart.Motherboard, 0, ScrewAction.Loosen)
        assertEquals(0, session.assembly.screwsRemaining(ComputerPart.Motherboard))

        // Paste: one tube at a time, 10 uses, then re-purchasable
        assertTrue(session.canBuyTool(ShopTool.ThermalPaste))
        session = session.buyTool(ShopTool.ThermalPaste)
        assertEquals(10, session.pasteUsesRemaining)
        assertTrue(!session.canBuyTool(ShopTool.ThermalPaste))
        repeat(10) {
            session = session.buy(Product.R5_5600)
            session = session.usePasteOnItem(session.inventory.first().id)
        }
        assertEquals(0, session.pasteUsesRemaining)
        assertTrue(session.canBuyTool(ShopTool.ThermalPaste))

        // Power & Thermal meters: Lv.1 (1700ms) -> Lv.2 (1300ms) -> Lv.3 (900ms) -> Lv.4 (500ms) -> Lv.5 (150ms)
        session = session.buyTool(ShopTool.RepairBench)
        session = session.buyTool(ShopTool.RepairLv2).buyTool(ShopTool.RepairLv3).buyTool(ShopTool.RepairLv4).buyTool(ShopTool.RepairLv5)
        session = session.buyTool(ShopTool.MergeLv2).buyTool(ShopTool.MergeLv3).buyTool(ShopTool.MergeLv4).buyTool(ShopTool.MergeLv5)
        assertEquals(5, session.repairLevel)
        assertEquals(5, session.mergeLevel)

        session = session.buyTool(ShopTool.PowerMeter).buyTool(ShopTool.ThermalMeter)
        assertEquals(1700, session.powerMeterDurationMillis)
        assertEquals(1700, session.thermalMeterDurationMillis)
        assertTrue(!session.canBuyTool(ShopTool.PowerMeterLv3))

        session = session.buyTool(ShopTool.PowerMeterLv2).buyTool(ShopTool.ThermalMeterLv2)
        assertEquals(1300, session.powerMeterDurationMillis)
        session = session.buyTool(ShopTool.PowerMeterLv3).buyTool(ShopTool.ThermalMeterLv3)
        assertEquals(900, session.powerMeterDurationMillis)
        session = session.buyTool(ShopTool.PowerMeterLv4).buyTool(ShopTool.ThermalMeterLv4)
        assertEquals(500, session.powerMeterDurationMillis)
        session = session.buyTool(ShopTool.PowerMeterLv5).buyTool(ShopTool.ThermalMeterLv5)
        assertEquals(150, session.powerMeterDurationMillis)
        assertEquals(150, session.thermalMeterDurationMillis)
        assertTrue(!session.canBuyTool(ShopTool.PowerMeterLv5))

        // Unified secondhand pricing: newPrice * durability% * 0.25 (unaffected by any upgrades)
        val gpu90 = InventoryItem(901, ComputerPart.GraphicsCard, Product.Rx6600.newPart().copy(durability = 90))
        val gpu80 = InventoryItem(906, ComputerPart.GraphicsCard, Product.Rtx5090.newPart().copy(durability = 80))
        val gpu60 = InventoryItem(902, ComputerPart.GraphicsCard, Product.Rx6600.newPart().copy(durability = 60))
        val gpu20 = InventoryItem(903, ComputerPart.GraphicsCard, Product.Rx6600.newPart().copy(durability = 20))
        val gpu0 = InventoryItem(904, ComputerPart.GraphicsCard, Product.Rx6600.newPart().copy(durability = 0))
        val cable = InventoryItem(905, ComputerPart.MotherboardCable, Product.BoardLead.newPart())
        assertEquals(315, gpu90.recyclePrice())  // 1399 * 0.9 * 0.25 = 314.775 -> 315
        assertEquals(3200, gpu80.recyclePrice()) // 15999 * 0.8 * 0.25 = 3199.8 -> 3200
        assertEquals(210, gpu60.recyclePrice())  // 1399 * 0.6 * 0.25 = 209.85 -> 210
        assertEquals(70, gpu20.recyclePrice())   // 1399 * 0.2 * 0.25 = 69.95 -> 70
        assertEquals(0, gpu0.recyclePrice())
        assertEquals(12, cable.recyclePrice())   // 49 * 1.0 * 0.25 = 12.25 -> 12

        // Secondhand Market: 20 random items from expensive upper half of all 7 hardware categories
        // (Board, Cpu, Cooling, Ram, Graphics, Power, Drives — NO Cases or Cables), dur 0..80,
        // buy == sell with no upgrade bonuses, selling any item temporarily expands shelf capacity for lossless buyback,
        // and submitting an order clears sold items and refreshes 20 fresh upper-half items!
        assertEquals(
            setOf(
                ShopCategory.Board, ShopCategory.Cpu, ShopCategory.Cooling,
                ShopCategory.Ram, ShopCategory.Graphics, ShopCategory.Power, ShopCategory.Drives,
            ),
            SecondhandEligibleCategories,
        )
        assertFalse(ShopCategory.Cases in SecondhandEligibleCategories)
        assertFalse(ShopCategory.Cables in SecondhandEligibleCategories)
        assertEquals(33, SecondhandValuableProducts.size)
        for (cat in SecondhandEligibleCategories) {
            val catSorted = Product.entries.filter { it.category == cat }.sortedBy { it.price }
            val expectedUpperHalf = catSorted.drop(catSorted.size / 2)
            assertEquals(expectedUpperHalf.toSet(), SecondhandValuableProducts.filter { it.category == cat }.toSet())
        }
        val spawnedCategories = mutableSetOf<ShopCategory>()
        for (seed in 1..20) {
            generateSecondhandMarket(seed).forEach { listing ->
                val prod = assertNotNull(listing.product)
                assertTrue(prod in SecondhandValuableProducts, "Unexpected product on secondhand shelf: ${prod.shopName}")
                spawnedCategories += prod.category
            }
        }
        assertEquals(SecondhandEligibleCategories, spawnedCategories, "All 7 categories including RAM/Cooling/Power/Drives must spawn")

        var sh = RepairSession(balance = 50_000, reputationStars = 5, supplyChannelLevel = 5)
            .ensureSecondhandMarket()
        assertEquals(20, sh.secondhandMarket.size)
        for (item in sh.secondhandMarket) {
            val prod = assertNotNull(item.product)
            assertTrue(prod in SecondhandValuableProducts, "Secondhand shelf must only spawn upper-half items, got ${prod.shopName}")
            assertTrue(item.part.durability in 0..80, "Durability must be 0..80, got ${item.part.durability}")
            assertEquals(kotlin.math.round(prod.price * (item.part.durability / 100.0) * 0.25).toInt(), item.price)
            assertFalse(item.isPlayerSold)
        }
        // Buy 1 secondhand item -> pays exact item.price (NO supply channel 20% discount!)
        val picked = sh.secondhandMarket.first { it.price > 0 }
        val balBeforeBuy = sh.balance
        sh = sh.buySecondhand(picked.id)
        assertEquals(balBeforeBuy - picked.price, sh.balance)
        assertEquals(19, sh.secondhandMarket.size)
        val boughtInvItem = sh.inventory.first()
        assertEquals(picked.price, boughtInvItem.part.costBasis)

        // Sell a cheap ¥49 cable & the bought item -> temporarily expands shelf above 20, exact lossless buyback!
        sh = sh.buy(Product.BoardLead)
        val cableInvId = sh.inventory.first { it.type == ComputerPart.MotherboardCable }.id
        val balBeforeSell = sh.balance
        sh = sh.sellInventoryToSecondhand(cableInvId)
        assertEquals(balBeforeSell + 12, sh.balance)
        assertEquals(20, sh.secondhandMarket.size)
        val soldCableListing = sh.secondhandMarket.first { it.isPlayerSold && it.type == ComputerPart.MotherboardCable }
        assertEquals(12, soldCableListing.price)
        sh = sh.sellInventoryToSecondhand(boughtInvItem.id)
        assertEquals(21, sh.secondhandMarket.size) // Temporarily expanded beyond 20!

        // Save/restore preserves secondhand market and player-sold items
        val restoredSh = RepairSession.restore(sh.save())
        assertEquals(21, restoredSh.secondhandMarket.size)
        assertEquals(2, restoredSh.secondhandMarket.count { it.isPlayerSold })

        // Reclaim sold cable at exact same price (¥12)
        val reclaimed = restoredSh.buySecondhand(soldCableListing.id)
        assertEquals(restoredSh.balance - 12, reclaimed.balance)
        assertEquals(20, reclaimed.secondhandMarket.size)

        // Refresh after order completion clears player-sold items and restores 20 fresh upper-half items
        val refreshedSh = reclaimed.refreshSecondhandMarket()
        assertEquals(20, refreshedSh.secondhandMarket.size)
        assertTrue(refreshedSh.secondhandMarket.none { it.isPlayerSold })
        assertTrue(refreshedSh.secondhandMarket.all { it.product in SecondhandValuableProducts })

        // Verify updated hardware pricing: RAM >= 3x previous, Cooling/Power/Drives low-end raised while top-end intact, strict monotonic prices
        assertTrue(Product.SamsungDdr4_8G_2666.price >= 109 * 3)
        assertTrue(Product.HynixDdr5_32G_7200.price >= 949 * 3)
        assertTrue(Product.CoolerAxp90.price >= 150)
        assertEquals(799, Product.CoolerLt720.price)
        assertTrue(Product.Psu500Bronze.price >= 400)
        assertEquals(3499, Product.Psu2200Plat.price)
        assertTrue(Product.WdBlueHdd_1T.price >= 350)
        assertEquals(2199, Product.Pro990_4T.price)
        for (cat in SecondhandEligibleCategories) {
            val prices = catalogTiersFor(cat).map { it.price }
            assertTrue(prices.zipWithNext().all { (a, b) -> a < b }, "Non-monotonic prices in $cat: $prices")
        }

        // Verify WorkbenchHold part-removal hold duration matches screwdriver holdMillis across all 5 tiers
        for (tier in ScrewdriverTier.entries) {
            val partHold = WorkbenchHold(ComputerPart.GraphicsCard, durationMillis = tier.holdMillis)
            val screwHold = WorkbenchHold(ComputerPart.GraphicsCard, WorkbenchHold.Screw(0, ScrewAction.Loosen), tier.holdMillis)
            assertEquals(tier.holdMillis, partHold.durationMillis)
            assertEquals(tier.holdMillis, screwHold.durationMillis)
        }

        // Verify ComputerPower.ejectUsb() and WorkbenchSlot.machineIdentityKey()
        val cp = ComputerPower()
        cp.toggleUsb()
        assertTrue(cp.usb)
        cp.desktopPage = DesktopLocation.Usb
        cp.ejectUsb()
        assertFalse(cp.usb)
        assertEquals(DesktopLocation.Computer, cp.desktopPage)

        val ownerPc = RepairSession().withPart(Product.Frame4000D).withPart(Product.PrimeH610M)
        val samePcEdited = ownerPc.withPart(Product.R5_5600)
        assertEquals(ownerPc.currentBench.machineIdentityKey(), samePcEdited.currentBench.machineIdentityKey())
        val storedEmpty = samePcEdited.storeComputer()
        assertNull(storedEmpty.currentBench.machineIdentityKey().chassisProduct)
        assertTrue(ownerPc.currentBench.machineIdentityKey() != storedEmpty.currentBench.machineIdentityKey())
        val otherOrderBench = WorkbenchSlot(
            index = 0,
            ownership = BenchOwnership.Order(99, "极客小满"),
            parts = mapOf(ComputerPart.Chassis to Product.Frame4000D.newPart().copy(instanceId = 888L)),
        )
        assertTrue(ownerPc.currentBench.machineIdentityKey() != otherOrderBench.machineIdentityKey())

        val restored = RepairSession.restore(session.save())
        assertEquals(5, restored.studioLevel)
        assertEquals(5, restored.reputationStars)
        assertEquals(2_000, restored.reputationXp)
        assertTrue(restored.hasSystemUsb)
        assertEquals(ScrewdriverTier.FlagshipElectric, restored.screwdriver)
        assertEquals(5, restored.powerMeterLevel)
        assertEquals(5, restored.thermalMeterLevel)
        assertEquals(5, restored.repairLevel)
        assertEquals(5, restored.mergeLevel)

        // PSU and HardDrive screws can be loosened even while cables are attached
        var wired = RepairSession(balance = 100_000)
            .withPart(Product.Frame4000D)
            .withPart(Product.RogZ790A)
            .withPart(Product.Focus850White)
            .withPart(Product.BoardLead)
            .withPart(Product.WdBlueHdd_1T)
            .withPart(Product.DriveLead)
        for (part in listOf(ComputerPart.PowerSupply, ComputerPart.HardDrive)) {
            for (i in part.screws.indices) {
                wired = wired.turnScrew(part, i, ScrewAction.Tighten)
                assertEquals(ScrewAction.Loosen, wired.assembly.screwAction(part, i))
            }
            assertEquals(4, wired.assembly.screwsRemaining(part))
            for (i in part.screws.indices) wired = wired.turnScrew(part, i, ScrewAction.Loosen)
            assertEquals(0, wired.assembly.screwsRemaining(part))
            assertTrue(!wired.assembly.canRemove(part))
        }
        wired = wired.remove(ComputerPart.DriveCable).remove(ComputerPart.MotherboardCable)
        assertTrue(wired.assembly.canRemove(ComputerPart.HardDrive))
        assertTrue(wired.assembly.canRemove(ComputerPart.PowerSupply))
    }

    @Test
    fun entryAndFlagshipPowerAndCoolingRangesMatchRealBuilds() {
        // Lowest-end PSU (500W) + lowest-end cooler (95W) + black cables cleanly boot entry build with SATA HDD
        var entry = RepairSession(balance = 100_000)
            .withPart(Product.Air903Blue)
            .withPart(Product.PrimeH610M)
            .withPart(Product.R5_5600)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerAxp90)
            .withPart(Product.Psu500Bronze)
            .withPart(Product.BoardLeadBlack)
            .withPart(Product.Rx6600)
            .withPart(Product.VideoLeadBlack)
            .withPart(Product.SamsungDdr4_8G_2666)
            .withPart(Product.WdBlueHdd_1T)
            .withPart(Product.DriveLeadBlack)
        assertTrue(entry.coolingAvailable)
        entry = entry.finishInstallation(ComputerPart.HardDrive)
        assertNull(entry.firstStartupFailure())

        // Entry 95W cooler on i9-14900K (255W): with paste it still boots, but reports insufficient cooling & throttles benchmarks
        val hotBuild = RepairSession(balance = 100_000)
            .withPart(Product.Frame4000D)
            .withPart(Product.HeroZ890)
            .withPart(Product.I9_14900K)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerAxp90)
        assertTrue(hotBuild.coolingAvailable)
        assertTrue(!hotBuild.hasEnoughCooling)
        assertTrue(hotBuild.thermalThrottleRatio < 0.25)

        // Flagship 2200W PSU cleanly boots extreme 3x RTX 5090 + i9-14900K + 4x RAM + 4x Drives build
        var flagship = RepairSession(balance = 200_000)
            .withPart(Product.H5FlowGold)
            .withPart(Product.HeroZ890)
            .withPart(Product.I9_14900K)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerLt720)
            .withPart(Product.Psu2200Plat)
            .withPart(Product.BoardLeadBlack)
            .withPart(Product.Rtx5090, ComputerPart.GraphicsCard)
            .withPart(Product.VideoLeadBlack, ComputerPart.GraphicsCable)
            .withPart(Product.Rtx5090, ComputerPart.GraphicsCard2)
            .withPart(Product.VideoLeadBlack, ComputerPart.GraphicsCable2)
            .withPart(Product.Rtx5090, ComputerPart.GraphicsCard3)
            .withPart(Product.VideoLeadBlack, ComputerPart.GraphicsCable3)
            .withPart(Product.HynixDdr5_32G_7200, ComputerPart.MemoryLeft)
            .withPart(Product.HynixDdr5_32G_7200, ComputerPart.MemoryRight)
            .withPart(Product.HynixDdr5_32G_7200, ComputerPart.MemoryThird)
            .withPart(Product.HynixDdr5_32G_7200, ComputerPart.MemoryFourth)
            .withPart(Product.Pro990_4T, ComputerPart.SolidStateDrive)
            .withPart(Product.Pro990_4T, ComputerPart.SolidStateDrive2)
            .withPart(Product.Pro990_4T, ComputerPart.SolidStateDrive3)
            .withPart(Product.SamsungHdd_2T)
            .withPart(Product.DriveLeadBlack)
        assertTrue(flagship.coolingAvailable)
        flagship = flagship.finishInstallation(ComputerPart.SolidStateDrive)
        assertNull(flagship.firstStartupFailure())
    }

    private fun RepairSession.withPart(product: Product, slot: ComputerPart = product.slot): RepairSession {
        val purchased = buy(product)
        val installed = purchased.install(purchased.inventory.first().id, slot)
        assertEquals(product, installed.parts.getValue(slot).product)
        return installed
    }
}
