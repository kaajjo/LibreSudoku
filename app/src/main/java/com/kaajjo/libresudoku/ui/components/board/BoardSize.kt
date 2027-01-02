package com.kaajjo.libresudoku.ui.components.board

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo

// Keeps a board from filling the whole window when it is wider than tall
@Composable
internal fun Modifier.limitBoardHeight(): Modifier {
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    return fillMaxWidth()
        .wrapContentWidth()
        .widthIn(max = windowHeight * .6f)
}
