package com.kaajjo.libresudoku.ui.movehistory

import androidx.compose.runtime.saveable.SaverScope
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.ui.movehistory.HistoryScreenState.Overlay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks playback and comparison independently of the played position
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryScreenStateTest {
    private val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
    private val tree = GameHistory(Position.capture(board, emptyList())).apply {
        record(Position.capture(board, listOf(Note(0, 0, 2))))
        record(Position.capture(board, listOf(Note(0, 0, 3))))
        undo()
        record(Position.capture(board, listOf(Note(0, 0, 4))))
    }.snapshot()

    /**
     * Replaying a leaf visits its own ancestors while a fork follows its preferred child
     */
    @Test
    fun replayUsesTheSelectedPathWithoutChangingRedo() = runTest {
        val state = HistoryScreenState(2)
        state.togglePlayback()
        val replay = launch { state.replay(tree) }
        runCurrent()
        assertEquals(0, state.selectedId)
        replay.join()
        assertEquals(2, state.selectedId)
        assertFalse(state.playing)
        state.select(1)
        state.togglePlayback()
        state.replay(tree)
        assertEquals(3, state.selectedId)
        assertEquals(3, tree.currentId)
    }

    /**
     * A manual selection interrupts playback and keeps the reference until Back is pressed
     */
    @Test
    fun choosingAnotherBranchWhilePlayingKeepsTheComparison() = runTest {
        val state = HistoryScreenState(tree.currentId)
        state.toggleComparison()
        state.togglePlayback()
        val replay = launch { state.replay(tree) }
        runCurrent()
        state.select(2)
        replay.join()
        assertEquals(2, state.selectedId)
        assertEquals(3, state.pinnedId)
        var closed = false
        state.back { closed = true }
        assertFalse(closed)
        assertNull(state.pinnedId)
        state.back { closed = true }
        assertTrue(closed)
    }

    /**
     * Restoring a two-board preview preserves which side the player enlarged
     */
    @Test
    fun restoringTheViewerKeepsTheEnlargedReferenceAndSkipsTransientControls() {
        val state = HistoryScreenState(3)
        state.toggleComparison()
        state.select(2)
        state.show(Overlay.PREVIEW, 3)
        val restored = restore(state)
        assertEquals(Overlay.PREVIEW, restored.overlay)
        assertEquals(2, restored.selectedId)
        assertEquals(3, restored.pinnedId)
        assertEquals(3, restored.zoomedId)
        restored.dismiss()
        restored.togglePlayback()
        assertFalse(restore(restored).playing)
        restored.show(Overlay.MENU)
        assertNull(restore(restored).overlay)
    }

    private fun restore(state: HistoryScreenState) = with(HistoryScreenState.Saver) {
        val saved = checkNotNull(SaverScope { true }.save(state))
        checkNotNull(restore(saved))
    }
}
