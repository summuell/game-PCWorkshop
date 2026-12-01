package com.gamedraft.preview

import kotlin.math.roundToInt

internal enum class BenchmarkTest(val label: String, val workload: String, val samples: Int, val weight: Int) {
    Processor("处理器", "单核与多核渲染", 32, 30),
    Graphics("显卡", "3D 场景渲染", 38, 35),
    Memory("内存", "带宽与延迟测试", 24, 20),
    Storage("存储", "顺序读取与随机访问", 30, 15),
}

internal data class DeviceBenchmark(
    val name: String,
    val details: String,
    val score: Int?,
    val theoreticalScore: Int? = score,
)

internal data class BenchmarkSection(
    val test: BenchmarkTest,
    val score: Int,
    val devices: List<DeviceBenchmark>,
    val theoreticalScore: Int = score,
)

internal data class BenchmarkReport(val sections: List<BenchmarkSection>) {
    val score: Int = (sections.sumOf { it.score * it.test.weight } / 100.0).roundToInt()
    val theoreticalScore: Int = (sections.sumOf { it.theoreticalScore * it.test.weight } / 100.0).roundToInt()
}

internal fun durabilityBenchmarkFactor(durability: Int): Double = when {
    durability >= 90 -> 1.0
    durability <= 50 -> 0.8
    else -> 0.8 + (durability - 50) * (0.2 / 40.0)
}

internal fun RepairSession.runHardwareBenchmark(): BenchmarkReport {
    val powerFactor = powerThrottleRatio
    val thermalFactor = thermalThrottleRatio
    // Apply sequentially: theoretical -> power penalty -> thermal penalty -> durability factor
    fun applyPenalties(raw: Int, durability: Int): Int {
        val afterPower = raw * powerFactor
        val afterThermal = afterPower * thermalFactor
        return (afterThermal * durabilityBenchmarkFactor(durability)).roundToInt()
    }
    fun applyPenaltiesFactor(raw: Int, durabilityFactor: Double): Int {
        val afterPower = raw * powerFactor
        val afterThermal = afterPower * thermalFactor
        return (afterThermal * durabilityFactor).roundToInt()
    }

    val cpu = detectedPart(ComputerPart.Processor)
    val cpuResult = cpu?.let {
        val (single, multi) = cpuCoreScores(it.product)
        val theoretical = staticCpuScore(it.product)
        val adjSingle = applyPenalties(single, it.durability)
        val adjMulti = applyPenalties(multi, it.durability)
        DeviceBenchmark(
            it.product?.model ?: ComputerPart.Processor.label,
            "单核 $adjSingle · 多核 $adjMulti",
            applyPenalties(theoretical, it.durability),
            theoretical,
        )
    }

    val graphics = ComputerPart.graphicsSlots.mapIndexedNotNull { index, slot ->
        if (!assembly.isInstalled(slot)) return@mapIndexedNotNull null
        val card = parts[slot] ?: return@mapIndexedNotNull null
        val raw = if (graphicsPowered(index)) graphicsScore(card) else null
        val score = raw?.let { applyPenalties(it, card.durability) }
        val vram = graphicsMemoryGb(card)
        val details = listOfNotNull(slot.socketName, if (vram > 0) "$vram GB" else null).joinToString(" · ")
        DeviceBenchmark(card.product?.model ?: slot.label, details, score, raw)
    }

    val memorySlots = ComputerPart.memorySlots.take(boardLayout.dimms)
    val modules = memorySlots.mapNotNull(::detectedPart)
    val capacity = modules.sumOf { it.specification.capacityGb }
    val rate = modules.effectiveMemoryRate()
    // The first half of the slots are on channel A, the rest on channel B.
    val channelA = memorySlots.take(memorySlots.size / 2).mapNotNull(::detectedPart)
        .sumOf { it.specification.capacityGb }
    val pairedCapacity = 2 * minOf(channelA, capacity - channelA)
    val pairedFraction = if (capacity > 0) pairedCapacity.toDouble() / capacity else 0.0
    val memoryDurabilityFactor = if (capacity > 0) {
        modules.sumOf { durabilityBenchmarkFactor(it.durability) * it.specification.capacityGb } / capacity
    } else 1.0
    val memory = memorySlots.mapNotNull { slot ->
        if (!assembly.isInstalled(slot)) return@mapNotNull null
        val module = parts[slot] ?: return@mapNotNull null
        val size = module.specification.capacityGb
        val raw = if (module.working) memoryScore(size, rate) else null
        DeviceBenchmark(
            module.product?.model ?: slot.label,
            "${slot.socketName} · $size GB · $rate MT/s",
            raw?.let { applyPenalties(it, module.durability) },
            raw,
        )
    }
    val rawMemorySection = memoryScore(capacity, rate, pairedFraction)

    val detectedDisks = availableDisks
    val systemDisk = bootDisk
    val disks = (ComputerPart.diskSlots + ComputerPart.HardDrive).mapNotNull { slot ->
        if (!assembly.isInstalled(slot)) return@mapNotNull null
        val drive = parts[slot] ?: return@mapNotNull null
        val measured = if (slot in detectedDisks) storageBenchmark(drive, slot) else null
        val label = if (slot == systemDisk) "${slot.socketName} · 系统盘" else slot.socketName
        val speed = measured?.let { " · ${it.first} MB/s" }.orEmpty()
        slot to DeviceBenchmark(
            drive.product?.model ?: slot.label,
            "$label · ${drive.specification.capacityGb} GB$speed",
            measured?.let { applyPenalties(it.second, drive.durability) },
            measured?.second,
        )
    }

    val primaryGpu = graphics.firstOrNull { it.score != null }
    val primaryDisk = disks.firstOrNull { it.first == systemDisk }?.second
    return BenchmarkReport(listOf(
        BenchmarkSection(
            BenchmarkTest.Processor,
            cpuResult?.score ?: 0,
            listOfNotNull(cpuResult),
            cpuResult?.theoreticalScore ?: 0,
        ),
        // A desktop workload uses one adapter and one system disk. Extra devices are tested separately.
        BenchmarkSection(
            BenchmarkTest.Graphics,
            primaryGpu?.score ?: 0,
            graphics,
            primaryGpu?.theoreticalScore ?: 0,
        ),
        BenchmarkSection(
            BenchmarkTest.Memory,
            applyPenaltiesFactor(rawMemorySection, memoryDurabilityFactor),
            memory,
            rawMemorySection,
        ),
        BenchmarkSection(
            BenchmarkTest.Storage,
            primaryDisk?.score ?: 0,
            disks.map { it.second },
            primaryDisk?.theoreticalScore ?: 0,
        ),
    ))
}

