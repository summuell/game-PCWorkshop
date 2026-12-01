package com.gamedraft.preview

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope

internal val Product.hasComponentArtwork: Boolean
    get() = false

internal fun DrawScope.drawComponent(product: Product, bounds: Rect) = Unit
