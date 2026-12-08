package com.gamedraft.preview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.gamedraft.preview.resources.Res
import com.gamedraft.preview.resources.board_b650e_ice
import com.gamedraft.preview.resources.board_b650m_tuf
import com.gamedraft.preview.resources.board_b760m_mortar
import com.gamedraft.preview.resources.board_h610m_gray
import com.gamedraft.preview.resources.board_rog_z790a
import com.gamedraft.preview.resources.board_x870e_carbon
import com.gamedraft.preview.resources.board_z790_tomahawk
import com.gamedraft.preview.resources.board_z890_hero
import com.gamedraft.preview.resources.case_frame_blue
import com.gamedraft.preview.resources.case_frame_gold
import com.gamedraft.preview.resources.case_frame_gray
import com.gamedraft.preview.resources.case_frame_north
import com.gamedraft.preview.resources.case_frame_white
import com.gamedraft.preview.resources.case_panel_blue
import com.gamedraft.preview.resources.case_panel_gold
import com.gamedraft.preview.resources.case_panel_gray
import com.gamedraft.preview.resources.case_panel_north
import com.gamedraft.preview.resources.case_panel_white
import com.gamedraft.preview.resources.part_cable_atx_black
import com.gamedraft.preview.resources.part_cable_atx_white
import com.gamedraft.preview.resources.part_cable_gpu_black
import com.gamedraft.preview.resources.part_cable_gpu_white
import com.gamedraft.preview.resources.part_cable_sata_black
import com.gamedraft.preview.resources.part_cable_sata_white
import com.gamedraft.preview.resources.part_cooler_aio240_white
import com.gamedraft.preview.resources.part_cooler_aio360_black
import com.gamedraft.preview.resources.part_cooler_ak400_white
import com.gamedraft.preview.resources.part_cooler_ax120_black
import com.gamedraft.preview.resources.part_cooler_box_black
import com.gamedraft.preview.resources.part_cooler_d15_black
import com.gamedraft.preview.resources.part_cooler_white
import com.gamedraft.preview.resources.part_cpu_amd_am4
import com.gamedraft.preview.resources.part_cpu_amd_am5
import com.gamedraft.preview.resources.part_cpu_amd_x3d
import com.gamedraft.preview.resources.part_cpu_i7_13700k
import com.gamedraft.preview.resources.part_cpu_intel_i9
import com.gamedraft.preview.resources.part_cpu_intel_mid
import com.gamedraft.preview.resources.part_gpu_amd_9070xt
import com.gamedraft.preview.resources.part_gpu_amd_nitro
import com.gamedraft.preview.resources.part_gpu_amd_pulse
import com.gamedraft.preview.resources.part_gpu_amd_pure
import com.gamedraft.preview.resources.part_gpu_nv_dual
import com.gamedraft.preview.resources.part_gpu_nv_fe5080
import com.gamedraft.preview.resources.part_gpu_nv_fe5090
import com.gamedraft.preview.resources.part_gpu_nv_ventus
import com.gamedraft.preview.resources.part_gpu_rtx4070_white
import com.gamedraft.preview.resources.part_hdd_wd_black
import com.gamedraft.preview.resources.part_hdd_wd_blue
import com.gamedraft.preview.resources.part_psu_1200_plat
import com.gamedraft.preview.resources.part_psu_2200_hero
import com.gamedraft.preview.resources.part_psu_500_bronze
import com.gamedraft.preview.resources.part_psu_650_gold
import com.gamedraft.preview.resources.part_psu_750_gold
import com.gamedraft.preview.resources.part_psu_white_850w
import com.gamedraft.preview.resources.part_ram_ddr5_white
import com.gamedraft.preview.resources.part_ram_hynix_ddr4
import com.gamedraft.preview.resources.part_ram_hynix_ddr5
import com.gamedraft.preview.resources.part_ram_samsung_ddr4
import com.gamedraft.preview.resources.part_ram_samsung_ddr5
import com.gamedraft.preview.resources.part_sata_samsung_evo
import com.gamedraft.preview.resources.part_sata_samsung_qvo
import com.gamedraft.preview.resources.part_sata_wd_blue
import com.gamedraft.preview.resources.part_ssd_990evo
import com.gamedraft.preview.resources.part_ssd_990pro
import com.gamedraft.preview.resources.part_ssd_wd_black
import com.gamedraft.preview.resources.part_ssd_wd_blue
import com.gamedraft.preview.resources.part_thermal_paste
import com.gamedraft.preview.resources.workbench_assembled
import com.gamedraft.preview.resources.workbench_clean
import com.gamedraft.preview.resources.workbench_empty
import org.jetbrains.compose.resources.imageResource

private const val ArtworkWidth = 1024
private const val ArtworkHeight = 1536
private const val WorkbenchTop = 106
private const val WorkbenchHeight = 1386
internal const val PartHoldMillis = 650
internal const val StarterScrewdriverHoldMillis = 900

internal data class WorkbenchHold(
    val part: ComputerPart,
    val screw: Screw? = null,
    val screwDurationMillis: Int = StarterScrewdriverHoldMillis,
) {
    data class Screw(val index: Int, val action: ScrewAction)

    val durationMillis: Int
        get() = if (screw == null) PartHoldMillis else screwDurationMillis

    val label: String
        get() {
            val fastener = screw ?: return part.socketName
            val suffix = if (fastener.action == ScrewAction.Tighten) "螺丝孔" else "螺丝"
            return "${part.socketName}$suffix ${fastener.index + 1}"
        }
}

