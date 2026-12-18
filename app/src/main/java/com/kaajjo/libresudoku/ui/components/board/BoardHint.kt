package com.kaajjo.libresudoku.ui.components.board

import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.InferenceLink
import com.kaajjo.libresudoku.core.generator.rating.LinkKind
import com.kaajjo.libresudoku.core.qqwing.Cage

/** Transient annotations in board coordinates, independent of the player's pencil marks */
data class BoardHint(
    val region: Set<Int> = emptySet(),
    val support: Set<Int> = emptySet(),
    val focus: Set<Int> = emptySet(),
    val blocked: Set<Int> = emptySet(),
    val candidates: Set<Candidate> = emptySet(),
    val isolatedDigit: Int? = null,
    val hypothetical: Boolean = false,
    val primary: Set<Candidate> = emptySet(),
    val secondary: Set<Candidate> = emptySet(),
    val links: List<InferenceLink> = emptyList(),
    val removals: Set<Candidate> = emptySet(),
    val placement: Candidate? = null,
    val mistake: Int? = null
)

// On exit, fade the part of the stroke that has already been drawn
private val AnimatedSet.Entry.strokeProgress get() = if (isEntering) fraction else from
private val AnimatedSet.Entry.strokeAlpha get() = when {
    isEntering -> 1f
    from <= 0f -> 0f
    else -> fraction / from
}

internal fun DrawScope.drawHintCells(
    animations: HintAnimations,
    n: Int,
    side: Float,
    colors: ColorScheme,
    cages: List<Cage>,
    sumGlyphs: GlyphPainter
) {
    val inset = side * 0.06f
    val inner = Size(side - inset * 2, side - inset * 2)
    val radius = CornerRadius(side * .18f)
    val stroke = Stroke(width = 1.8.dp.toPx())

    fun corner(cell: Int) = Offset(cell % n * side + inset, cell / n * side + inset)
    fun outline(cell: Int, color: Color) {
        val label = cages.firstOrNull { cage ->
            cage.cells.firstOrNull()?.let { it.row * n + it.col } == cell
        }?.sum
        if (label == null) {
            drawRoundRect(color, corner(cell), inner, radius, style = stroke)
            return
        }
        val x = cell % n * side
        val y = cell / n * side
        val padding = side * .1f
        val sumSize = sumGlyphs.inkBounds(label.toString()).size
        clipRect(
            x, y, x + sumSize.width + padding,
            y + sumSize.height + padding, ClipOp.Difference
        ) {
            drawRoundRect(color, corner(cell), inner, radius, style = stroke)
        }
    }

    animations.region.forEach { cell, entry ->
        drawRect(colors.primary.copy(alpha = .085f * entry.fraction),
            Offset(cell % n * side, cell / n * side), Size(side, side))
    }
    animations.support.forEach { cell, entry ->
        drawRoundRect(colors.primary.copy(alpha = .19f * entry.fraction), corner(cell), inner, radius)
    }
    animations.focus.forEach { cell, entry ->
        outline(cell, colors.primary.copy(alpha = entry.fraction))
    }
    animations.mistakes.forEach { cell, entry ->
        drawRoundRect(colors.error.copy(alpha = .12f * entry.fraction), corner(cell), inner, radius)
        outline(cell, colors.error.copy(alpha = entry.fraction))
    }
    animations.crosses.forEach { cell, entry ->
        val center = corner(cell) + Offset(inner.width / 2, inner.height / 2)
        val r = side * .11f
        val progress = entry.strokeProgress
        val alpha = entry.strokeAlpha
        fun strokeTo(delta: Offset, fraction: Float) {
            if (fraction <= 0f) return
            drawLine(colors.onSurfaceVariant.copy(alpha = .58f * alpha),
                center - delta, lerp(center - delta, center + delta, fraction.coerceAtMost(1f)),
                1.6.dp.toPx(), cap = StrokeCap.Round)
        }
        strokeTo(Offset(r, r), progress * 2)
        strokeTo(Offset(r, -r), progress * 2 - 1)
    }
}

