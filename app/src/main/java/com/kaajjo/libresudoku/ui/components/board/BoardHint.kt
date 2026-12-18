package com.kaajjo.libresudoku.ui.components.board

import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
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

internal fun DrawScope.drawHintCells(
    hint: BoardHint,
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

    for (cell in hint.region) {
        drawRect(colors.primary.copy(alpha = .085f), Offset(cell % n * side, cell / n * side), Size(side, side))
    }
    for (cell in hint.support) {
        drawRoundRect(colors.primary.copy(alpha = .19f), corner(cell), inner, radius)
    }
    for (cell in hint.focus) {
        outline(cell, colors.primary)
    }
    hint.mistake?.let {
        drawRoundRect(colors.error.copy(alpha = .12f), corner(it), inner, radius)
        outline(it, colors.error)
    }
    for (cell in hint.blocked) {
        val center = corner(cell) + Offset(inner.width / 2, inner.height / 2)
        val r = side * .11f
        for (dy in listOf(-r, r)) {
            val delta = Offset(r, dy)
            drawLine(colors.onSurfaceVariant.copy(alpha = .58f), center - delta, center + delta,
                1.6.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

internal fun hintCandidateLayer(
    hint: BoardHint,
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
    val pair = hint.links.singleOrNull()?.takeIf { it.from.cell == it.to.cell && hint.candidates.size == 2 }
    val centered = hint.isolatedDigit != null || hint.hypothetical
    val radius = when {
        centered -> side * .26f
        pair != null -> side * if (killer) .16f else .2f
        else -> minOf(width, height) * .49f
    }

    fun center(c: Candidate): Offset {
        if (centered || pair != null) {
            val dx = when {
                pair == null -> 0f
                c == pair.from -> -radius * 1.1f
                else -> radius * 1.1f
            }
            return Offset((c.cell % n + .5f) * side + dx, (c.cell / n + .5f) * side)
        }
        val x = c.cell % n * side + inset + ((c.value - 1) % columns + .5f) * width
        val y = c.cell / n * side + inset + top + ((c.value - 1) / columns + .5f) * height
        return Offset(x, y)
    }

    val textSize = radius * if (centered || pair != null) 1.35f else 1.7f
    val regular = GlyphPainter(textSize)
    val bold = GlyphPainter(textSize, Typeface.DEFAULT_BOLD)
    val placementRadius = side * if (killer) .30f else .4f
    val placement = GlyphPainter(placementRadius * 1.6f, Typeface.DEFAULT_BOLD)

    return {
        if (hint.links.isNotEmpty()) {
            val dashed = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            for (link in hint.links) {
                val strong = link.kind == LinkKind.STRONG
                val start = center(link.from)
                val end = center(link.to)
                drawLine(
                    color = colors.surface,
                    start = start,
                    end = end,
                    strokeWidth = 3.2.dp.toPx(),
                    pathEffect = if (strong) null else dashed
                )
                drawLine(
                    color = colors.primary.copy(alpha = if (strong) .72f else .55f),
                    start = start,
                    end = end,
                    strokeWidth = if (strong) 1.8.dp.toPx() else 1.4.dp.toPx(),
                    pathEffect = if (strong) null else dashed
                )
            }
        }

        for (candidate in hint.candidates) {
            if (hint.isolatedDigit != null && candidate.value != hint.isolatedDigit) continue
            if (hint.placement?.cell == candidate.cell) continue
            val point = center(candidate)
            val removed = candidate in hint.removals
            val primary = candidate in hint.primary
            val secondary = candidate in hint.secondary
            if (removed || primary || secondary) {
                val fill = when {
                    removed -> colors.errorContainer
                    secondary -> colors.tertiary
                    else -> colors.primary
                }
                if (secondary) {
                    val offset = Offset(radius, radius)
                    drawRoundRect(fill, point - offset, Size(radius * 2, radius * 2), CornerRadius(radius / 3))
                } else {
                    drawCircle(fill, radius, point)
                }
            } else if (centered) {
                drawCircle(colors.outline, radius, point, style = Stroke(width = 1.dp.toPx()))
            }
            val ink = when {
                removed -> colors.onErrorContainer
                secondary -> colors.onTertiary
                primary -> colors.onPrimary
                else -> colors.onSurfaceVariant
            }
            val painter = if (primary || secondary || removed) bold else regular
            drawGlyph(painter, digitLabel(candidate.value), point, ink)
            if (removed) {
                val diagonal = Offset(radius * .8f, -radius * .8f)
                drawLine(colors.error, point - diagonal, point + diagonal, 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        hint.placement?.let { (cell, value) ->
            val point = Offset((cell % n + .5f) * side, (cell / n + .5f) * side)
            drawCircle(colors.primary, placementRadius, point)
            drawGlyph(placement, digitLabel(value), point, colors.onPrimary)
        }
    }
}
