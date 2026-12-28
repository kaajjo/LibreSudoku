package com.kaajjo.libresudoku.ui.game.history

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import com.kaajjo.libresudoku.core.history.HistoryTree
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Screen-space camera. A pinch keeps the nearest move under the fingers when the level changes */
internal class TreeCamera(
    tree: HistoryTree,
    private val viewport: IntSize,
    private val density: Float,
    private val scope: CoroutineScope,
    initial: Int
) {
    private val overview by lazy { TreeLayout.build(tree, Detail.OVERVIEW) }
    private val grouped by lazy { TreeLayout.build(tree, Detail.GROUP_NOTES) }
    private val full by lazy { TreeLayout.build(tree, Detail.ALL) }
    private var motion: Job? = null
    private val centre = Offset(viewport.width / 2f, viewport.height / 2f)
    var scale by mutableFloatStateOf(1f)
        private set
    var layout by mutableStateOf(grouped)
        private set
    val lane get() = 152f * density * scale
    val step get() = 76f * density * scale
    var offset by mutableStateOf(centre - world(layout.points.getValue(initial)))
        private set

    private fun world(point: TreePoint) = Offset(point.column * lane, point.row * step)
    fun screen(point: TreePoint) = offset + world(point)

    fun visibleRows(): IntRange {
        val top = (-offset.y / step).toInt() - 1
        val bottom = ((viewport.height - offset.y) / step).toInt() + 2
        return top.coerceAtLeast(0)..bottom.coerceAtMost(layout.rows.lastIndex)
    }

    private fun closest(point: Offset): TreePoint {
        val row = ((point.y - offset.y) / step).roundToInt().coerceIn(layout.rows.indices)
        return layout.rows[row].minBy { (screen(it) - point).getDistanceSquared() }
    }

    fun hit(point: Offset): TreePoint? = closest(point).takeIf {
        (screen(it) - point).getDistance() <= 26f * density
    }

    private fun bounded(origin: Offset) = Offset(
        origin.x.coerceIn(centre.x - (layout.columns - 1) * lane, centre.x),
        origin.y.coerceIn(centre.y - layout.rows.lastIndex * step, centre.y)
    )

    private fun applyZoom(zoom: Float) {
        scale = zoom
        layout = when {
            zoom < 0.68f -> overview
            zoom < 1.15f -> grouped
            else -> full
        }
    }

    fun transform(focus: Offset, pan: Offset, zoom: Float) {
        motion?.cancel()
        val anchor = closest(focus)
        val old = screen(anchor)
        val previous = scale
        applyZoom((scale * zoom).coerceIn(minOf(0.25f, scale), 2f))
        val target = focus + (old - focus) * (scale / previous) + pan
        offset = bounded(target - world(layout.points.getValue(anchor.id)))
    }

    fun focus(id: Int, expand: Boolean = false) {
        motion?.cancel()
        val start = screen(layout.points.getValue(id))
        val from = scale
        val end = if (expand || layout.points.getValue(id).count > 1) maxOf(scale, 1.2f) else scale
        motion = scope.launch {
            animate(0f, 1f, animationSpec = tween(260)) { fraction, _ ->
                applyZoom(lerp(from, end, fraction))
                offset = bounded(lerp(start, centre, fraction) - world(layout.points.getValue(id)))
            }
        }
    }

    fun fit() {
        motion?.cancel()
        fun fitScale(graph: TreeLayout): Float {
            val width = (viewport.width / density - 72f).coerceAtLeast(1f)
            val height = (viewport.height / density - 72f).coerceAtLeast(1f)
            return minOf(width / (152f * (graph.columns - 1)), height / (76f * graph.rows.lastIndex))
        }
        val groupedScale = fitScale(grouped)
        applyZoom(if (groupedScale >= 0.68f) minOf(1f, groupedScale) else minOf(0.65f, fitScale(overview)))
        offset = centre - Offset((layout.columns - 1) * lane, layout.rows.lastIndex * step) / 2f
    }
}
