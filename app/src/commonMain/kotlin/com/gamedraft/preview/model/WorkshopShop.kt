package com.gamedraft.preview

import kotlin.math.roundToInt

internal enum class ShopCategory(val label: String) {
    Cases("机箱"), Board("主板"), Cpu("CPU"), Cooling("散热"), Ram("内存"), Graphics("显卡"), Power("电源"),
    Drives("硬盘"), Cables("线材"), Tools("工具")
}

internal enum class CaseStyle { White, North, Blue, Gold, Gray }

internal enum class DriveInterface(val label: String) {
    Nvme("M.2 2280 · NVMe"), SataSsd("2.5 英寸 · SATA SSD"), SataHdd("3.5 英寸 · SATA HDD")
}

internal data class DriveModel(val connection: DriveInterface, val readSpeedMb: Int)
internal data class GraphicsModel(val boardWatts: Int, val powerPins: Int, val memoryType: String, val fans: Int = 2)

internal enum class ScrewdriverTier(
    val level: Int,
    val label: String,
    val holdMillis: Int,
    val allScrewsAtOnce: Boolean,
) {
    Starter(1, "初级螺丝刀 Lv.1", 900, false),
    Advanced(2, "高级螺丝刀 Lv.2", 650, false),
    Electric(3, "电动螺丝刀 Lv.3", 400, false),
    ProElectric(4, "精密电动螺丝刀 Lv.4", 300, true),
    FlagshipElectric(5, "旗舰电动螺丝刀 Lv.5", 150, true),
}

internal enum class MeterTier(val level: Int, val durationMillis: Int) {
    Lv1(1, 1700),
    Lv2(2, 1300),
    Lv3(3, 900),
    Lv4(4, 500),
    Lv5(5, 150);

    companion object {
        fun forLevel(level: Int): MeterTier = entries.firstOrNull { it.level == level } ?: Lv1
    }
}

internal enum class RepairTier(val level: Int, val bonusChance: Double) {
    Lv1(1, 10.0),
    Lv2(2, 30.0),
    Lv3(3, 50.0),
    Lv4(4, 70.0),
    Lv5(5, 90.0);

    companion object {
        fun forLevel(level: Int): RepairTier = entries.firstOrNull { it.level == level } ?: Lv1
    }
}

internal enum class MergeTier(val level: Int, val ratioPercent: Int) {
    Lv1(1, 80),
    Lv2(2, 85),
    Lv3(3, 90),
    Lv4(4, 95),
    Lv5(5, 100);

    companion object {
        fun forLevel(level: Int): MergeTier = entries.firstOrNull { it.level == level } ?: Lv1
    }
}

internal enum class StudioTier(val level: Int, val label: String) {
    Lv1(1, "工作室 Lv.1"),
    Lv2(2, "工作室 Lv.2"),
    Lv3(3, "工作室 Lv.3"),
    Lv4(4, "工作室 Lv.4"),
    Lv5(5, "工作室 Lv.5");

    companion object {
        fun forLevel(level: Int): StudioTier = entries.firstOrNull { it.level == level } ?: Lv1
    }
}

internal enum class WorkbenchTier(val level: Int, val benchCount: Int) {
    Lv1(1, 1),
    Lv2(2, 2),
    Lv3(3, 3),
    Lv4(4, 4),
    Lv5(5, 5);

    companion object {
        fun forLevel(level: Int): WorkbenchTier = entries.firstOrNull { it.level == level } ?: Lv1
    }
}

internal enum class SupplyChannelTier(val level: Int, val discountPercent: Int) {
    Lv0(0, 0),
    Lv1(1, 4),
    Lv2(2, 8),
    Lv3(3, 12),
    Lv4(4, 16),
    Lv5(5, 20);

    companion object {
        fun forLevel(level: Int): SupplyChannelTier = entries.firstOrNull { it.level == level } ?: Lv0
    }
}

internal enum class ReputationTier(
    val stars: Int,
    val requiredStudioLevel: Int,
    val laborMultiplier: Double,
    val partMarkupMultiplier: Double,
    val requiredXp: Int,
    val upgradePrice: Int,
    val selfSaleBaseMultiplier: Double,
    val selfSaleBudgetCap: Int,
    val selfSaleChanceMultiplier: Double,
) {
    Star0(0, 1, 1.0, 1.20, 0, 0, 1.30, 8_000, 1.0),
    Star1(1, 1, 1.2, 1.26, 35, 600, 1.36, 12_000, 1.2),
    Star2(2, 2, 1.4, 1.32, 160, 2_500, 1.42, 18_000, 1.4),
    Star3(3, 3, 1.6, 1.38, 420, 9_000, 1.48, 25_000, 1.6),
    Star4(4, 4, 1.8, 1.44, 1_000, 24_000, 1.54, 34_000, 1.8),
    Star5(5, 5, 2.0, 1.50, 1_900, 55_000, 1.60, 45_000, 2.0);

    companion object {
        fun forStars(stars: Int): ReputationTier = entries.firstOrNull { it.stars == stars } ?: Star0
    }
}

