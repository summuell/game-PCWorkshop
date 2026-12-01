package com.gamedraft.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HardwareBenchmarkTest {
    @Test
    fun scoresInstalledComponentsAndKeepsTheSystemDiskInTheComposite() {
        val singleRam = build()
        val dualRam = singleRam.mount(Product.VengeanceRgbWhite, ComputerPart.MemoryThird)
        val low = singleRam.runHardwareBenchmark()
        val high = dualRam.runHardwareBenchmark()

        assertEquals(low, singleRam.runHardwareBenchmark())
        assertEquals(low.section(BenchmarkTest.Processor), high.section(BenchmarkTest.Processor))
        assertTrue(high.section(BenchmarkTest.Memory).score > low.section(BenchmarkTest.Memory).score)
        assertTrue(high.score > low.score)
        assertEquals(2, high.section(BenchmarkTest.Memory).devices.size)

        val extra = dualRam.mount(Product.Pro990_2T, ComputerPart.SolidStateDrive2).runHardwareBenchmark()
        val storage = extra.section(BenchmarkTest.Storage)
        assertEquals(high.score, extra.score)
        assertEquals(2, storage.devices.size)
        assertTrue(storage.devices.first().score!! > storage.devices.last().score!!)
        assertTrue(storage.devices.last().details.contains("3255 MB/s"))

        val secondGpu = dualRam.mount(Product.RogRtx4070TiWhite, ComputerPart.GraphicsCard2)
        val graphics = secondGpu.runHardwareBenchmark().section(BenchmarkTest.Graphics)
        assertEquals(2, graphics.devices.size)
        assertNull(graphics.devices.last().score)
        val powered = secondGpu.mount(Product.VideoLead, ComputerPart.GraphicsCable2).runHardwareBenchmark()
        assertTrue(powered.section(BenchmarkTest.Graphics).devices.last().score!! > 0)
        assertEquals(high.score, powered.score)
    }

    @Test
    fun distinguishesChannelPairing() {
        val base = build()
        val single = base.mount(Product.VengeanceRgbWhite, ComputerPart.MemoryRight)
        val dual = base.mount(Product.VengeanceRgbWhite, ComputerPart.MemoryThird)
        assertTrue(dual.runHardwareBenchmark().section(BenchmarkTest.Memory).score >
            single.runHardwareBenchmark().section(BenchmarkTest.Memory).score)
    }

    @Test
    fun ranksIntelAndAmdCpusAndGpusByRealPerformance() {
        fun cpuScore(cpu: Product) = build(cpu = cpu).runHardwareBenchmark().section(BenchmarkTest.Processor).score
        fun gpuScore(gpu: Product) = build(gpu = gpu).runHardwareBenchmark().section(BenchmarkTest.Graphics).score

        val intelLadder = listOf(
            Product.I3_12100F, Product.I5_12400F, Product.I5_13600KF,
            Product.I7_13700K, Product.I7_14700K, Product.I9_14900K,
        ).map(::cpuScore)
        assertTrue(intelLadder.zipWithNext().all { (a, b) -> a < b })

        val amdCpuLadder = listOf(
            Product.R5_5600, Product.R5_7500F, Product.R7_5700X3D,
            Product.R7_7800X3D, Product.R7_9800X3D, Product.R9_9950X,
        ).map(::cpuScore)
        assertTrue(amdCpuLadder.zipWithNext().all { (a, b) -> a < b })

        val gpuLadder = listOf(
            Product.Rx6600, Product.Rtx3060, Product.Rx7600, Product.Rtx4060,
            Product.Rx7700Xt, Product.Rx7800Xt, Product.Rtx4070Super,
            Product.RogRtx4070TiWhite, Product.Rx9070Xt, Product.Rx7900Xtx,
            Product.Rtx5080, Product.Rtx5090,
        ).map(::gpuScore)
        assertTrue(gpuLadder.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun ranksMemoryAndStorageTiersByRealPerformance() {
        fun ramScore(ram: Product) = build(ram = ram).runHardwareBenchmark().section(BenchmarkTest.Memory).score
        val ramLadder = listOf(
            Product.SamsungDdr4_8G_2666,
            Product.HynixDdr4_8G_3200,
            Product.SamsungDdr4_16G_3200,
            Product.HynixDdr4_16G_3600,
            Product.SamsungDdr5_16G_4800,
            Product.SamsungDdr5_16G_5600,
            Product.HynixDdr5_16G_6000,
            Product.HynixDdr5_32G_6400,
            Product.HynixDdr5_32G_7200,
        ).map(::ramScore)
        assertTrue(ramLadder.zipWithNext().all { (a, b) -> a < b })

        fun diskScore(disk: Product): Int {
            val base = RepairSession()
                .mount(Product.Frame4000D)
                .mount(Product.RogZ790A)
                .mount(Product.I7_13700K)
                .applyPasteToMountedCpu()
                .mount(Product.CoolerAio360Black)
                .mount(Product.Focus850White)
                .mount(Product.BoardLead)
                .mount(Product.RogRtx4070TiWhite)
                .mount(Product.VideoLead)
                .mount(Product.VengeanceRgbWhite)
                .mount(disk)
            val wired = if (disk.slot == ComputerPart.HardDrive) base.mount(Product.DriveLead) else base
            return wired.finishInstallation(disk.slot).runHardwareBenchmark().section(BenchmarkTest.Storage).score
        }
        val storageLadder = listOf(
            Product.WdBlueHdd_2T,
            Product.WdBlackHdd_4T,
            Product.Samsung870Evo_1T,
            Product.WdSn580_1T,
            Product.Samsung990Evo_1T,
            Product.WdSn770_1T,
            Product.WdSn850x_2T,
            Product.Pro990_2T,
        ).map(::diskScore)
        assertTrue(storageLadder.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun insufficientPowerStillBootsAndScalesAllComponentBenchmarksProportionally() {
        val fullPower = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu1200Plat)
        val underPowered = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu500Bronze)
        assertEquals(null, underPowered.firstStartupFailure())
        assertTrue(!underPowered.hasEnoughPower)
        // 2x power penalty: (supplied / required) * 0.5
        val expectedPowerFactor = (underPowered.suppliedPowerWatts.toDouble() / underPowered.requiredPowerWatts) * 0.5
        assertTrue(kotlin.math.abs(underPowered.powerThrottleRatio - expectedPowerFactor) < 0.001)

        val high = fullPower.runHardwareBenchmark()
        val low = underPowered.runHardwareBenchmark()
        assertEquals(high.score, low.theoreticalScore)
        for (test in BenchmarkTest.entries) {
            val actualRatio = low.section(test).score.toDouble() / high.section(test).score.toDouble()
            assertTrue(kotlin.math.abs(actualRatio - expectedPowerFactor) < 0.02)
        }
    }

    @Test
    fun appliesSequentialPowerThermalAndDurabilityPenalties() {
        // Verify smooth durability curve: >=90 -> 1.0, 70 -> 0.9, 50 -> 0.8
        assertEquals(1.0, durabilityBenchmarkFactor(100))
        assertEquals(1.0, durabilityBenchmarkFactor(90))
        assertTrue(kotlin.math.abs(durabilityBenchmarkFactor(70) - 0.9) < 0.001)
        assertEquals(0.8, durabilityBenchmarkFactor(50))

        // Combine under-power + under-cooling + 50-durability CPU
        val baseline = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu1200Plat, cooler = Product.CoolerAio360Black)
        val stressedBase = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu500Bronze, cooler = Product.CoolerAx120)
        val wornCpu = stressedBase.parts.getValue(ComputerPart.Processor).copy(durability = 50)
        val stressed = stressedBase.copy(parts = stressedBase.parts + (ComputerPart.Processor to wornCpu))

        val highCpu = baseline.runHardwareBenchmark().section(BenchmarkTest.Processor).score
        val lowSection = stressed.runHardwareBenchmark().section(BenchmarkTest.Processor)
        assertEquals(highCpu, lowSection.theoreticalScore)
        val expectedCombined = stressed.powerThrottleRatio * stressed.thermalThrottleRatio * 0.8
        val actualCombined = lowSection.score.toDouble() / highCpu.toDouble()
        assertTrue(kotlin.math.abs(actualCombined - expectedCombined) < 0.02)

        // Verify inventory dependency ordering
        val ordered = listOf(
            ComputerPart.Chassis, ComputerPart.Motherboard, ComputerPart.Processor, ComputerPart.Cooler,
            ComputerPart.MemoryLeft, ComputerPart.SolidStateDrive, ComputerPart.PowerSupply,
            ComputerPart.HardDrive, ComputerPart.GraphicsCard, ComputerPart.MotherboardCable,
            ComputerPart.GraphicsCable, ComputerPart.DriveCable, ComputerPart.SidePanel,
        ).map { it.inventoryOrder }
        assertTrue(ordered.zipWithNext().all { (a, b) -> a < b })
    }

    private fun build(
        cpu: Product = Product.I7_13700K,
        gpu: Product = Product.RogRtx4070TiWhite,
        ram: Product = Product.VengeanceRgbWhite,
        psu: Product = Product.Focus850White,
        cooler: Product = Product.CoolerAio360Black,
    ): RepairSession {
        return RepairSession()
            .mount(Product.Frame4000D)
            .mount(Product.RogZ790A)
            .mount(cpu)
            .applyPasteToMountedCpu()
            .mount(cooler)
            .mount(psu)
            .mount(Product.BoardLead)
            .mount(gpu)
            .mount(Product.VideoLead)
            .mount(ram)
            .mount(Product.Pro990_2T)
            .finishInstallation(ComputerPart.SolidStateDrive)
            .also { assertEquals(ComputerPart.SolidStateDrive, it.bootDisk) }
    }

    private fun BenchmarkReport.section(test: BenchmarkTest): BenchmarkSection = sections.single { it.test == test }

    private fun RepairSession.mount(product: Product, slot: ComputerPart = product.slot): RepairSession {
        val purchased = buy(product)
        val item = purchased.inventory.first()
        assertTrue(purchased.canInstall(item, slot))
        return purchased.install(item.id, slot)
    }
}
