package com.kaajjo.libresudoku.ui.game.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.kaajjo.libresudoku.core.PreferencesConstants

/**
 * Gives the board the space left over by the control panel
 *
 * The grid keeps its position when the walkthrough replaces the keyboard
 *
 * @param panelPosition one of the control panel positions in [PreferencesConstants]
 * @param panelScale size of the control panel relative to its default size
 * @param showHeader whether to reserve space for [header] and show it
 * @param panel controls, receiving true when they are placed beside the board
 */
@Composable
internal fun GameBoardLayout(
    boardSize: Int,
    modifier: Modifier = Modifier,
    panelPosition: Int = PreferencesConstants.DEFAULT_CONTROL_PANEL_POSITION,
    panelScale: Float = 1f,
    showHeader: Boolean = true,
    header: @Composable () -> Unit,
    board: @Composable BoxScope.() -> Unit,
    panel: @Composable (beside: Boolean) -> Unit
) {
    BoxWithConstraints(
        modifier.fillMaxSize().padding(horizontal = 12.dp).padding(bottom = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val beside = when (panelPosition) {
            PreferencesConstants.CONTROL_PANEL_POSITION_BELOW -> false
            PreferencesConstants.CONTROL_PANEL_POSITION_BESIDE -> true
            else -> maxWidth >= 560.dp && maxWidth >= maxHeight * .85f
        }
        if (beside) {
            // On narrow screens the panel can only be placed here on request
            val minPanelWidth = if (maxWidth >= 560.dp) 288.dp else 0.dp
            val panelWidth = maxOf(maxWidth * .46f, minPanelWidth) * panelScale
            val side = minOf(maxWidth - panelWidth, maxHeight, 620.dp)
            Row(
                Modifier.widthIn(max = side + 456.dp * panelScale).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(Modifier.size(side).clipToBounds(), content = board)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (showHeader) header()
                    Box(Modifier.weight(1f, fill = false)) { panel(true) }
                }
            }
        } else {
            val width = minOf(maxWidth, 580.dp)
            val compact = maxHeight < width + 288.dp * panelScale
            // With nonlinear font scaling, converting the line height from sp can underestimate the timer
            val timer = rememberTextMeasurer().measure("00:00", style = LocalTextStyle.current)
            val headerHeight = with(LocalDensity.current) { timer.size.height.toDp() }
            val defaultPanelSpace = when {
                boardSize == 12 -> 216.dp
                LocalDensity.current.fontScale > 1.15f -> 196.dp
                else -> 184.dp
            }
            val panelSpace = PanelSpacing + (defaultPanelSpace - PanelSpacing) * panelScale
            Column(
                Modifier.widthIn(max = width).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.fillMaxWidth()
                        .padding(top = if (compact) 2.dp else 24.dp, bottom = if (compact) 6.dp else 12.dp)
                        .heightIn(min = if (showHeader) headerHeight else 0.dp),
                    contentAlignment = Alignment.Center
                ) { if (showHeader) header() }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val side = minOf(width, maxOf(maxHeight * .46f, maxHeight - panelSpace))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(side).clipToBounds(), content = board)
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) { panel(false) }
                    }
                }
            }
        }
    }
}

// Gaps around and between the controls, which do not change with the panel scale
private val PanelSpacing = 30.dp
