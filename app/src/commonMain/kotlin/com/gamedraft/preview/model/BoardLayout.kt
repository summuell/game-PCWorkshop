package com.gamedraft.preview

// Positions use the workbench artwork grid. A graphics row denotes a full-length connector,
// independent of its electrical lane count. M.2 rows are storage sockets (Key M).
internal enum class BoardLayout(
    val form: String,
    val platform: String,
    val memoryGen: String,
    val dimms: Int,
    val graphicsRows: List<Int>,
    val m2Rows: List<Int>,
    val lanes: String,
    val shortPcieRows: List<Int>,
) {
    PrimeH610M("mATX", "LGA1700", "DDR4", 2, listOf(705), listOf(662), "x16", listOf(825)),
    TufB650M("mATX", "AM5", "DDR5", 4, listOf(705, 825), listOf(662, 782), "x16 + x4", listOf(907)),
    MortarB760M("mATX", "LGA1700", "DDR5", 4, listOf(705, 825), listOf(662, 782), "x16 + x4", listOf(907)),
    AorusB650E("ATX", "AM5", "DDR5", 4, listOf(705, 825), listOf(662, 782, 864), "x16 + x4", listOf(907)),
    TomahawkZ790("ATX", "LGA1700", "DDR5", 4, listOf(705, 825), listOf(662, 782, 864), "x16 + x4", listOf(907)),
    RogZ790A("ATX", "LGA1700", "DDR5", 4, listOf(705, 825, 905), listOf(662, 782, 864), "x16 + x4 + x4", listOf(907)),
    CarbonX870E("ATX", "AM5", "DDR5", 4, listOf(705, 825, 905), listOf(662, 782, 864), "x16 + x4 + x4", listOf(907)),
    HeroZ890("ATX", "LGA1851", "DDR5", 4, listOf(705, 825, 905), listOf(662, 782, 864), "x16 + x4 + x4", listOf(907));

    val description: String get() = "$form · $platform · $memoryGen ×$dimms · M.2 ×${m2Rows.size} · 全长 PCIe ×${graphicsRows.size} ($lanes)"

    fun supports(slot: ComputerPart): Boolean = when (slot) {
        in ComputerPart.memorySlots -> ComputerPart.memorySlots.indexOf(slot) < dimms
        in ComputerPart.diskSlots -> ComputerPart.diskSlots.indexOf(slot) < m2Rows.size
        in ComputerPart.graphicsSlots -> ComputerPart.graphicsSlots.indexOf(slot) < graphicsRows.size
        in ComputerPart.graphicsLeads -> ComputerPart.graphicsLeads.indexOf(slot) < graphicsRows.size
        else -> true
    }
}
