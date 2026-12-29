package com.kaajjo.libresudoku.ui.game

import android.os.Build
import android.os.Build.VERSION.SDK_INT
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QrCode
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.GameStatus
import com.kaajjo.libresudoku.core.GameType
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.destinations.SettingsAdvancedHintScreenDestination
import com.kaajjo.libresudoku.destinations.SettingsCategoriesScreenDestination
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
import com.kaajjo.libresudoku.ui.components.board.Board
import com.kaajjo.libresudoku.ui.game.components.DefaultGameKeyboard
import com.kaajjo.libresudoku.ui.game.components.GameBoardLayout
import com.kaajjo.libresudoku.ui.game.components.GameMenu
import com.kaajjo.libresudoku.ui.game.components.NotesMenu
import com.kaajjo.libresudoku.ui.game.components.ToolBarItem
import com.kaajjo.libresudoku.ui.game.components.ToolbarItem
import com.kaajjo.libresudoku.ui.game.components.UndoRedoMenu
import com.kaajjo.libresudoku.ui.game.hint.SmartHintScreen
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.game.models.GameUiSideEffect
import com.kaajjo.libresudoku.ui.game.models.GameUiState
import com.kaajjo.libresudoku.ui.movehistory.HistoryActions
import com.kaajjo.libresudoku.ui.movehistory.HistoryScreen
import com.kaajjo.libresudoku.ui.onboarding.FirstGameDialog
import com.kaajjo.libresudoku.ui.sharing.SharePuzzleSheet
import com.kaajjo.libresudoku.ui.util.ReverseArrangement
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator

