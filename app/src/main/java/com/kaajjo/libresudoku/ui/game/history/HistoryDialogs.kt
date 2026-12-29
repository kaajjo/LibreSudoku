package com.kaajjo.libresudoku.ui.game.history

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.history.MoveNode

/**
 * Subset of the chronological move list to display
 *
 * @property title label for the filter chip
 */
private enum class MoveFilter(@StringRes val title: Int) {
    /**
     * Every recorded position, including the root
     */
    ALL(R.string.move_history_all),

    /**
     * Forks and branch endpoints
     */
    BRANCHES(R.string.move_history_branches),

    /**
     * Positions named by the player
     */
    BOOKMARKS(R.string.move_history_bookmarks),

    /**
     * Applied hints, including reveals and corrections
     */
    HINTS(R.string.move_history_techniques)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MoveList(tree: HistoryTree, selected: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    val resources = LocalResources.current
    var filter by rememberSaveable { mutableStateOf(MoveFilter.ALL) }
    val moves = remember(filter, tree) {
        tree.nodes.values.filter { move ->
            when (filter) {
                MoveFilter.ALL -> true
                MoveFilter.BRANCHES -> tree.children[move.id]?.size != 1
                MoveFilter.BOOKMARKS -> move.bookmark != null
                MoveFilter.HINTS -> move.kind.isHint
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxHeight(0.82f)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (choice in MoveFilter.entries) {
                    FilterChip(
                        selected = filter == choice, onClick = { filter = choice },
                        label = { Text(stringResource(choice.title)) }
                    )
                }
            }
            if (moves.isEmpty()) {
                val empty = if (filter == MoveFilter.HINTS) R.string.move_history_empty_hints
                    else R.string.move_history_empty_bookmarks
                Text(stringResource(empty), Modifier.padding(16.dp))
            }
            key(filter) {
                val index = remember { moves.indexOfFirst { it.id == selected }.coerceAtLeast(0) }
                LazyColumn(state = rememberLazyListState(initialFirstVisibleItemIndex = index)) {
                    items(moves, key = { it.id }) { node ->
                        ListItem(
                            headlineContent = { Text(node.bookmark ?: resources.moveTitle(node.id)) },
                            supportingContent = { if (node.id > 0) Text(resources.describeMove(tree, node)) },
                            leadingContent = {
                                when {
                                    node.bookmark != null -> Icon(Icons.Rounded.Bookmark, null)
                                    node.kind.isHint -> Icon(Icons.Rounded.Lightbulb, null)
                                    else -> Text("#${node.id}", color = MaterialTheme.colorScheme.primary)
                                }
                            },
                            trailingContent = {
                                if (node.id == selected) Icon(Icons.Rounded.Check, null)
                            },
                            modifier = Modifier.clickable { onSelect(node.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BookmarkDialog(node: MoveNode, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    val resources = LocalResources.current
    var title by rememberSaveable(node.id) { mutableStateOf(node.bookmark ?: resources.moveTitle(node.id)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (node.bookmark == null) R.string.move_history_add_bookmark
                else R.string.move_history_edit_bookmark))
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= MoveNode.BOOKMARK_LIMIT) title = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.move_history_bookmark_name)) }
                )
                if (node.bookmark != null) {
                    TextButton(onClick = { onSave(null) }) { Text(stringResource(R.string.move_history_remove_bookmark)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(title) }, enabled = title.isNotBlank()) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
internal fun DeleteBranchDialog(id: Int, onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_history_delete)) },
        text = { Text(stringResource(R.string.move_history_delete_confirm, id)) },
        confirmButton = {
            TextButton(onClick = onDelete) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}
