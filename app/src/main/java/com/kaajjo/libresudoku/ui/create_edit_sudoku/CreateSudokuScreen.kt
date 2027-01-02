package com.kaajjo.libresudoku.ui.create_edit_sudoku

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.GameDifficulty
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
import com.kaajjo.libresudoku.ui.components.board.Board
import com.kaajjo.libresudoku.ui.game.components.ControlToolbar
import com.kaajjo.libresudoku.ui.game.components.DefaultGameKeyboard
import com.kaajjo.libresudoku.ui.game.components.GameBoardLayout
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import com.kaajjo.libresudoku.ui.game.components.ToolbarItem
import com.kaajjo.libresudoku.ui.util.ReverseArrangement
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator

@Destination(
    style = AnimatedNavigation::class,
    navArgsDelegate = CreateSudokuScreenNavArgs::class
)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSudokuScreen(
    viewModel: CreateSudokuViewModel = hiltViewModel(),
    navigator: DestinationsNavigator
) {
    var importStringDialog by remember { mutableStateOf(false) }
    val saveState by viewModel.saveState.collectAsStateWithLifecycle()
    val isSaving = saveState == EditorSaveState.Saving
    LaunchedEffect(saveState) {
        if (saveState == EditorSaveState.Saved) navigator.popBackStack()
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (viewModel.gameUid == -1L)
                            stringResource(R.string.create_sudoku_title)
                        else
                            stringResource(R.string.edit_sudoku)
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { navigator.popBackStack() }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_round_arrow_back_24),
                            contentDescription = null
                        )
                    }
                },
                actions = {
                    var showMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(enabled = !isSaving, onClick = { showMenu = !showMenu }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = null
                            )
                        }
                        MaterialTheme(shapes = MaterialTheme.shapes.copy(extraSmall = MaterialTheme.shapes.large)) {
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(stringResource(R.string.create_set_from_string))
                                    },
                                    onClick = {
                                        importStringDialog = true
                                        showMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        val highlightIdentical by viewModel.highlightIdentical.collectAsState(initial = PreferencesConstants.DEFAULT_HIGHLIGHT_IDENTICAL)
        val funKeyboardOverNum by viewModel.funKeyboardOverNum.collectAsStateWithLifecycle(
            initialValue = PreferencesConstants.DEFAULT_FUN_KEYBOARD_OVER_NUM
        )
        val panelPosition by viewModel.controlPanelPosition.collectAsStateWithLifecycle(
            initialValue = PreferencesConstants.DEFAULT_CONTROL_PANEL_POSITION
        )
        val panelScale by viewModel.controlPanelScale.collectAsStateWithLifecycle(
            initialValue = PreferencesConstants.DEFAULT_CONTROL_PANEL_SCALE
        )
        val scale = panelScale / 100f

        GameBoardLayout(
            boardSize = viewModel.gameType.size,
            modifier = Modifier.padding(paddingValues),
            panelPosition = panelPosition,
            panelScale = scale,
            header = {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row {
                        Box {
                            var difficultyMenu by remember { mutableStateOf(false) }
                            val dropDownIconRotation by animateFloatAsState(if (difficultyMenu) 180f else 0f)
                            TextButton(
                                enabled = !isSaving,
                                onClick = { difficultyMenu = !difficultyMenu }
                            ) {
                                Text(stringResource(viewModel.gameDifficulty.resName))
                                Icon(
                                    modifier = Modifier.rotate(dropDownIconRotation),
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = null
                                )
                            }
                            DifficultyMenu(
                                expanded = difficultyMenu,
                                onDismissRequest = { difficultyMenu = false },
                                onClick = {
                                    viewModel.changeGameDifficulty(it)
                                }
                            )
                        }
                        // allow changing a game type only when creating a new sudoku
                        if (viewModel.gameUid == -1L) {
                            Box {
                                var gameTypeMenuExpanded by remember { mutableStateOf(false) }
                                val dropDownIconRotation by animateFloatAsState(if (gameTypeMenuExpanded) 180f else 0f)
                                TextButton(
                                    enabled = !isSaving,
                                    onClick = { gameTypeMenuExpanded = !gameTypeMenuExpanded }
                                ) {
                                    Text(stringResource(viewModel.gameType.resName))
                                    Icon(
                                        modifier = Modifier.rotate(dropDownIconRotation),
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = null
                                    )
                                }
                                GameTypeMenu(
                                    expanded = gameTypeMenuExpanded,
                                    onDismissRequest = { gameTypeMenuExpanded = false },
                                    onClick = {
                                        viewModel.changeGameType(it)
                                    }
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        enabled = !isSaving && viewModel.gameBoard.any { row -> row.any { it.value != 0 } },
                        onClick = viewModel::saveGame
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.action_save))
                        }
                    }
                }
            },
            board = {
                Board(
                    size = viewModel.gameType.size,
                    board = viewModel.gameBoard,
                    selectedCell = viewModel.currCell,
                    onClick = { cell ->
                        viewModel.processInput(cell = cell)
                    },
                    identicalNumbersHighlight = highlightIdentical
                )
            },
            panel = { beside ->
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = if (funKeyboardOverNum) ReverseArrangement else Arrangement.Top
                ) {
                    DefaultGameKeyboard(
                        size = viewModel.gameType.size,
                        remainingUses = null,
                        onClick = {
                            viewModel.processInputKeyboard(number = it)
                        },
                        onLongClick = {
                            viewModel.processInputKeyboard(
                                number = it,
                                longTap = true
                            )
                        },
                        selected = viewModel.digitFirstNumber,
                        scale = scale,
                        allowGrid = beside
                    )
                    ControlToolbar(beside) {
                        ToolbarItem(
                            modifier = Modifier.weight(0.5f),
                            painter = painterResource(R.drawable.ic_round_undo_24),
                            scale = scale,
                            onClick = { viewModel.toolbarClick(ToolBarItem.Undo) }
                        )

                        ToolbarItem(
                            modifier = Modifier.weight(0.5f),
                            painter = rememberVectorPainter(Icons.AutoMirrored.Rounded.Redo),
                            scale = scale,
                            onClick = { viewModel.toolbarClick(ToolBarItem.Redo) }
                        )

                        ToolbarItem(
                            modifier = Modifier.weight(1f),
                            painter = painterResource(R.drawable.ic_eraser_24),
                            scale = scale,
                            onClick = {
                                viewModel.toolbarClick(ToolBarItem.Remove)
                            }
                        )
                    }
                }
            }
        )

        if (importStringDialog) {
            ImportStringSudokuDialog(
                textValue = viewModel.importStringValue,
                onTextChange = {
                    viewModel.importStringValue = it
                    viewModel.importTextFieldError = false
                },
                isError = viewModel.importTextFieldError,
                onConfirm = {
                    viewModel.setFromString(viewModel.importStringValue.trim()).also {
                        viewModel.importTextFieldError = !it
                        if (it) {
                            importStringDialog = false
                            viewModel.importStringValue = ""
                        }
                    }
                },
                onDismiss = { importStringDialog = false }
            )
        }

        (saveState as? EditorSaveState.Failed)?.error?.let { error ->
            AlertDialog(
                onDismissRequest = viewModel::dismissSaveError,
                title = if (error.canRetry) null else {
                    { Text(stringResource(R.string.create_incorrect_puzzle)) }
                },
                text = { Text(stringResource(error.message)) },
                confirmButton = {
                    if (error.canRetry) {
                        TextButton(onClick = viewModel::saveGame) {
                            Text(stringResource(R.string.action_retry))
                        }
                    } else {
                        TextButton(onClick = viewModel::dismissSaveError) {
                            Text(stringResource(R.string.dialog_ok))
                        }
                    }
                },
                dismissButton = {
                    if (error.canRetry) {
                        TextButton(onClick = viewModel::dismissSaveError) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun GameTypeMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    types: List<GameType> = listOf(
        GameType.Default9x9,
        GameType.Default6x6,
        GameType.Default12x12,
    ),
    onClick: (GameType) -> Unit
) {
    MaterialTheme(shapes = MaterialTheme.shapes.copy(extraSmall = MaterialTheme.shapes.large)) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest
        ) {
            types.forEach {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(it.resName))
                    },
                    onClick = {
                        onClick(it)
                        onDismissRequest()
                    }
                )
            }
        }
    }
}

@Composable
private fun ImportStringSudokuDialog(
    textValue: String,
    onTextChange: (String) -> Unit,
    isError: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = FocusRequester()
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    AlertDialog(
        title = { Text(stringResource(R.string.create_set_from_string)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.create_from_string_text))
                OutlinedTextField(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .focusRequester(focusRequester),
                    value = textValue,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onConfirm() }
                    ),
                    isError = isError,
                    onValueChange = onTextChange,
                    label = { Text(stringResource(R.string.create_from_string_hint)) }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.create_import_set))
            }
        }
    )
}

@Composable
fun DifficultyMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    difficulties: List<GameDifficulty> = listOf(
        GameDifficulty.Easy,
        GameDifficulty.Moderate,
        GameDifficulty.Hard,
        GameDifficulty.Challenge,
        GameDifficulty.Custom,
    ),
    onClick: (GameDifficulty) -> Unit
) {
    MaterialTheme(shapes = MaterialTheme.shapes.copy(extraSmall = MaterialTheme.shapes.large)) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest
        ) {
            difficulties.forEach {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(it.resName))
                    },
                    onClick = {
                        onClick(it)
                        onDismissRequest()
                    }
                )
            }
        }
    }
}