internal enum class ShopTool(
    val shopName: String,
    val detail: String,
    val price: Int,
    val studioTier: StudioTier? = null,
    val reputationTier: ReputationTier? = null,
    val workbenchTier: WorkbenchTier? = null,
    val supplyTier: SupplyChannelTier? = null,
    val driverTier: ScrewdriverTier? = null,
    val powerMeterTier: MeterTier? = null,
    val thermalMeterTier: MeterTier? = null,
    val repairTier: RepairTier? = null,
    val mergeTier: MergeTier? = null,
    val unlocksRepairBench: Boolean = false,
    val unlocksSystemUsb: Boolean = false,
    val isUpgrade: Boolean = false,
) {
    ThermalPaste("工具-CPU 硅脂", "可用 10 次 · 用完可再购", 49),
    SystemUsb("工具-系统 U 盘", "解锁 U 盘启动、重装系统与硬件跑分", 99, unlocksSystemUsb = true),
    PowerMeter("工具-功率检测工具", "Lv.1 · 检测耗时 1700 ms · 开机检测整机功耗", 399, powerMeterTier = MeterTier.Lv1),
    ThermalMeter("工具-散热检测工具", "Lv.1 · 检测耗时 1700 ms · 开机检测散热效果", 399, thermalMeterTier = MeterTier.Lv1),
    RepairBench("工具-修复台", "解锁维修台 · 耐久≥20可修 · Lv.1 修复(+10%)与合并", 499, unlocksRepairBench = true),
    StudioLv2("升级-工作室 Lv.2", "扩建工坊 · 货架 2 位 · 解锁 2★ 与全设备 Lv.2", 3_500, studioTier = StudioTier.Lv2, isUpgrade = true),
    StudioLv3("升级-工作室 Lv.3", "专业工坊 · 货架 3 位 · 解锁 3★ 与全设备 Lv.3", 18_000, studioTier = StudioTier.Lv3, isUpgrade = true),
    StudioLv4("升级-工作室 Lv.4", "旗舰工坊 · 货架 4 位 · 解锁 4★ 与全设备 Lv.4", 60_000, studioTier = StudioTier.Lv4, isUpgrade = true),
    StudioLv5("升级-工作室 Lv.5", "大师工坊 · 货架 5 位 · 解锁 5★ 与全设备 Lv.5", 140_000, studioTier = StudioTier.Lv5, isUpgrade = true),
    ReputationStar1("升级-店铺声望 1★", "配件 1.26× · 工时 1.2× · 自营 1.36×/1.2× · 需 35 经验", 600, reputationTier = ReputationTier.Star1, isUpgrade = true),
    ReputationStar2("升级-店铺声望 2★", "配件 1.32× · 工时 1.4× · 自营 1.42×/1.4× · 需 160 经验", 2_500, reputationTier = ReputationTier.Star2, isUpgrade = true),
    ReputationStar3("升级-店铺声望 3★", "配件 1.38× · 工时 1.6× · 自营 1.48×/1.6× · 需 420 经验", 9_000, reputationTier = ReputationTier.Star3, isUpgrade = true),
    ReputationStar4("升级-店铺声望 4★", "配件 1.44× · 工时 1.8× · 自营 1.54×/1.8× · 需 1000 经验", 24_000, reputationTier = ReputationTier.Star4, isUpgrade = true),
    ReputationStar5("升级-店铺声望 5★", "配件 1.50× · 工时 2.0× · 自营 1.60×/2.0× · 需 1900 经验", 55_000, reputationTier = ReputationTier.Star5, isUpgrade = true),
    WorkbenchLv2("升级-工作台扩建 Lv.2", "工位扩充至 2 个 · 支持同时处理 2 台电脑", 1_200, workbenchTier = WorkbenchTier.Lv2, isUpgrade = true),
    WorkbenchLv3("升级-工作台扩建 Lv.3", "工位扩充至 3 个 · 支持同时处理 3 台电脑", 6_500, workbenchTier = WorkbenchTier.Lv3, isUpgrade = true),
    WorkbenchLv4("升级-工作台扩建 Lv.4", "工位扩充至 4 个 · 支持同时处理 4 台电脑", 18_000, workbenchTier = WorkbenchTier.Lv4, isUpgrade = true),
    WorkbenchLv5("升级-工作台扩建 Lv.5", "工位扩充至 5 个 · 支持同时处理 5 台电脑", 40_000, workbenchTier = WorkbenchTier.Lv5, isUpgrade = true),
    SupplyLv1("升级-进货渠道 Lv.1", "全部硬件配件进货优惠 4% · 对外售价仍按原价计算", 1_000, supplyTier = SupplyChannelTier.Lv1, isUpgrade = true),
    SupplyLv2("升级-进货渠道 Lv.2", "全部硬件配件进货优惠 8% · 对外售价仍按原价计算", 4_000, supplyTier = SupplyChannelTier.Lv2, isUpgrade = true),
    SupplyLv3("升级-进货渠道 Lv.3", "全部硬件配件进货优惠 12% · 对外售价仍按原价计算", 15_000, supplyTier = SupplyChannelTier.Lv3, isUpgrade = true),
    SupplyLv4("升级-进货渠道 Lv.4", "全部硬件配件进货优惠 16% · 对外售价仍按原价计算", 38_000, supplyTier = SupplyChannelTier.Lv4, isUpgrade = true),
    SupplyLv5("升级-进货渠道 Lv.5", "全部硬件配件进货优惠 20% · 对外售价仍按原价计算", 85_000, supplyTier = SupplyChannelTier.Lv5, isUpgrade = true),
    AdvancedDriver("升级-高级螺丝刀 Lv.2", "拆装螺丝 650 ms", 399, driverTier = ScrewdriverTier.Advanced, isUpgrade = true),
    ElectricDriver("升级-电动螺丝刀 Lv.3", "拆装螺丝 400 ms", 1_099, driverTier = ScrewdriverTier.Electric, isUpgrade = true),
    ProElectricDriver("升级-精密电动螺丝刀 Lv.4", "300 ms · 单件全部螺丝一次完成", 2_999, driverTier = ScrewdriverTier.ProElectric, isUpgrade = true),
    FlagshipDriver("升级-旗舰电动螺丝刀 Lv.5", "150 ms · 单件全部螺丝极速完成", 5_999, driverTier = ScrewdriverTier.FlagshipElectric, isUpgrade = true),
    PowerMeterLv2("升级-功率检测工具 Lv.2", "检测耗时降至 1300 ms", 399, powerMeterTier = MeterTier.Lv2, isUpgrade = true),
    PowerMeterLv3("升级-功率检测工具 Lv.3", "检测耗时降至 900 ms", 899, powerMeterTier = MeterTier.Lv3, isUpgrade = true),
    PowerMeterLv4("升级-功率检测工具 Lv.4", "检测耗时降至 500 ms", 1_999, powerMeterTier = MeterTier.Lv4, isUpgrade = true),
    PowerMeterLv5("升级-功率检测工具 Lv.5", "检测耗时降至 150 ms", 3_999, powerMeterTier = MeterTier.Lv5, isUpgrade = true),
    ThermalMeterLv2("升级-散热检测工具 Lv.2", "检测耗时降至 1300 ms", 399, thermalMeterTier = MeterTier.Lv2, isUpgrade = true),
    ThermalMeterLv3("升级-散热检测工具 Lv.3", "检测耗时降至 900 ms", 899, thermalMeterTier = MeterTier.Lv3, isUpgrade = true),
    ThermalMeterLv4("升级-散热检测工具 Lv.4", "检测耗时降至 500 ms", 1_999, thermalMeterTier = MeterTier.Lv4, isUpgrade = true),
    ThermalMeterLv5("升级-散热检测工具 Lv.5", "检测耗时降至 150 ms", 3_999, thermalMeterTier = MeterTier.Lv5, isUpgrade = true),
    RepairLv2("升级-修复 Lv.2", "修复成功率固定 +30%（耐久≥20可修）", 599, repairTier = RepairTier.Lv2, isUpgrade = true),
    RepairLv3("升级-修复 Lv.3", "修复成功率固定 +50%（耐久≥20可修）", 1_499, repairTier = RepairTier.Lv3, isUpgrade = true),
    RepairLv4("升级-修复 Lv.4", "修复成功率固定 +70%（耐久≥20可修）", 3_499, repairTier = RepairTier.Lv4, isUpgrade = true),
    RepairLv5("升级-修复 Lv.5", "修复成功率固定 +90% · 耐久≥20必成功", 6_999, repairTier = RepairTier.Lv5, isUpgrade = true),
    MergeLv2("升级-合并 Lv.2", "合并耐久系数提升至 85%", 599, mergeTier = MergeTier.Lv2, isUpgrade = true),
    MergeLv3("升级-合并 Lv.3", "合并耐久系数提升至 90%", 1_499, mergeTier = MergeTier.Lv3, isUpgrade = true),
    MergeLv4("升级-合并 Lv.4", "合并耐久系数提升至 95%", 3_499, mergeTier = MergeTier.Lv4, isUpgrade = true),
    MergeLv5("升级-合并 Lv.5", "合并耐久系数 100% · 两件耐久直接相加", 6_999, mergeTier = MergeTier.Lv5, isUpgrade = true);

    val requiredStudioLevel: Int
        get() = if (!isUpgrade || studioTier != null) {
            1
        } else {
            reputationTier?.requiredStudioLevel
                ?: workbenchTier?.level
                ?: supplyTier?.level
                ?: driverTier?.level
                ?: powerMeterTier?.level
                ?: thermalMeterTier?.level
                ?: repairTier?.level
                ?: mergeTier?.level
                ?: 1
        }

    companion object {
        val baseTools: List<ShopTool> = entries.filter { !it.isUpgrade }
    }
}