internal data class WorkbenchArtwork(
    val table: ImageBitmap,
    val emptyCase: ImageBitmap,
    val assembled: ImageBitmap,
    val caseFrameWhite: ImageBitmap,
    val casePanelWhite: ImageBitmap,
    val caseFrameNorth: ImageBitmap,
    val casePanelNorth: ImageBitmap,
    val caseFrameBlue: ImageBitmap,
    val casePanelBlue: ImageBitmap,
    val caseFrameGold: ImageBitmap,
    val casePanelGold: ImageBitmap,
    val caseFrameGray: ImageBitmap,
    val casePanelGray: ImageBitmap,
    val boardH610mGray: ImageBitmap,
    val boardB650mTuf: ImageBitmap,
    val boardB760mMortar: ImageBitmap,
    val boardB650eIce: ImageBitmap,
    val boardZ790Tomahawk: ImageBitmap,
    val rogZ790A: ImageBitmap,
    val boardX870eCarbon: ImageBitmap,
    val boardZ890Hero: ImageBitmap,
    val cpuIntelMid: ImageBitmap,
    val cpuI7: ImageBitmap,
    val cpuIntelI9: ImageBitmap,
    val cpuAmdAm4: ImageBitmap,
    val cpuAmdAm5: ImageBitmap,
    val cpuAmdX3d: ImageBitmap,
    val coolerBoxBlack: ImageBitmap,
    val coolerAx120Black: ImageBitmap,
    val coolerAk400White: ImageBitmap,
    val coolerWhite: ImageBitmap,
    val coolerAio240White: ImageBitmap,
    val coolerD15Black: ImageBitmap,
    val coolerAio360Black: ImageBitmap,
    val ramDdr5White: ImageBitmap,
    val ramSamsungDdr4: ImageBitmap,
    val ramSamsungDdr5: ImageBitmap,
    val ramHynixDdr4: ImageBitmap,
    val ramHynixDdr5: ImageBitmap,
    val gpuNvVentus: ImageBitmap,
    val gpuNvDual: ImageBitmap,
    val gpuRtx4070White: ImageBitmap,
    val gpuNvFe5080: ImageBitmap,
    val gpuNvFe5090: ImageBitmap,
    val gpuAmdPulse: ImageBitmap,
    val gpuAmdPure: ImageBitmap,
    val gpuAmdNitro: ImageBitmap,
    val gpuAmd9070Xt: ImageBitmap,
    val ssd990Evo: ImageBitmap,
    val ssd990Pro: ImageBitmap,
    val ssdWdBlue: ImageBitmap,
    val ssdWdBlack: ImageBitmap,
    val sataSamsungEvo: ImageBitmap,
    val sataSamsungQvo: ImageBitmap,
    val sataWdBlue: ImageBitmap,
    val hddWdBlue: ImageBitmap,
    val hddWdBlack: ImageBitmap,
    val psu500Bronze: ImageBitmap,
    val psu650Gold: ImageBitmap,
    val psu750Gold: ImageBitmap,
    val psuWhite850: ImageBitmap,
    val psu1200Plat: ImageBitmap,
    val psu2200Hero: ImageBitmap,
    val cableAtxWhite: ImageBitmap,
    val cableAtxBlack: ImageBitmap,
    val cableGpuWhite: ImageBitmap,
    val cableGpuBlack: ImageBitmap,
    val cableSataWhite: ImageBitmap,
    val cableSataBlack: ImageBitmap,
    val thermalPaste: ImageBitmap,
) {
    val ready: Boolean
        get() = listOf(table, emptyCase, assembled, caseFrameWhite, rogZ790A).all { it.width > 1 && it.height > 1 }

    fun boardFor(layout: BoardLayout): ImageBitmap = when (layout) {
        BoardLayout.PrimeH610M -> boardH610mGray
        BoardLayout.TufB650M -> boardB650mTuf
        BoardLayout.MortarB760M -> boardB760mMortar
        BoardLayout.AorusB650E -> boardB650eIce
        BoardLayout.TomahawkZ790 -> boardZ790Tomahawk
        BoardLayout.RogZ790A -> rogZ790A
        BoardLayout.CarbonX870E -> boardX870eCarbon
        BoardLayout.HeroZ890 -> boardZ890Hero
    }

    fun caseFrameFor(style: CaseStyle): ImageBitmap = when (style) {
        CaseStyle.White -> caseFrameWhite
        CaseStyle.North -> caseFrameNorth
        CaseStyle.Blue -> caseFrameBlue
        CaseStyle.Gold -> caseFrameGold
        CaseStyle.Gray -> caseFrameGray
    }

    fun casePanelFor(style: CaseStyle): ImageBitmap = when (style) {
        CaseStyle.White -> casePanelWhite
        CaseStyle.North -> casePanelNorth
        CaseStyle.Blue -> casePanelBlue
        CaseStyle.Gold -> casePanelGold
        CaseStyle.Gray -> casePanelGray
    }

    fun spriteFor(product: Product?): ImageBitmap? = when (product) {
        Product.I5_12400F, Product.I5_13600KF -> cpuIntelMid
        Product.I7_13700K, Product.I7_14700K -> cpuI7
        Product.I9_14900K, Product.I9_14900KS -> cpuIntelI9
        Product.R5_5600, Product.R7_5700X3D -> cpuAmdAm4
        Product.R5_7500F -> cpuAmdAm5
        Product.R7_7800X3D, Product.R7_9800X3D, Product.R9_9950X -> cpuAmdX3d
        Product.CoolerAxp90 -> coolerBoxBlack
        Product.CoolerAg400 -> coolerAx120Black
        Product.CoolerAx120 -> coolerAk400White
        Product.CoolerAk620 -> coolerWhite
        Product.CoolerFrozen240 -> coolerAio240White
        Product.CoolerLt720 -> coolerAio360Black
        Product.SamsungDdr4_8G_2666, Product.SamsungDdr4_16G_3200 -> ramSamsungDdr4
        Product.SamsungDdr5_16G_4800, Product.SamsungDdr5_32G_6000 -> ramSamsungDdr5
        Product.HynixDdr4_8G_3200, Product.HynixDdr4_16G_3600 -> ramHynixDdr4
        Product.HynixDdr5_16G_5600, Product.HynixDdr5_32G_6400 -> ramHynixDdr5
        Product.SamsungDdr5_32G_6800, Product.HynixDdr5_32G_7200 -> ramDdr5White
        Product.Rtx3060, Product.Rtx4060 -> gpuNvVentus
        Product.Rtx4070Super -> gpuNvDual
        Product.RogRtx4070TiWhite -> gpuRtx4070White
        Product.Rtx5080 -> gpuNvFe5080
        Product.Rtx5090 -> gpuNvFe5090
        Product.Rx6600, Product.Rx7600 -> gpuAmdPulse
        Product.Rx7700Xt -> gpuAmdPure
        Product.Rx7800Xt, Product.Rx7900Xtx -> gpuAmdNitro
        Product.Rx9070Xt -> gpuAmd9070Xt
        Product.Samsung990Evo_1T, Product.Samsung990EvoPlus_2T -> ssd990Evo
        Product.Pro990_2T, Product.Pro990_4T -> ssd990Pro
        Product.WdSn580_1T -> ssdWdBlue
        Product.WdSn770_2T, Product.WdSn850x_2T, Product.WdSn850x_4T -> ssdWdBlack
        Product.Samsung870Evo_1T -> sataSamsungEvo
        Product.WdBlueSa510_500G -> sataWdBlue
        Product.WdBlueHdd_1T -> hddWdBlue
        Product.SamsungHdd_2T -> hddWdBlack
        Product.Psu500Bronze -> psu500Bronze
        Product.Psu650Gold -> psu650Gold
        Product.Psu750Gold -> psu750Gold
        Product.Focus850White -> psuWhite850
        Product.Psu1200Plat -> psu1200Plat
        Product.Psu2200Plat -> psu2200Hero
        Product.BoardLead -> cableAtxWhite
        Product.BoardLeadBlack -> cableAtxBlack
        Product.VideoLead -> cableGpuWhite
        Product.VideoLeadBlack -> cableGpuBlack
        Product.DriveLead -> cableSataWhite
        Product.DriveLeadBlack -> cableSataBlack
        else -> null
    }?.takeIf { it.width > 1 && it.height > 1 }
}

