package com.kaajjo.libresudoku.core.history

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import org.junit.Assert.*
import org.junit.Test

/**
 * Checks branching, persistence and recovery of game positions
 */
class GameHistoryTest {
    private fun board(size: Int = 9) = List(size) { r -> List(size) { c -> Cell(r, c) } }

    private fun position(value: Int) = Position.capture(board().apply { this[0][0].value = value }, emptyList())

    /**
     * Verifies that revisiting a branch changes the redo path at each fork
     */
    @Test
    fun `a different continuation does not erase the old one and redo follows the visited branch`() {
        val history = GameHistory(position(0))
        history.record(position(1))
        history.record(position(2))
        history.record(position(3))
        history.undo()
        history.undo()
        history.record(position(4))
        history.record(position(5))
        assertEquals(listOf(2, 4), history.snapshot().children[1])
        assertEquals(position(3), history.select(3))
        history.select(0)
        assertEquals(position(1), history.redo())
        assertEquals(position(2), history.redo())
        assertEquals(position(3), history.redo())
        assertNull(history.redo())
        history.select(5)
        assertEquals(listOf(0, 1, 4, 5), history.snapshot().pathTo(5))
        assertEquals(position(4), history.undo())
        assertEquals(position(1), history.undo())
        assertEquals(position(4), history.redo())
    }

    /**
     * Checks that retrying a save cannot bring back a deleted branch
     */
    @Test
    fun `a failed save followed by pruning retains the parent and surviving continuation`() {
        val history = GameHistory(position(0))
        history.record(position(1))
        history.record(position(2))
        val failed = history.takeUpdate()
        history.select(0)
        history.record(position(3))
        val before = history.snapshot()
        history.bookmark(3, "  Hypothesis  ")
        history.prune(0)
        history.prune(3)
        history.prune(1)
        assertEquals(4, before.nodes.size)
        assertNull(before.nodes[3]?.bookmark)
        val merged = failed.followedBy(history.takeUpdate())
        assertEquals(setOf(1, 2), merged.removed)
        assertTrue(merged.reset)
        assertEquals(listOf(0, 3), merged.changed.map { it.id })
        assertEquals("Hypothesis", merged.changed.last().bookmark)
        val restored = GameHistory.restore(position(3), merged.currentId, merged.changed)
        assertEquals(position(0), restored.undo())
        assertEquals(position(3), restored.redo())
        restored.select(0)
        restored.prune(3)
        assertNull(restored.redo())
        assertEquals(1, restored.snapshot().nodes.size)
    }

    /**
     * Checks that an unusable tree leaves the saved board available as the new root
     */
    @Test
    fun `a stale current position or bad ancestry falls back to the real saved board`() {
        val history = GameHistory(position(0))
        history.record(position(1))
        val nodes = history.takeUpdate().changed
        val saved = position(5)
        val cases = listOf(nodes, listOf(nodes.first(), nodes.last().copy(parent = 1, position = saved)))
        for (invalid in cases) {
            val restored = GameHistory.restore(saved, 1, invalid)
            assertEquals(saved, restored.current.position)
            assertNull(restored.undo())
            assertTrue(restored.takeUpdate().reset)
        }
    }

    /**
     * Exercises the full note mask at each supported board size and checks snapshot isolation
     */
    @Test
    fun `note order is irrelevant and packed positions never alias mutable game cells`() {
        for (size in listOf(6, 9, 12)) {
            val board = board(size)
            val notes = (1..size).map { Note(0, 1, it) }
            board.last().last().value = size
            val start = Position.capture(board, notes)
            val history = GameHistory(start)
            history.takeUpdate()
            history.record(Position.capture(board, notes.reversed()))
            assertFalse(history.hasChanges)
            board.last().last().value = 1
            val changed = Position.capture(board, notes.dropLast(1))
            assertEquals(listOf(1, size * size - 1), start.differences(changed))
            val encoded = start.encode()
            val decoded = Position.decode(encoded, board(size))
            encoded.fill(0)
            assertEquals(size, decoded.board(board(size)).last().last().value)
            assertEquals(start, decoded)
            assertEquals(notes, decoded.notes())
            assertThrows(IllegalArgumentException::class.java) { Position.decode(encoded, board) }
        }
    }

    /**
     * Checks that an error in a sibling branch does not affect the selected path
     */
    @Test
    fun `find the first wrong entry only along the previewed path`() {
        val history = GameHistory(position(0))
        history.record(position(5))
        history.record(position(2))
        history.record(position(3))
        history.select(0)
        history.record(position(5))
        val tree = history.snapshot()
        assertEquals(2, tree.firstMistake(3, position(5)))
        assertNull(tree.firstMistake(4, position(5)))
    }
}