internal const val PasteTubeUses = 10
internal const val PasteChargePerUse = 20
internal const val PasteCostPerUse = 5
internal const val OsInstallBaseFee = 120
internal const val BlindDiagnosisBaseFee = 200
internal const val StartingBalance = 2_000
internal const val MaxDebtLimit = -10_000

internal fun catalogTiersFor(category: ShopCategory): List<Product> =
    Product.entries.filter { it.category == category }

internal fun productTierIndex(product: Product): Int =
    catalogTiersFor(product.category).indexOf(product).coerceAtLeast(0)

internal fun shopCategoryForSlot(slot: ComputerPart): ShopCategory? = when (slot) {
    ComputerPart.Chassis -> ShopCategory.Cases
    ComputerPart.Motherboard -> ShopCategory.Board
    ComputerPart.Processor -> ShopCategory.Cpu
    ComputerPart.Cooler -> ShopCategory.Cooling
    in ComputerPart.memorySlots -> ShopCategory.Ram
    in ComputerPart.graphicsSlots -> ShopCategory.Graphics
    ComputerPart.PowerSupply -> ShopCategory.Power
    in ComputerPart.diskSlots, ComputerPart.HardDrive -> ShopCategory.Drives
    ComputerPart.MotherboardCable, in ComputerPart.graphicsLeads, ComputerPart.DriveCable -> ShopCategory.Cables
    else -> null
}

