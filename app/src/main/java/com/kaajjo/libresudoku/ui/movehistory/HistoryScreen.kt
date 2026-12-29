package com.kaajjo.libresudoku.ui.movehistory

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.ManageSearch
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cage
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.history.HistoryTree
import com.kaajjo.libresudoku.core.history.Position
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.movehistory.components.BookmarkDialog
import com.kaajjo.libresudoku.ui.movehistory.components.DeleteBranchDialog
import com.kaajjo.libresudoku.ui.movehistory.components.HistoryInspector
import com.kaajjo.libresudoku.ui.movehistory.components.MoveList
import com.kaajjo.libresudoku.ui.movehistory.components.PositionDialog
import com.kaajjo.libresudoku.ui.movehistory.graph.HistoryCanvas
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Overlays that leave the played position unchanged
 */
private enum class HistoryDialog {
    /**
     * Browse moves by branch, bookmark or applied hint
     */
    LIST,

    /**
     * Name, rename or remove a bookmark
     */
    BOOKMARK,

    /**
     * Confirm deletion of an inactive branch
     */
    DELETE,

    /**
     * Inspect a larger board and individual cell changes
     */
    PREVIEW
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryScreen(
    tree: HistoryTree,
    board: List<List<Cell>>,
    cages: List<Cage>,
    solution: List<List<Cell>>?,
    onClose: () -> Unit,
    edit: ((GameUiEvent) -> Unit)? = null
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var selected by rememberSaveable { mutableIntStateOf(tree.currentId) }
    var pinned by rememberSaveable { mutableStateOf<Int?>(null) }
    var dialog by rememberSaveable { mutableStateOf<HistoryDialog?>(null) }
    var menu by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var zoomed by rememberSaveable { mutableIntStateOf(selected) }
    val node = tree.nodes.getValue(selected)
    val reference = pinned?.let(tree.nodes::get)
    val active = remember(tree) { tree.pathTo(tree.currentId).toSet() }
    val canDelete = edit != null && selected !in active && reference == null
    val clues = remember(board) { board.map { row -> row.map { if (it.locked) it else it.copy(value = 0) } } }

    fun select(id: Int) {
        playing = false
        selected = id
    }

    fun back() {
        when {
            playing -> playing = false
            pinned != null -> pinned = null
            else -> onClose()
        }
    }

    BackHandler { back() }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        val path = if (node.preferredChild == null) tree.pathTo(selected)
            else generateSequence(selected) { tree.nodes.getValue(it).preferredChild }.toList()
        for (move in path) {
            selected = move
            delay(700)
        }
        playing = false
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.move_history_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = ::back) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.nav_back))
                    }
                },
                actions = {
                    IconButton(onClick = {
                        playing = false
                        dialog = HistoryDialog.LIST
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.List, stringResource(R.string.move_history_list))
                    }
                    if (solution != null || canDelete) {
                        IconButton(onClick = {
                            playing = false
                            menu = true
                        }) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_title))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (solution != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_history_first_error)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ManageSearch, null) },
                                    onClick = {
                                        menu = false
                                        val id = tree.firstMistake(selected, Position.capture(solution, emptyList()))
                                        if (id != null) select(id)
                                        val message = if (id == null) R.string.move_history_no_error
                                            else R.string.move_history_error_found
                                        scope.launch {
                                            snackbar.currentSnackbarData?.dismiss()
                                            snackbar.showSnackbar(resources.getString(message))
                                        }
                                    }
                                )
                            }
                            if (canDelete) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_history_delete)) },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                                    onClick = {
                                        menu = false
                                        dialog = HistoryDialog.DELETE
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val side = maxWidth >= 640.dp && maxWidth > maxHeight * 0.88f
            val inspectorHeight = if (side) maxHeight else maxHeight * 0.56f
            val graph: @Composable (Modifier) -> Unit = { modifier ->
                HistoryCanvas(
                    tree, selected, pinned, ::select,
                    onLongPress = {
                        select(it)
                        zoomed = it
                        dialog = if (edit == null || reference != null) HistoryDialog.PREVIEW else HistoryDialog.BOOKMARK
                    },
                    modifier
                )
            }
            val inspector: @Composable (Modifier) -> Unit = { modifier ->
                HistoryInspector(
                    tree, node, reference, clues, cages, playing, edit != null, inspectorHeight,
                    onSelect = ::select,
                    onPlay = { playing = !playing },
                    onBookmark = {
                        playing = false
                        dialog = HistoryDialog.BOOKMARK
                    },
                    onCompare = {
                        playing = false
                        pinned = if (reference == null) selected else null
                    },
                    onPreview = {
                        playing = false
                        zoomed = it
                        dialog = HistoryDialog.PREVIEW
                    },
                    onJump = { edit?.invoke(GameUiEvent.JumpToMove(selected)) },
                    modifier = modifier
                )
            }
            if (side) {
                val width = (maxWidth * 0.44f).coerceIn(304.dp, 440.dp)
                Row {
                    graph(Modifier.weight(1f).fillMaxHeight())
                    inspector(Modifier.width(width).fillMaxHeight())
                }
            } else {
                Column {
                    graph(Modifier.weight(1f).fillMaxWidth())
                    inspector(Modifier.fillMaxWidth().heightIn(max = inspectorHeight))
                }
            }
        }
    }

    val dismiss = { dialog = null }
    when (dialog) {
        HistoryDialog.LIST -> MoveList(tree, selected, onDismiss = dismiss) {
            select(it)
            dismiss()
        }
        HistoryDialog.BOOKMARK -> BookmarkDialog(node, onDismiss = dismiss) { title ->
            edit?.invoke(GameUiEvent.BookmarkMove(selected, title))
            dismiss()
        }
        HistoryDialog.DELETE -> DeleteBranchDialog(selected, onDismiss = dismiss) {
            val id = selected
            select(node.parent ?: tree.currentId)
            edit?.invoke(GameUiEvent.DeleteBranch(id))
            dismiss()
        }
        HistoryDialog.PREVIEW -> PositionDialog(tree, node, reference, zoomed, clues, cages, dismiss)
        null -> Unit
    }
}
