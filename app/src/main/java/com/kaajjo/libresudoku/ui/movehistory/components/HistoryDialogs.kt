package com.kaajjo.libresudoku.ui.movehistory.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.history.MoveNode
import com.kaajjo.libresudoku.ui.movehistory.moveTitle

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
