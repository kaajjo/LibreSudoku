package com.kaajjo.libresudoku.ui.settings.components

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.ui.theme.ColorUtils.harmonizeWithPrimary
import com.kaajjo.libresudoku.ui.theme.LibreSudokuTheme

/**
 * Keeps hue and saturation even when the selected color is black
 *
 * @property hue hue in degrees
 * @property saturation saturation from zero to one
 * @property value brightness from zero to one
 * @property alpha opacity of the original color
 */
internal data class HsvColor(
    val hue: Float,
    val saturation: Float,
    val value: Float,
    val alpha: Float = 1f
) {
    val argb: Int get() = Color.hsv(hue, saturation, value, alpha).toArgb()

    companion object {
        /**
         * Converts a theme or clipboard color to HSV
         *
         * @param argb packed Android color
         * @return editable color
         */
        fun fromArgb(argb: Int): HsvColor {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(argb, hsv)
            return HsvColor(hsv[0], hsv[1], hsv[2], Color(argb).alpha)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorSelection(
    color: HsvColor,
    onColorChange: (HsvColor) -> Unit
) {
    val select by rememberUpdatedState { saturation: Float, value: Float ->
        onColorChange(color.copy(saturation = saturation, value = value))
    }
    Column {
        Spacer(Modifier.height(16.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(MaterialTheme.shapes.small)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun update(position: Offset) {
                            select(
                                (position.x / size.width).coerceIn(0f, 1f),
                                (1f - position.y / size.height).coerceIn(0f, 1f)
                            )
                        }
                        update(down.position)
                        drag(down.id) {
                            it.consume()
                            update(it.position)
                        }
                    }
                }
        ) {
            drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(color.hue, 1f, 1f))))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            val center = Offset(size.width * color.saturation, size.height * (1f - color.value))
            drawCircle(Color.Black, 9.dp.toPx(), center, style = Stroke(4.dp.toPx()))
            drawCircle(Color.White, 9.dp.toPx(), center, style = Stroke(2.dp.toPx()))
        }
        Spacer(Modifier.height(8.dp))
        val direction = LocalLayoutDirection.current
        val gradient = remember(color.saturation, color.value, direction) {
            val colors = (0..360 step 60).map { Color.hsv(it.toFloat(), color.saturation, color.value) }
            Brush.horizontalGradient(if (direction == LayoutDirection.Rtl) colors.reversed() else colors)
        }
        Slider(
            value = color.hue,
            onValueChange = { onColorChange(color.copy(hue = it)) },
            valueRange = 0f..360f,
            modifier = Modifier.padding(horizontal = 6.dp),
            track = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .background(gradient, RoundedCornerShape(50))
                )
            }
        )
    }
}

@OptIn(ExperimentalStdlibApi::class)
@Composable
internal fun ColorPickerDialog(
    currentColor: HsvColor,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onHexColorClick: () -> Unit,
    onRandomColorClick: () -> Unit,
    onColorChange: (HsvColor) -> Unit,
    onPaste: () -> Unit
) {
    AlertDialog(
        icon = {
            Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = null
            )
        },
        title = { Text(stringResource(R.string.color_picker_title)) },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.dialog_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        onDismissRequest = onDismiss,
        text = {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clickable(onClick = onRandomColorClick)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(currentColor.argb))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = null,
                                modifier = Modifier.padding(8.dp),
                                tint = animateColorAsState(
                                    if (ColorUtils.calculateLuminance(currentColor.argb) >= 0.5f) {
                                        Color.DarkGray
                                    } else {
                                        Color.LightGray
                                    }, label = ""
                                ).value
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "#" + currentColor.argb.toHexString(HexFormat.UpperCase),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .clickable(onClick = onHexColorClick)
                                .padding(2.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clickable(onClick = onPaste)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                MaterialTheme.colorScheme
                                    .surfaceColorAtElevation(6.dp)
                                    .harmonizeWithPrimary()
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = null,
                            modifier = Modifier.padding(6.dp)
                        )
                    }
                }
                ColorSelection(
                    color = currentColor,
                    onColorChange = onColorChange
                )
            }
        }
    )
}


@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ColorSelectionPreview() {
    LibreSudokuTheme {
        var color by remember { mutableStateOf(HsvColor(210f, 0.7f, 0.9f)) }
        ColorSelection(color) { color = it }
    }
}
