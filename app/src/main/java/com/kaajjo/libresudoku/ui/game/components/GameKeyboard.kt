package com.kaajjo.libresudoku.ui.game.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.ui.theme.LibreSudokuTheme
import com.kaajjo.libresudoku.ui.util.LightDarkPreview

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KeyboardItem(
    modifier: Modifier = Modifier,
    number: Int,
    remainingUses: Int? = null,
    onClick: (Int) -> Unit,
    onLongClick: (Int) -> Unit = { },
    selected: Boolean = false,
    fontSize: TextUnit = if (remainingUses != null) 25.sp else 36.sp,
    scale: Float = 1f
) {
    val mutableInteractionSource by remember { mutableStateOf(MutableInteractionSource()) }
    val color by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else Color.Transparent
    )
    val localView = LocalView.current
    val lineHeight = LocalTextStyle.current.lineHeight.let { if (it.isSpecified) it * scale else it }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(color)
            .combinedClickable(
                interactionSource = mutableInteractionSource,
                onClick = {
                    onClick(number)
                },
                onLongClick = {
                    localView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    onLongClick(number)
                },
                indication = ripple(
                    bounded = true,
                    color = MaterialTheme.colorScheme.primary
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(horizontal = KeyHorizontalPadding, vertical = 7.dp * scale),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                text = number.toString(16).uppercase(),
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                lineHeight = lineHeight,
                maxLines = 1
            )
            if (remainingUses != null) {
                Text(
                    text = remainingUses.toString(),
                    fontSize = 11.sp * scale,
                    lineHeight = lineHeight,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun DefaultGameKeyboard(
    modifier: Modifier = Modifier,
    itemModifier: Modifier = Modifier,
    remainingUses: List<Int>? = null,
    onClick: (Int) -> Unit,
    onLongClick: (Int) -> Unit,
    size: Int,
    selected: Int = 0,
    scale: Float = 1f,
    allowGrid: Boolean = false
) {
    BoxWithConstraints(modifier) {
        // double-height keyboard only for 12x12
        val defaultColumns = if (size == GameType.Default12x12.size) 6 else size
        fun keyWidth(columns: Int) = (maxWidth - KeySpacing * (columns - 1)) / columns
        val columns = if (allowGrid && keyWidth(defaultColumns) < MinGridKeyWidth) 3 else defaultColumns
        val fontSize = with(LocalDensity.current) {
            val default = (if (remainingUses != null) 25.sp else 36.sp) * scale
            val fitting = (keyWidth(columns) - KeyHorizontalPadding * 2).coerceAtLeast(1.dp) / DigitWidthToFontSize
            minOf(default.toPx(), fitting.toPx()).toSp()
        }
        // Rows of a narrow grid stay in place, otherwise keys would move as digits run out
        val collapseRows = remainingUses != null && columns == defaultColumns && columns < size

        Column(verticalArrangement = Arrangement.spacedBy(KeySpacing)) {
            (1..size).chunked(columns).forEach { numbers ->
                fun remaining(number: Int) = remainingUses?.getOrNull(number - 1)
                AnimatedVisibility(visible = !collapseRows || numbers.any { (remaining(it) ?: 1) > 0 }) {
                    KeyboardRow {
                        numbers.forEach { number ->
                            val hide = (remaining(number) ?: 1) <= 0
                            KeyboardItem(
                                modifier = itemModifier
                                    .weight(1f)
                                    .alpha(if (hide) 0f else 1f),
                                number = number,
                                onClick = { if (!hide) onClick(number) },
                                onLongClick = { if (!hide) onLongClick(number) },
                                remainingUses = remaining(number),
                                selected = number == selected,
                                fontSize = fontSize,
                                scale = scale
                            )
                        }
                    }
                }
            }
        }
    }
}

private val KeySpacing = 2.dp
private val KeyHorizontalPadding = 4.dp

// Narrower keys beside the board are arranged in a grid
private val MinGridKeyWidth = 36.dp

// Width of a bold digit relative to its font size
private const val DigitWidthToFontSize = 0.62f

@Composable
private fun KeyboardRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(modifier),
        horizontalArrangement = Arrangement.spacedBy(KeySpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}


@LightDarkPreview
@Composable
private fun KeyboardItemPreview() {
    LibreSudokuTheme {
        Surface {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                KeyboardItem(
                    number = 1,
                    onClick = { }
                )
                KeyboardItem(
                    number = 1,
                    selected = true,
                    onClick = { }
                )
                KeyboardItem(
                    number = 1,
                    remainingUses = 5,
                    onClick = { }
                )
                KeyboardItem(
                    number = 1,
                    remainingUses = 5,
                    selected = true,
                    onClick = { }
                )
            }
        }
    }
}


@LightDarkPreview
@Composable
private fun KeyboardPreview9x9() {
    LibreSudokuTheme {
        Surface {
            DefaultGameKeyboard(
                onClick = { },
                onLongClick = { },
                size = 9,
                remainingUses = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9)
            )
        }
    }
}

@LightDarkPreview
@Composable
private fun KeyboardPreview12x12() {
    LibreSudokuTheme {
        Surface {
            DefaultGameKeyboard(
                onClick = { },
                onLongClick = { },
                size = 12,
                remainingUses = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
            )
        }
    }
}