@Composable
internal fun loadWorkbenchArtwork() = WorkbenchArtwork(
    table = imageResource(Res.drawable.workbench_clean),
    emptyCase = imageResource(Res.drawable.workbench_empty),
    assembled = imageResource(Res.drawable.workbench_assembled),
    caseFrameWhite = imageResource(Res.drawable.case_frame_white),
    casePanelWhite = imageResource(Res.drawable.case_panel_white),
    caseFrameNorth = imageResource(Res.drawable.case_frame_north),
    casePanelNorth = imageResource(Res.drawable.case_panel_north),
    caseFrameBlue = imageResource(Res.drawable.case_frame_blue),
    casePanelBlue = imageResource(Res.drawable.case_panel_blue),
    caseFrameGold = imageResource(Res.drawable.case_frame_gold),
    casePanelGold = imageResource(Res.drawable.case_panel_gold),
    caseFrameGray = imageResource(Res.drawable.case_frame_gray),
    casePanelGray = imageResource(Res.drawable.case_panel_gray),
    boardH610mGray = imageResource(Res.drawable.board_h610m_gray),
    boardB650mTuf = imageResource(Res.drawable.board_b650m_tuf),
    boardB760mMortar = imageResource(Res.drawable.board_b760m_mortar),
    boardB650eIce = imageResource(Res.drawable.board_b650e_ice),
    boardZ790Tomahawk = imageResource(Res.drawable.board_z790_tomahawk),
    rogZ790A = imageResource(Res.drawable.board_rog_z790a),
    boardX870eCarbon = imageResource(Res.drawable.board_x870e_carbon),
    boardZ890Hero = imageResource(Res.drawable.board_z890_hero),
    cpuIntelMid = imageResource(Res.drawable.part_cpu_intel_mid),
    cpuI7 = imageResource(Res.drawable.part_cpu_i7_13700k),
    cpuIntelI9 = imageResource(Res.drawable.part_cpu_intel_i9),
    cpuAmdAm4 = imageResource(Res.drawable.part_cpu_amd_am4),
    cpuAmdAm5 = imageResource(Res.drawable.part_cpu_amd_am5),
    cpuAmdX3d = imageResource(Res.drawable.part_cpu_amd_x3d),
    coolerBoxBlack = imageResource(Res.drawable.part_cooler_box_black),
    coolerAx120Black = imageResource(Res.drawable.part_cooler_ax120_black),
    coolerAk400White = imageResource(Res.drawable.part_cooler_ak400_white),
    coolerWhite = imageResource(Res.drawable.part_cooler_white),
    coolerAio240White = imageResource(Res.drawable.part_cooler_aio240_white),
    coolerD15Black = imageResource(Res.drawable.part_cooler_d15_black),
    coolerAio360Black = imageResource(Res.drawable.part_cooler_aio360_black),
    ramDdr5White = imageResource(Res.drawable.part_ram_ddr5_white),
    ramSamsungDdr4 = imageResource(Res.drawable.part_ram_samsung_ddr4),
    ramSamsungDdr5 = imageResource(Res.drawable.part_ram_samsung_ddr5),
    ramHynixDdr4 = imageResource(Res.drawable.part_ram_hynix_ddr4),
    ramHynixDdr5 = imageResource(Res.drawable.part_ram_hynix_ddr5),
    gpuNvVentus = imageResource(Res.drawable.part_gpu_nv_ventus),
    gpuNvDual = imageResource(Res.drawable.part_gpu_nv_dual),
    gpuRtx4070White = imageResource(Res.drawable.part_gpu_rtx4070_white),
    gpuNvFe5080 = imageResource(Res.drawable.part_gpu_nv_fe5080),
    gpuNvFe5090 = imageResource(Res.drawable.part_gpu_nv_fe5090),
    gpuAmdPulse = imageResource(Res.drawable.part_gpu_amd_pulse),
    gpuAmdPure = imageResource(Res.drawable.part_gpu_amd_pure),
    gpuAmdNitro = imageResource(Res.drawable.part_gpu_amd_nitro),
    gpuAmd9070Xt = imageResource(Res.drawable.part_gpu_amd_9070xt),
    ssd990Evo = imageResource(Res.drawable.part_ssd_990evo),
    ssd990Pro = imageResource(Res.drawable.part_ssd_990pro),
    ssdWdBlue = imageResource(Res.drawable.part_ssd_wd_blue),
    ssdWdBlack = imageResource(Res.drawable.part_ssd_wd_black),
    sataSamsungEvo = imageResource(Res.drawable.part_sata_samsung_evo),
    sataSamsungQvo = imageResource(Res.drawable.part_sata_samsung_qvo),
    sataWdBlue = imageResource(Res.drawable.part_sata_wd_blue),
    hddWdBlue = imageResource(Res.drawable.part_hdd_wd_blue),
    hddWdBlack = imageResource(Res.drawable.part_hdd_wd_black),
    psu500Bronze = imageResource(Res.drawable.part_psu_500_bronze),
    psu650Gold = imageResource(Res.drawable.part_psu_650_gold),
    psu750Gold = imageResource(Res.drawable.part_psu_750_gold),
    psuWhite850 = imageResource(Res.drawable.part_psu_white_850w),
    psu1200Plat = imageResource(Res.drawable.part_psu_1200_plat),
    psu2200Hero = imageResource(Res.drawable.part_psu_2200_hero),
    cableAtxWhite = imageResource(Res.drawable.part_cable_atx_white),
    cableAtxBlack = imageResource(Res.drawable.part_cable_atx_black),
    cableGpuWhite = imageResource(Res.drawable.part_cable_gpu_white),
    cableGpuBlack = imageResource(Res.drawable.part_cable_gpu_black),
    cableSataWhite = imageResource(Res.drawable.part_cable_sata_white),
    cableSataBlack = imageResource(Res.drawable.part_cable_sata_black),
    thermalPaste = imageResource(Res.drawable.part_thermal_paste),
)

