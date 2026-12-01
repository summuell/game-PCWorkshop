package com.gamedraft.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ShopCatalogTest {
    @Test
    fun chargesEachPurchaseOnceAndPersistsTheWallet() {
        val fresh = RepairSession()
        assertEquals(StartingBalance, fresh.balance)
        assertTrue(Product.entries.all { it.price > 0 })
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

        val empty = fresh.copy(balance = Product.I7_13700K.price).buy(Product.I7_13700K)
        assertEquals(0, empty.balance)
        assertSame(empty, empty.buy(Product.BoardLead))
        assertEquals(0, RepairSession.restore(empty.save()).balance)
    }

    @Test
    fun bootsCleanlyWithFullWhiteShowcaseBuild() {
        var session = RepairSession()
            .withPart(Product.Frame4000D)
            .withPart(Product.RogZ790A)
            .withPart(Product.I7_13700K)
            .withPart(Product.Focus850White)
            .withPart(Product.BoardLead)
            .withPart(Product.RogRtx4070TiWhite)
            .withPart(Product.VideoLead)
            .withPart(Product.VengeanceRgbWhite)
            .withPart(Product.VengeanceRgbWhite, ComputerPart.MemoryThird)
            .withPart(Product.Pro990_2T)
            .applyPasteToMountedCpu()
            .withPart(Product.WhiteCooler)
        assertEquals(StartupStage.BootDrive, session.firstStartupFailure())
        session = session.finishInstallation(ComputerPart.SolidStateDrive)
        assertEquals(ComputerPart.SolidStateDrive, session.bootDisk)
        assertNull(session.firstStartupFailure())
        assertTrue(session.hardwareReport().any { "32 GB DDR5 · 6000 MT/s · 已用插槽 2/4" in it.second })
        assertTrue(session.hardwareReport().any { "GDDR6X 12 GB" in it.second })
    }

    @Test
    fun poweredGpuLoadDeterminesWhetherSupplyCanStartBuild() {
        var session = RepairSession()
            .withPart(Product.Frame4000D)
            .withPart(Product.RogZ790A)
            .withPart(Product.Focus850White)
            .withPart(Product.BoardLead)
            .withPart(Product.I7_13700K)
            .withPart(Product.VengeanceRgbWhite)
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
        var session = RepairSession()
        assertEquals(ScrewdriverTier.Starter, session.screwdriver)
        assertEquals(900, session.screwdriver.holdMillis)
        assertEquals(0, session.pasteUsesRemaining)
        assertTrue(!session.hasPowerMeter)

        // Studio Lv.1 blocks Lv.2 tool upgrades; Studio upgrade is always first in visibleUpgrades()
        assertEquals(ShopTool.StudioLv2, session.visibleUpgrades().first())
        assertTrue(!session.canBuyTool(ShopTool.AdvancedDriver))

        // Upgrade Studio & screwdriver through Lv.2 (600ms) -> Lv.3 (300ms) -> Lv.4 (300ms + all screws at once)
        session = session.buyTool(ShopTool.StudioLv2).buyTool(ShopTool.AdvancedDriver)
        assertEquals(2, session.studioLevel)
        assertEquals(ScrewdriverTier.Advanced, session.screwdriver)
        assertEquals(600, session.screwdriver.holdMillis)
        assertTrue(!session.canBuyTool(ShopTool.AdvancedDriver))
        assertTrue(!session.canBuyTool(ShopTool.ElectricDriver)) // Needs Studio Lv.3

        session = session.buyTool(ShopTool.StudioLv3).buyTool(ShopTool.ElectricDriver)
        assertEquals(3, session.studioLevel)
        assertEquals(ScrewdriverTier.Electric, session.screwdriver)
        assertEquals(300, session.screwdriver.holdMillis)
        assertTrue(!session.canBuyTool(ShopTool.ProElectricDriver)) // Needs Studio Lv.4

        session = session.buyTool(ShopTool.StudioLv4).buyTool(ShopTool.ProElectricDriver)
        assertEquals(4, session.studioLevel)
        assertEquals(ScrewdriverTier.ProElectric, session.screwdriver)
        assertEquals(300, session.screwdriver.holdMillis)
        assertTrue(session.screwdriver.allScrewsAtOnce)

        // Lv.4 tightens and loosens all 4 motherboard screws in a single turnScrew call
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
            session = session.buy(Product.I3_12100F)
            session = session.usePasteOnItem(session.inventory.first().id)
        }
        assertEquals(0, session.pasteUsesRemaining)
        assertTrue(session.canBuyTool(ShopTool.ThermalPaste))

        // Power & Thermal meters: buy Lv.1 (1700ms), then upgrade progressively Lv.2 (1200ms) -> Lv.3 (700ms) -> Lv.4 (200ms)
        // Repair & Merge upgrades always show in visibleUpgrades() but are grayed out until RepairBench is bought
        assertEquals(
            listOf(ShopTool.StudioLv4, ShopTool.WorkbenchLv2, ShopTool.ProElectricDriver, ShopTool.RepairLv2, ShopTool.MergeLv2),
            session.visibleUpgrades(),
        )
        assertTrue(!session.hasRepairBench)
        assertTrue(!session.canBuyTool(ShopTool.RepairLv2))
        assertTrue(!session.canBuyTool(ShopTool.MergeLv2))

        session = session.buyTool(ShopTool.RepairBench)
        assertTrue(session.hasRepairBench)
        assertEquals(1, session.repairLevel)
        assertEquals(1, session.mergeLevel)
        assertTrue(!session.canBuyTool(ShopTool.RepairBench))
        assertTrue(session.canBuyTool(ShopTool.RepairLv2))
        assertTrue(session.canBuyTool(ShopTool.MergeLv2))
        assertTrue(!session.canBuyTool(ShopTool.RepairLv3))
        session = session.buyTool(ShopTool.RepairLv2).buyTool(ShopTool.MergeLv2)
        assertEquals(2, session.repairLevel)
        assertEquals(2, session.mergeLevel)
        session = session.buyTool(ShopTool.RepairLv3).buyTool(ShopTool.MergeLv3)
        session = session.buyTool(ShopTool.RepairLv4).buyTool(ShopTool.MergeLv4)
        assertEquals(4, session.repairLevel)
        assertEquals(4, session.mergeLevel)

        session = session.buyTool(ShopTool.PowerMeter).buyTool(ShopTool.ThermalMeter)
        assertEquals(1700, session.powerMeterDurationMillis)
        assertEquals(1700, session.thermalMeterDurationMillis)
        assertEquals(
            listOf(ShopTool.StudioLv4, ShopTool.WorkbenchLv2, ShopTool.ProElectricDriver, ShopTool.PowerMeterLv2, ShopTool.ThermalMeterLv2, ShopTool.RepairLv4, ShopTool.MergeLv4),
            session.visibleUpgrades(),
        )
        assertTrue(!session.canBuyTool(ShopTool.PowerMeterLv3)) // Cannot skip Lv.2

        session = session.buyTool(ShopTool.PowerMeterLv2).buyTool(ShopTool.ThermalMeterLv2)
        assertEquals(1200, session.powerMeterDurationMillis)
        assertEquals(1200, session.thermalMeterDurationMillis)
        assertEquals(
            listOf(ShopTool.StudioLv4, ShopTool.WorkbenchLv2, ShopTool.ProElectricDriver, ShopTool.PowerMeterLv3, ShopTool.ThermalMeterLv3, ShopTool.RepairLv4, ShopTool.MergeLv4),
            session.visibleUpgrades(),
        )

        session = session.buyTool(ShopTool.PowerMeterLv3).buyTool(ShopTool.ThermalMeterLv3)
        assertEquals(700, session.powerMeterDurationMillis)
        assertEquals(700, session.thermalMeterDurationMillis)

        session = session.buyTool(ShopTool.PowerMeterLv4).buyTool(ShopTool.ThermalMeterLv4)
        assertEquals(200, session.powerMeterDurationMillis)
        assertEquals(200, session.thermalMeterDurationMillis)
        assertTrue(!session.canBuyTool(ShopTool.PowerMeterLv4))

        val restored = RepairSession.restore(session.save())
        assertEquals(4, restored.studioLevel)
        assertEquals(ScrewdriverTier.ProElectric, restored.screwdriver)
        assertEquals(0, restored.pasteUsesRemaining)
        assertEquals(4, restored.powerMeterLevel)
        assertEquals(4, restored.thermalMeterLevel)
        assertEquals(4, restored.repairLevel)
        assertEquals(4, restored.mergeLevel)

        // PSU and HardDrive screws can be loosened even while cables are attached; removing part still requires unplugging cables
        var wired = RepairSession()
            .withPart(Product.Frame4000D)
            .withPart(Product.RogZ790A)
            .withPart(Product.Focus850White)
            .withPart(Product.BoardLead)
            .withPart(Product.WdBlueHdd_2T)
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
        var entry = RepairSession()
            .withPart(Product.Air903Blue)
            .withPart(Product.PrimeH610M)
            .withPart(Product.I3_12100F)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerBoxBlack)
            .withPart(Product.Psu500Bronze)
            .withPart(Product.BoardLeadBlack)
            .withPart(Product.Rx6600)
            .withPart(Product.VideoLeadBlack)
            .withPart(Product.SamsungDdr4_8G_2666)
            .withPart(Product.WdBlueHdd_2T)
            .withPart(Product.DriveLeadBlack)
        assertTrue(entry.coolingAvailable)
        entry = entry.finishInstallation(ComputerPart.HardDrive)
        assertNull(entry.firstStartupFailure())

        // Entry 95W cooler on i9-14900K (255W): with paste it still boots, but reports insufficient cooling & throttles benchmarks
        val hotBuild = RepairSession()
            .withPart(Product.Frame4000D)
            .withPart(Product.HeroZ890)
            .withPart(Product.I9_14900K)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerBoxBlack)
        assertTrue(hotBuild.coolingAvailable)
        assertTrue(!hotBuild.hasEnoughCooling)
        assertTrue(hotBuild.thermalThrottleRatio < 0.25)

        // Flagship 2200W PSU cleanly boots extreme 3x RTX 5090 + i9-14900K + 4x RAM + 4x Drives build
        var flagship = RepairSession()
            .withPart(Product.H5FlowGold)
            .withPart(Product.HeroZ890)
            .withPart(Product.I9_14900K)
            .applyPasteToMountedCpu()
            .withPart(Product.CoolerAio360Black)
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
            .withPart(Product.WdBlackHdd_4T)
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
