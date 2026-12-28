package com.kaajjo.libresudoku.ui.game.history

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.Position
import org.junit.Assert.*
import org.junit.Test

class TreeLayoutTest {
    private val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
    private val blank = Position.capture(board, emptyList())

    private fun note(value: Int) = Position.capture(board, listOf(Note(0, 0, value)))

    @Test
    fun `collapsing notes preserves branch points bookmarks selection and both endpoints`() {
        val history = GameHistory(blank)
        for (i in 1..6) history.record(note(i))
        history.bookmark(2, "A")
        history.select(3)
        history.record(note(1))
        history.record(note(2))
        history.record(note(3))
        history.select(4)
        val tree = history.snapshot()
        val layout = TreeLayout.build(tree, Detail.GROUP_NOTES)
        assertEquals(2, layout.columns)
        assertEquals(0.5f, layout.points.getValue(3).column)
        assertEquals(0f, layout.points.getValue(4).column)
        assertEquals(1f, layout.points.getValue(7).column)
        assertEquals(8, layout.points.getValue(7).id)
        assertEquals(2, layout.points.getValue(8).count)
        for (id in listOf(0, 2, 3, 4, 6, 9)) assertEquals(1, layout.points.getValue(id).count)
        val detailed = TreeLayout.build(tree, Detail.ALL)
        assertEquals(tree.nodes.size, detailed.rows.sumOf { it.size })
        for (row in detailed.rows) assertEquals(row.size, row.distinctBy { it.column }.size)
    }

    @Test
    fun `long games collapse without recursion and can expand to any individual move`() {
        val history = GameHistory(blank)
        repeat(10_000) { history.record(if (it % 2 == 0) note(4) else blank) }
        val tree = history.snapshot()
        val compact = TreeLayout.build(tree, Detail.OVERVIEW)
        assertEquals(3, compact.rows.size)
        assertEquals(9999, compact.points.getValue(42).count)
        val detailed = TreeLayout.build(tree, Detail.ALL)
        assertEquals(10_001, detailed.rows.size)
        assertEquals(42, detailed.points.getValue(42).row)
    }
}
