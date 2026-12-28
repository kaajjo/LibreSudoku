package com.kaajjo.libresudoku.ui.game.hint

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.hint.SmartHintEngine
import com.kaajjo.libresudoku.core.utils.SudokuParser
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.game.models.GameUiState
import com.kaajjo.libresudoku.ui.game.models.HintSession
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmartHintScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val type = GameType.Default9x9
    private val puzzle = SudokuParser().parseBoard(
        "984001000100584709007900418049015070016427890070690104708000941600149087491000030", type
    )
    private val answer = SudokuParser().parseBoard(
        "984761352132584769567932418249815673316427895875693124728356941653149287491278536", type
    )
    private val notes = SudokuParser().parseNotes(
        "0,3,2;0,3,7;0,4,6;0,4,7;2,0,2;2,0,5;2,1,2;2,1,5;2,1,6;6,5,2;6,5,3;6,5,6;" +
            "8,5,2;8,5,8;6,1,2;6,1,5;8,4,5;8,4,7;5,2,2;5,2,5;0,6,2;0,6,3;0,6,5;" +
            "0,8,2;0,8,3;0,8,5;5,0,3;5,0,8;5,5,3;5,5,8;"
    )
    private val events = mutableListOf<GameUiEvent>()
    private var session by mutableStateOf(HintSession())

    private fun show(selected: Cell = Cell(-1, -1), compact: Boolean = false) {
        session = HintSession(SmartHintEngine().find(type, puzzle, answer, notes, selected = selected))
        val state = GameUiState(
            gameType = type, gameBoard = puzzle, solvedBoard = answer, notes = notes,
            isLoading = false, gamePlaying = true, currCell = selected
        )
        compose.setContent {
            val density = LocalDensity.current
            val textScale = if (compact) Density(density.density, fontScale = 1.4f) else density
            val bounds = if (compact) Modifier.sizeIn(maxWidth = 320.dp, maxHeight = 540.dp) else Modifier
            CompositionLocalProvider(LocalDensity provides textScale) {
                MaterialTheme {
                    Box(bounds) {
                        SmartHintScreen(state.copy(hint = session), session) { events.add(it) }
                    }
                }
            }
        }
    }

    private fun label(id: Int, vararg args: Any) =
        compose.onNodeWithText(compose.activity.getString(id, *args))

    private fun icon(id: Int) = compose.onNodeWithContentDescription(compose.activity.getString(id))

    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun assertEvents(vararg expected: GameUiEvent) = compose.runOnIdle {
        assertEquals(expected.toList(), events)
    }

    @Test
    fun cageErrorKeepsTheEquationsTogetherAndOnlyErasesOnRequest() {
        val killer = GameType.Killer6x6
        val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
        val solved = SudokuParser().parseBoard("123456456123234561561234345612612345", killer)
        val cages = listOf(Cage(sum = 15, cells = board[0].drop(3)))
        board[0][3].value = 1
        session = HintSession(SmartHintEngine().find(killer, board, solved, cages = cages))
        val state = GameUiState(
            gameType = killer, gameBoard = board, solvedBoard = solved, cages = cages, hint = session,
            isLoading = false, gamePlaying = true
        )
        compose.setContent {
            MaterialTheme {
                Box(Modifier.sizeIn(maxWidth = 320.dp, maxHeight = 640.dp)) {
                    SmartHintScreen(state, session) { events.add(it) }
                }
            }
        }
        label(R.string.hint_erase).assertDoesNotExist()
        label(R.string.hint_explain).performClick()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("R1C4", substring = true, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val body = layout.layoutInput.text.text.replace('\u00A0', ' ')
        for (sum in listOf("15 − 1 = 14", "5 + 6 = 11")) {
            val start = body.indexOf(sum)
            check(start >= 0) { body }
            assertEquals(layout.getLineForOffset(start), layout.getLineForOffset(start + sum.lastIndex))
        }
        label(R.string.hint_show_move).performClick()
        assertEvents()
        label(R.string.hint_erase).assertIsDisplayed().performClick()
        assertEvents(GameUiEvent.ApplyAdvancedHint)
    }

    @Test
    fun bothWingCasesReturnToTheExplanationAndOnlyTheLastButtonChangesNotes() {
        show()
        label(R.string.hint_progress, 1, 3).assertIsDisplayed()
        label(R.string.hint_update_notes).assertDoesNotExist()
        label(R.string.hint_explain).performClick()
        label(R.string.hint_cases).performScrollTo().performClick()
        label(R.string.hint_progress, 1, 2).assertIsDisplayed()
        label(R.string.page_next).performClick()
        label(R.string.hint_progress, 2, 2).assertIsDisplayed()
        label(R.string.hint_end_links).performClick()
        label(R.string.hint_progress, 2, 3).assertIsDisplayed()
        label(R.string.hint_show_move).performClick()
        label(R.string.hint_progress, 3, 3).assertIsDisplayed()
        assertEvents()
        label(R.string.hint_update_notes).assertIsDisplayed().performClick()
        assertEvents(GameUiEvent.ApplyAdvancedHint)
    }

    @Test
    fun previousDeductionsAndMainActionRemainReachableWithLargeText() {
        show(compact = true)
        label(R.string.hint_explain).assertIsDisplayed().performClick()
        label(R.string.hint_prior_short).performScrollTo().assertIsDisplayed().performClick()
        label(R.string.hint_prior).assertIsDisplayed()
        back()
        label(R.string.hint_progress, 2, 3).assertIsDisplayed()
        label(R.string.hint_show_move).assertIsDisplayed().performClick()
        label(R.string.hint_update_notes).assertIsDisplayed()
        assertEvents()
    }

    @Test
    fun checkingACellAndGoingBackDoesNotRevealTheAnswer() {
        show(puzzle[0][3])
        label(R.string.hint_check_cell, "R1C4").performScrollTo().performClick()
        icon(R.string.hint_back_to_hint).assertIsDisplayed()
        back()
        label(R.string.hint_explain).performClick()
        back()
        label(R.string.hint_progress, 1, 3).assertIsDisplayed()
        assertEvents()
        back()
        assertEvents(GameUiEvent.CancelAdvancedHint)
    }

    @Test
    fun timedRevealIsOnlyInTheMenuAndNamesTheSelectedCell() {
        show(puzzle[0][3])
        label(R.string.hint_reveal_penalty, "R1C4").assertDoesNotExist()
        icon(R.string.hint_more).performClick()
        assertEvents()
        label(R.string.hint_reveal_penalty, "R1C4").assertIsDisplayed().performClick()
        assertEvents(GameUiEvent.RevealSelectedCell)
    }

    @Test
    fun aNewSearchCannotReuseAnOldDetailPage() {
        show()
        label(R.string.hint_explain).performClick()
        label(R.string.hint_cases).performScrollTo().performClick()
        label(R.string.page_next).performClick()
        compose.runOnIdle { session = HintSession() }
        label(R.string.hint_searching).assertIsDisplayed()
        compose.runOnIdle { session = HintSession(SmartHintEngine().find(type, puzzle, answer, notes)) }
        label(R.string.hint_progress, 1, 3).assertIsDisplayed()
        label(R.string.hint_explain).assertIsDisplayed()
        compose.onNode(
            hasContentDescription(compose.activity.getString(R.string.hint_close)) and
                hasParent(hasAnyDescendant(hasText(compose.activity.getString(R.string.hint_title))))
        ).performClick()
        assertEvents(GameUiEvent.CancelAdvancedHint)
    }
}
