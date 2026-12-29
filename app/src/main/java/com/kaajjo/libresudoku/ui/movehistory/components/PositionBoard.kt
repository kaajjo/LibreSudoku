package com.kaajjo.libresudoku.ui.movehistory.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.ui.components.board.Board

@Composable
internal fun PositionBoard(
    position: Position,
    clues: List<List<Cell>>,
    cages: List<Cage>,
    changes: List<Int>,
    onPreview: () -> Unit,
    modifier: Modifier = Modifier,
    other: Position? = null
) {
    val board = remember(position, clues) { position.board(clues) }
    val notes = remember(position) { position.notes() }
    val uniqueNotes = remember(notes, other) {
        if (other == null) emptyList() else notes.filter {
            other.mask(it.row * position.size + it.col) and (1 shl (it.value - 1)) == 0
        }
    }
    val description = stringResource(R.string.move_history_preview)
    Box(modifier.aspectRatio(1f).semantics { contentDescription = description }.clickable(onClick = onPreview)) {
        Board(
            board = board, notes = notes, selectedCell = Cell(-1, -1), cages = cages, enabled = false,
            cellsToHighlight = changes.map { board[it / position.size][it % position.size] },
            notesToHighlight = uniqueNotes,
            onClick = { onPreview() }
        )
    }
}