internal fun InventoryItem.recyclePrice(): Int? {
    if (storedComputer != null) return null
    if (type == ComputerPart.SidePanel) return null
    val basePrice = part.product?.price ?: return null
    if (!type.hasDurability) return (basePrice * 0.5).roundToInt()
    return when {
        part.durability >= 80 -> (basePrice * 0.5).roundToInt()
        part.durability >= 50 -> (basePrice * 0.2).roundToInt()
        part.durability >= 1 -> (basePrice * 0.05).roundToInt().coerceAtLeast(1)
        else -> 0
    }
}

internal fun yuan(amount: Int): String {
    val neg = amount < 0
    val abs = if (neg) -amount.toLong() else amount.toLong()
    val formatted = abs.toString().reversed().chunked(3).joinToString(",").reversed()
    return if (neg) "-¥$formatted" else "¥$formatted"
}

internal enum class Product(
    val category: ShopCategory,
    val slot: ComputerPart,
    val shopDescription: String,
    val model: String,
    private val notes: String,
    val price: Int,
    val spec: HardwareSpecification = HardwareSpecification(),
    val caseStyle: CaseStyle? = null,
    val board: BoardLayout? = null,
    val drive: DriveModel? = null,
    val graphics: GraphicsModel? = null,
    val cpuHeatWatts: Int = 0,
    val coolerWatts: Int = 0,
    val isBlackCable: Boolean = false,
) {
    Frame4000D(ShopCategory.Cases, ComputerPart.Chassis, "海盗船-4000D-白", "FRAME 4000D", "白色 · 玻璃侧板", 599, caseStyle = CaseStyle.White),
    NorthWalnut(ShopCategory.Cases, ComputerPart.Chassis, "分形工艺-North-黑", "North", "炭黑色 · 胡桃木格栅", 999, caseStyle = CaseStyle.North),
    Air903Blue(ShopCategory.Cases, ComputerPart.Chassis, "君主-AIR903-蓝", "AIR 903 Blue", "蓝色 · 网孔前板", 429, caseStyle = CaseStyle.Blue),
    H5FlowGold(ShopCategory.Cases, ComputerPart.Chassis, "恩杰-H5Flow-黑金", "H5 Flow Gold", "黑金色 · 玻璃侧板", 549, caseStyle = CaseStyle.Gold),
    PureBaseGray(ShopCategory.Cases, ComputerPart.Chassis, "必酷-PB500-灰", "Pure Base 500", "深灰色 · 玻璃侧板", 499, caseStyle = CaseStyle.Gray),
    PrimeH610M(ShopCategory.Board, ComputerPart.Motherboard, "华硕-H610M", "ASUS PRIME H610M-A",
        BoardLayout.PrimeH610M.description, 549, board = BoardLayout.PrimeH610M),
    TufB650M(ShopCategory.Board, ComputerPart.Motherboard, "华硕-B650M", "ASUS TUF B650M-PLUS",
        BoardLayout.TufB650M.description, 1099, board = BoardLayout.TufB650M),
    MortarB760M(ShopCategory.Board, ComputerPart.Motherboard, "微星-B760M", "MSI MAG B760M MORTAR WIFI",
        BoardLayout.MortarB760M.description, 1149, board = BoardLayout.MortarB760M),
    AorusB650E(ShopCategory.Board, ComputerPart.Motherboard, "技嘉-B650E", "B650E AORUS ELITE AX ICE",
        BoardLayout.AorusB650E.description, 1599, board = BoardLayout.AorusB650E),
    TomahawkZ790(ShopCategory.Board, ComputerPart.Motherboard, "微星-Z790", "MSI MAG Z790 TOMAHAWK WIFI",
        BoardLayout.TomahawkZ790.description, 1799, board = BoardLayout.TomahawkZ790),
    RogZ790A(ShopCategory.Board, ComputerPart.Motherboard, "华硕-Z790A", "ROG STRIX Z790-A GAMING WIFI",
        BoardLayout.RogZ790A.description, 2199, board = BoardLayout.RogZ790A),
    CarbonX870E(ShopCategory.Board, ComputerPart.Motherboard, "微星-X870E", "MSI MPG X870E CARBON WIFI",
        BoardLayout.CarbonX870E.description, 3299, board = BoardLayout.CarbonX870E),
    HeroZ890(ShopCategory.Board, ComputerPart.Motherboard, "华硕-Z890", "ROG MAXIMUS Z890 HERO",
        BoardLayout.HeroZ890.description, 4599, board = BoardLayout.HeroZ890),
    // CPU: 12 models, strictly alternating AMD < Intel
    R5_5600(ShopCategory.Cpu, ComputerPart.Processor, "AMD-R5 5600", "AMD Ryzen 5 5600", "6 核 12 线程 · AM4", 599, cpuHeatWatts = 65),
    I5_12400F(ShopCategory.Cpu, ComputerPart.Processor, "英特尔-i5 12400F", "Intel Core i5-12400F", "6 核 12 线程 · LGA1700", 799, cpuHeatWatts = 65),
    R5_7500F(ShopCategory.Cpu, ComputerPart.Processor, "AMD-R5 7500F", "AMD Ryzen 5 7500F", "6 核 12 线程 · AM5", 1099, cpuHeatWatts = 65),
    I5_13600KF(ShopCategory.Cpu, ComputerPart.Processor, "英特尔-i5 13600KF", "Intel Core i5-13600KF", "14 核 20 线程 · LGA1700", 1399, cpuHeatWatts = 150),
    R7_5700X3D(ShopCategory.Cpu, ComputerPart.Processor, "AMD-R7 5700X3D", "AMD Ryzen 7 5700X3D", "8 核 16 线程 · AM4", 1699, cpuHeatWatts = 105),
    I7_13700K(ShopCategory.Cpu, ComputerPart.Processor, "英特尔-i7 13700K", "Intel Core i7-13700K", "16 核 24 线程 · LGA1700", 1999, cpuHeatWatts = 210),
    R7_7800X3D(ShopCategory.Cpu, ComputerPart.Processor, "AMD-R7 7800X3D", "AMD Ryzen 7 7800X3D", "8 核 16 线程 · AM5", 2399, cpuHeatWatts = 120),
    I7_14700K(ShopCategory.Cpu, ComputerPart.Processor, "英特尔-i7 14700K", "Intel Core i7-14700K", "20 核 28 线程 · LGA1700", 2799, cpuHeatWatts = 230),
    R7_9800X3D(ShopCategory.Cpu, ComputerPart.Processor, "AMD-R7 9800X3D", "AMD Ryzen 7 9800X3D", "8 核 16 线程 · AM5", 3299, cpuHeatWatts = 120),
    I9_14900K(ShopCategory.Cpu, ComputerPart.Processor, "英特尔-i9 14900K", "Intel Core i9-14900K", "24 核 32 线程 · LGA1700", 3799, cpuHeatWatts = 255),
    R9_9950X(ShopCategory.Cpu, ComputerPart.Processor, "AMD-R9 9950X", "AMD Ryzen 9 9950X", "16 核 32 线程 · AM5", 4299, cpuHeatWatts = 170),
    I9_14900KS(ShopCategory.Cpu, ComputerPart.Processor, "英特尔-U9 285K", "Intel Core Ultra 9 285K", "24 核 24 线程 · LGA1851", 4899, cpuHeatWatts = 255),
    // Cooler: 6 models, strictly alternating Thermalright < DeepCool
    CoolerAxp90(ShopCategory.Cooling, ComputerPart.Cooler, "利民-95W-AXP90", "Thermalright AXP90", "下压风冷 · 黑色", 49, coolerWatts = 95),
    CoolerAg400(ShopCategory.Cooling, ComputerPart.Cooler, "九州-145W-AG400", "DeepCool AG400", "单塔风冷 · 黑色", 89, coolerWatts = 145),
    CoolerAx120(ShopCategory.Cooling, ComputerPart.Cooler, "利民-180W-AX120", "Thermalright AX120 R SE", "单塔风冷 · 白色", 139, coolerWatts = 180),
    CoolerAk620(ShopCategory.Cooling, ComputerPart.Cooler, "九州-220W-AK620", "DeepCool AK620", "双塔风冷 · 白色", 219, coolerWatts = 220),
    CoolerFrozen240(ShopCategory.Cooling, ComputerPart.Cooler, "利民-260W-水冷240", "Thermalright Frozen 240", "240 水冷 · 白色", 369, coolerWatts = 260),
    CoolerLt720(ShopCategory.Cooling, ComputerPart.Cooler, "九州-320W-水冷360", "DeepCool LT720", "360 水冷 · 黑色", 799, coolerWatts = 320),
    // RAM: 10 models, each with unique (brand, standard, capacity)
    SamsungDdr4_8G_2666(ShopCategory.Ram, ComputerPart.MemoryLeft, "三星-DDR4-8G-2666", "Samsung DDR4-2666 8GB",
        "台式机 DIMM · 单条", 109, memory(8, 2666)),
    HynixDdr4_8G_3200(ShopCategory.Ram, ComputerPart.MemoryLeft, "海力士-DDR4-8G-3200", "SK Hynix DDR4-3200 8GB",
        "台式机 DIMM · 单条", 139, memory(8, 3200)),
    SamsungDdr4_16G_3200(ShopCategory.Ram, ComputerPart.MemoryLeft, "三星-DDR4-16G-3200", "Samsung DDR4-3200 16GB",
        "台式机 DIMM · 单条", 219, memory(16, 3200)),
    HynixDdr4_16G_3600(ShopCategory.Ram, ComputerPart.MemoryLeft, "海力士-DDR4-16G-3600", "SK Hynix DDR4-3600 16GB",
        "台式机 DIMM · 单条", 259, memory(16, 3600)),
    SamsungDdr5_16G_4800(ShopCategory.Ram, ComputerPart.MemoryLeft, "三星-DDR5-16G-4800", "Samsung DDR5-4800 16GB",
        "台式机 DIMM · 单条", 329, memory(16, 4800)),
    HynixDdr5_16G_5600(ShopCategory.Ram, ComputerPart.MemoryLeft, "海力士-DDR5-16G-5600", "SK Hynix DDR5-5600 16GB",
        "台式机 DIMM · 单条 · A-Die", 399, memory(16, 5600)),
    SamsungDdr5_32G_6000(ShopCategory.Ram, ComputerPart.MemoryLeft, "三星-DDR5-32G-6000", "Samsung DDR5-6000 32GB",
        "台式机 DIMM · 单条", 649, memory(32, 6000)),
    HynixDdr5_32G_6400(ShopCategory.Ram, ComputerPart.MemoryLeft, "海力士-DDR5-32G-6400", "SK Hynix DDR5-6400 32GB",
        "台式机 DIMM · 单条 · A-Die", 749, memory(32, 6400)),
    SamsungDdr5_32G_6800(ShopCategory.Ram, ComputerPart.MemoryLeft, "芝奇-DDR5-32G-6800", "G.Skill DDR5-6800 32GB",
        "台式机 DIMM · 单条", 849, memory(32, 6800)),
    HynixDdr5_32G_7200(ShopCategory.Ram, ComputerPart.MemoryLeft, "金士顿-DDR5-32G-7200", "Kingston DDR5-7200 32GB",
        "台式机 DIMM · 单条 · A-Die", 949, memory(32, 7200)),
    // GPU: 12 models, strictly alternating AMD < NVIDIA
    Rx6600(ShopCategory.Graphics, ComputerPart.GraphicsCard, "蓝宝石-RX6600-8G", "Sapphire PULSE RX 6600",
        "PCIe 4.0 ×8", 1399, graphicsMemory(2, 8), graphics = GraphicsModel(132, 8, "GDDR6", fans = 2)),
    Rtx3060(ShopCategory.Graphics, ComputerPart.GraphicsCard, "微星-RTX3060-12G", "MSI RTX 3060 VENTUS 2X",
        "PCIe 4.0 ×16", 1799, graphicsMemory(2, 12), graphics = GraphicsModel(170, 8, "GDDR6", fans = 2)),
    Rx7600(ShopCategory.Graphics, ComputerPart.GraphicsCard, "蓝宝石-RX7600-8G", "Sapphire PULSE RX 7600",
        "PCIe 4.0 ×8", 2199, graphicsMemory(3, 8), graphics = GraphicsModel(165, 8, "GDDR6", fans = 2)),
    Rtx4060(ShopCategory.Graphics, ComputerPart.GraphicsCard, "微星-RTX4060-8G", "MSI RTX 4060 VENTUS 2X",
        "PCIe 4.0 ×8", 2599, graphicsMemory(3, 8), graphics = GraphicsModel(115, 8, "GDDR6", fans = 2)),
    Rx7700Xt(ShopCategory.Graphics, ComputerPart.GraphicsCard, "蓝宝石-RX7700XT-12G", "Sapphire PURE RX 7700 XT",
        "PCIe 4.0 ×16 · 白色", 3199, graphicsMemory(4, 12), graphics = GraphicsModel(245, 8, "GDDR6", fans = 3)),
    Rtx4070Super(ShopCategory.Graphics, ComputerPart.GraphicsCard, "华硕-RTX4070S-12G", "ASUS DUAL RTX 4070 SUPER",
        "PCIe 4.0 ×16", 3899, graphicsMemory(5, 12), graphics = GraphicsModel(220, 8, "GDDR6X", fans = 2)),
    Rx7800Xt(ShopCategory.Graphics, ComputerPart.GraphicsCard, "蓝宝石-RX7800XT-16G", "Sapphire NITRO+ RX 7800 XT",
        "PCIe 4.0 ×16", 4599, graphicsMemory(5, 16), graphics = GraphicsModel(263, 8, "GDDR6", fans = 3)),
    RogRtx4070TiWhite(ShopCategory.Graphics, ComputerPart.GraphicsCard, "华硕-RTX4070Ti-12G", "ROG STRIX RTX 4070 Ti White",
        "PCIe 4.0 ×16 · 白色", 5399, graphicsMemory(6, 12), graphics = GraphicsModel(285, 8, "GDDR6X", fans = 3)),
    Rx9070Xt(ShopCategory.Graphics, ComputerPart.GraphicsCard, "AMD-RX9070XT-16G", "AMD Radeon RX 9070 XT",
        "PCIe 5.0 ×16", 6299, graphicsMemory(6, 16), graphics = GraphicsModel(304, 8, "GDDR6", fans = 3)),
    Rtx5080(ShopCategory.Graphics, ComputerPart.GraphicsCard, "英伟达-RTX5080-16G", "NVIDIA RTX 5080 FE",
        "PCIe 5.0 ×16", 8299, graphicsMemory(7, 16), graphics = GraphicsModel(360, 8, "GDDR7", fans = 2)),
    Rx7900Xtx(ShopCategory.Graphics, ComputerPart.GraphicsCard, "蓝宝石-RX7900XTX-24G", "Sapphire NITRO+ RX 7900 XTX",
        "PCIe 4.0 ×16", 10999, graphicsMemory(7, 24), graphics = GraphicsModel(355, 8, "GDDR6", fans = 3)),
    Rtx5090(ShopCategory.Graphics, ComputerPart.GraphicsCard, "英伟达-RTX5090-32G", "NVIDIA RTX 5090 FE",
        "PCIe 5.0 ×16", 15999, graphicsMemory(8, 32), graphics = GraphicsModel(575, 8, "GDDR7", fans = 2)),
    // PSU: 6 models, strictly alternating Corsair < Seasonic
    Psu500Bronze(ShopCategory.Power, ComputerPart.PowerSupply, "海盗船-500W-铜牌", "Corsair CV500",
        "80 PLUS 铜牌 · 非模组", 229, supply(500)),
    Psu650Gold(ShopCategory.Power, ComputerPart.PowerSupply, "海韵-650W-金牌", "Seasonic CORE GX-650",
        "80 PLUS 金牌 · 全模组", 459, supply(650)),
    Psu750Gold(ShopCategory.Power, ComputerPart.PowerSupply, "海盗船-750W-金牌", "Corsair RM750e",
        "80 PLUS 金牌 · 全模组", 599, supply(750)),
    Focus850White(ShopCategory.Power, ComputerPart.PowerSupply, "海韵-850W-白", "Seasonic FOCUS GX-850",
        "80 PLUS 金牌 · 全模组 · 白色", 899, supply(850)),
    Psu1200Plat(ShopCategory.Power, ComputerPart.PowerSupply, "海盗船-1200W-白金", "Corsair HX1200i",
        "80 PLUS 白金 · 全模组", 1699, supply(1200)),
    Psu2200Plat(ShopCategory.Power, ComputerPart.PowerSupply, "海韵-2200W-白金", "Seasonic PRIME PX-2200",
        "80 PLUS 白金 · 全模组 · 黑金色", 3499, supply(2200)),
    // Storage: 12 models, each with unique (brand, standard, capacity)
    WdBlueHdd_1T(ShopCategory.Drives, ComputerPart.HardDrive, "西数-HDD-1T", "WD Blue 1TB HDD",
        "SATA 3.0 · 7200 RPM", 199, disk(1, 1000), drive = DriveModel(DriveInterface.SataHdd, 215)),
    SamsungHdd_2T(ShopCategory.Drives, ComputerPart.HardDrive, "三星-HDD-2T", "Samsung 2TB HDD",
        "SATA 3.0 · 7200 RPM", 279, disk(2, 2000), drive = DriveModel(DriveInterface.SataHdd, 250)),
    WdBlueSa510_500G(ShopCategory.Drives, ComputerPart.HardDrive, "西数-SATA-500G", "WD Blue SA510 500GB",
        "SATA 3.0", 329, disk(3, 500), drive = DriveModel(DriveInterface.SataSsd, 520)),
    Samsung870Evo_1T(ShopCategory.Drives, ComputerPart.HardDrive, "三星-SATA-1T", "Samsung 870 EVO 1TB",
        "SATA 3.0", 429, disk(3, 1000), drive = DriveModel(DriveInterface.SataSsd, 560)),
    WdSn580_1T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "西数-NVMe-1T", "WD Blue SN580 1TB",
        "PCIe 4.0 ×4", 499, disk(4, 1000), drive = DriveModel(DriveInterface.Nvme, 4150)),
    Samsung990Evo_1T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "三星-NVMe-1T", "Samsung 990 EVO 1TB",
        "PCIe 4.0 ×4", 599, disk(4, 1000), drive = DriveModel(DriveInterface.Nvme, 5000)),
    WdSn770_2T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "致态-NVMe-2T", "ZhiTai TiPlus7100 2TB",
        "PCIe 4.0 ×4", 799, disk(4, 2000), drive = DriveModel(DriveInterface.Nvme, 5500)),
    Samsung990EvoPlus_2T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "铠侠-NVMe-2T", "KIOXIA EXCERIA PRO 2TB",
        "PCIe 4.0 ×4", 949, disk(5, 2000), drive = DriveModel(DriveInterface.Nvme, 6200)),
    WdSn850x_2T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "西数-NVMe-2T", "WD_BLACK SN850X 2TB",
        "PCIe 4.0 ×4", 1149, disk(5, 2000), drive = DriveModel(DriveInterface.Nvme, 7000)),
    Pro990_2T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "三星-NVMe-2T", "Samsung 990 PRO 2TB",
        "PCIe 4.0 ×4", 1299, disk(5, 2000), drive = DriveModel(DriveInterface.Nvme, 7450)),
    WdSn850x_4T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "西数-NVMe-4T", "WD_BLACK SN850X 4TB",
        "PCIe 4.0 ×4", 1899, disk(5, 4000), drive = DriveModel(DriveInterface.Nvme, 7200)),
    Pro990_4T(ShopCategory.Drives, ComputerPart.SolidStateDrive, "三星-NVMe-4T", "Samsung 990 PRO 4TB",
        "PCIe 4.0 ×4", 2199, disk(5, 4000), drive = DriveModel(DriveInterface.Nvme, 7450)),
    BoardLead(ShopCategory.Cables, ComputerPart.MotherboardCable, "主板供电-白", "主板供电线", "ATX · 24 针 · 白色", 49),
    BoardLeadBlack(ShopCategory.Cables, ComputerPart.MotherboardCable, "主板供电-黑", "主板供电线", "ATX · 24 针 · 黑色", 49, isBlackCable = true),
    VideoLead(ShopCategory.Cables, ComputerPart.GraphicsCable, "显卡供电-白", "显卡供电线", "PCIe · 8 针 · 白色", 39),
    VideoLeadBlack(ShopCategory.Cables, ComputerPart.GraphicsCable, "显卡供电-黑", "显卡供电线", "PCIe · 8 针 · 黑色", 39, isBlackCable = true),
    DriveLead(ShopCategory.Cables, ComputerPart.DriveCable, "SATA硬盘-白", "硬盘连接线", "SATA 3.0 · 白色", 29),
    DriveLeadBlack(ShopCategory.Cables, ComputerPart.DriveCable, "SATA硬盘-黑", "硬盘连接线", "SATA 3.0 · 黑色", 29, isBlackCable = true);

    val shopName: String get() = "${category.label}-$shopDescription"

    val detail: String
        get() {
            drive?.let {
                return listOf(it.connection.label, notes, "最高读取 ${it.readSpeedMb} MB/s")
                    .filter(String::isNotEmpty).joinToString(" · ")
            }
            graphics?.let {
                val connector = if (it.powerPins == 0) "插槽供电" else "${it.powerPins} 针供电"
                return "${spec.capacityGb} GB ${it.memoryType} · $notes · $connector"
            }
            if (category == ShopCategory.Cooling && coolerWatts > 0) return "$notes · 压制 $coolerWatts W"
            if (category == ShopCategory.Power) return "${spec.powerWatts} W · $notes"
            return notes
        }

    fun newPart() = HardwarePart(spec, product = this)
}

