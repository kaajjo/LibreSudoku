package com.kaajjo.libresudoku.ui.home

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.utils.toFormattedString
import com.kaajjo.libresudoku.data.database.model.RecentGame
import com.kaajjo.libresudoku.destinations.GameScreenDestination
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
import com.kaajjo.libresudoku.ui.components.NewGameConfirmation
import com.kaajjo.libresudoku.ui.components.ScrollbarLazyColumn
import com.kaajjo.libresudoku.ui.components.generation.GenerationDialog
import com.kaajjo.libresudoku.ui.components.generation.GenerationState
import com.kaajjo.libresudoku.ui.components.board.BoardPreview
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootNavGraph
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlin.math.sqrt
import kotlin.time.toKotlinDuration

@OptIn(ExperimentalMaterial3Api::class)
@Destination(style = AnimatedNavigation::class)
@RootNavGraph(start = true)
@Composable
fun HomeScreen(viewModel: HomeViewModel = hiltViewModel(), navigator: DestinationsNavigator) {
    var confirmStart by rememberSaveable { mutableStateOf(false) }
    var lastGamesBottomSheet by rememberSaveable { mutableStateOf(false) }

    val lastGames by viewModel.lastGames.collectAsStateWithLifecycle(initialValue = emptyList())

    val generationState by viewModel.generation.state.collectAsStateWithLifecycle()
    LaunchedEffect(generationState) {
        if (generationState == GenerationState.Completed) {
            viewModel.generation.cancel()
            navigator.navigate(GameScreenDestination(viewModel.insertedBoardUid))
        }
    }
    GenerationDialog(
        state = generationState,
        onRetry = viewModel.generation::retry,
        onCancel = viewModel.generation::cancel
    )

    Scaffold { paddingValues ->
        Column(
                modifier = Modifier.padding(paddingValues).fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceAround
        ) {
            Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalPicker(
                        text = stringResource(viewModel.selectedDifficulty.resName),
                        onLeftClick = { viewModel.changeDifficulty(-1) },
                        onRightClick = { viewModel.changeDifficulty(1) }
                )
                HorizontalPicker(
                        text = stringResource(viewModel.selectedType.resName),
                        onLeftClick = { viewModel.changeType(-1) },
                        onRightClick = { viewModel.changeType(1) }
                )

                Spacer(Modifier.height(12.dp))

                if (lastGames.isNotEmpty()) {
                    Button(
                            onClick = {
                                if (lastGames.size == 1) {
                                    navigator.navigate(GameScreenDestination(lastGames.single().uid))
                                } else {
                                    lastGamesBottomSheet = true
                                }
                            }
                    ) { Text(stringResource(R.string.action_continue)) }
                    FilledTonalButton(onClick = { confirmStart = true }) {
                        Text(stringResource(R.string.action_play))
                    }
                } else {
                    Button(onClick = { confirmStart = true }) {
                        Text(stringResource(R.string.action_play))
                    }
                }
            }
        }

        if (confirmStart) {
            NewGameConfirmation(
                streak = viewModel.winStreak,
                onStart = {
                    confirmStart = false
                    viewModel.startGame()
                },
                onDismiss = { confirmStart = false }
            )
        }

        if (lastGamesBottomSheet) {
            ModalBottomSheet(onDismissRequest = { lastGamesBottomSheet = false }) {
                Text(
                        text =
                                pluralStringResource(
                                        id = R.plurals.last_x_games,
                                        count = lastGames.size,
                                        lastGames.size
                                ),
                        modifier = Modifier.padding(start = 12.dp),
                        style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(12.dp))
                ScrollbarLazyColumn(
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.clip(MaterialTheme.shapes.large)
                ) {
                    items(lastGames, key = { it.uid }) { item ->
                        SavedSudokuPreview(
                                savedGame = item,
                                onClick = {
                                    navigator.navigate(GameScreenDestination(item.uid))
                                    lastGamesBottomSheet = false
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GeneratingDialog(onDismiss: () -> Unit, text: String) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(24.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Column { Text(text = text, style = MaterialTheme.typography.bodyLarge) }
                    Column(modifier = Modifier.padding(top = 16.dp)) { CircularProgressIndicator() }
                }
            }
        }
    }
}

@Composable
fun HorizontalPicker(
        modifier: Modifier = Modifier,
        text: String,
        onLeftClick: () -> Unit,
        onRightClick: () -> Unit
) {
    Row(
            modifier = modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onLeftClick) {
            Icon(
                    painter = painterResource(R.drawable.ic_round_keyboard_arrow_left_24),
                    contentDescription = null
            )
        }
        AnimatedContent(
                targetState = text,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "Animated text"
        ) { text -> Text(text) }
        IconButton(onClick = onRightClick) {
            Icon(
                    painter = painterResource(R.drawable.ic_round_keyboard_arrow_right_24),
                    contentDescription = null
            )
        }
    }
}

@Composable
fun SavedSudokuPreview(
        savedGame: RecentGame,
        modifier: Modifier = Modifier,
        onClick: () -> Unit = {}
) {
    Box(
            modifier =
                    modifier.clip(MaterialTheme.shapes.medium)
                            .clickable(onClick = onClick)
                            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(3.dp))
    ) {
        Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                        modifier =
                                Modifier.clip(RoundedCornerShape(4.dp))
                                        .size(130.dp)
                                        .align(Alignment.CenterVertically)
                ) { BoardPreview(size = sqrt(savedGame.currentBoard.length.toFloat()).toInt(), boardString = savedGame.currentBoard) }
                Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("${stringResource(savedGame.difficulty.resName)} ${stringResource(savedGame.type.resName)}")
                    Text(
                            text =
                                    stringResource(
                                            R.string.history_item_time,
                                            savedGame.timer.toKotlinDuration().toFormattedString()
                                    )
                    )
                    if (savedGame.lastPlayed != null) {
                        val lastPlayedRelative = remember(savedGame.lastPlayed) {
                            DateUtils.getRelativeTimeSpanString(
                                savedGame.lastPlayed.toInstant().toEpochMilli(),
                                System.currentTimeMillis(),
                                DateUtils.MINUTE_IN_MILLIS
                            ).toString()
                        }
                        Text(lastPlayedRelative)
                    }
                }
            }
            IconButton(onClick = onClick) {
                Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null
                )
            }
        }
    }
}
