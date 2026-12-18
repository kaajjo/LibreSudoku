package com.kaajjo.libresudoku.ui.components.board

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.kaajjo.libresudoku.core.PreferencesConstants

val LocalBoardSettings = compositionLocalOf { BoardSettings() }

@Immutable
data class BoardSettings(
    val fontSizeFactor: Int = PreferencesConstants.DEFAULT_FONT_SIZE_FACTOR,
    val crossHighlight: Boolean = PreferencesConstants.DEFAULT_BOARD_CROSS_HIGHLIGHT,
    val positionLines: Boolean = PreferencesConstants.DEFAULT_POSITION_LINES
)

internal fun Density.boardFontSizePx(size: Int, cellSize: Float, factor: Int): Float {
    if (factor == 0) return cellSize * 0.9f

    fun preset(small: Int, medium: Int, large: Int) = when (factor) {
        2 -> medium
        3 -> large
        else -> small
    }

    return when (size) {
        6 -> preset(24, 34, 40)
        9 -> preset(22, 28, 36)
        12 -> preset(18, 24, 32)
        else -> preset(22, 26, 34)
    }.sp.toPx()
}
