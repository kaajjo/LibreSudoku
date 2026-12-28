package com.kaajjo.libresudoku.ui.game.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.ui.components.board.Board
import com.kaajjo.libresudoku.ui.components.board.digitLabel

@Composable
internal fun HistoryInspector(
    tree: HistoryTree,
    node: MoveNode,
    reference: MoveNode?,
    clues: List<List<Cell>>,
    cages: List<Cage>,
    playing: Boolean,
    editable: Boolean,
    availableHeight: Dp,
    onSelect: (Int) -> Unit,
    onPlay: () -> Unit,
    onBookmark: () -> Unit,
    onCompare: () -> Unit,
    onPreview: (Int) -> Unit,
    onJump: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resources = LocalResources.current
    val before = reference ?: node.parent?.let(tree.nodes::get)
    val changes = remember(node, before) { before?.position?.differences(node.position).orEmpty() }
    val controls: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            IconButton(onClick = { node.parent?.let(onSelect) }, enabled = node.parent != null) {
                Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.move_history_previous))
            }
            FilledTonalIconButton(onClick = onPlay, enabled = tree.nodes.size > 1) {
                if (playing) Icon(Icons.Rounded.Pause, stringResource(R.string.move_history_pause))
                else Icon(Icons.Rounded.PlayArrow, stringResource(R.string.move_history_play))
            }
            IconButton(onClick = { node.preferredChild?.let(onSelect) }, enabled = node.preferredChild != null) {
                Icon(Icons.Rounded.SkipNext, stringResource(R.string.move_history_next))
            }
        }
    }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        if (reference == null) {
            val info: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        node.bookmark ?: resources.moveTitle(node.id),
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    if (editable) {
                        IconButton(onClick = onBookmark) {
                            if (node.bookmark == null) {
                                Icon(Icons.Rounded.BookmarkBorder, stringResource(R.string.move_history_add_bookmark))
                            } else {
                                Icon(Icons.Rounded.Bookmark, stringResource(R.string.move_history_edit_bookmark))
                            }
                        }
                    }
                }
                if (node.id != 0 || node.bookmark != null) {
                    Text(
                        resources.describeMove(tree, node),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                }
                controls()
            }
            if (availableHeight >= 560.dp) {
                PositionBoard(node.position, clues, cages, changes, { onPreview(node.id) }, Modifier.widthIn(max = 316.dp))
                info()
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val width = (maxWidth * 0.44f).coerceAtMost(212.dp)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PositionBoard(node.position, clues, cages, changes, { onPreview(node.id) }, Modifier.size(width))
                        Column(Modifier.weight(1f)) { info() }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onCompare, modifier = Modifier.weight(1f), enabled = tree.nodes.size > 1,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Rounded.Compare, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.move_history_compare), Modifier.padding(start = 6.dp))
                }
                if (editable) {
                    Button(
                        onClick = onJump, modifier = Modifier.weight(1f),
                        enabled = node.id != tree.currentId && !playing
                    ) {
                        Text(stringResource(R.string.move_history_jump))
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val text = when {
                    reference.id == node.id -> stringResource(R.string.move_history_compare_pick)
                    changes.isEmpty() -> stringResource(R.string.move_history_same)
                    else -> stringResource(R.string.move_history_differences, changes.size)
                }
                Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(onClick = onCompare) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.move_history_compare_exit))
                }
            }
            val pairWidth = ((availableHeight - 160.dp) * 2).coerceIn(200.dp, 500.dp)
            Row(Modifier.widthIn(max = pairWidth), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (move in listOf(reference, node)) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(resources.moveTitle(move.id), style = MaterialTheme.typography.labelLarge)
                        val other = if (move == node) reference else node
                        PositionBoard(move.position, clues, cages, changes, { onPreview(move.id) }, other = other.position)
                    }
                }
            }
            controls()
        }
    }
}

@Composable
private fun PositionBoard(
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

@Composable
internal fun PositionDialog(
    tree: HistoryTree,
    node: MoveNode,
    reference: MoveNode?,
    initial: Int,
    clues: List<List<Cell>>,
    cages: List<Cage>,
    onDismiss: () -> Unit
) {
    val resources = LocalResources.current
    var zoomed by rememberSaveable { mutableIntStateOf(initial) }
    val active = tree.nodes.getValue(zoomed)
    val other = if (active == node) reference else node
    val before = reference ?: node.parent?.let(tree.nodes::get)
    val changes = before?.position?.differences(node.position).orEmpty()
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(active.bookmark ?: resources.moveTitle(active.id), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium)
                    if (other != null && other.id != zoomed) {
                        TextButton(onClick = { zoomed = other.id }) {
                            Text(resources.moveTitle(other.id))
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.move_history_close))
                    }
                }
                PositionBoard(active.position, clues, cages, changes, onDismiss, other = other?.position)
                Text(resources.describeMove(tree, active), Modifier.padding(vertical = 8.dp))
                if (before != null) {
                    if (reference != null) {
                        Text("${resources.moveTitle(reference.id)} → ${resources.moveTitle(node.id)}",
                            style = MaterialTheme.typography.titleSmall)
                    }
                    for (i in changes) {
                        val n = node.position.size
                        val cell = "R${i / n + 1}C${i % n + 1}"
                        Text("$cell    ${before.position.cellText(i)}  →  ${node.position.cellText(i)}",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

private fun Position.cellText(i: Int): String {
    if (value(i) != 0) return digitLabel(value(i))
    val digits = (1..size).filter { mask(i) and (1 shl (it - 1)) != 0 }
    return if (digits.isEmpty()) "·" else digits.joinToString(" ", "(", ")", transform = ::digitLabel)
}
