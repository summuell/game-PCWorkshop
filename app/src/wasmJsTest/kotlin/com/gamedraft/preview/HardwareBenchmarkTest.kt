package com.gamedraft.preview

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HardwareBenchmarkTest {
    @Test
    fun scoresInstalledComponentsAndKeepsTheSystemDiskInTheComposite() {
        val singleRam = build()
        val dualRam = singleRam.mount(Product.HynixDdr5_16G_5600, ComputerPart.MemoryThird)
        val low = singleRam.runHardwareBenchmark(random = null)
        val high = dualRam.runHardwareBenchmark(random = null)

        assertEquals(low, singleRam.runHardwareBenchmark(random = null))
        assertEquals(low.section(BenchmarkTest.Processor), high.section(BenchmarkTest.Processor))
        assertTrue(high.section(BenchmarkTest.Memory).score > low.section(BenchmarkTest.Memory).score)
        assertTrue(high.score > low.score)
        assertEquals(2, high.section(BenchmarkTest.Memory).devices.size)

        val extra = dualRam.mount(Product.Pro990_2T, ComputerPart.SolidStateDrive2).runHardwareBenchmark(random = null)
        val storage = extra.section(BenchmarkTest.Storage)
        assertEquals(high.score, extra.score)
        assertEquals(2, storage.devices.size)
        assertTrue(storage.devices.first().score!! > storage.devices.last().score!!)
        assertTrue(storage.devices.last().details.contains("3255 MB/s"))

        val secondGpu = dualRam.mount(Product.RogRtx4070TiWhite, ComputerPart.GraphicsCard2)
        val graphics = secondGpu.runHardwareBenchmark(random = null).section(BenchmarkTest.Graphics)
        assertEquals(2, graphics.devices.size)
        assertNull(graphics.devices.last().score)
        val powered = secondGpu.mount(Product.VideoLead, ComputerPart.GraphicsCable2).runHardwareBenchmark(random = null)
        assertTrue(powered.section(BenchmarkTest.Graphics).devices.last().score!! > 0)
        assertEquals(high.score, powered.score)
    }

    @Test
    fun distinguishesChannelPairing() {
        val base = build()
        val single = base.mount(Product.HynixDdr5_16G_5600, ComputerPart.MemoryRight)
        val dual = base.mount(Product.HynixDdr5_16G_5600, ComputerPart.MemoryThird)
        assertTrue(dual.runHardwareBenchmark(random = null).section(BenchmarkTest.Memory).score >
            single.runHardwareBenchmark(random = null).section(BenchmarkTest.Memory).score)
    }

    @Test
    fun ranksDualBrandCpusGpusRamAndStorageStrictlyAlternating() {
        fun cpuScore(cpu: Product) = build(cpu = cpu).runHardwareBenchmark(random = null).section(BenchmarkTest.Processor).score
        fun gpuScore(gpu: Product) = build(gpu = gpu).runHardwareBenchmark(random = null).section(BenchmarkTest.Graphics).score
        fun ramScore(ram: Product) = build(ram = ram).runHardwareBenchmark(random = null).section(BenchmarkTest.Memory).score
        fun diskScore(disk: Product): Int {
            val base = RepairSession(balance = 120_000)
                .mount(Product.Frame4000D)
                .mount(Product.RogZ790A)
                .mount(Product.I7_13700K)
                .applyPasteToMountedCpu()
                .mount(Product.CoolerLt720)
                .mount(Product.Focus850White)
                .mount(Product.BoardLead)
                .mount(Product.RogRtx4070TiWhite)
                .mount(Product.VideoLead)
                .mount(Product.HynixDdr5_16G_5600)
                .mount(disk)
            val wired = if (disk.slot == ComputerPart.HardDrive) base.mount(Product.DriveLead) else base
            return wired.finishInstallation(disk.slot).runHardwareBenchmark(random = null).section(BenchmarkTest.Storage).score
        }

        val cpus = Product.entries.filter { it.category == ShopCategory.Cpu }
        assertEquals(12, cpus.size)
        val cpuScores = cpus.map(::cpuScore)
        assertEquals(listOf(6000, 8000, 10000, 12000, 14000, 16000, 18000, 20000, 22000, 24000, 26000, 28000), cpuScores)
        assertTrue(cpus.map { it.price }.zipWithNext().all { (a, b) -> a < b })
        cpus.forEachIndexed { idx, p ->
            assertEquals(idx % 2 == 0, p.model.startsWith("AMD"), "CPU $idx must alternate AMD/Intel")
        }

        val gpus = Product.entries.filter { it.category == ShopCategory.Graphics }
        assertEquals(12, gpus.size)
        val gpuScores = gpus.map(::gpuScore)
        assertEquals(listOf(8000, 10000, 12000, 14000, 17000, 20000, 23000, 26000, 29000, 34000, 40000, 48000), gpuScores)
        assertTrue(gpus.map { it.price }.zipWithNext().all { (a, b) -> a < b })
        gpus.forEachIndexed { idx, p ->
            assertEquals(idx % 2 == 0, p.shopDescription.contains("RX"), "GPU $idx must alternate RX/RTX")
        }

        val rams = Product.entries.filter { it.category == ShopCategory.Ram }
        assertEquals(10, rams.size)
        val ramScores = rams.map(::ramScore)
        assertTrue(ramScores.zipWithNext().all { (a, b) -> a < b })
        assertTrue(rams.map { it.price }.zipWithNext().all { (a, b) -> a < b })
        val ramBrandStdCap = rams.map { p ->
            val segs = p.shopDescription.split('-')
            Triple(segs[0], segs[1], p.spec.capacityGb)
        }
        assertEquals(rams.size, ramBrandStdCap.distinct().size, "RAM must have unique (brand, standard, capacity)")

        val drives = Product.entries.filter { it.category == ShopCategory.Drives }
        assertEquals(12, drives.size)
        val driveScores = drives.map(::diskScore)
        assertEquals(listOf(610, 943, 1868, 2092, 4202, 4755, 5380, 5836, 6357, 6650, 7087, 7250), driveScores)
        assertTrue(drives.map { it.price }.zipWithNext().all { (a, b) -> a < b })
        val driveBrandStdCap = drives.map { p ->
            val segs = p.shopDescription.split('-')
            Triple(segs[0], segs[1], p.spec.capacityGb)
        }
        assertEquals(drives.size, driveBrandStdCap.distinct().size, "Drives must have unique (brand, standard, capacity)")
        assertEquals(Product.entries.size, Product.entries.map { it.shopName }.distinct().size, "All shopNames must be unique")

        val psus = Product.entries.filter { it.category == ShopCategory.Power }
        assertEquals(6, psus.size)
        assertTrue(psus.map { it.spec.powerWatts }.zipWithNext().all { (a, b) -> a < b })
        assertTrue(psus.map { it.price }.zipWithNext().all { (a, b) -> a < b })
        psus.forEachIndexed { idx, p ->
            assertEquals(idx % 2 == 0, p.model.startsWith("Corsair"), "PSU $idx must alternate Corsair/Seasonic")
        }

        val coolers = Product.entries.filter { it.category == ShopCategory.Cooling }
        assertEquals(6, coolers.size)
        assertTrue(coolers.map { it.coolerWatts }.zipWithNext().all { (a, b) -> a < b })
        assertTrue(coolers.map { it.price }.zipWithNext().all { (a, b) -> a < b })
        coolers.forEachIndexed { idx, p ->
            assertEquals(idx % 2 == 0, p.model.startsWith("Thermalright"), "Cooler $idx must alternate Thermalright/DeepCool")
        }
    }

    @Test
    fun benchmarkJitterStaysWithinTwoPointFivePercent() {
        val pc = build()
        val exact = pc.runHardwareBenchmark(random = null)
        val observedOverall = mutableSetOf<Int>()
        for (seed in 1..40) {
            val run = pc.runHardwareBenchmark(random = Random(seed))
            observedOverall += run.score
            for (test in BenchmarkTest.entries) {
                val base = exact.section(test).score.toDouble()
                val actual = run.section(test).score.toDouble()
                val ratio = actual / base
                assertTrue(ratio in 0.974..1.026, "Jitter ratio $ratio out of ±2.5% range for $test")
            }
        }
        assertTrue(observedOverall.size > 5, "Benchmark scores should vary across runs")
    }

    @Test
    fun insufficientPowerStillBootsAndScalesAllComponentBenchmarksProportionally() {
        val fullPower = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu1200Plat)
        val underPowered = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu500Bronze)
        assertEquals(null, underPowered.firstStartupFailure())
        assertTrue(!underPowered.hasEnoughPower)
        // 2x power penalty: (supplied / required) * 0.5
        val expectedPowerFactor = (underPowered.suppliedPowerWatts.toDouble() / underPowered.requiredPowerWatts) * 0.5
        assertTrue(abs(underPowered.powerThrottleRatio - expectedPowerFactor) < 0.001)

        val high = fullPower.runHardwareBenchmark(random = null)
        val low = underPowered.runHardwareBenchmark(random = null)
        assertEquals(high.score, low.theoreticalScore)
        for (test in BenchmarkTest.entries) {
            val actualRatio = low.section(test).score.toDouble() / high.section(test).score.toDouble()
            assertTrue(abs(actualRatio - expectedPowerFactor) < 0.02)
        }
    }

    @Test
    fun appliesSequentialPowerThermalAndDurabilityPenalties() {
        assertEquals(1.0, durabilityBenchmarkFactor(100))
        assertEquals(1.0, durabilityBenchmarkFactor(90))
        assertTrue(abs(durabilityBenchmarkFactor(70) - 0.9) < 0.001)
        assertEquals(0.8, durabilityBenchmarkFactor(50))

        val baseline = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu1200Plat, cooler = Product.CoolerLt720)
        val stressedBase = build(cpu = Product.I9_14900K, gpu = Product.Rtx5090, psu = Product.Psu500Bronze, cooler = Product.CoolerAx120)
        val wornCpu = stressedBase.parts.getValue(ComputerPart.Processor).copy(durability = 50)
        val stressed = stressedBase.copy(parts = stressedBase.parts + (ComputerPart.Processor to wornCpu))

        val highCpu = baseline.runHardwareBenchmark(random = null).section(BenchmarkTest.Processor).score
        val lowSection = stressed.runHardwareBenchmark(random = null).section(BenchmarkTest.Processor)
        assertEquals(highCpu, lowSection.theoreticalScore)
        val expectedCombined = stressed.powerThrottleRatio * stressed.thermalThrottleRatio * 0.8
        val actualCombined = lowSection.score.toDouble() / highCpu.toDouble()
        assertTrue(abs(actualCombined - expectedCombined) < 0.02)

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
        ram: Product = Product.HynixDdr5_16G_5600,
        psu: Product = Product.Focus850White,
        cooler: Product = Product.CoolerLt720,
    ): RepairSession {
        return RepairSession(balance = 120_000)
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
