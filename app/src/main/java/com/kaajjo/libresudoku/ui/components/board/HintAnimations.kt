package com.kaajjo.libresudoku.ui.components.board

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.LinkKind
import kotlinx.coroutines.CoroutineScope

// Keep the old slot while an outgoing mark fades, even if the next step uses a different layout
internal enum class HintSlot { GRID, CENTER, LEFT, RIGHT }
internal data class HintPoint(val candidate: Candidate, val slot: HintSlot)
internal enum class HintStyle { PLAIN, CIRCLE, SQUARE, REMOVED, REMOVED_SQUARE }
internal data class HintMark(val point: HintPoint, val style: HintStyle)
internal data class HintLine(val from: HintPoint, val to: HintPoint, val kind: LinkKind)

internal class HintAnimations(scope: CoroutineScope) {
    private val exit = BoardMotion.NoteExit
    val region = AnimatedSet<Int>(scope, BoardMotion.HighlightEnter, exit)
    val support = AnimatedSet<Int>(scope, BoardMotion.NoteEnter, exit)
    val focus = AnimatedSet<Int>(scope, BoardMotion.SelectionShow, exit)
    val mistakes = AnimatedSet<Int>(scope, BoardMotion.ErrorEnter, exit)
    val crosses = AnimatedSet<Int>(scope, tween(180, 50, LinearEasing), exit)
    val marks = AnimatedSet<HintMark>(scope, BoardMotion.NoteHighlightEnter, exit)
    val lines = AnimatedSet<HintLine>(scope, tween(200, 65, LinearEasing), exit)
    val strikes = AnimatedSet<HintPoint>(scope, tween(150, 140, LinearEasing), exit)
    val placements = AnimatedSet<Candidate>(scope, BoardMotion.DigitEnter, BoardMotion.DigitExit)

    private var current: BoardHint? = null

    fun update(hint: BoardHint) {
        if (current == hint) return
        current = hint
        region.update(hint.region)
        support.update(hint.support)
        focus.update(hint.focus)
        mistakes.update(setOfNotNull(hint.mistake))
        crosses.update(hint.blocked)
        placements.update(setOfNotNull(hint.placement))

        val pair = hint.links.singleOrNull()?.takeIf { it.from.cell == it.to.cell && hint.candidates.size == 2 }
        fun point(c: Candidate) = HintPoint(c, when {
            pair != null -> if (c == pair.from) HintSlot.LEFT else HintSlot.RIGHT
            hint.isolatedDigit != null || hint.hypothetical -> HintSlot.CENTER
            else -> HintSlot.GRID
        })

        val visible = mutableSetOf<HintMark>()
        val removed = mutableSetOf<HintPoint>()
        for (c in hint.candidates) {
            if (hint.isolatedDigit != null && c.value != hint.isolatedDigit) continue
            if (c.cell == hint.placement?.cell) continue
            val position = point(c)
            val style = when {
                c in hint.removals -> {
                    removed += position
                    if (c in hint.secondary) HintStyle.REMOVED_SQUARE else HintStyle.REMOVED
                }
                c in hint.secondary -> HintStyle.SQUARE
                c in hint.primary -> HintStyle.CIRCLE
                else -> HintStyle.PLAIN
            }
            visible += HintMark(position, style)
        }
        marks.update(visible)
        strikes.update(removed)
        val links = hint.links.mapTo(mutableSetOf()) { HintLine(point(it.from), point(it.to), it.kind) }
        val delays = links.withIndex().associate { (index, line) ->
            line to index * 100 / maxOf(links.size - 1, 3)
        }
        lines.update(links) { delays[it] ?: 0 }
    }
}

@Composable
internal fun rememberHintAnimations(hint: BoardHint, size: Int): HintAnimations {
    val scope = rememberCoroutineScope()
    val animations = remember(scope, size) { HintAnimations(scope) }
    SideEffect { animations.update(hint) }
    return animations
}