private data class PartArtwork(
    val bounds: Rect,
    val outline: Path? = null,
    val hitArea: Rect = bounds,
)

private fun bounds(left: Int, top: Int, right: Int, bottom: Int) =
    Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private fun outline(first: Pair<Int, Int>, vararg remaining: Pair<Int, Int>) = Path().apply {
    moveTo(first.first.toFloat(), first.second.toFloat())
    for ((x, y) in remaining) lineTo(x.toFloat(), y.toFloat())
    close()
}

// Coordinates are measured in the same 1024 by 1536 view for every artwork layer.
private val partArtwork = mapOf(
    ComputerPart.Chassis to PartArtwork(ChassisBounds),
    ComputerPart.Processor to PartArtwork(bounds(315, 492, 435, 621)),
    ComputerPart.PowerSupply to PartArtwork(bounds(154, 1060, 444, 1236)),
    ComputerPart.HardDrive to PartArtwork(bounds(516, 1066, 770, 1230)),
    ComputerPart.SolidStateDrive to PartArtwork(
        bounds(258, 865, 503, 932),
        outline(259 to 865, 492 to 865, 492 to 881, 502 to 885, 502 to 908, 492 to 912,
            492 to 931, 259 to 931, 259 to 904, 269 to 904, 269 to 893, 259 to 893),
        hitArea = bounds(248, 854, 511, 942),
    ),
    ComputerPart.MemoryLeft to PartArtwork(
        bounds(498, 374, 537, 701),
        hitArea = bounds(489, 369, 538, 704),
    ),
    ComputerPart.MemoryRight to PartArtwork(
        bounds(542, 374, 581, 701),
        hitArea = bounds(538, 369, 586, 704),
    ),
    ComputerPart.Cooler to PartArtwork(
        bounds(242, 401, 495, 663),
        outline(244 to 426, 258 to 406, 285 to 401, 307 to 420, 429 to 420, 452 to 401,
            480 to 408, 493 to 433, 478 to 461, 489 to 497, 495 to 549, 480 to 596, 493 to 622,
            480 to 653, 451 to 663, 424 to 648, 307 to 648, 280 to 663, 254 to 653, 242 to 625,
            257 to 594, 244 to 547, 246 to 506, 258 to 463),
    ),
    ComputerPart.GraphicsCard to PartArtwork(
        bounds(130, 716, 695, 851),
        outline(130 to 716, 695 to 716, 695 to 769, 657 to 769, 657 to 836,
            635 to 851, 164 to 851, 164 to 829, 130 to 829),
        hitArea = bounds(131, 721, 659, 850),
    ),
    ComputerPart.MotherboardCable to PartArtwork(
        bounds(191, 304, 705, 722),
        outline(193 to 370, 194 to 348, 204 to 329, 227 to 317, 272 to 310, 283 to 304,
            609 to 304, 647 to 312, 675 to 332, 692 to 363, 700 to 394, 702 to 721,
            656 to 721, 656 to 383, 650 to 360, 636 to 345, 608 to 341, 310 to 341,
            276 to 351, 266 to 342, 226 to 352, 221 to 370, 238 to 370, 238 to 407, 192 to 407),
        hitArea = bounds(196, 299, 695, 361),
    ),
    ComputerPart.GraphicsCable to PartArtwork(
        bounds(444, 735, 705, 1120),
        outline(627 to 735, 691 to 735, 701 to 763, 702 to 914, 693 to 949, 670 to 980,
            640 to 990, 533 to 990, 500 to 1008, 499 to 1060, 482 to 1106, 444 to 1120,
            444 to 1096, 466 to 1084, 468 to 1020, 477 to 996, 510 to 964, 629 to 947,
            650 to 926, 653 to 791, 627 to 777),
        hitArea = bounds(653, 746, 708, 951),
    ),
    ComputerPart.DriveCable to PartArtwork(
        bounds(442, 1110, 524, 1236),
        hitArea = bounds(440, 1108, 526, 1238),
    ),
    ComputerPart.SidePanel to PartArtwork(bounds(153, 294, 822, 1246)),
)

private fun BoardGeometry.art(slot: ComputerPart): PartArtwork {
    if (slot == ComputerPart.Motherboard) return PartArtwork(pcb)
    return sockets[slot]?.let { PartArtwork(it) } ?: partArtwork.getValue(slot)
}

