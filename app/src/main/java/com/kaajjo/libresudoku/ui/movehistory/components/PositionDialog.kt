package com.kaajjo.libresudoku.ui.movehistory.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.ui.components.board.digitLabel
import com.kaajjo.libresudoku.ui.movehistory.describeMove
import com.kaajjo.libresudoku.ui.movehistory.moveTitle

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