internal fun cpuCoreScores(product: Product?): Pair<Int, Int> = when (product) {
    Product.I3_12100F -> 1650 to 8_400
    Product.I5_12400F -> 1720 to 12_400
    Product.I5_13600KF -> 2010 to 24_200
    Product.I7_13700K -> 2120 to 30_500
    Product.I7_14700K -> 2210 to 35_600
    Product.I9_14900K -> 2320 to 40_800
    Product.R5_5600 -> 1520 to 11_600
    Product.R5_7500F -> 1880 to 14_600
    Product.R7_5700X3D -> 1640 to 15_200
    Product.R7_7800X3D -> 2020 to 20_400
    Product.R7_9800X3D -> 2280 to 24_800
    Product.R9_9950X -> 2340 to 44_200
    else -> 1500 to 12_000
}

internal fun staticCpuScore(product: Product?): Int {
    val (single, multi) = cpuCoreScores(product)
    return (single * 2 + multi * 3) / 5
}

internal fun staticGraphicsScore(card: HardwarePart): Int = graphicsScore(card)

internal fun staticMemoryScore(modules: List<HardwarePart>): Int {
    if (modules.isEmpty()) return 0
    val capacity = modules.sumOf { it.specification.capacityGb }
    val rate = modules.effectiveMemoryRate()
    // Channel-agnostic static score so 2x8GB -> 1x16GB of same speed is not penalized as a downgrade.
    return (rate * 1.3 + minOf(capacity, 64) * 52).roundToInt()
}

internal fun staticDriveScore(drive: HardwarePart, slot: ComputerPart): Int =
    storageScore(drive, slot).second

internal fun staticStorageSummaryScore(drives: List<Pair<ComputerPart, HardwarePart>>): Int =
    drives.maxOfOrNull { (slot, drive) -> storageScore(drive, slot).second } ?: 0

private fun graphicsScore(card: HardwarePart): Int = when (card.product) {
    Product.Rx6600 -> 8_200
    Product.Rtx3060 -> 8_900
    Product.Rx7600 -> 10_600
    Product.Rtx4060 -> 10_800
    Product.Rx7700Xt -> 16_900
    Product.Rx7800Xt -> 19_600
    Product.Rtx4070Super -> 19_800
    Product.RogRtx4070TiWhite -> 22_800
    Product.Rx9070Xt -> 26_400
    Product.Rx7900Xtx -> 29_800
    Product.Rtx5080 -> 31_500
    Product.Rtx5090 -> 48_600
    else -> card.specification.performanceTier.coerceIn(1, 8) * 1150
}

private fun memoryScore(capacity: Int, rate: Int, pairedFraction: Double = 0.0): Int {
    if (capacity <= 0) return 0
    val bandwidth = rate * 1.3 * (1 + 0.65 * pairedFraction)
    return (bandwidth + minOf(capacity, 64) * 52).roundToInt()
}

private fun RepairSession.storageBenchmark(drive: HardwarePart, slot: ComputerPart): Pair<Int, Int> =
    storageScore(drive, slot)

private fun storageScore(drive: HardwarePart, slot: ComputerPart): Pair<Int, Int> {
    val model = drive.product?.drive
    val connection = model?.connection ?: if (slot in ComputerPart.diskSlots) DriveInterface.Nvme else DriveInterface.SataHdd
    val readLimit = when (connection) {
        DriveInterface.Nvme -> if (slot == ComputerPart.SolidStateDrive) 7600 else 3500
        DriveInterface.SataSsd -> 560
        DriveInterface.SataHdd -> 260
    }
    val baseline = when (connection) {
        DriveInterface.Nvme -> 1800
        DriveInterface.SataSsd -> 460
        DriveInterface.SataHdd -> 160
    }
    val read = (minOf(model?.readSpeedMb ?: baseline, readLimit) * 0.93).roundToInt()
    // SSDs retain an advantage from random I/O even when the sequential read numbers are closer.
    val score = when (connection) {
        DriveInterface.Nvme -> 1200 + read * 7 / 10
        DriveInterface.SataSsd -> 750 + read * 2
        DriveInterface.SataHdd -> 110 + read
    }
    return read to score
}