internal fun Density.hintCandidateLayer(
    animations: HintAnimations,
    n: Int,
    side: Float,
    killer: Boolean,
    colors: ColorScheme
): DrawScope.() -> Unit {
    val columns = getSectionWidthForSize(n)
    val rows = getSectionHeightForSize(n)
    val top = if (killer) side * .18f else 0f
    val inset = side * if (killer) .13f else .07f
    val width = (side - 2 * inset) / columns
    val height = (side - 2 * inset - top) / rows
    val pairRadius = side * if (killer) .16f else .2f

    fun center(point: HintPoint): Offset {
        val (cell, value) = point.candidate
        val x = cell % n * side
        val y = cell / n * side
        return when (point.slot) {
            HintSlot.GRID -> Offset(
                x + inset + ((value - 1) % columns + .5f) * width,
                y + inset + top + ((value - 1) / columns + .5f) * height
            )
            HintSlot.CENTER -> Offset(x + side / 2, y + side / 2)
            HintSlot.LEFT -> Offset(x + side / 2 - pairRadius * 1.1f, y + side / 2)
            HintSlot.RIGHT -> Offset(x + side / 2 + pairRadius * 1.1f, y + side / 2)
        }
    }

    class MarkSize(val radius: Float, factor: Float) {
        val regular = GlyphPainter(radius * factor)
        val bold = GlyphPainter(radius * factor, Typeface.DEFAULT_BOLD)
    }
    val grid = MarkSize(minOf(width, height) * .49f, 1.7f)
    val centered = MarkSize(side * .26f, 1.35f)
    val pair = MarkSize(pairRadius, 1.35f)
    fun sizeOf(point: HintPoint) = when (point.slot) {
        HintSlot.GRID -> grid
        HintSlot.CENTER -> centered
        else -> pair
    }
    val placementRadius = side * if (killer) .30f else .4f
    val placement = GlyphPainter(placementRadius * 1.6f, Typeface.DEFAULT_BOLD)

    val dashed = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
    return {
        animations.lines.forEach { link, entry ->
            val fraction = entry.fraction
            if (fraction <= 0f) return@forEach
            val strong = link.kind == LinkKind.STRONG
            val start = center(link.from)
            val end = lerp(start, center(link.to), entry.strokeProgress)
            val alpha = entry.strokeAlpha
            val effect = if (strong) null else dashed
            drawLine(colors.surface.copy(alpha = alpha), start, end, 3.2.dp.toPx(), pathEffect = effect)
            drawLine(
                colors.primary.copy(alpha = alpha * if (strong) .72f else .55f), start, end,
                if (strong) 1.8.dp.toPx() else 1.4.dp.toPx(), pathEffect = effect
            )
        }

        animations.marks.forEach { mark, entry ->
            val (point, style) = mark
            val at = center(point)
            val size = sizeOf(point)
            val radius = size.radius
            val fraction = entry.fraction
            val alpha = fraction.coerceIn(0f, 1f)
            val removed = style == HintStyle.REMOVED || style == HintStyle.REMOVED_SQUARE
            val plain = style == HintStyle.PLAIN
            scale(lerp(BoardMotion.NoteEnterFromScale, 1f, fraction), pivot = at) {
                if (!plain) {
                    val fill = when {
                        removed -> colors.errorContainer
                        style == HintStyle.SQUARE -> colors.tertiary
                        else -> colors.primary
                    }.copy(alpha = alpha)
                    if (style == HintStyle.SQUARE || style == HintStyle.REMOVED_SQUARE) {
                        drawRoundRect(fill, at - Offset(radius, radius), Size(radius * 2, radius * 2), CornerRadius(radius / 3))
                    } else {
                        drawCircle(fill, radius, at)
                    }
                } else if (point.slot == HintSlot.CENTER) {
                    drawCircle(colors.outline.copy(alpha = alpha), radius, at, style = Stroke(width = 1.dp.toPx()))
                }
                val ink = when {
                    removed -> colors.onErrorContainer
                    style == HintStyle.SQUARE -> colors.onTertiary
                    plain -> colors.onSurfaceVariant
                    else -> colors.onPrimary
                }
                drawGlyph(if (plain) size.regular else size.bold, digitLabel(point.candidate.value), at, ink.copy(alpha = alpha))
            }
        }
        animations.strikes.forEach { point, entry ->
            if (entry.fraction <= 0f) return@forEach
            val at = center(point)
            val r = sizeOf(point).radius * .8f
            val delta = Offset(r, -r)
            val end = lerp(at - delta, at + delta, entry.strokeProgress)
            val alpha = entry.strokeAlpha
            drawLine(colors.error.copy(alpha = alpha), at - delta, end, 1.5.dp.toPx(), cap = StrokeCap.Round)
        }
        animations.placements.forEach { candidate, entry ->
            val at = center(HintPoint(candidate, HintSlot.CENTER))
            val fraction = entry.fraction
            val alpha = fraction.coerceIn(0f, 1f)
            scale(lerp(BoardMotion.DigitEnterFromScale, 1f, fraction), pivot = at) {
                drawCircle(colors.primary.copy(alpha = alpha), placementRadius, at)
                drawGlyph(placement, digitLabel(candidate.value), at, colors.onPrimary.copy(alpha = alpha))
            }
        }
    }
}
