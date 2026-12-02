package com.gamedraft.preview

import kotlin.math.roundToInt
import kotlin.random.Random

internal enum class BenchmarkTest(val label: String, val workload: String, val samples: Int, val weight: Int) {
    Processor("处理器", "单核与多核渲染", 32, 30),
    Graphics("显卡", "3D 场景渲染", 38, 35),
    Memory("内存", "带宽与延迟测试", 24, 20),
    Storage("存储", "顺序读取与随机访问", 30, 15),
}

internal data class BenchmarkRecord(
    val bestOverall: Int = 0,
    val bestProcessor: Int = 0,
    val bestGraphics: Int = 0,
    val bestMemory: Int = 0,
    val bestStorage: Int = 0,
) {
    val hasRun: Boolean
        get() = bestOverall > 0 || bestProcessor > 0 || bestGraphics > 0 || bestMemory > 0 || bestStorage > 0

    fun mergeWith(report: BenchmarkReport): BenchmarkRecord {
        val cpu = report.sections.firstOrNull { it.test == BenchmarkTest.Processor }?.score ?: 0
        val gpu = report.sections.firstOrNull { it.test == BenchmarkTest.Graphics }?.score ?: 0
        val mem = report.sections.firstOrNull { it.test == BenchmarkTest.Memory }?.score ?: 0
        val sto = report.sections.firstOrNull { it.test == BenchmarkTest.Storage }?.score ?: 0
        return BenchmarkRecord(
            bestOverall = maxOf(bestOverall, report.score),
            bestProcessor = maxOf(bestProcessor, cpu),
            bestGraphics = maxOf(bestGraphics, gpu),
            bestMemory = maxOf(bestMemory, mem),
            bestStorage = maxOf(bestStorage, sto),
        )
    }

    fun scoreFor(metric: BenchmarkMetric): Int = when (metric) {
        BenchmarkMetric.Overall -> bestOverall
        BenchmarkMetric.Processor -> bestProcessor
        BenchmarkMetric.Graphics -> bestGraphics
        BenchmarkMetric.Memory -> bestMemory
        BenchmarkMetric.Storage -> bestStorage
    }

    fun encode(): String = "$bestOverall,$bestProcessor,$bestGraphics,$bestMemory,$bestStorage"

    companion object {
        fun decode(raw: String): BenchmarkRecord? {
            val segs = raw.split(',')
            if (segs.size < 5) return null
            val o = segs[0].toIntOrNull() ?: return null
            val p = segs[1].toIntOrNull() ?: return null
            val g = segs[2].toIntOrNull() ?: return null
            val m = segs[3].toIntOrNull() ?: return null
            val s = segs[4].toIntOrNull() ?: return null
            return BenchmarkRecord(o, p, g, m, s).takeIf { it.hasRun }
        }
    }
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

internal fun RepairSession.runHardwareBenchmark(random: Random? = Random.Default): BenchmarkReport {
    val powerFactor = powerThrottleRatio
    val thermalFactor = thermalThrottleRatio
    fun nextJitter(): Double = if (random != null) 0.975 + random.nextDouble() * 0.05 else 1.0
    // Apply sequentially: theoretical -> power penalty -> thermal penalty -> durability factor -> optional ±2.5% jitter
    fun applyPenalties(raw: Int, durability: Int, jitter: Double): Int {
        val afterPower = raw * powerFactor
        val afterThermal = afterPower * thermalFactor
        return (afterThermal * durabilityBenchmarkFactor(durability) * jitter).roundToInt()
    }
    fun applyPenaltiesFactor(raw: Int, durabilityFactor: Double, jitter: Double): Int {
        val afterPower = raw * powerFactor
        val afterThermal = afterPower * thermalFactor
        return (afterThermal * durabilityFactor * jitter).roundToInt()
    }

    val cpuJitter = nextJitter()
    val cpu = detectedPart(ComputerPart.Processor)
    val cpuResult = cpu?.let {
        val (single, multi) = cpuCoreScores(it.product)
        val theoretical = staticCpuScore(it.product)
        val adjSingle = applyPenalties(single, it.durability, cpuJitter)
        val adjMulti = applyPenalties(multi, it.durability, cpuJitter)
        DeviceBenchmark(
            it.product?.model ?: ComputerPart.Processor.label,
            "单核 $adjSingle · 多核 $adjMulti",
            applyPenalties(theoretical, it.durability, cpuJitter),
            theoretical,
        )
    }

    val gpuJitter = nextJitter()
    val graphics = ComputerPart.graphicsSlots.mapIndexedNotNull { index, slot ->
        if (!assembly.isInstalled(slot)) return@mapIndexedNotNull null
        val card = parts[slot] ?: return@mapIndexedNotNull null
        val raw = if (graphicsPowered(index)) graphicsScore(card) else null
        val score = raw?.let { applyPenalties(it, card.durability, gpuJitter) }
        val vram = graphicsMemoryGb(card)
        val details = listOfNotNull(slot.socketName, if (vram > 0) "$vram GB" else null).joinToString(" · ")
        DeviceBenchmark(card.product?.model ?: slot.label, details, score, raw)
    }

    val memJitter = nextJitter()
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
            raw?.let { applyPenalties(it, module.durability, memJitter) },
            raw,
        )
    }
    val rawMemorySection = memoryScore(capacity, rate, pairedFraction)

    val storageJitter = nextJitter()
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
            measured?.let { applyPenalties(it.second, drive.durability, storageJitter) },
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
            applyPenaltiesFactor(rawMemorySection, memoryDurabilityFactor, memJitter),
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
    Product.R5_5600 -> 1_500 to 9_000        // static = 6,000
    Product.I5_12400F -> 1_700 to 12_200     // static = 8,000
    Product.R5_7500F -> 1_900 to 15_400      // static = 10,000
    Product.I5_13600KF -> 2_010 to 18_660    // static = 12,000
    Product.R7_5700X3D -> 2_000 to 22_000    // static = 14,000
    Product.I7_13700K -> 2_110 to 25_260     // static = 16,000
    Product.R7_7800X3D -> 2_160 to 28_560    // static = 18,000
    Product.I7_14700K -> 2_210 to 31_860     // static = 20,000
    Product.R7_9800X3D -> 2_260 to 35_160    // static = 22,000
    Product.I9_14900K -> 2_310 to 38_460     // static = 24,000
    Product.R9_9950X -> 2_360 to 41_760      // static = 26,000
    Product.I9_14900KS -> 2_410 to 45_060    // static = 28,000
    else -> 1_500 to 9_000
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