@Composable
internal fun WorkbenchScene(
    artwork: WorkbenchArtwork,
    assembly: ComputerAssembly,
    parts: Map<ComputerPart, HardwarePart>,
    board: BoardGeometry,
    selectedPart: ComputerPart?,
    placementSlots: List<ComputerPart>,
    driverAction: ScrewAction?,
    screwdriverHoldMillis: Int,
    pasteSelected: Boolean,
    cpuHasPaste: Boolean,
    onPaste: () -> Unit,
    hoveredSlot: ComputerPart?,
    onSelect: (ComputerPart) -> Unit,
    onBeginHold: (WorkbenchHold, PointerId) -> WorkbenchPress?,
    onEndHold: (WorkbenchPress, Boolean) -> Unit,
    onAccessibleHold: (WorkbenchHold) -> Boolean,
    modifier: Modifier = Modifier,
    leftInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val chassis = parts[ComputerPart.Chassis]?.product
    val visibleParts = ComputerPart.entries.filter { assembly.isVisible(it) }
    val renderParts = if (chassis?.caseStyle != null && assembly.isInstalled(ComputerPart.SidePanel)) {
        ComputerPart.entries.filter { assembly.isVisible(it, throughPanel = true) }
    } else visibleParts

    BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.TopStart) {
        val aspectRatio = WorkbenchHeight.toFloat() / ArtworkWidth
        val safeInset = leftInset.coerceIn(0.dp, (maxWidth - 1.dp).coerceAtLeast(0.dp))
        val availableWidth = (maxWidth - safeInset).coerceAtLeast(1.dp)
        val sceneWidth = minOf(availableWidth, maxHeight * aspectRatio)
        val sceneHeight = sceneWidth / aspectRatio
        val sceneOffsetX = safeInset + (availableWidth - sceneWidth) / 2
        val sceneOffsetY = (maxHeight - sceneHeight) / 2

        // The mat fills the work area. Hardware and its touch targets keep their original proportions.
        Canvas(Modifier.matchParentSize()) {
            withTransform({
                val horizontalScale = size.width / WorkbenchHeight
                val verticalScale = size.height / ArtworkWidth
                translate((WorkbenchTop + WorkbenchHeight) * horizontalScale, 0f)
                scale(horizontalScale, verticalScale, pivot = Offset.Zero)
                rotate(90f, pivot = Offset.Zero)
            }) { drawSheet(artwork.table) }
        }

        fun Modifier.positionOnScene(area: Rect): Modifier =
            offset(
                x = sceneWidth * ((WorkbenchTop + WorkbenchHeight - area.bottom) / WorkbenchHeight),
                y = sceneHeight * (area.left / ArtworkWidth),
            ).size(
                width = sceneWidth * (area.height / WorkbenchHeight),
                height = sceneHeight * (area.width / ArtworkWidth),
            )

        Box(
            Modifier.offset(x = sceneOffsetX, y = sceneOffsetY).size(sceneWidth, sceneHeight).clipToBounds(),
        ) {
            Canvas(Modifier.matchParentSize()) {
                val scale = size.height / ArtworkWidth
                withTransform({
                    translate((WorkbenchTop + WorkbenchHeight) * scale, 0f)
                    rotate(90f, pivot = Offset.Zero)
                    scale(scale, scale, pivot = Offset.Zero)
                }) {
                    chassis?.caseStyle?.let { drawChassis(it, artwork) }
                    for (part in renderParts) {
                        if (part == ComputerPart.Chassis) continue
                        val product = if (part == ComputerPart.SidePanel) chassis else parts[part]?.product
                        drawInstalledPart(artwork, part, product, board)
                        if (part == ComputerPart.Processor && cpuHasPaste) {
                            drawThermalPaste(artwork, board.art(part).bounds)
                        }
                        board.screws(part).forEachIndexed { index, screw ->
                            if (assembly.hasScrew(part, index)) drawScrewHead(screw)
                            else drawScrewHole(screw)
                            if (driverAction != null) {
                                assembly.screwAction(part, index)?.let { drawScrewHighlight(screw, it) }
                            }
                        }
                    }
                    if (selectedPart != null && assembly.isVisible(selectedPart)) {
                        val allScrewsTight = assembly.screwsRemaining(selectedPart) == selectedPart.screws.size
                        val secured = allScrewsTight && (selectedPart != ComputerPart.Cooler || cpuHasPaste)
                        val selectionColor = if (secured) Color(0xFF5EE0A0) else Color(0xFFFFC064)
                        drawPartHighlight(selectedPart, board, selectionColor)
                        for (blocker in assembly.blockersFor(selectedPart)) {
                            if (assembly.isVisible(blocker)) drawPartHighlight(blocker, board, Color(0xFFFF5A52), fillAlpha = 0.22f)
                        }
                        // Highlight remaining tightened screws in red when in Remove mode (screw blockers).
                        if (driverAction == ScrewAction.Loosen) {
                            board.screws(selectedPart).forEachIndexed { index, screw ->
                                if (assembly.hasScrew(selectedPart, index)) {
                                    drawScrewHighlightColor(screw, Color(0xFFFF5A52))
                                }
                            }
                        }
                    }
                    for (slot in placementSlots) drawPlacementGuide(slot, board, slot == hoveredSlot)
                }
            }
            // Parts use the same stacking order for drawing and hit testing.
            for (part in visibleParts) {
                key(part) {
                    if (pasteSelected && part == ComputerPart.Processor) {
                        Box(Modifier.positionOnScene(board.art(part).hitArea)
                            .semantics { contentDescription = "给处理器涂硅脂" }
                            .clickable(role = Role.Button, onClick = onPaste))
                    } else HoldZone(
                        target = WorkbenchHold(part),
                        modifier = Modifier.positionOnScene(board.art(part).hitArea),
                        onSelect = onSelect,
                        onBeginHold = onBeginHold,
                        onEndHold = onEndHold,
                        onAccessibleHold = onAccessibleHold,
                    )
                }
            }
            if (driverAction != null) {
                for (part in visibleParts) {
                    board.screws(part).forEachIndexed { index, screw ->
                        val action = assembly.screwAction(part, index)
                        if (action == driverAction) {
                            key(part, index, action, screwdriverHoldMillis) {
                                HoldZone(
                                    target = WorkbenchHold(part, WorkbenchHold.Screw(index, action), screwdriverHoldMillis),
                                    modifier = Modifier.positionOnScene(screwArea(screw, 34)),
                                    onSelect = onSelect,
                                    onBeginHold = onBeginHold,
                                    onEndHold = onEndHold,
                                    onAccessibleHold = onAccessibleHold,
                                )
                            }
                        }
                    }
                }
            }

        }
    }
}

@Composable
private fun HoldZone(
    target: WorkbenchHold,
    modifier: Modifier,
    onSelect: (ComputerPart) -> Unit,
    onBeginHold: (WorkbenchHold, PointerId) -> WorkbenchPress?,
    onEndHold: (WorkbenchPress, Boolean) -> Unit,
    onAccessibleHold: (WorkbenchHold) -> Boolean,
) {
    val begin by rememberUpdatedState(onBeginHold)
    val end by rememberUpdatedState(onEndHold)
    Box(
        modifier.semantics {
            contentDescription = target.label
            role = Role.Button
            onClick { onSelect(target.part); true }
            onLongClick { onAccessibleHold(target) }
        }.pointerInput(target) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val press = begin(target, down.id) ?: return@awaitEachGesture
                var finished = false
                try {
                    // Both an early release and a cancelled gesture end this wait before its deadline.
                    finished = withTimeoutOrNull(target.durationMillis.toLong()) {
                        waitForUpOrCancellation()?.consume()
                        true
                    } == null
                } finally {
                    end(press, finished)
                }
            }
        },
    )
}

internal fun placementSlot(
    slots: List<ComputerPart>,
    board: BoardGeometry,
    workbench: LayoutCoordinates?,
    mat: LayoutCoordinates?,
    position: Offset,
    leftInsetPx: Float = 0f,
): ComputerPart? {
    if (workbench == null || !workbench.isAttached || mat == null || !mat.isAttached || slots.isEmpty()) return null
    val point = mat.localPositionOf(workbench, position)
    val width = mat.size.width.toFloat()
    val height = mat.size.height.toFloat()
    if (point.x < 0f || point.x >= width || point.y < 0f || point.y >= height) return null
    if (ComputerPart.Chassis in slots) return ComputerPart.Chassis
    val safeInset = leftInsetPx.coerceIn(0f, (width - 1f).coerceAtLeast(0f))
    val availWidth = (width - safeInset).coerceAtLeast(1f)
    val scale = minOf(availWidth / WorkbenchHeight, height / ArtworkWidth)
    val left = safeInset + (availWidth - WorkbenchHeight * scale) / 2f
    val top = (height - ArtworkWidth * scale) / 2f
    val artPoint = Offset((point.y - top) / scale, WorkbenchTop + WorkbenchHeight - (point.x - left) / scale)
    slots.firstOrNull { placementArea(it, board).contains(artPoint) }?.let { return it }
    // Give narrow sockets a touch margin. Between two RAM slots, snap to the nearer one.
    return slots.filter { placementArea(it, board).inflate(24f).contains(artPoint) }
        .minByOrNull { (placementArea(it, board).center - artPoint).getDistanceSquared() }
}

