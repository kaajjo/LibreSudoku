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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.kaajjo.libresudoku.ui.movehistory.HistoryScreenState.Overlay
import com.kaajjo.libresudoku.ui.movehistory.components.BookmarkDialog
import com.kaajjo.libresudoku.ui.movehistory.components.DeleteBranchDialog
import com.kaajjo.libresudoku.ui.movehistory.components.HistoryInspector
import com.kaajjo.libresudoku.ui.movehistory.components.MoveList
import com.kaajjo.libresudoku.ui.movehistory.components.PositionDialog
import com.kaajjo.libresudoku.ui.movehistory.graph.HistoryCanvas
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HistoryScreen(
    tree: HistoryTree,
    board: List<List<Cell>>,
    cages: List<Cage>,
    solution: List<List<Cell>>?,
    onClose: () -> Unit,
    actions: HistoryActions? = null
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val state = rememberSaveable(tree.currentId, saver = HistoryScreenState.Saver) {
        HistoryScreenState(tree.currentId)
    }
    val selected = state.selectedId
    val node = tree.nodes.getValue(selected)
    val reference = state.pinnedId?.let(tree.nodes::get)
    val active = remember(tree) { tree.pathTo(tree.currentId).toSet() }
    val canDelete = actions != null && selected !in active && reference == null
    val clues = remember(board) { board.map { row -> row.map { if (it.locked) it else it.copy(value = 0) } } }

    val back = { state.back(onClose) }
    BackHandler(onBack = back)
    LaunchedEffect(state, state.playing) { state.replay(tree) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.move_history_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = back) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.nav_back))
                    }
                },
                actions = {
                    IconButton(onClick = { state.show(Overlay.LIST) }) {
                        Icon(Icons.AutoMirrored.Rounded.List, stringResource(R.string.move_history_list))
                    }
                    if (solution != null || canDelete) {
                        IconButton(onClick = { state.show(Overlay.MENU) }) {
                            Icon(Icons.Rounded.MoreVert, stringResource(R.string.more_title))
                        }
                        DropdownMenu(expanded = state.overlay == Overlay.MENU, onDismissRequest = state::dismiss) {
                            if (solution != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.move_history_first_error)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ManageSearch, null) },
                                    onClick = {
                                        state.dismiss()
                                        val id = tree.firstMistake(selected, Position.capture(solution, emptyList()))
                                        if (id != null) state.select(id)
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
                                    onClick = { state.show(Overlay.DELETE) }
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
                    tree, selected, state.pinnedId, state::select,
                    onLongPress = {
                        state.select(it)
                        state.show(if (actions == null || reference != null) Overlay.PREVIEW else Overlay.BOOKMARK)
                    },
                    modifier
                )
            }
            val inspector: @Composable (Modifier) -> Unit = { modifier ->
                HistoryInspector(
                    tree, node, reference, clues, cages, state.playing, actions != null, inspectorHeight,
                    onSelect = state::select,
                    onPlay = state::togglePlayback,
                    onBookmark = { state.show(Overlay.BOOKMARK) },
                    onCompare = state::toggleComparison,
                    onPreview = { state.show(Overlay.PREVIEW, it) },
                    onJump = { actions?.onJump?.invoke(selected) },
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

    when (state.overlay) {
        Overlay.LIST -> MoveList(tree, selected, onDismiss = state::dismiss) {
            state.select(it)
            state.dismiss()
        }
        Overlay.BOOKMARK -> BookmarkDialog(node, onDismiss = state::dismiss) { title ->
            actions?.onBookmark?.invoke(selected, title)
            state.dismiss()
        }
        Overlay.DELETE -> DeleteBranchDialog(selected, onDismiss = state::dismiss) {
            state.select(node.parent ?: tree.currentId)
            state.dismiss()
            actions?.onDelete?.invoke(selected)
        }
        Overlay.PREVIEW -> PositionDialog(tree, node, reference, state.zoomedId, clues, cages, state::dismiss)
        Overlay.MENU, null -> Unit
    }
}
