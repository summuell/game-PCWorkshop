package com.gamedraft.preview

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

internal val ChassisBounds = Rect(96f, 227f, 916f, 1312f)
internal val SidePanelBounds = Rect(153f, 294f, 822f, 1246f)

internal fun DrawScope.drawChassis(style: CaseStyle, artwork: WorkbenchArtwork?) {
    val image = artwork?.caseFrameFor(style)
    if (image != null && image.width > 1 && image.height > 1) {
        drawImage(
            image = image,
            dstOffset = IntOffset(ChassisBounds.left.toInt(), ChassisBounds.top.toInt()),
            dstSize = IntSize(ChassisBounds.width.toInt(), ChassisBounds.height.toInt()),
            filterQuality = FilterQuality.None,
        )
        return
    }
    drawRect(Color(0xFF292F38), ChassisBounds.topLeft, ChassisBounds.size)
}

internal fun DrawScope.drawCasePanel(style: CaseStyle, artwork: WorkbenchArtwork?) {
    val image = artwork?.casePanelFor(style)
    if (image != null && image.width > 1 && image.height > 1) {
        drawImage(
            image = image,
            dstOffset = IntOffset(SidePanelBounds.left.toInt(), SidePanelBounds.top.toInt()),
            dstSize = IntSize(SidePanelBounds.width.toInt(), SidePanelBounds.height.toInt()),
            filterQuality = FilterQuality.None,
        )
        return
    }
    drawRect(Color(0x70182630), SidePanelBounds.topLeft, SidePanelBounds.size)
}

@Composable
internal fun CaseShopThumbnail(product: Product, modifier: Modifier, artwork: WorkbenchArtwork? = null) {
    val style = product.caseStyle ?: return
    Canvas(modifier) {
        val scale = minOf(size.height / ChassisBounds.height, size.width / ChassisBounds.width)
        withTransform({
            translate(center.x - ChassisBounds.center.x * scale, center.y - ChassisBounds.center.y * scale)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            drawChassis(style, artwork)
            drawCasePanel(style, artwork)
        }
    }
}
