package com.gamedraft.preview

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

// All four consumers (PCB artwork, component sprites, drop guides and fasteners)
// use these same physical socket positions.
internal class BoardGeometry(val layout: BoardLayout) {
    // Enlarged proportional ATX PCB (572x722, exact 807:1019 aspect ratio) filling the spacious main bay.
    val pcb = Rect(156f, 304f, 728f, 1026f)

    val sockets: Map<ComputerPart, Rect> = buildMap {
        put(ComputerPart.Processor, Rect(428f, 474f, 508f, 578f))
        put(ComputerPart.Cooler, Rect(368f, 420f, 572f, 630f))
        val ramXs = listOf(585f, 606f, 628f, 650f)
        for ((i, slot) in ComputerPart.memorySlots.withIndex()) {
            put(slot, Rect(ramXs[i], 362f, ramXs[i] + 19f, 701f))
        }
        put(ComputerPart.SolidStateDrive, Rect(259f, 672f, 531f, 719f))
        put(ComputerPart.SolidStateDrive2, Rect(259f, 813f, 531f, 863f))
        put(ComputerPart.SolidStateDrive3, Rect(379f, 910f, 685f, 957f))
        put(ComputerPart.MotherboardCable, Rect(692f, 470f, 778f, 612f))
        val gpuTops = listOf(712f, 854f, 948f)
        gpuTops.forEachIndexed { i, top ->
            put(ComputerPart.graphicsSlots[i], Rect(142f, top, 720f, top + 62f))
            // Generous hit area covering both the GPU power plug and the entire white sleeved cable to the grommet.
            put(ComputerPart.graphicsLeads[i], Rect(584f, top - 16f, 778f, top + 48f))
        }
    }

    fun screws(slot: ComputerPart): List<MountingScrew> {
        when (slot) {
            ComputerPart.Motherboard -> return listOf(
                MountingScrew(708, 333), MountingScrew(205, 703),
                MountingScrew(205, 986), MountingScrew(548, 986),
            )
            ComputerPart.Cooler -> return listOf(
                MountingScrew(387, 439, 11), MountingScrew(553, 439, 11),
                MountingScrew(387, 611, 11), MountingScrew(553, 611, 11),
            )
            else -> Unit
        }
        val area = sockets[slot] ?: return slot.screws
        return when (slot) {
            in ComputerPart.diskSlots -> listOf(MountingScrew(area.right.toInt() - 8, area.center.y.toInt(), 9))
            in ComputerPart.graphicsSlots -> listOf(MountingScrew(area.left.toInt() + 10, area.center.y.toInt(), 9))
            else -> slot.screws
        }
    }

    companion object {
        private val layouts = BoardLayout.entries.associateWith(::BoardGeometry)
        operator fun get(layout: BoardLayout) = layouts.getValue(layout)
    }
}

private val CableInk = Color(0xFF12171D)
private val CablePlug = Color(0xFF232A33)
private val CableComb = Color(0xFF1D232B)
private val CableWhiteHi = Color(0xFFF5F8FB)
private val CableWhiteMid = Color(0xFFDCE3EA)
private val CableWhiteShd = Color(0xFFB3BEC9)
private val CableBlackHi = Color(0xFF56606E)
private val CableBlackMid = Color(0xFF343B45)
private val CableBlackShd = Color(0xFF1F242B)
private val CableAccent = Color(0xFF82E4FC)

private fun cableTones(isBlack: Boolean): Triple<Color, Color, Color> =
    if (isBlack) Triple(CableBlackShd, CableBlackMid, CableBlackHi)
    else Triple(CableWhiteShd, CableWhiteMid, CableWhiteHi)

internal fun DrawScope.drawBoard(board: BoardGeometry, artwork: WorkbenchArtwork? = null) {
    val pcb = board.pcb
    val image = artwork?.boardFor(board.layout)
    if (image != null && image.width > 1 && image.height > 1) {
        drawImage(
            image = image,
            dstOffset = IntOffset(pcb.left.toInt(), pcb.top.toInt()),
            dstSize = IntSize(pcb.width.toInt(), pcb.height.toInt()),
            filterQuality = FilterQuality.None,
        )
        return
    }
    drawRect(CableInk, pcb.topLeft, pcb.size)
    drawRect(Color(0xFF292C33), pcb.deflate(5f).topLeft, pcb.deflate(5f).size)
}

