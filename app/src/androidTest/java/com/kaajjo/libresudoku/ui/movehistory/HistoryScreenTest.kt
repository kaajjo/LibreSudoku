package com.kaajjo.libresudoku.ui.movehistory

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kaajjo.libresudoku.LocalBoardColors
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.generator.rating.Technique
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.HistoryTechnique
import com.kaajjo.libresudoku.core.history.MoveKind
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.ui.movehistory.graph.TreeCamera
import com.kaajjo.libresudoku.ui.theme.BoardColors
import com.kaajjo.libresudoku.ui.theme.LibreSudokuTheme
import com.kaajjo.libresudoku.ui.theme.SudokuBoardColorsImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the move viewer with two continuations from a bookmarked position
 */
@RunWith(AndroidJUnit4::class)
class HistoryScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val puzzle = SudokuParser().parseBoard(
        "984001000100584709007900418049015070016427890070690104708000941600149087491000030",
        GameType.Default9x9
    ).map { row -> row.map { it.copy(locked = it.value != 0) } }
    private val answer = SudokuParser().parseBoard(
        "984761352132584769567932418249815673316427895875693124728356941653149287491278536",
        GameType.Default9x9
    )
    private val jumps = mutableListOf<Int>()
    private val history = GameHistory(Position.capture(puzzle, emptyList())).apply {
        record(Position.capture(puzzle, listOf(Note(0, 3, 7))))
        bookmark(1, "R1C4")
        record(entry(6))
        record(entry(6, 1))
        select(1)
        record(entry(7), MoveKind.DEDUCTION, HistoryTechnique.Logical(Technique.HIDDEN_SINGLE_ROW))
        record(entry(7, 6))
    }
    private var tree by mutableStateOf(history.snapshot())

    private fun entry(a: Int, b: Int = 0): Position {
        val board = puzzle.map { row -> row.map { it.copy() } }
        board[0][3].value = a
        board[0][4].value = b
        return Position.capture(board, emptyList())
    }

    private fun show(compact: Boolean = false, readOnly: Boolean = false) {
        compose.setContent {
            val density = LocalDensity.current
            val bounds = if (compact) Modifier.sizeIn(maxWidth = 340.dp, maxHeight = 620.dp) else Modifier
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (compact) 1.2f else 1f)) {
                LibreSudokuTheme(darkTheme = readOnly) {
                    val colors = SudokuBoardColorsImpl(
                        BoardColors.foregroundColor, BoardColors.notesColor, BoardColors.altForegroundColor,
                        BoardColors.errorColor, BoardColors.highlightColor, BoardColors.thickLineColor, BoardColors.thinLineColor
                    )
                    CompositionLocalProvider(LocalBoardColors provides colors) {
                        Box(bounds) {
                            HistoryScreen(
                                tree, puzzle, emptyList(), answer, onClose = {},
                                actions = if (readOnly) null else HistoryActions(
                                    onJump = { jumps.add(it) },
                                    onBookmark = { id, name ->
                                        history.bookmark(id, name)
                                        tree = history.snapshot()
                                    },
                                    onDelete = {
                                        history.prune(it)
                                        tree = history.snapshot()
                                    }
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private fun icon(id: Int) = compose.onNodeWithContentDescription(compose.activity.getString(id))
    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(compose.activity.getString(id, *args))

    /**
     * Checks that comparing two positions sends no game event until the player confirms a jump
     */
    @Test
    fun compareBranchesAndJumpOnlyAfterConfirmation() {
        val original = tree
        show()
        text(R.string.move_history_jump).assertIsNotEnabled()
        text(R.string.move_history_compare).performClick()
        icon(R.string.move_history_list).performClick()
        text(R.string.move_history_move, 3).performClick()
        text(R.string.move_history_differences, 2).assertIsDisplayed()
        icon(R.string.move_history_compare_exit).performClick()
        compose.runOnIdle {
            assertTrue(jumps.isEmpty())
            assertSame(original, tree)
        }
        text(R.string.move_history_jump).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(3), jumps) }
    }

    /**
     * Checks bookmark creation and confirmed pruning with larger text on a compact screen
     */
    @Test
    fun compactViewKeepsBookmarkAndBranchDeletionReachable() {
        show(compact = true)
        icon(R.string.move_history_previous).performScrollTo().performClick()
        icon(R.string.move_history_add_bookmark).performScrollTo().performClick()
        text(R.string.action_save).performClick()
        icon(R.string.move_history_list).performClick()
        text(R.string.move_history_move, 2).performClick()
        icon(R.string.more_title).performClick()
        text(R.string.move_history_delete).performClick()
        text(R.string.action_delete).performClick()
        compose.runOnIdle {
            assertEquals(compose.activity.getString(R.string.move_history_move, 4), tree.nodes.getValue(4).bookmark)
            assertTrue(jumps.isEmpty())
            assertEquals(setOf(0, 1, 4, 5), tree.nodes.keys)
        }
    }

    /**
     * Checks that tapping an alternative branch scopes the mistake search to its path
     */
    @Test
    fun tappingANodePreviewsAndFindingTheFirstMistakeFollowsOnlyThatBranch() {
        val original = tree
        show()
        icon(R.string.move_history_tree).performTouchInput {
            val camera = TreeCamera(tree, IntSize(width, height), density, compose.activity.lifecycleScope, tree.currentId)
            click(camera.screen(camera.layout.points.getValue(3)))
        }
        text(R.string.move_history_move, 3).assertExists()
        icon(R.string.more_title).performClick()
        text(R.string.move_history_first_error).performClick()
        text(R.string.move_history_move, 2).assertExists()
        compose.runOnIdle {
            assertTrue(jumps.isEmpty())
            assertSame(original, tree)
        }
    }

    /**
     * Verifies that a finished game still allows hint filtering and comparison without editing
     */
    @Test
    fun finishedGameAllowsInspectingHintsWithoutEditing() {
        show(readOnly = true)
        icon(R.string.move_history_tree).performTouchInput { swipeUp() }
        icon(R.string.move_history_fit).performClick()
        icon(R.string.move_history_center).performClick()
        icon(R.string.move_history_list).performClick()
        text(R.string.move_history_techniques).performClick()
        text(R.string.move_history_move, 4).performClick()
        text(R.string.move_history_jump).assertDoesNotExist()
        icon(R.string.move_history_add_bookmark).assertDoesNotExist()
        text(R.string.move_history_compare).assertIsDisplayed()
    }
}
