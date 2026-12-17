package com.kaajjo.libresudoku.ui.game.hint

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.Cell
import com.kaajjo.libresudoku.core.hint.SmartHint
import com.kaajjo.libresudoku.ui.components.board.Board
import com.kaajjo.libresudoku.ui.components.board.BoardHint
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.game.models.GameUiState
import com.kaajjo.libresudoku.ui.game.models.HintSession

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SmartHintScreen(
    state: GameUiState,
    session: HintSession,
    onEvent: (GameUiEvent) -> Unit
) {
    val resources = LocalContext.current.resources
    val guide = remember(session, LocalConfiguration.current, state.gameBoard) {
        val builder = HintGuideBuilder(state.gameType, state.gameBoard, HintText(resources::getString))
        session.result?.let(builder::build)
    }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var link by rememberSaveable { mutableIntStateOf(-1) }
    val following = link >= 0 && guide?.links?.getOrNull(link) != null
    val frame = when {
        guide == null -> null
        following -> guide.links[link]
        page == 0 -> guide.look
        page == 1 -> guide.reason
        else -> guide.move
    }
    val close = { onEvent(GameUiEvent.CancelAdvancedHint) }
    val previous: () -> Unit = {
        when {
            following -> link--
            page > 0 -> page--
            else -> close()
        }
    }
    BackHandler(onBack = previous)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.hint_title), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    IconButton(onClick = close) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.hint_close))
                    }
                },
                actions = { HintMenu(state, onEvent) }
            )
        }
    ) { padding ->
        val board: @Composable (Modifier) -> Unit = { modifier ->
            Board(
                modifier = modifier.clip(MaterialTheme.shapes.small),
                board = state.gameBoard,
                selectedCell = Cell(-1, -1),
                onClick = {},
                identicalNumbersHighlight = false,
                errorsHighlight = false,
                cages = state.cages,
                zoomable = true,
                hint = frame?.board ?: BoardHint()
            )
        }
        val panel: @Composable (Modifier) -> Unit = { modifier ->
            Surface(
                modifier = modifier,
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                when {
                    session.result == null -> Searching()
                    session.result is SmartHint.Unavailable -> Unavailable(session.result, onEvent)
                    guide != null && frame != null -> Walkthrough(
                        guide = guide,
                        frame = frame,
                        page = page,
                        link = if (following) link else -1,
                        onPrevious = previous,
                        onFollow = { link = 0 },
                        onNext = {
                            when {
                                following -> link = if (link == guide.links.lastIndex) -1 else link + 1
                                page < 2 -> page++
                                else -> onEvent(GameUiEvent.ApplyAdvancedHint)
                            }
                        }
                    )
                }
            }
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp).padding(bottom = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (maxWidth >= 600.dp && maxWidth >= maxHeight * .85f) {
                val side = minOf(maxWidth * .54f, maxHeight)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    board(Modifier.size(side))
                    panel(Modifier.weight(1f).heightIn(max = 440.dp))
                }
            } else {
                val side = minOf(maxWidth, maxOf(maxHeight * .48f, maxHeight - 256.dp))
                Column(
                    Modifier.widthIn(max = 580.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    board(Modifier.size(side))
                    Spacer(Modifier.height(16.dp))
                    panel(Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 322.dp))
                }
            }
        }
    }
}

@Composable
private fun HintMenu(state: GameUiState, onEvent: (GameUiEvent) -> Unit) {
    val selected = state.currCell
    val settings = { onEvent(GameUiEvent.OpenHintSettings) }
    if (selected.row < 0 || selected.col < 0 || selected.locked || selected.value != 0) {
        IconButton(onClick = settings) {
            Icon(Icons.Rounded.Tune, stringResource(R.string.hint_settings))
        }
        return
    }
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.MoreVert, stringResource(R.string.hint_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.hint_settings)) },
                leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                onClick = { open = false; settings() }
            )
            val address = "R${selected.row + 1}C${selected.col + 1}"
            DropdownMenuItem(
                text = { Text(stringResource(R.string.hint_reveal_penalty, address)) },
                leadingIcon = { Icon(Icons.Rounded.Visibility, null) },
                onClick = { open = false; onEvent(GameUiEvent.RevealSelectedCell) }
            )
        }
    }
}