private fun DrawScope.drawThermalPaste(artwork: WorkbenchArtwork, cpuBounds: Rect) {
    if (artwork.thermalPaste.width > 1 && artwork.thermalPaste.height > 1) {
        drawImage(
            image = artwork.thermalPaste,
            dstOffset = IntOffset(cpuBounds.left.toInt(), cpuBounds.top.toInt()),
            dstSize = IntSize(cpuBounds.width.toInt(), cpuBounds.height.toInt()),
            filterQuality = FilterQuality.None,
        )
    }
}

@Composable
internal fun PartThumbnail(artwork: WorkbenchArtwork, part: ComputerPart, product: Product?, modifier: Modifier) {
    Canvas(modifier) {
        drawPartPreview(artwork, part, product, center, size)
    }
}

internal fun DrawScope.drawPartPreview(artwork: WorkbenchArtwork, part: ComputerPart, product: Product?, position: Offset, available: Size) {
    if (part == ComputerPart.Motherboard) {
        val board = BoardGeometry[product?.board ?: BoardLayout.RogZ790A]
        fitArtwork(board.pcb, position, available) { drawBoard(board, artwork) }
        return
    }
    val base = part.compatibleSlots.first()
    val bounds = partArtwork.getValue(base).bounds
    if (base == ComputerPart.MemoryLeft) {
        rotate(90f, position) {
            fitArtwork(bounds, position, Size(available.height, available.width)) {
                drawPart(artwork, base, product)
            }
        }
    } else {
        fitArtwork(bounds, position, available) { drawPart(artwork, base, product) }
    }
}

private val ScrewdriverBounds = bounds(933, 190, 1007, 626)
private val ScrewdriverOutline = outline(
    963 to 190, 976 to 200, 976 to 403, 988 to 412, 996 to 438, 1006 to 450,
    1006 to 578, 994 to 611, 981 to 624, 955 to 624, 936 to 605, 933 to 581,
    935 to 450, 944 to 427, 956 to 410, 956 to 219,
)

@Composable
internal fun ScrewdriverThumbnail(artwork: WorkbenchArtwork, modifier: Modifier) {
    Canvas(modifier) {
        rotate(-55f) {
            fitArtwork(ScrewdriverBounds, center, size) {
                clipPath(ScrewdriverOutline) { drawSheet(artwork.emptyCase) }
            }
        }
    }
}

@Composable
internal fun ScrewdriverTierThumbnail(tier: ScrewdriverTier, artwork: WorkbenchArtwork, modifier: Modifier) {
    if (tier == ScrewdriverTier.Starter) {
        ScrewdriverThumbnail(artwork, modifier)
        return
    }
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        rotate(-42f) {
            val metal = Color(0xFFD5E0E8)
            val dark = Color(0xFF1A222B)
            when (tier) {
                ScrewdriverTier.Advanced -> {
                    bar(1, 11, 9, 2, metal)
                    bar(10, 9, 3, 6, Color(0xFF8AA2B4))
                    bar(13, 8, 9, 8, AccentCyan)
                    bar(15, 9, 5, 6, Color(0xFF1F4D5E))
                    bar(21, 9, 2, 6, Amber)
                }
                ScrewdriverTier.Electric -> {
                    bar(1, 11, 7, 2, metal)
                    bar(8, 9, 3, 6, Color(0xFF56687A))
                    bar(11, 7, 11, 10, Amber)
                    bar(13, 9, 6, 6, dark)
                    bar(14, 10, 4, 2, AccentCyan)
                    bar(16, 17, 5, 4, dark)
                }
                ScrewdriverTier.ProElectric -> {
                    bar(1, 11, 7, 2, Color(0xFFFFE59A))
                    bar(8, 9, 3, 6, Amber)
                    bar(11, 7, 11, 10, Color(0xFF283442))
                    bar(12, 8, 9, 8, AccentCyan)
                    bar(14, 10, 5, 4, dark)
                    bar(15, 11, 3, 2, Amber)
                    bar(16, 17, 5, 5, Amber)
                }
                ScrewdriverTier.FlagshipElectric -> {
                    bar(1, 11, 7, 2, Color(0xFFFFFFFF))
                    bar(8, 9, 3, 6, Color(0xFFFFD875))
                    bar(11, 7, 11, 10, Color(0xFF1F2B3A))
                    bar(12, 8, 9, 8, Color(0xFFFFC95C))
                    bar(14, 10, 5, 4, Color(0xFF0E1B24))
                    bar(15, 11, 3, 2, AccentCyan)
                    bar(16, 17, 5, 5, AccentCyan)
                }
                ScrewdriverTier.Starter -> Unit
            }
        }
    }
}

@Composable
internal fun PowerMeterThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        bar(4, 2, 16, 20, Color(0xFF141C24))
        bar(5, 3, 14, 18, Color(0xFF293848))
        bar(6, 4, 12, 7, Color(0xFF0E1B24))
        bar(7, 5, 10, 5, AccentGreen)
        bar(8, 6, 6, 2, Color(0xFF0E1B24))
        bar(7, 13, 4, 4, Amber)
        bar(13, 13, 4, 4, AccentCyan)
        bar(7, 19, 3, 2, DangerRed)
        bar(14, 19, 3, 2, Color(0xFF10161D))
    }
}

@Composable
internal fun ThermalMeterThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        bar(5, 2, 14, 20, Color(0xFF141C24))
        bar(6, 3, 12, 18, Color(0xFF283444))
        bar(8, 5, 8, 10, Color(0xFF0D1620))
        // Thermal gradient bars (blue -> amber -> red)
        bar(9, 12, 6, 2, AccentCyan)
        bar(9, 9, 6, 2, Amber)
        bar(9, 6, 6, 2, DangerRed)
        // Thermometer bulb at bottom
        bar(10, 16, 4, 4, DangerRed)
        bar(11, 17, 2, 2, Amber)
    }
}

