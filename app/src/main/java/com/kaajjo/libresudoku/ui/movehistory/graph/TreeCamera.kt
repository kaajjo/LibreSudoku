package com.kaajjo.libresudoku.ui.movehistory.graph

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

/**
 * Positions the tree in the viewport and switches layouts as the player zooms
 *
 * @param tree history to display
 * @param viewport canvas size in pixels
 * @param density pixels per dp
 * @param scope coroutine scope for camera animations
 * @param initial move to bring into view on entry
 */
internal class TreeCamera(
    tree: HistoryTree,
    private val viewport: IntSize,
    private val density: Float,
    private val scope: CoroutineScope,
    initial: Int
) {
    private val overview by lazy { TreeLayout.build(tree, TreeDetail.OVERVIEW) }
    private val grouped by lazy { TreeLayout.build(tree, TreeDetail.GROUP_NOTES) }
    private val full by lazy { TreeLayout.build(tree, TreeDetail.ALL) }
    private var motion: Job? = null
    private val centre = Offset(viewport.width / 2f, viewport.height / 2f)
    var scale by mutableFloatStateOf(1f)
        private set
    var layout by mutableStateOf(grouped)
        private set
    val lane get() = 152f * density * scale
    val step get() = 76f * density * scale
    var offset by mutableStateOf(framed(initial))
        private set

    init {
        // Show all alternatives on entry if they fit without collapsing the tree
        if (grouped.columns > 1 && fitScale(grouped) in 0.68f..1f) fit()
    }

    private fun world(point: TreePoint) = Offset(point.column * lane, point.row * step)

    /**
     * Maps a tree point to the current viewport
     *
     * @param point visible node or collapsed run
     * @return centre of the marker in canvas pixels
     */
    fun screen(point: TreePoint) = offset + world(point)

    /**
     * Includes adjacent rows so connecting lines reach the viewport edges
     *
     * @return range of rows to draw
     */
    fun visibleRows(): IntRange {
        val top = (-offset.y / step).toInt() - 1
        val bottom = ((viewport.height - offset.y) / step).toInt() + 2
        return top.coerceAtLeast(0)..bottom.coerceAtMost(layout.rows.lastIndex)
    }

    private fun closest(point: Offset): TreePoint {
        val row = ((point.y - offset.y) / step).roundToInt().coerceIn(layout.rows.indices)
        return layout.rows[row].minBy { (screen(it) - point).getDistanceSquared() }
    }

    /**
     * Checks the nearest marker in the row under a touch
     *
     * @param point touch location in canvas pixels
     * @return matching tree point, or null outside the touch target
     */
    fun hit(point: Offset): TreePoint? = closest(point).takeIf {
        (screen(it) - point).getDistance() <= 26f * density
    }

    // Reserve room on the right for the labels. Keep short trees still when selecting
    // neighbours and avoid leaving half a screen empty at the start or end of a path
    private fun framed(id: Int): Offset {
        val target = world(layout.points.getValue(id))
        fun axis(span: Float, content: Float, focus: Float, start: Float, end: Float): Float {
            val room = span - start - end
            return if (content <= room) start + (room - content) / 2
            else (start + room / 2 - focus).coerceIn(span - end - content, start)
        }
        val inset = minOf(44f * density, viewport.height / 5f)
        val labels = minOf((lane * 0.9f).coerceIn(92f * density, 140f * density), viewport.width * 0.38f)
        return Offset(
            axis(viewport.width.toFloat(), (layout.columns - 1) * lane, target.x, 36f * density, labels),
            axis(viewport.height.toFloat(), layout.rows.lastIndex * step, target.y, inset, inset)
        )
    }

    private fun bounded(origin: Offset) = Offset(
        origin.x.coerceIn(centre.x * 0.6f - (layout.columns - 1) * lane, centre.x * 1.4f),
        origin.y.coerceIn(centre.y * 0.6f - layout.rows.lastIndex * step, centre.y * 1.4f)
    )

    private fun applyZoom(zoom: Float) {
        scale = zoom
        layout = when {
            zoom < 0.68f -> overview
            zoom < 1.15f -> grouped
            else -> full
        }
    }

    /**
     * Pans and zooms around the nearest move, even when the layout changes
     *
     * @param focus gesture centre in canvas pixels
     * @param pan translation in pixels since the previous gesture update
     * @param zoom scale factor since the previous gesture update
     */
    fun transform(focus: Offset, pan: Offset, zoom: Float) {
        motion?.cancel()
        val anchor = closest(focus)
        val old = screen(anchor)
        val previous = scale
        applyZoom((scale * zoom).coerceIn(minOf(0.25f, scale), 2f))
        val target = focus + (old - focus) * (scale / previous) + pan
        offset = bounded(target - world(layout.points.getValue(anchor.id)))
    }

    /**
     * Animates the camera to a move, expanding its run when necessary
     *
     * @param id target move ID
     * @param expand whether to show individual moves even for a visible target
     */
    fun focus(id: Int, expand: Boolean = false) {
        motion?.cancel()
        val start = offset
        val from = scale
        val end = if (expand || layout.points.getValue(id).count > 1) maxOf(scale, 1.2f) else scale
        if (from == end && offset == framed(id)) return
        val anchor = screen(layout.points.getValue(id))
        motion = scope.launch {
            animate(0f, 1f, animationSpec = tween(260)) { fraction, _ ->
                applyZoom(lerp(from, end, fraction))
                val origin = if (from == end) start else anchor - world(layout.points.getValue(id))
                offset = lerp(origin, framed(id), fraction)
            }
        }
    }

    private fun fitScale(graph: TreeLayout): Float {
        // Leave the last lane clear of the two buttons in the bottom right corner
        val width = (viewport.width / density - 36f - minOf(140f, viewport.width / density * 0.38f))
            .coerceAtLeast(1f)
        val height = (viewport.height / density - 88f).coerceAtLeast(1f)
        return minOf(width / (152f * (graph.columns - 1)), height / (76f * graph.rows.lastIndex))
    }

    /**
     * Fits the entire tree in the viewport, collapsing long runs if necessary
     */
    fun fit() {
        motion?.cancel()
        val groupedScale = fitScale(grouped)
        applyZoom(if (groupedScale >= 0.68f) minOf(1f, groupedScale) else minOf(0.65f, fitScale(overview)))
        offset = framed(0)
    }
}