private fun memory(capacity: Int, rate: Int) =
    HardwareSpecification(capacityGb = capacity, memoryRateMt = rate)

private fun graphicsMemory(tier: Int, vram: Int) =
    HardwareSpecification(performanceTier = tier, capacityGb = vram)

private fun disk(tier: Int, capacity: Int) =
    HardwareSpecification(performanceTier = tier, capacityGb = capacity)

private fun supply(watts: Int) = HardwareSpecification(powerWatts = watts)

internal data class InventoryItem(
    val id: Int,
    val type: ComputerPart,
    val part: HardwarePart,
    val storedComputer: StoredComputer? = null,
) {
    val label: String get() = when {
        storedComputer != null -> {
            val base = part.product?.shopName ?: type.label
            val owner = storedComputer.ownerCustomerName
            if (owner != null) "${owner}的 $base" else base
        }
        type == ComputerPart.SidePanel -> part.product?.let { "${it.shopName}-侧板" } ?: type.label
        else -> part.product?.shopName ?: type.label
    }
}

internal fun graphicsMemoryGb(part: HardwarePart): Int =
    part.specification.capacityGb.takeIf { it > 0 } ?: part.product?.spec?.capacityGb ?: 0

internal fun List<HardwarePart>.effectiveMemoryRate(): Int =
    minOfOrNull { it.specification.memoryRateMt }?.coerceIn(0, 8000) ?: 0