@Composable
internal fun SystemUsbThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        // Metal USB connector
        bar(8, 2, 8, 6, Color(0xFFC8D4E0))
        bar(10, 4, 1, 2, Color(0xFF1C2632))
        bar(13, 4, 1, 2, Color(0xFF1C2632))
        // Body
        bar(6, 8, 12, 13, Color(0xFF1E3244))
        bar(7, 9, 10, 11, AccentCyan)
        bar(9, 11, 6, 7, Color(0xFF132230))
        bar(11, 13, 2, 3, Amber)
    }
}

@Composable
internal fun ReputationStarThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        // Pixel star
        bar(11, 3, 2, 18, Amber)
        bar(9, 7, 6, 10, Amber)
        bar(4, 9, 16, 4, Amber)
        bar(6, 13, 12, 3, Amber)
        bar(7, 16, 4, 4, Amber)
        bar(13, 16, 4, 4, Amber)
        bar(10, 9, 4, 4, Color(0xFFFFF0C2))
    }
}

@Composable
internal fun StudioUpgradeThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        // Roof & studio building silhouette
        bar(4, 6, 16, 2, Amber)
        bar(6, 4, 12, 2, Color(0xFFFFD89A))
        bar(5, 8, 14, 12, Color(0xFF243547))
        bar(6, 9, 12, 10, Color(0xFF1A2735))
        // Lit workshop windows + door
        bar(8, 11, 3, 3, AccentCyan)
        bar(13, 11, 3, 3, AccentCyan)
        bar(10, 15, 4, 5, Amber)
    }
}

@Composable
internal fun WorkbenchUpgradeThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        // Two side-by-side workbench mats representing multi-bench expansion
        bar(2, 5, 9, 14, Color(0xFF1A3142))
        bar(3, 6, 7, 12, Color(0xFF102230))
        bar(4, 8, 5, 8, AccentCyan)
        bar(13, 5, 9, 14, Color(0xFF1A3142))
        bar(14, 6, 7, 12, Color(0xFF102230))
        bar(15, 8, 5, 8, Amber)
        bar(10, 11, 4, 2, AccentGreen)
        bar(11, 10, 2, 4, AccentGreen)
    }
}

@Composable
internal fun RepairBenchThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        // Workbench top & ESD mat
        bar(2, 12, 20, 3, Color(0xFF425466))
        bar(3, 10, 18, 2, AccentCyan)
        // Legs
        bar(4, 15, 2, 7, Color(0xFF2A3644))
        bar(18, 15, 2, 7, Color(0xFF2A3644))
        bar(6, 18, 12, 2, Color(0xFF1E2934))
        // Soldering station + wrench silhouette on top
        bar(5, 5, 6, 5, Color(0xFF283645))
        bar(6, 6, 4, 2, AccentGreen)
        bar(13, 6, 6, 2, Amber)
        bar(15, 4, 2, 6, Amber)
    }
}

@Composable
internal fun RepairUpgradeThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        bar(4, 4, 16, 16, Color(0xFF16242E))
        bar(5, 5, 14, 14, Color(0xFF1E3240))
        // Plus / repair cross
        bar(10, 7, 4, 10, AccentGreen)
        bar(7, 10, 10, 4, AccentGreen)
        bar(11, 8, 2, 8, Color(0xFFD8FFE9))
    }
}

@Composable
internal fun MergeUpgradeThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x * u, y * u), Size(w * u, h * u))
        // Two interlocking blocks merging into gold center
        bar(3, 7, 8, 10, AccentCyan)
        bar(4, 8, 6, 8, Color(0xFF1A4352))
        bar(13, 7, 8, 10, Amber)
        bar(14, 8, 6, 8, Color(0xFF523A1A))
        bar(9, 9, 6, 6, AccentGreen)
        bar(11, 11, 2, 2, Color(0xFFF3F6FA))
    }
}

@Composable
internal fun PasteThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24
        fun bar(x: Int, y: Int, w: Int, h: Int, color: Color) =
            drawRect(color, Offset(x*u, y*u), Size(w*u, h*u))
        rotate(-40f) {
            val metal = Color(0xFFCDD7DB)
            bar(1, 11, 6, 2, metal)
            bar(6, 9, 3, 6, Color(0xFF93A7AD))
            bar(9, 8, 10, 8, metal)
            bar(11, 8, 5, 8, Color(0xFF498E9C))
            bar(19, 11, 3, 2, metal)
            bar(22, 8, 2, 8, Amber)
        }
    }
}

@Composable
internal fun TabletThumbnail(modifier: Modifier) {
    Canvas(modifier) {
        val pixel = minOf(size.width / 24f, size.height / 24f)
        val origin = Offset((size.width - 24f * pixel) / 2, (size.height - 24f * pixel) / 2)

        fun drawPixels(color: Color, x: Int, y: Int, width: Int, height: Int) {
            drawRect(color, origin + Offset(x * pixel, y * pixel), Size(width * pixel, height * pixel))
        }

        drawPixels(Color(0xFF0A1018), 1, 4, 22, 17)
        drawPixels(Color(0xFF677986), 2, 3, 20, 17)
        drawPixels(Color(0xFF222D38), 3, 4, 18, 15)
        drawPixels(Color(0xFF25465B), 5, 6, 14, 10)
        drawPixels(Color(0xFF416F78), 5, 6, 14, 2)
        drawPixels(Color(0xFF8CD9CF), 7, 10, 7, 1)
        drawPixels(Color(0xFF6C9FAC), 7, 13, 9, 1)
        drawPixels(Color(0xFFFFBC70), 11, 17, 2, 1)
    }
}

private fun DrawScope.fitArtwork(bounds: Rect, position: Offset, available: Size, draw: DrawScope.() -> Unit) {
    val scale = minOf(available.width / bounds.width, available.height / bounds.height)
    withTransform({
        translate(position.x - bounds.center.x * scale, position.y - bounds.center.y * scale)
        scale(scale, scale, pivot = Offset.Zero)
    }, draw)
}

private fun DrawScope.drawSheet(image: ImageBitmap) {
    drawImage(image = image, dstSize = IntSize(ArtworkWidth, ArtworkHeight), filterQuality = FilterQuality.None)
}

