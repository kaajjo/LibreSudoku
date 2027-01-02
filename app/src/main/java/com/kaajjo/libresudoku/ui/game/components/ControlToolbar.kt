package com.kaajjo.libresudoku.ui.game.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

// Wraps to a second row when there is only a narrow strip beside the board
@Composable
internal fun ControlToolbar(beside: Boolean, content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints {
        FlowRow(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = if (beside && maxWidth < 220.dp) 3 else Int.MAX_VALUE
        ) {
            content()
        }
    }
}