internal fun RepairSession.hardwareReport(): List<Pair<String, String>> = buildList {
    fun model(slot: ComputerPart) = detectedPart(slot)?.let { it.product?.model ?: slot.label }
    model(ComputerPart.Processor)?.let { add("处理器" to it) }
    model(ComputerPart.Motherboard)?.let { add("主板" to it) }
    val modules = ComputerPart.memorySlots.mapNotNull(::detectedPart)
    if (modules.isNotEmpty()) {
        val capacity = modules.sumOf { it.specification.capacityGb }
        val speed = modules.effectiveMemoryRate()
        val generation = if (speed >= 4800) "DDR5" else "DDR4"
        add("物理内存" to "${capacity} GB $generation · ${speed} MT/s · 已用插槽 ${modules.size}/${boardLayout.dimms}")
    }
    for ((index, slot) in ComputerPart.graphicsSlots.withIndex()) {
        val part = detectedPart(slot)?.takeIf { graphicsPowered(index) } ?: continue
        val graphics = part.product?.graphics
        val vram = if (graphics == null) "" else " · ${graphics.memoryType} ${graphicsMemoryGb(part)} GB"
        add("显示适配器 · PCIe ${index + 1}" to "${part.product?.model ?: slot.label}$vram")
    }
    for (drive in availableDisks) {
        val device = parts.getValue(drive)
        val bus = when (device.product?.drive?.connection) {
            DriveInterface.Nvme -> "NVMe SSD"
            DriveInterface.SataSsd -> "SATA SSD"
            DriveInterface.SataHdd -> "SATA HDD"
            null -> if (drive in ComputerPart.diskSlots) "NVMe" else "SATA"
        }
        add(drive.socketName to "${device.product?.model ?: drive.label} · ${device.specification.capacityGb} GB · $bus")
    }
}
