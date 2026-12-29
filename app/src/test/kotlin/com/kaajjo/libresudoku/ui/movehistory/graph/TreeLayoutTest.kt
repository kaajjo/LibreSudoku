package com.kaajjo.libresudoku.ui.movehistory.graph

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.Note
import com.kaajjo.libresudoku.core.history.GameHistory
import com.kaajjo.libresudoku.core.history.Position
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * Checks move grouping, lane placement and camera gestures
 */
class TreeLayoutTest {
    private val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
    private val blank = Position.capture(board, emptyList())

    private fun note(value: Int) = Position.capture(board, listOf(Note(0, 0, value)))

    /**
     * Checks that collapsed runs retain a lookup for each hidden move
     */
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
        val layout = TreeLayout.build(tree, TreeDetail.GROUP_NOTES)
        assertEquals(2, layout.columns)
        assertEquals(0.5f, layout.points.getValue(3).column)
        assertEquals(0f, layout.points.getValue(4).column)
        assertEquals(1f, layout.points.getValue(7).column)
        assertEquals(8, layout.points.getValue(7).id)
        assertEquals(2, layout.points.getValue(8).count)
        for (id in listOf(0, 2, 3, 4, 6, 9)) assertEquals(1, layout.points.getValue(id).count)
        val detailed = TreeLayout.build(tree, TreeDetail.ALL)
        assertEquals(tree.nodes.size, detailed.rows.sumOf { it.size })
        for (row in detailed.rows) assertEquals(row.size, row.distinctBy { it.column }.size)
    }

    /**
     * Checks that the rightmost lane stays clear of the camera controls
     */
    @Test
    fun `fitting wide trees leaves every lane reachable beside the controls`() = runTest {
        val history = GameHistory(blank)
        for (i in 1..6) {
            history.select(0)
            history.record(note(i))
            history.record(blank)
        }
        val tree = history.snapshot()
        val camera = TreeCamera(tree, IntSize(340, 380), 1f, this, tree.currentId)
        camera.fit()
        for (point in camera.layout.points.values) {
            val screen = camera.screen(point)
            assertTrue(screen.x in 20f..270f)
            assertTrue(screen.y in 20f..360f)
            assertEquals(point, camera.hit(screen))
        }
    }

    /**
     * Checks hit testing across a zoom level change followed by a drag
     */
    @Test
    fun `pinch keeps the touched branch point in place when a run expands`() = runTest {
        val history = GameHistory(blank)
        repeat(30) { history.record(note(1 + it % 6)) }
        history.bookmark(20, "Explore")
        val camera = TreeCamera(history.snapshot(), IntSize(400, 450), 1f, this, 20)
        val anchor = camera.screen(camera.layout.points.getValue(20))
        assertTrue(camera.layout.points.getValue(10).count > 1)
        camera.transform(anchor, Offset.Zero, 1.3f)
        assertEquals(1, camera.layout.points.getValue(10).count)
        assertEquals(20, camera.hit(anchor)?.id)
        camera.transform(anchor, Offset(0f, 100f), 1f)
        assertEquals(19, camera.hit(anchor)?.id)
    }

    /**
     * Exercises layout and expansion of a ten-thousand-move path without recursion
     */
    @Test
    fun `long games collapse without recursion and can expand to any individual move`() {
        val history = GameHistory(blank)
        repeat(10_000) { history.record(if (it % 2 == 0) note(4) else blank) }
        val tree = history.snapshot()
        val compact = TreeLayout.build(tree, TreeDetail.OVERVIEW)
        assertEquals(3, compact.rows.size)
        assertEquals(9999, compact.points.getValue(42).count)
        val detailed = TreeLayout.build(tree, TreeDetail.ALL)
        assertEquals(10_001, detailed.rows.size)
        assertEquals(42, detailed.points.getValue(42).row)
    }
}
