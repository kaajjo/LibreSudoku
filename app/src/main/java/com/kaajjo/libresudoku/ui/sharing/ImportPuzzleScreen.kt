package com.kaajjo.libresudoku.ui.sharing

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.destinations.ExploreFolderScreenDestination
import com.kaajjo.libresudoku.destinations.GameScreenDestination
import com.kaajjo.libresudoku.destinations.ImportPuzzleScreenDestination
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
import com.kaajjo.libresudoku.ui.components.NewGameConfirmation
import com.kaajjo.libresudoku.ui.components.board.Board
import com.kaajjo.libresudoku.ui.components.scrollUnderTopBar
import com.kaajjo.libresudoku.ui.components.transparentTopBarColors
import com.kaajjo.libresudoku.ui.sharing.models.FolderDialog
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiEvent
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiSideEffect
import com.kaajjo.libresudoku.ui.sharing.models.ImportPuzzleUiState
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator

@Destination(
    style = AnimatedNavigation::class,
    navArgsDelegate = ImportPuzzleScreenNavArgs::class
)
@Composable
fun ImportPuzzleScreen(
    navigator: DestinationsNavigator,
    viewModel: ImportPuzzleViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    LaunchedEffect(viewModel, lifecycleOwner, navigator, context) {
        viewModel.effect
            .flowWithLifecycle(lifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .collect { effect ->
                val destination = when (effect) {
                    ImportPuzzleUiSideEffect.NavigateBack -> {
                        navigator.popBackStack()
                        return@collect
                    }
                    is ImportPuzzleUiSideEffect.OpenGame -> {
                        GameScreenDestination(effect.uid)
                    }
                    is ImportPuzzleUiSideEffect.OpenFolder -> {
                        Toast.makeText(context, R.string.puzzle_folder_saved, Toast.LENGTH_SHORT).show()
                        ExploreFolderScreenDestination(effect.folderId)
                    }
                }
                navigator.navigate(destination) {
                    popUpTo(ImportPuzzleScreenDestination) { inclusive = true }
                }
            }
    }

    BackHandler { viewModel.sendEvent(ImportPuzzleUiEvent.NavigateBack) }

    var confirmStart by rememberSaveable { mutableStateOf(false) }
    ImportPuzzleScreenContent(
        uiState = uiState,
        onEvent = {
            if (it == ImportPuzzleUiEvent.StartGame) confirmStart = true
            else viewModel.sendEvent(it)
        }
    )
    if (confirmStart && uiState.preview != null) {
        NewGameConfirmation(
            streak = viewModel.winStreak,
            onStart = {
                confirmStart = false
                viewModel.sendEvent(ImportPuzzleUiEvent.StartGame)
            },
            onDismiss = { confirmStart = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportPuzzleScreenContent(
    uiState: ImportPuzzleUiState,
    onEvent: (ImportPuzzleUiEvent) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                colors = transparentTopBarColors(),
                title = { Text(stringResource(R.string.puzzle_shared)) },
                navigationIcon = {
                    IconButton(
                        onClick = { onEvent(ImportPuzzleUiEvent.NavigateBack) },
                        enabled = !uiState.isSaving
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel))
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .scrollUnderTopBar(padding)
                    .padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    uiState.isChecking -> {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.puzzle_checking))
                    }
                    uiState.preview != null -> ImportPreview(uiState, onEvent)
                    else -> PastePuzzleLink(uiState.error, onEvent)
                }
            }
        }
    }

    uiState.folderDialog?.let { ChooseFolderDialog(it, onEvent) }
}

@Composable
private fun PastePuzzleLink(error: Int?, onEvent: (ImportPuzzleUiEvent) -> Unit) {
    val clipboard = LocalClipboardManager.current
    Icon(Icons.Rounded.QrCode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    error?.let { ErrorMessage(it) }
    Text(stringResource(R.string.puzzle_link_hint), textAlign = TextAlign.Center)
    Button(onClick = { onEvent(ImportPuzzleUiEvent.PasteLink(clipboard.getText()?.text)) }) {
        Text(stringResource(R.string.puzzle_paste))
    }
}

@Composable
private fun ImportPreview(uiState: ImportPuzzleUiState, onEvent: (ImportPuzzleUiEvent) -> Unit) {
    val preview = uiState.preview ?: return
    PuzzleDetails(preview.board)
    Board(
        board = preview.cells,
        notes = preview.progress?.notes,
        cages = preview.cages,
        selectedCell = Cell(-1, -1),
        onClick = {},
        enabled = false
    )
    uiState.error?.let { ErrorMessage(it) }
    val shared = preview.progress != null
    if (shared) {
        val label = if (preview.isSolved) R.string.puzzle_play_original else R.string.puzzle_play_position
        Button(onClick = { onEvent(ImportPuzzleUiEvent.StartGame) }, enabled = !uiState.isSaving) {
            Text(stringResource(label))
        }
        if (preview.resumeId != null) {
            FilledTonalButton(onClick = { onEvent(ImportPuzzleUiEvent.ContinueGame) }, enabled = !uiState.isSaving) {
                Text(stringResource(R.string.puzzle_continue_mine))
            }
        }
    } else if (preview.resumeId != null) {
        Text(stringResource(R.string.puzzle_existing), textAlign = TextAlign.Center)
        Button(onClick = { onEvent(ImportPuzzleUiEvent.ContinueGame) }, enabled = !uiState.isSaving) {
            Text(stringResource(R.string.action_continue))
        }
        FilledTonalButton(onClick = { onEvent(ImportPuzzleUiEvent.StartGame) }, enabled = !uiState.isSaving) {
            Text(stringResource(R.string.dialog_new_game_positive))
        }
    } else {
        Button(onClick = { onEvent(ImportPuzzleUiEvent.StartGame) }, enabled = !uiState.isSaving) {
            Text(stringResource(R.string.action_play))
        }
    }
    TextButton(onClick = { onEvent(ImportPuzzleUiEvent.ShowFolderDialog) }, enabled = !uiState.isSaving) {
        Text(stringResource(if (shared) R.string.puzzle_add_original else R.string.add_to_folder))
    }
}

@Composable
private fun ErrorMessage(message: Int) {
    Text(stringResource(message), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
}

@Composable
private fun ChooseFolderDialog(dialog: FolderDialog, onEvent: (ImportPuzzleUiEvent) -> Unit) {
    val onDismiss = { onEvent(ImportPuzzleUiEvent.DismissFolderDialog) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
        title = {
            val title = if (dialog is FolderDialog.Create) R.string.create_folder else R.string.add_to_folder
            Text(stringResource(title))
        },
        text = {
            when (dialog) {
                is FolderDialog.Create -> OutlinedTextField(
                    value = dialog.name,
                    onValueChange = { onEvent(ImportPuzzleUiEvent.ChangeFolderName(it)) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.create_folder_name)) }
                )
                is FolderDialog.Choose -> LazyColumn {
                    items(dialog.folders, key = { it.uid }) { folder ->
                        TextButton(
                            onClick = { onEvent(ImportPuzzleUiEvent.AddToFolder(folder.uid)) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(folder.name)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (dialog is FolderDialog.Create) {
                TextButton(
                    onClick = { onEvent(ImportPuzzleUiEvent.CreateFolder) },
                    enabled = dialog.name.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_create))
                }
            } else {
                TextButton(onClick = { onEvent(ImportPuzzleUiEvent.ShowCreateFolder) }) {
                    Text(stringResource(R.string.create_folder))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