@Destination(
    style = AnimatedNavigation::class,
    navArgsDelegate = GameScreenNavArgs::class
)
@Composable
fun GameScreen(
    viewModel: GameViewModel = hiltViewModel(),
    navigator: DestinationsNavigator
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val localView = LocalView.current
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    var restartButtonAngle by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(viewModel, lifecycleOwner, navigator, clipboardManager, context, localView) {
        viewModel.effect
            .flowWithLifecycle(lifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .collect { effect ->
                when (effect) {
                    GameUiSideEffect.NavigateBack -> navigator.popBackStack()
                    GameUiSideEffect.OpenSettings -> navigator.navigate(
                        SettingsCategoriesScreenDestination(launchedFromGame = true)
                    )
                    GameUiSideEffect.OpenHintSettings -> navigator.navigate(
                        SettingsAdvancedHintScreenDestination
                    )
                    is GameUiSideEffect.CopyBoard -> {
                        clipboardManager.setText(AnnotatedString(effect.board))
                        if (SDK_INT < 33) {
                            Toast.makeText(
                                context,
                                R.string.export_string_state_copied,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    GameUiSideEffect.HapticFeedback -> {
                        localView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    GameUiSideEffect.GameRestarted -> restartButtonAngle -= 360f
                    GameUiSideEffect.SaveFailed -> Toast.makeText(
                        context,
                        R.string.game_save_error,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
    }

    OnLifecycleEvent { _, event ->
        when (event) {
            Lifecycle.Event.ON_RESUME -> viewModel.sendEvent(GameUiEvent.ScreenResumed)
            Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_DESTROY -> {
                viewModel.sendEvent(GameUiEvent.ScreenPaused)
            }
            else -> Unit
        }
    }
    DisposableEffect(viewModel) {
        onDispose { viewModel.sendEvent(GameUiEvent.ScreenPaused) }
    }

    if (uiState.settings.keepScreenOn) {
        KeepScreenOn()
    }

    BackHandler { viewModel.sendEvent(GameUiEvent.NavigateBack) }

    GameScreenContent(
        uiState = uiState,
        onEvent = viewModel::sendEvent,
        restartButtonAngle = restartButtonAngle
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GameScreenContent(
    uiState: GameUiState,
    onEvent: (GameUiEvent) -> Unit,
    restartButtonAngle: Float
) {
    if (uiState.history != null) {
        HistoryScreen(
            tree = uiState.history,
            board = uiState.gameBoard,
            cages = uiState.cages,
            solution = uiState.solvedBoard.takeIf { uiState.status.isFinished || !uiState.settings.disableHints },
            onClose = { onEvent(GameUiEvent.CloseHistory) },
            actions = if (uiState.status.isFinished) null else remember(onEvent) {
                HistoryActions(
                    onJump = { onEvent(GameUiEvent.JumpToMove(it)) },
                    onBookmark = { id, name -> onEvent(GameUiEvent.BookmarkMove(id, name)) },
                    onDelete = { onEvent(GameUiEvent.DeleteBranch(it)) }
                )
            }
        )
        return
    }
    if (uiState.hint != null) {
        SmartHintScreen(uiState, uiState.hint, onEvent)
        return
    }

    val settings = uiState.settings
    val restartButtonAnimation by animateFloatAsState(
        targetValue = restartButtonAngle,
        animationSpec = tween(durationMillis = 250),
        label = "restartButtonAnimation"
    )
    val showPauseOverlay = settings.timerEnabled && !uiState.gamePlaying && !uiState.status.isFinished
    val boardBlur by animateDpAsState(
        targetValue = if (showPauseOverlay) 10.dp else 0.dp,
        label = "Game board blur"
    )
    val boardScale by animateFloatAsState(
        targetValue = if (showPauseOverlay) 0.90f else 1f,
        label = "Game board scale"
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = {
                    IconButton(onClick = { onEvent(GameUiEvent.NavigateBack) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_round_arrow_back_24),
                            contentDescription = stringResource(R.string.nav_back)
                        )
                    }
                },
                actions = {
                    if (!uiState.isLoading && uiState.loadError == null) {
                        AnimatedVisibility(
                            visible = uiState.status.isFinished && uiState.status != GameStatus.WON
                        ) {
                            FilledTonalButton(onClick = { onEvent(GameUiEvent.ToggleSolution) }) {
                                AnimatedContent(
                                    targetState = uiState.showSolution,
                                    label = "Show solution/mine button"
                                ) { showSolution ->
                                    Text(
                                        stringResource(
                                            if (showSolution) R.string.action_show_mine_sudoku
                                            else R.string.action_show_solution
                                        )
                                    )
                                }
                            }
                        }
                        AnimatedVisibility(visible = settings.timerEnabled && !uiState.status.isFinished) {
                            val rotationAngle by animateFloatAsState(
                                targetValue = if (uiState.gamePlaying) 0f else 360f,
                                label = "Play/Pause game icon rotation"
                            )
                            IconButton(onClick = { onEvent(GameUiEvent.TogglePause) }) {
                                Icon(
                                    modifier = Modifier.rotate(rotationAngle),
                                    painter = painterResource(
                                        if (uiState.gamePlaying) R.drawable.ic_round_pause_24
                                        else R.drawable.ic_round_play_24
                                    ),
                                    contentDescription = null
                                )
                            }
                        }
                        AnimatedVisibility(visible = !uiState.status.isFinished) {
                            IconButton(onClick = { onEvent(GameUiEvent.ShowRestartDialog) }) {
                                Icon(
                                    modifier = Modifier.rotate(restartButtonAnimation),
                                    painter = painterResource(R.drawable.ic_round_replay_24),
                                    contentDescription = null
                                )
                            }
                        }
                        AnimatedVisibility(visible = !uiState.status.isFinished) {
                            Box {
                                IconButton(onClick = {
                                    onEvent(GameUiEvent.SetMenuVisible(!uiState.showMenu))
                                }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_title))
                                }
                                GameMenu(
                                    expanded = uiState.showMenu,
                                    historyEnabled = uiState.gamePlaying,
                                    onHistoryClick = { onEvent(GameUiEvent.OpenHistory) },
                                    onDismiss = { onEvent(GameUiEvent.SetMenuVisible(false)) },
                                    onGiveUpClick = { onEvent(GameUiEvent.ShowGiveUpDialog) },
                                    onSettingsClick = { onEvent(GameUiEvent.OpenSettings) },
                                    onExportClick = { onEvent(GameUiEvent.ExportBoard) },
                                    onShareClick = { onEvent(GameUiEvent.SetShareSheetVisible(true)) }
                                )
                            }
                        }
                        AnimatedVisibility(visible = uiState.status.isFinished) {
                            IconButton(onClick = { onEvent(GameUiEvent.OpenHistory) }) {
                                Icon(Icons.Rounded.AccountTree, stringResource(R.string.move_history_title))
                            }
                        }
                        AnimatedVisibility(visible = uiState.status.isFinished) {
                            IconButton(onClick = { onEvent(GameUiEvent.SetShareSheetVisible(true)) }) {
                                Icon(
                                    Icons.Rounded.QrCode,
                                    contentDescription = stringResource(R.string.share_qr_code)
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { scaffoldPaddings ->
        if (uiState.isLoading || uiState.loadError != null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(scaffoldPaddings),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator()
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val error = checkNotNull(uiState.loadError)
                        Text(stringResource(error.message), modifier = Modifier.padding(horizontal = 24.dp))
                        if (error.canRetry) {
                            TextButton(onClick = { onEvent(GameUiEvent.RetryLoading) }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                    }
                }
            }
            return@Scaffold
        }

        GameBoardLayout(
            boardSize = uiState.size,
            modifier = Modifier.padding(scaffoldPaddings),
            header = {
                AnimatedVisibility(visible = !uiState.status.isFinished) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TopBoardSection(stringResource(uiState.gameDifficulty.resName))
                        if (settings.mistakesLimit && settings.mistakesMethod != 0) {
                            TopBoardSection(
                                stringResource(
                                    R.string.mistakes_number_out_of,
                                    uiState.mistakesCount,
                                    PreferencesConstants.MISTAKES_LIMIT
                                )
                            )
                        }
                        AnimatedVisibility(visible = settings.timerEnabled || uiState.status.isFinished) {
                            TopBoardSection(uiState.timeText)
                        }
                    }
                }
            },
            board = {
                Column(modifier = Modifier.align(Alignment.Center)) {
                    AnimatedVisibility(
                        visible = showPauseOverlay,
                        enter = expandVertically(clip = false) + fadeIn(),
                        exit = shrinkVertically(clip = false) + fadeOut()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp).shadow(12.dp)
                        )
                    }
                }
                Board(
                    modifier = Modifier.blur(boardBlur).scale(boardScale, boardScale),
                    board = if (uiState.showSolution) uiState.solvedBoard else uiState.gameBoard,
                    size = uiState.size,
                    notes = uiState.notes,
                    selectedCell = uiState.currCell,
                    onClick = { cell ->
                        onEvent(GameUiEvent.CellTapped(cell.row, cell.col))
                    },
                    onLongClick = { cell ->
                        onEvent(GameUiEvent.CellTapped(cell.row, cell.col, longTap = true))
                    },
                    identicalNumbersHighlight = settings.identicalHighlight,
                    errorsHighlight = settings.mistakesMethod != 0,
                    notesToHighlight = if (uiState.digitFirstNumber > 0) {
                        uiState.notes.filter { it.value == uiState.digitFirstNumber }
                    } else {
                        emptyList()
                    },
                    enabled = uiState.gamePlaying && !uiState.status.isFinished,
                    questions = showPauseOverlay && SDK_INT < Build.VERSION_CODES.R,
                    renderNotes = uiState.renderNotes && !uiState.showSolution,
                    zoomable = uiState.gameType == GameType.Default12x12 || uiState.gameType == GameType.Killer12x12,
                    cages = uiState.cages
                )
            },
            panel = {
                AnimatedContent(
                    targetState = !uiState.status.isFinished,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    label = "Game controls"
                ) { playing ->
                    if (playing) {
                        GameControls(uiState, onEvent)
                    } else {
                        AfterGameStats(
                            modifier = Modifier.fillMaxWidth(),
                            difficulty = uiState.gameDifficulty,
                            type = uiState.gameType,
                            hintsUsed = uiState.hintsUsed,
                            mistakesMade = uiState.mistakesMade,
                            status = uiState.status,
                            notesTaken = uiState.notesTaken,
                            recordTimes = uiState.recordTimes,
                            timeText = uiState.timeText
                        )
                    }
                }
            }
        )
    }

    if (!uiState.isLoading && uiState.loadError == null && settings.firstGame) {
        FirstGameDialog(
            onFinished = { onEvent(GameUiEvent.FirstGameFinished) },
            showHints = !settings.disableHints,
            smartHints = settings.advancedHintEnabled
        )
    }
    uiState.boardToShare?.let { board ->
        SharePuzzleSheet(board = board, onDismiss = { onEvent(GameUiEvent.SetShareSheetVisible(false)) })
    }
    if (uiState.restartDialog) {
        AlertDialog(
            title = { Text(stringResource(R.string.action_reset_game)) },
            text = { Text(stringResource(R.string.reset_game_text)) },
            dismissButton = {
                TextButton(onClick = { onEvent(GameUiEvent.DismissRestartDialog) }) {
                    Text(stringResource(R.string.dialog_no))
                }
            },
            confirmButton = {
                TextButton(onClick = { onEvent(GameUiEvent.ConfirmRestart) }) {
                    Text(stringResource(R.string.dialog_yes))
                }
            },
            onDismissRequest = { onEvent(GameUiEvent.DismissRestartDialog) }
        )
    } else if (uiState.giveUpDialog) {
        AlertDialog(
            title = { Text(stringResource(R.string.action_give_up)) },
            text = { Text(stringResource(R.string.give_up_text)) },
            dismissButton = {
                TextButton(onClick = { onEvent(GameUiEvent.DismissGiveUpDialog) }) {
                    Text(stringResource(R.string.dialog_no))
                }
            },
            confirmButton = {
                TextButton(onClick = { onEvent(GameUiEvent.ConfirmGiveUp) }) {
                    Text(stringResource(R.string.dialog_yes))
                }
            },
            onDismissRequest = { onEvent(GameUiEvent.DismissGiveUpDialog) }
        )
    }
}

@Composable
private fun GameControls(uiState: GameUiState, onEvent: (GameUiEvent) -> Unit) {
    Column(
        verticalArrangement = if (uiState.settings.funKeyboardOverNum) ReverseArrangement else Arrangement.Top
    ) {
        DefaultGameKeyboard(
            size = uiState.size,
            remainingUses = uiState.remainingUsesList.takeIf { uiState.settings.remainingUse },
            onClick = { onEvent(GameUiEvent.NumberTapped(it)) },
            onLongClick = { onEvent(GameUiEvent.NumberTapped(it, longTap = true)) },
            selected = uiState.digitFirstNumber
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(vertical = 8.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                UndoRedoMenu(
                    expanded = uiState.showUndoRedoMenu,
                    onHistoryClick = { onEvent(GameUiEvent.OpenHistory) },
                    onDismiss = { onEvent(GameUiEvent.SetUndoRedoMenuVisible(false)) },
                    onRedoClick = { onEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Redo)) }
                )
                ToolbarItem(
                    painter = painterResource(R.drawable.ic_round_undo_24),
                    onClick = { onEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Undo)) },
                    onLongClick = { onEvent(GameUiEvent.SetUndoRedoMenuVisible(true)) }
                )
            }
            if (!uiState.settings.disableHints) {
                ToolbarItem(
                    modifier = Modifier.weight(1f),
                    painter = painterResource(R.drawable.ic_lightbulb_stars_24),
                    description = stringResource(
                        if (uiState.settings.advancedHintEnabled) R.string.hint_title else R.string.hint_reveal
                    ),
                    onClick = {
                        if (uiState.settings.advancedHintEnabled) onEvent(GameUiEvent.RequestAdvancedHint)
                        else onEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Hint))
                    }
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                NotesMenu(
                    expanded = uiState.showNotesMenu,
                    onDismiss = { onEvent(GameUiEvent.SetNotesMenuVisible(false)) },
                    onComputeNotesClick = { onEvent(GameUiEvent.ComputeNotes) },
                    onClearNotesClick = { onEvent(GameUiEvent.ClearNotes) },
                    renderNotes = uiState.renderNotes,
                    onRenderNotesClick = { onEvent(GameUiEvent.ToggleRenderNotes) }
                )
                ToolbarItem(
                    painter = painterResource(R.drawable.ic_round_edit_24),
                    toggled = uiState.notesToggled,
                    onClick = { onEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Note)) },
                    onLongClick = { onEvent(GameUiEvent.SetNotesMenuVisible(true)) }
                )
            }
            ToolbarItem(
                modifier = Modifier.weight(1f),
                painter = painterResource(R.drawable.ic_eraser_24),
                toggled = uiState.eraseButtonToggled,
                onClick = { onEvent(GameUiEvent.ToolbarClicked(ToolBarItem.Remove)) },
                onLongClick = { onEvent(GameUiEvent.ToggleEraseMode) }
            )
        }
    }
}

@Composable
fun TopBoardSection(text: String, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text = text, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

@Composable
fun OnLifecycleEvent(onEvent: (owner: LifecycleOwner, event: Lifecycle.Event) -> Unit) {
    val eventHandler = rememberUpdatedState(onEvent)
    val lifecycleOwner = rememberUpdatedState(LocalLifecycleOwner.current)

    DisposableEffect(lifecycleOwner.value) {
        val lifecycle = lifecycleOwner.value.lifecycle
        val observer = LifecycleEventObserver { owner, event ->
            eventHandler.value(owner, event)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@Composable
fun KeepScreenOn() = AndroidView({ View(it).apply { keepScreenOn = true } })