internal fun DrawScope.drawMotherboardLead(board: BoardGeometry, isBlack: Boolean = false) {
    val (shd, mid, hi) = cableTones(isBlack)
    // 1. 24-pin ATX braided modular cable: board right edge (702..726, 480..600) -> right rubber grommet (740..770)
    drawRect(CableInk, Offset(700f, 478f), Size(26f, 124f))
    drawRect(CablePlug, Offset(703f, 481f), Size(20f, 118f))
    for (i in 0 until 6) {
        val y = 488f + i * 19f
        drawRect(CableInk, Offset(722f, y - 2f), Size(50f, 14f))
        drawRect(shd, Offset(724f, y), Size(46f, 10f))
        drawRect(mid, Offset(724f, y), Size(46f, 7f))
        drawRect(hi, Offset(724f, y), Size(46f, 3f))
    }
    // Sleek dark cable comb holding the 24-pin strands neatly aligned
    drawRect(CableInk, Offset(740f, 480f), Size(10f, 120f))
    drawRect(CableComb, Offset(742f, 482f), Size(6f, 116f))
    drawRect(CableInk.copy(alpha = 0.7f), Offset(762f, 480f), Size(10f, 120f))

    // 2. 8-pin EPS braided cable: top-left EPS header (276..356, 304..322) -> top rubber grommet (288..304)
    drawRect(CableInk, Offset(276f, 304f), Size(80f, 18f))
    drawRect(CablePlug, Offset(279f, 307f), Size(74f, 12f))
    for (i in 0 until 4) {
        val x = 283f + i * 18f
        drawRect(CableInk, Offset(x - 2f, 286f), Size(13f, 20f))
        drawRect(shd, Offset(x, 288f), Size(9f, 16f))
        drawRect(mid, Offset(x, 288f), Size(6f, 16f))
        drawRect(hi, Offset(x, 288f), Size(3f, 16f))
    }
    drawRect(CableInk, Offset(278f, 294f), Size(76f, 6f))
    drawRect(CableComb, Offset(280f, 295f), Size(72f, 4f))
}

internal fun DrawScope.drawGraphicsLead(slot: ComputerPart, board: BoardGeometry, isBlack: Boolean = false) {
    val (shd, mid, hi) = cableTones(isBlack)
    val gpu = board.sockets[ComputerPart.graphicsSlots[ComputerPart.graphicsLeads.indexOf(slot)]] ?: return
    val plugX = 594f
    val plugY = gpu.top - 5f
    // Sleek 12VHPWR / 8-pin connector plugged into GPU upper-right socket
    drawRect(CableInk, Offset(plugX, plugY), Size(46f, 24f))
    drawRect(CablePlug, Offset(plugX + 3f, plugY + 3f), Size(40f, 18f))
    drawRect(CableAccent, Offset(plugX + 8f, plugY + 7f), Size(30f, 3f))

    // 4 parallel braided strands sweeping right into the case rubber cable grommet (x = 768)
    val startX = plugX + 42f
    val endX = 768f
    val span = endX - startX
    for (i in 0 until 4) {
        val y = gpu.top - 2f + i * 10f
        drawRect(CableInk, Offset(startX, y - 1f), Size(span, 9f))
        drawRect(shd, Offset(startX, y), Size(span - 2f, 7f))
        drawRect(mid, Offset(startX, y), Size(span - 2f, 5f))
        drawRect(hi, Offset(startX, y), Size(span - 2f, 2f))
    }
    // Two dark cable combs for clean custom sleeved look
    for (combX in listOf(674f, 722f)) {
        drawRect(CableInk, Offset(combX, gpu.top - 5f), Size(10f, 44f))
        drawRect(CableComb, Offset(combX + 2f, gpu.top - 3f), Size(6f, 40f))
    }
    drawRect(CableInk.copy(alpha = 0.7f), Offset(endX - 8f, gpu.top - 4f), Size(10f, 42f))
}

internal fun DrawScope.drawDriveLead(isBlack: Boolean = false) {
    val (shd, mid, hi) = cableTones(isBlack)
    // Clean non-occluding SATA cable seated strictly in the 72px channel (x=444..518) between PSU & Drive bay
    drawRect(CableInk, Offset(496f, 1122f), Size(22f, 54f))
    drawRect(CablePlug, Offset(499f, 1125f), Size(16f, 48f))
    drawRect(CableAccent, Offset(502f, 1131f), Size(3f, 36f))
    // 3 crisp braided strands from PSU modular port (x=444) into the SATA connector (x=496)
    for (i in 0 until 3) {
        val y = 1129f + i * 15f
        drawRect(CableInk, Offset(444f, y - 1f), Size(54f, 10f))
        drawRect(shd, Offset(446f, y), Size(50f, 8f))
        drawRect(mid, Offset(446f, y), Size(50f, 5f))
        drawRect(hi, Offset(446f, y), Size(50f, 2f))
    }
    // Neat vertical cable comb centered in the gap
    drawRect(CableInk, Offset(466f, 1124f), Size(9f, 48f))
    drawRect(CableComb, Offset(468f, 1126f), Size(5f, 44f))
    // Slim SATA data ribbon dropping cleanly into the bottom pass-through grommet (no overlap with PSU or drive)
    drawRect(CableInk, Offset(480f, 1172f), Size(14f, 62f))
    drawRect(shd, Offset(482f, 1172f), Size(10f, 60f))
    drawRect(mid, Offset(483f, 1172f), Size(7f, 60f))
    drawRect(hi, Offset(484f, 1172f), Size(3f, 60f))
    drawRect(CableInk.copy(alpha = 0.7f), Offset(478f, 1226f), Size(18f, 8f))
}

@Composable
internal fun BoardThumbnail(layout: BoardLayout, modifier: Modifier, artwork: WorkbenchArtwork? = null) {
    Canvas(modifier) {
        val board = BoardGeometry[layout]
        val scale = minOf(size.width / board.pcb.width, size.height / board.pcb.height)
        withTransform({
            translate(center.x - board.pcb.center.x * scale, center.y - board.pcb.center.y * scale)
            scale(scale, scale, pivot = Offset.Zero)
        }) { drawBoard(board, artwork) }
    }
}
