package com.kaajjo.libresudoku.core.hint

import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.generator.rating.Candidate
import com.kaajjo.libresudoku.core.generator.rating.EvaluationLimits
import com.kaajjo.libresudoku.core.hint.CageConflict.Reason
import com.kaajjo.libresudoku.core.qqwing.Cage
import com.kaajjo.libresudoku.core.qqwing.GameType
import com.kaajjo.libresudoku.core.utils.SudokuParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException

class CageConflictTest {
    private val type = GameType.Killer6x6
    private val board = List(6) { r -> List(6) { c -> Cell(r, c) } }
    private val solved = SudokuParser().parseBoard("123456456123234561561234345612612345", type)
    private val engine = SmartHintEngine()
    private val first = Cage(sum = 6, cells = board[0].take(3))

    private fun correction(vararg cages: Cage) =
        engine.find(type, board, solved, cages = cages.toList()) as SmartHint.Correction

    @Test
    fun twoCellsCanRepeatInsideACageWithoutSharingARowColumnOrBox() {
        val cage = Cage(sum = 10, cells = listOf(board[0][0], board[1][0], board[2][0], board[2][1]))
        board[0][0].value = 3
        board[2][1].value = 3
        val hint = correction(cage)
        assertTrue(hint.conflicts.isEmpty())
        assertEquals(Reason.Duplicate(13), hint.cage?.reason)
        assertNull(hint.refutation)
        assertEquals(Candidate(0, 3), hint.wrong)
    }

    @Test
    fun smallestAndLargestSumsUseDifferentUnusedNumbers() {
        board[0][0].value = 4
        assertEquals(Reason.OutsideRange(listOf(1, 2)), correction(first).cage?.reason)
        board[0][1].value = 2
        assertEquals(Reason.OutsideRange(listOf(1)), correction(first).cage?.reason)
        board[0][2].value = 3
        assertEquals(Reason.WrongTotal, correction(first).cage?.reason)

        board[0].forEach { it.value = 0 }
        board[0][3].value = 1
        val last = Cage(sum = 15, cells = board[0].drop(3))
        assertEquals(Reason.OutsideRange(listOf(5, 6)), correction(last).cage?.reason)
        board[0][5].value = 6
        assertEquals(Reason.OutsideRange(listOf(5)), correction(last).cage?.reason)
    }

    @Test
    fun aPlausibleSumCanStillBeImpossibleAtTheRemainingPosition() {
        val pair = Cage(sum = 3, cells = board[0].take(2))
        board[0][0].value = 2
        assertNull(correction(pair).cage)
        board[5][1].value = 1
        assertEquals(Reason.LastBlocked(1, 31), correction(pair).cage?.reason)
        board[3][2].value = 1
        val reason = correction(first).cage?.reason as Reason.NoAssignment
        assertEquals((1..2).flatMap { c -> (3..6).map { Candidate(c, it) } }.toSet(), reason.candidates)
        val bounded = SmartHintEngine(EvaluationLimits(maxOperations = 1))
        val partial = bounded.find(type, board, solved, cages = listOf(first)) as SmartHint.Correction
        assertNull(partial.cage)
        assertNull(partial.refutation)
        var calls = 0
        assertThrows(CancellationException::class.java) {
            engine.find(type, board, solved, cages = listOf(first)) {
                if (++calls == 2) throw CancellationException()
            }
        }
    }

    @Test
    fun aCageProofRequiresReliableEvidenceAndEnabledMistakeDetection() {
        board[0][0].value = 4
        assertNull(correction(first.copy(sum = 5)).cage)
        assertNull(correction(first, first).cage)
        val classic = engine.find(GameType.Default6x6, board, solved, cages = listOf(first))
        assertNull((classic as SmartHint.Correction).cage)
        val disabled = HintSettings(checkWrongValue = false)
        assertEquals(SmartHint.Unavailable.CHECK_ENTRIES,
            engine.find(type, board, solved, cages = listOf(first), settings = disabled))
        board[0][2].value = 5
        assertNull(correction(first).cage)
        board[0][0].locked = true
        assertEquals(SmartHint.Unavailable.INVALID, engine.find(type, board, solved, cages = listOf(first)))
    }
}