private data class PageText(val title: String, val body: String, val showLinks: Boolean)

private val numbers = Regex("""\b(R\d+C\d+|\d+|[ABC])\b""")

@Composable
private fun Walkthrough(
    guide: HintGuide,
    frame: HintFrame,
    page: Int,
    link: Int,
    onPrevious: () -> Unit,
    onFollow: () -> Unit,
    onNext: () -> Unit
) {
    val following = link >= 0
    val index = if (following) link else page
    val total = if (following) guide.links.size else 3
    val title = when {
        following -> R.string.hint_links
        page == 0 -> R.string.hint_look
        page == 1 -> guide.title
        else -> R.string.hint_move
    }
    val action = when {
        following && link == guide.links.lastIndex -> R.string.hint_end_links
        following -> R.string.page_next
        page == 0 -> R.string.hint_explain
        page == 1 -> R.string.hint_show_move
        else -> guide.action
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Progress(index, total)
        Spacer(Modifier.height(10.dp))
        AnimatedContent(
            targetState = PageText(stringResource(title), frame.text, !following && page == 1 && guide.links.isNotEmpty()),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                (fadeIn(tween(190, 60)) + slideInHorizontally { it / 18 }) togetherWith
                    (fadeOut(tween(100)) + slideOutHorizontally { -it / 18 })
            },
            label = "Hint explanation"
        ) { content ->
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .semantics { liveRegion = LiveRegionMode.Polite }
            ) {
                Text(
                    content.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(8.dp))
                val accent = MaterialTheme.colorScheme.primary
                Text(
                    text = remember(content.body, accent) {
                        buildAnnotatedString {
                            append(content.body)
                            for (match in numbers.findAll(content.body)) {
                                addStyle(SpanStyle(accent, fontWeight = FontWeight.SemiBold),
                                    match.range.first, match.range.last + 1)
                            }
                        }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (content.showLinks) {
                    TextButton(onClick = onFollow) { Text(stringResource(R.string.hint_follow)) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onPrevious) {
                Text(stringResource(if (page == 0) R.string.hint_close else R.string.nav_back))
            }
            Button(onClick = onNext, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(action), modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Icon(
                    if (page == 2) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                    null, Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun Progress(index: Int, total: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.hint_progress, index + 1, total),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(16.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(total) { i ->
                val color by animateColorAsState(
                    if (i <= index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                    label = "Hint step"
                )
                Spacer(Modifier.height(4.dp).weight(1f).background(color, CircleShape))
            }
        }
    }
}

@Composable
private fun Searching() {
    Row(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.hint_searching))
    }
}

@Composable
private fun Unavailable(result: SmartHint.Unavailable, onEvent: (GameUiEvent) -> Unit) {
    val message = when (result) {
        SmartHint.Unavailable.COMPLETE -> R.string.hint_complete
        SmartHint.Unavailable.INVALID -> R.string.hint_invalid
        SmartHint.Unavailable.CHECK_ENTRIES -> R.string.hint_check_entries
        SmartHint.Unavailable.FILTERED -> R.string.hint_filtered
        SmartHint.Unavailable.STALLED -> R.string.hint_stalled
        SmartHint.Unavailable.LIMIT -> R.string.hint_limit
    }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge)
        if (result == SmartHint.Unavailable.FILTERED || result == SmartHint.Unavailable.CHECK_ENTRIES) {
            Button(onClick = { onEvent(GameUiEvent.OpenHintSettings) }) {
                Text(stringResource(R.string.hint_settings))
            }
        } else {
            Button(onClick = { onEvent(GameUiEvent.CancelAdvancedHint) }) {
                Text(stringResource(R.string.hint_close))
            }
        }
    }
}