internal fun staticDriveScore(drive: HardwarePart, slot: ComputerPart): Int {
    // Slot-agnostic static spec so installing the same NVMe SSD in M.2_2/M.2_3 is not flagged as a downgrade.
    val nativeSlot = if (slot in ComputerPart.diskSlots) ComputerPart.SolidStateDrive else slot
    return storageScore(drive, nativeSlot).second
}

internal fun staticStorageSummaryScore(drives: List<Pair<ComputerPart, HardwarePart>>): Int =
    drives.maxOfOrNull { (slot, drive) -> staticDriveScore(drive, slot) } ?: 0

private fun graphicsScore(card: HardwarePart): Int = when (card.product) {
    Product.Rx6600 -> 8_000
    Product.Rtx3060 -> 10_000
    Product.Rx7600 -> 12_000
    Product.Rtx4060 -> 14_000
    Product.Rx7700Xt -> 17_000
    Product.Rtx4070Super -> 20_000
    Product.Rx7800Xt -> 23_000
    Product.RogRtx4070TiWhite -> 26_000
    Product.Rx9070Xt -> 29_000
    Product.Rtx5080 -> 34_000
    Product.Rx7900Xtx -> 40_000
    Product.Rtx5090 -> 48_000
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
    val capacityBonus = ((drive.specification.capacityGb / 1000.0) * 300.0).roundToInt()
    // SSDs retain an advantage from random I/O even when the sequential read numbers are closer.
    val score = when (connection) {
        DriveInterface.Nvme -> 1200 + read * 7 / 10 + capacityBonus
        DriveInterface.SataSsd -> 750 + read * 2 + capacityBonus
        DriveInterface.SataHdd -> 110 + read + capacityBonus
    }
    return read to score
}
