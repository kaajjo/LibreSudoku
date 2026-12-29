package com.kaajjo.libresudoku.ui.movehistory.graph

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.ui.movehistory.describeMove
import com.kaajjo.libresudoku.ui.movehistory.moveTitle

@Composable
internal fun HistoryCanvas(
    tree: HistoryTree,
    selected: Int,
    pinned: Int?,
    onSelect: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val resources = LocalResources.current
    val textStyle = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer(cacheSize = 48)
    val description = stringResource(R.string.move_history_tree)
    val active = remember(tree) { tree.pathTo(tree.currentId).toSet() }
    val preview = remember(tree, selected) { tree.pathTo(selected).toSet() }
    val select by rememberUpdatedState(onSelect)
    val longPress by rememberUpdatedState(onLongPress)
    BoxWithConstraints(modifier.clipToBounds().background(colors.surfaceContainerLow)) {
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current.density
        val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
        val camera = remember(tree, viewport, density) { TreeCamera(tree, viewport, density, scope, selected) }
        val labels = remember(camera) { mutableMapOf<TreePoint, Rect>() }
        val selection = remember { Animatable(1f) }
        LaunchedEffect(camera, selected) {
            camera.focus(selected)
            selection.snapTo(0f)
            selection.animateTo(1f, tween(280))
        }

        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = description }
                .pointerInput(camera) {
                    detectTransformGestures { focus, pan, zoom, _ -> camera.transform(focus, pan, zoom) }
                }
                .pointerInput(camera) {
                    fun hit(point: Offset) = camera.hit(point)
                        ?: labels.entries.firstOrNull { point in it.value }?.key
                    detectTapGestures(
                        onTap = { point ->
                            val target = hit(point) ?: return@detectTapGestures
                            select(target.id)
                            if (target.count > 1 || camera.scale < 0.55f) camera.focus(target.id, expand = true)
                        },
                        onLongPress = { point -> hit(point)?.let { longPress(it.id) } }
                    )
                }
        ) {
            labels.clear()
            val layout = camera.layout
            val radius = 9.dp.toPx() * camera.scale.coerceIn(0.35f, 1.35f)
            val rows = camera.visibleRows()
            val selectedPoint = layout.points.getValue(selected)
            val pinnedPoint = pinned?.let(layout.points::get)
            val grid = 24.dp.toPx()
            var y = camera.offset.y % grid
            while (y < size.height) {
                var x = camera.offset.x % grid
                while (x < size.width) {
                    drawCircle(colors.outlineVariant.copy(alpha = 0.42f), 1.dp.toPx(), Offset(x, y))
                    x += grid
                }
                y += grid
            }

            val path = Path()
            for (row in rows) for (point in layout.rows[row]) {
                val parent = point.parent?.let(layout.points::getValue) ?: continue
                val from = camera.screen(parent)
                val to = camera.screen(point)
                if (maxOf(from.x, to.x) < 0 || minOf(from.x, to.x) > size.width) continue
                val middle = (from.y + to.y) / 2f
                path.reset()
                path.moveTo(from.x, from.y)
                path.cubicTo(from.x, middle, to.x, middle, to.x, to.y)
                val color = when (point.id) {
                    in active -> colors.primary
                    in preview -> colors.tertiary
                    else -> colors.outlineVariant
                }
                drawPath(path, color, style = Stroke(radius * 0.38f, cap = StrokeCap.Round))
            }

            for (row in rows) for (point in layout.rows[row]) {
                val at = camera.screen(point)
                if (at.x < -camera.lane || at.x > size.width + radius * 2) continue
                val node = tree.nodes.getValue(point.id)
                val chosen = point == selectedPoint
                val current = point.id == tree.currentId
                val color = when {
                    point == pinnedPoint -> colors.secondary
                    point.id in active -> colors.primary
                    point.id in preview -> colors.tertiary
                    else -> colors.outline
                }
                if (chosen) {
                    val ring = 2.45f + (1f - selection.value) * 1.2f
                    drawCircle(color.copy(alpha = 0.15f), radius * ring, at)
                }
                if (chosen || point == pinnedPoint) {
                    drawCircle(color, radius * 1.85f, at, style = Stroke(radius * 0.24f))
                }
                drawMarker(at, radius, color, node.bookmark != null, node.kind.isHint, current, colors.surfaceContainerLow)

                val margin = radius * 2.65f
                val lastLane = point.column == layout.columns - 1f
                val right = if (at.y > size.height - 128.dp.toPx()) 62.dp else 6.dp
                val available = size.width - at.x - margin - right.toPx()
                val width = if (lastLane) available else minOf(camera.lane - margin * 2, available)
                if (width < 32.dp.toPx()) continue
                val compact = width < 86.dp.toPx() * fontScale
                val label = when {
                    point.count > 1 && camera.scale > 0.36f -> if (compact) "×${point.count}"
                        else resources.getString(R.string.move_history_group, point.count)
                    camera.scale < 0.53f -> continue
                    compact -> "#${point.id}"
                    node.bookmark != null -> node.bookmark
                    current -> resources.getString(R.string.move_history_current)
                    point.id == 0 -> resources.moveTitle(0)
                    camera.scale >= 0.95f || node.kind.isHint -> resources.describeMove(tree, node)
                    else -> resources.moveTitle(point.id)
                }
                val text = measurer.measure(
                    label, textStyle, overflow = TextOverflow.Ellipsis, maxLines = if (camera.scale >= 0.95f) 2 else 1,
                    constraints = Constraints(maxWidth = width.toInt())
                )
                val topLeft = Offset(at.x + margin, at.y - text.size.height / 2f)
                labels[point] = Rect(
                    at.x, at.y - minOf(22.dp.toPx(), camera.step / 2),
                    topLeft.x + text.size.width, at.y + minOf(22.dp.toPx(), camera.step / 2)
                )
                drawText(text, color = if (chosen || current) color else colors.onSurfaceVariant, topLeft = topLeft)
            }
        }

        Column(Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
            FilledTonalIconButton(onClick = camera::fit) {
                Icon(Icons.Rounded.FitScreen, stringResource(R.string.move_history_fit))
            }
            Spacer(Modifier.height(4.dp))
            FilledTonalIconButton(onClick = {
                select(tree.currentId)
                camera.focus(tree.currentId, expand = true)
            }) {
                Icon(Icons.Rounded.CenterFocusStrong, stringResource(R.string.move_history_center))
            }
        }
    }
}

private fun DrawScope.drawMarker(
    at: Offset,
    radius: Float,
    color: Color,
    bookmarked: Boolean,
    hint: Boolean,
    current: Boolean,
    surface: Color
) {
    drawCircle(surface, radius * 1.38f, at)
    when {
        bookmarked -> rotate(45f, at) {
            val side = radius * 1.8f
            drawRect(color, at - Offset(side / 2, side / 2), Size(side, side))
        }
        hint -> {
            drawCircle(color, radius * 1.18f, at)
            drawCircle(surface, radius * 0.52f, at)
        }
        else -> drawCircle(color, if (current) radius * 1.3f else radius, at)
    }
    if (current) drawCircle(surface, radius * 0.55f, at, style = Stroke(radius * 0.25f))
}
