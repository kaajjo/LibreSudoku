package com.kaajjo.libresudoku.ui.components.board

import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.InferenceLink
import com.kaajjo.libresudoku.core.generator.rating.LinkKind
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.ui.theme.SudokuBoardColorsImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class BoardHintAlignmentTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var size by mutableStateOf(6)
    private var killer by mutableStateOf(false)
    private var hint by mutableStateOf<BoardHint?>(null)

    @Test
    fun openingHintsKeepsTheDigitsCenteredAndAtTheirOriginalSize() {
        compose.setContent {
            val board = List(size) { r ->
                List(size) { c -> Cell(r, c, if (r < 2) c + 1 else 0, locked = r == 0) }
            }
            val cages = if (killer) {
                listOf(0, 2).map { Cage(sum = 15, cells = board[it].slice(3..5)) }
            } else emptyList()
            MaterialTheme(colorScheme = lightColorScheme(primary = Color.Cyan, onPrimary = Color.Black)) {
                Board(
                    modifier = Modifier.size(320.dp).background(Color.White).testTag("grid"),
                    board = board,
                    selectedCell = Cell(-1, -1),
                    onClick = {},
                    boardColors = SudokuBoardColorsImpl(
                        foregroundColor = Color.Black,
                        altForegroundColor = Color.Black,
                        notesColor = Color.Red
                    ),
                    cages = cages,
                    hint = hint,
                    zoomable = hint != null || size == 12
                )
            }
        }

        val issues = mutableListOf<String>()
        for (n in listOf(6, 9, 12)) for (hasCages in listOf(false, true)) {
            compose.runOnIdle {
                size = n
                killer = hasCages
                hint = null
            }
            val before = capture()
            val target = 2 * n + 3
            val single = Candidate(2 * n, 1)
            compose.runOnIdle {
                hint = BoardHint(
                    support = setOf(1, 2, n),
                    placement = Candidate(target, 4),
                    candidates = setOf(single),
                    primary = setOf(single),
                    isolatedDigit = single.value
                )
            }
            val after = capture()
            val margin = with(compose.density) { 4.dp.roundToPx() }
            val side = (before.width - 2 * margin).toFloat() / n
            for (cell in (0 until 2 * n) + single.cell + target) {
                val x = margin + (cell % n + .5f) * side
                val y = margin + (cell / n + .5f) * side
                val shown = after.ink(x, y, side)
                val original = if (cell < 2 * n) before.ink(x, y, side) else null
                val centered = abs(shown.exactCenterY() - y) <= 1.5f && abs(shown.exactCenterX() - x) <= 1.5f
                if (!centered || original != null && !original.matches(shown)) {
                    issues += "size=$n killer=$hasCages cell=$cell expected ($x, $y), $original -> $shown"
                }
            }
        }
        assertTrue(issues.joinToString("\n"), issues.isEmpty())
    }

    @Test
    fun killerNotesKeepTheirPositionOnTheFirstFrameBackFromAHint() {
        val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
        val cage = Cage(sum = 6, cells = board[0].take(3))
        var selection by mutableStateOf(Cell(-1, -1))
        hint = BoardHint()
        compose.setContent {
            // The game and the walkthrough each create their own board
            key(hint == null) {
                Board(
                    modifier = Modifier.size(320.dp).background(Color.White).testTag("grid"),
                    board = board,
                    selectedCell = selection,
                    onClick = {},
                    boardColors = SudokuBoardColorsImpl(notesColor = Color.Black),
                    notes = listOf(Note(0, 1, 1)),
                    cages = listOf(cage),
                    hint = hint
                )
            }
        }
        compose.runOnIdle { hint = null }
        val first = capture()
        val margin = with(compose.density) { 4.dp.roundToPx() }
        val side = (first.width - 2 * margin) / 6f
        fun PixelMap.note() = ink(margin + side * 1.5f, margin + side * .5f, side)

        compose.runOnIdle { selection = board[4][4] }
        assertEquals(first.note(), capture().note())
    }

    @Test
    fun addingALinkDrawsItFromTheFirstMarkerWithoutRestartingThatMarker() {
        val from = Candidate(6, 1)
        val to = Candidate(11, 1)
        val initial = BoardHint(candidates = setOf(from), primary = setOf(from), isolatedDigit = 1)
        hint = initial
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color.Blue, surface = Color.White)) {
                Board(
                    modifier = Modifier.size(300.dp).background(Color.White).testTag("grid"),
                    board = List(6) { r -> List(6) { c -> Cell(r, c) } },
                    selectedCell = Cell(-1, -1), onClick = {}, hint = hint
                )
            }
        }
        val before = capture()
        val margin = with(compose.density) { 4.dp.roundToPx() }
        val side = (before.width - 2 * margin) / 6f
        fun PixelMap.isBlue(x: Float, y: Float = 1.5f): Boolean {
            val color = this[(margin + side * x).roundToInt(), (margin + side * y).roundToInt()]
            return color.blue - color.red > .45f
        }
        assertTrue(before.isBlue(.32f))
        compose.mainClock.autoAdvance = false
        compose.runOnIdle {
            hint = initial.copy(
                candidates = setOf(from, to), secondary = setOf(to),
                links = listOf(InferenceLink(from, to, LinkKind.STRONG, 1))
            )
        }
        compose.mainClock.advanceTimeBy(32)
        assertTrue(capture().isBlue(.32f))
        compose.mainClock.advanceTimeBy(128)
        val midway = capture()
        assertTrue(midway.isBlue(1.5f) && !midway.isBlue(4.5f))
        compose.mainClock.advanceTimeBy(400)
        assertTrue(capture().isBlue(4.5f))
        compose.runOnIdle { hint = initial }
        compose.mainClock.advanceTimeBy(200)
        assertTrue(!capture().isBlue(1.5f))
    }

    private fun capture() = compose.onNodeWithTag("grid").captureToImage().toPixelMap()

    private fun Rect.matches(other: Rect) =
        abs(left - other.left) <= 1 && abs(right - other.right) <= 1 &&
            abs(top - other.top) <= 1 && abs(bottom - other.bottom) <= 1

    // The test palette isolates the digit or note from the grid and highlights
    private fun PixelMap.ink(x: Float, y: Float, side: Float): Rect {
        val bounds = Rect()
        val r = side * .47f
        for (j in (y - r).roundToInt() until (y + r).roundToInt()) {
            for (i in (x - r).roundToInt() until (x + r).roundToInt()) {
                val pixel = this[i, j]
                if (pixel.red < .35f && pixel.green < .35f && pixel.blue < .35f) bounds.union(i, j, i + 1, j + 1)
            }
        }
        check(!bounds.isEmpty) { "No digit at ($x, $y)" }
        return bounds
    }
}