private fun DrawScope.drawInstalledPart(artwork: WorkbenchArtwork, slot: ComputerPart, product: Product?, board: BoardGeometry) {
    if (slot == ComputerPart.Motherboard) {
        drawBoard(board, artwork)
        return
    }
    if (slot == ComputerPart.MotherboardCable) {
        drawMotherboardLead(board, isBlack = product?.isBlackCable == true)
        return
    }
    if (slot in ComputerPart.graphicsLeads) {
        drawGraphicsLead(slot, board, isBlack = product?.isBlackCable == true)
        return
    }
    if (slot == ComputerPart.DriveCable) {
        drawDriveLead(isBlack = product?.isBlackCable == true)
        return
    }
    if (slot == ComputerPart.SidePanel) {
        product?.caseStyle?.let { drawCasePanel(it, artwork) }
        return
    }
    val destination = board.sockets[slot]
    val base = slot.compatibleSlots.first()
    val sprite = artwork.spriteFor(product)
    if (sprite != null) {
        val target = destination ?: partArtwork.getValue(base).bounds
        drawImage(
            image = sprite,
            dstOffset = IntOffset(target.left.toInt(), target.top.toInt()),
            dstSize = IntSize(target.width.toInt(), target.height.toInt()),
            filterQuality = FilterQuality.None,
        )
        return
    }
    if (destination == null) {
        drawPart(artwork, slot, product)
    } else {
        val source = partArtwork.getValue(base).bounds
        withTransform({
            translate(destination.left, destination.top)
            scale(destination.width/source.width, destination.height/source.height, pivot = Offset.Zero)
            translate(-source.left, -source.top)
        }) { drawPart(artwork, base, product) }
    }
}

private fun DrawScope.drawPart(artwork: WorkbenchArtwork, part: ComputerPart, product: Product? = null) {
    if (part == ComputerPart.Chassis || part == ComputerPart.SidePanel) {
        val style = product?.caseStyle ?: return
        if (part == ComputerPart.Chassis) drawChassis(style, artwork) else drawCasePanel(style, artwork)
        return
    }
    val art = partArtwork.getValue(part)
    artwork.spriteFor(product)?.let { sprite ->
        drawImage(
            image = sprite,
            dstOffset = IntOffset(art.bounds.left.toInt(), art.bounds.top.toInt()),
            dstSize = IntSize(art.bounds.width.toInt(), art.bounds.height.toInt()),
            filterQuality = FilterQuality.None,
        )
        return
    }
    if (product?.hasComponentArtwork == true) {
        drawComponent(product, art.bounds)
        return
    }
    if (part == ComputerPart.Processor) {
        drawProcessor(art.bounds)
        return
    }
    val image = artwork.assembled
    clipRect(art.bounds.left, art.bounds.top, art.bounds.right, art.bounds.bottom) {
        if (art.outline == null) {
            drawSheet(image)
        } else {
            clipPath(art.outline) { drawSheet(image) }
        }
    }
}

private fun DrawScope.drawProcessor(bounds: Rect) {
    drawRect(Color(0xFF07352F), bounds.topLeft, bounds.size)
    drawRect(
        Color(0xFFABA6A0),
        topLeft = bounds.topLeft + Offset(8f, 8f),
        size = Size(bounds.width - 16, bounds.height - 16),
    )
    drawRect(
        Color(0xFFD2CDC0),
        topLeft = bounds.topLeft + Offset(13f, 13f),
        size = Size(bounds.width - 30, bounds.height - 36),
    )
    drawRect(
        Color(0xFFE4C974),
        topLeft = bounds.topLeft + Offset(9f, bounds.height - 20),
        size = Size(13f, 12f),
    )
}

private fun DrawScope.drawPartHighlight(
    part: ComputerPart,
    board: BoardGeometry,
    color: Color = Color(0xFFFFC064),
    fillAlpha: Float = 0.10f,
) {
    val art = board.art(part)
    val stroke = Stroke(width = 6f)
    val shape = art.outline
    if (shape == null) {
        if (fillAlpha > 0f) drawRect(color.copy(alpha = fillAlpha), art.bounds.topLeft, art.bounds.size)
        drawRect(color, art.bounds.topLeft, art.bounds.size, style = stroke)
    } else {
        if (fillAlpha > 0f) drawPath(shape, color.copy(alpha = fillAlpha))
        drawPath(shape, color, style = stroke)
    }
}

private fun placementArea(part: ComputerPart, board: BoardGeometry): Rect {
    val area = board.art(part).hitArea
    return if (part in ComputerPart.memorySlots || part in ComputerPart.diskSlots || part in ComputerPart.graphicsSlots) area else area.inflate(18f)
}

private fun DrawScope.drawPlacementGuide(part: ComputerPart, board: BoardGeometry, overGuide: Boolean) {
    val frame = placementArea(part, board)
    val color = if (overGuide) Color(0xFF5EE0A0) else Color(0xFFFFC064)
    drawRect(color.copy(alpha = if (overGuide) 0.24f else 0.13f), frame.topLeft, frame.size)
    val dash = if (overGuide) null else PathEffect.dashPathEffect(floatArrayOf(16f, 10f))
    drawRect(color, frame.topLeft, frame.size, style = Stroke(6f, pathEffect = dash))
}

private fun screwArea(screw: MountingScrew, radius: Int) =
    bounds(screw.x - radius, screw.y - radius, screw.x + radius, screw.y + radius)

private fun DrawScope.drawScrewHead(screw: MountingScrew) {
    val rim = screwArea(screw, screw.radius)
    val head = screwArea(screw, screw.radius - 3)
    val center = head.center
    drawRect(Color(0xFF20232A), rim.topLeft, rim.size)
    drawRect(Color(0xFF90959B), head.topLeft, head.size)
    drawLine(Color(0xFF42474F), Offset(head.left + 2, center.y), Offset(head.right - 2, center.y), 3f)
    drawLine(Color(0xFF42474F), Offset(center.x, head.top + 2), Offset(center.x, head.bottom - 2), 3f)
}

private fun DrawScope.drawScrewHole(screw: MountingScrew) {
    val rim = screwArea(screw, screw.radius)
    val hole = screwArea(screw, screw.radius - 4)
    drawRect(Color(0xFF34313A), rim.topLeft, rim.size)
    drawRect(Color(0xFF100F13), hole.topLeft, hole.size)
}

private fun DrawScope.drawScrewHighlight(screw: MountingScrew, action: ScrewAction) {
    // Installed (tightened) screws glow green; empty screw holes awaiting installation glow yellow.
    val color = if (action == ScrewAction.Loosen) Color(0xFF5EE0A0) else Color(0xFFFFC064)
    drawScrewHighlightColor(screw, color)
}

private fun DrawScope.drawScrewHighlightColor(screw: MountingScrew, color: Color) {
    val ring = screwArea(screw, screw.radius + 8)
    drawRect(color.copy(alpha = 0.25f), ring.topLeft, ring.size)
    drawRect(color, ring.topLeft, ring.size, style = Stroke(width = 5f))
}
