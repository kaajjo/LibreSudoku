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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.kaajjo.libresudoku.ui.game.components.GameBoardLayout
import com.kaajjo.libresudoku.ui.game.models.GameUiEvent
import com.kaajjo.libresudoku.ui.game.models.GameUiState
import com.kaajjo.libresudoku.ui.game.models.HintSession
import com.kaajjo.libresudoku.ui.util.drawVerticalScrollbar

private enum class Section { HINT, DETAILS, EARLIER, CELL }

private data class Page(val section: Section, val index: Int)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SmartHintScreen(
    state: GameUiState,
    session: HintSession,
    onEvent: (GameUiEvent) -> Unit
) {
    val resources = LocalContext.current.resources
    val builder = remember(state.gameType, state.gameBoard, state.notes, state.renderNotes, LocalConfiguration.current) {
        HintGuideBuilder(
            state.gameType, state.gameBoard, HintText(resources::getString), state.notes, state.renderNotes
        )
    }
    val guide = remember(session, builder) { session.result?.let(builder::build) }
    val selected = state.revealTarget?.let { it.row * state.size + it.col }
    val cellPages = remember(builder, selected, session) {
        if (selected == null || session.result == null) emptyList()
        else builder.inspectCell(selected, session.result, session.cage)
    }
    val cellAction = if (selected != null && cellPages.isNotEmpty()) {
        stringResource(R.string.hint_check_cell, builder.cell(selected))
    } else null
    val deduction = session.result as? SmartHint.Deduction
    val priorCount = deduction?.priorSteps?.size ?: 0
    var page by remember(session, selected) { mutableStateOf(Page(Section.HINT, 0)) }
    val (section, index) = page
    val total = when (section) {
        Section.HINT -> 3
        Section.DETAILS -> guide?.details?.pages?.size ?: 0
        Section.EARLIER -> priorCount
        Section.CELL -> cellPages.size
    }
    val frame = remember(guide, cellPages, section, index) {
        when {
            section == Section.CELL -> cellPages.getOrNull(index)
            guide == null -> null
            section == Section.DETAILS -> guide.details?.pages?.getOrNull(index)
            section == Section.EARLIER -> deduction?.let { builder.review(it, index) }
            index == 0 -> guide.look
            index == 1 -> guide.reason
            else -> guide.move
        }
    }

    fun open(target: Section) {
        val destination = if (target == Section.HINT && section != Section.CELL) 1 else 0
        page = Page(target, destination)
    }
    val leaveDetail: () -> Unit = {
        if (section == Section.HINT) onEvent(GameUiEvent.CancelAdvancedHint) else open(Section.HINT)
    }
    val previous: () -> Unit = {
        if (index > 0) page = Page(section, index - 1) else leaveDetail()
    }
    BackHandler(onBack = previous)
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        stringResource(if (section == Section.EARLIER) R.string.hint_prior else R.string.hint_title),
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                navigationIcon = {
                    IconButton(onClick = leaveDetail) {
                        Icon(
                            Icons.Rounded.Close,
                            stringResource(if (section == Section.HINT) R.string.hint_close else section.returnLabel())
                        )
                    }
                },
                actions = { HintMenu(state, onEvent) }
            )
        }
    ) { padding ->
        GameBoardLayout(
            boardSize = state.size,
            modifier = Modifier.padding(padding),
            panelPosition = state.settings.controlPanelPosition,
            // Explanations need at least the default space
            panelScale = (state.settings.controlPanelScale / 100f).coerceAtLeast(1f),
            header = {
                if (frame != null) {
                    Box(Modifier.padding(horizontal = 4.dp)) {
                        Progress(index, total)
                    }
                }
            },
            board = {
                Board(
                    board = state.gameBoard,
                    selectedCell = Cell(-1, -1),
                    onClick = {},
                    identicalNumbersHighlight = false,
                    errorsHighlight = false,
                    cages = state.cages,
                    zoomable = true,
                    hint = frame?.board ?: BoardHint()
                )
            },
            panel = {
                Surface(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    when {
                        session.result == null -> Searching()
                        session.result is SmartHint.Unavailable && frame == null -> Unavailable(
                            session.result, onEvent, cellAction, onInspect = { open(Section.CELL) }
                        )
                        frame != null -> Walkthrough(
                            guide = guide,
                            cellAction = cellAction,
                            frame = frame,
                            section = section,
                            index = index,
                            last = index == total - 1,
                            hasPreviousSteps = priorCount > 0,
                            onPrevious = previous,
                            onOpen = ::open,
                            onNext = {
                                when {
                                    index < total - 1 -> page = Page(section, index + 1)
                                    section != Section.HINT -> open(Section.HINT)
                                    else -> onEvent(GameUiEvent.ApplyAdvancedHint)
                                }
                            }
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun HintMenu(state: GameUiState, onEvent: (GameUiEvent) -> Unit) {
    val selected = state.revealTarget
    val settings = { onEvent(GameUiEvent.OpenHintSettings) }
    if (selected == null) {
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
                onClick = {
                    open = false
                    settings()
                }
            )
            val address = "R${selected.row + 1}C${selected.col + 1}"
            DropdownMenuItem(
                text = { Text(stringResource(R.string.hint_reveal_penalty, address)) },
                leadingIcon = { Icon(Icons.Rounded.Visibility, null) },
                onClick = {
                    open = false
                    onEvent(GameUiEvent.RevealSelectedCell)
                }
            )
        }
    }
}

private fun Section.returnLabel() = if (this == Section.CELL) R.string.hint_back_to_hint else R.string.hint_end_links

private data class DetailAction(val label: String, val section: Section)

private data class PageText(
    val title: String,
    val body: String,
    val detailAction: DetailAction?,
    val showEarlier: Boolean
)

private val numbers = Regex("""\b(R\d+C\d+|\d+|[ABC])\b""")
private val shortSum = Regex("""\d+(?: [+−] \d+){0,2} = -?\d+""")

@Composable
private fun Walkthrough(
    guide: HintGuide?,
    cellAction: String?,
    frame: HintFrame,
    section: Section,
    index: Int,
    last: Boolean,
    hasPreviousSteps: Boolean,
    onPrevious: () -> Unit,
    onOpen: (Section) -> Unit,
    onNext: () -> Unit
) {
    val main = section == Section.HINT
    val explanation = main && index == 1
    val title = when {
        frame.title != null -> frame.title
        !main || guide == null -> R.string.hint_links
        index == 0 -> R.string.hint_look
        index == 1 -> guide.title
        else -> R.string.hint_move
    }
    val action = when {
        !main || guide == null -> if (last) section.returnLabel() else R.string.page_next
        index == 0 -> R.string.hint_explain
        index == 1 -> R.string.hint_show_move
        else -> guide.action
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val short = maxHeight < 228.dp
        val compact = short || maxWidth < 320.dp || LocalDensity.current.fontScale > 1.18f
        val padding = when {
            maxHeight < 180.dp -> PaddingValues(16.dp, 8.dp)
            compact -> PaddingValues(16.dp, 12.dp)
            else -> PaddingValues(20.dp, 16.dp)
        }
        Column(Modifier.fillMaxWidth().padding(padding)) {
            AnimatedContent(
                targetState = PageText(
                    stringResource(title), frame.text,
                    detailAction = when {
                        main && index == 0 && cellAction != null -> DetailAction(cellAction, Section.CELL)
                        explanation && guide?.details != null ->
                            DetailAction(stringResource(guide.details.action), Section.DETAILS)
                        else -> null
                    },
                    showEarlier = explanation && hasPreviousSteps
                ),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    (fadeIn(tween(190, 60)) + slideInHorizontally { it / 18 }) togetherWith
                        (fadeOut(tween(100)) + slideOutHorizontally { -it / 18 })
                },
                label = "Hint explanation"
            ) { content ->
                Explanation(content, short, onOpen)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val backLabel = stringResource(if (main && index == 0) R.string.hint_close else R.string.nav_back)
                if (compact) {
                    IconButton(onClick = onPrevious) {
                        Icon(
                            if (main && index == 0) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                            backLabel
                        )
                    }
                } else {
                    TextButton(onClick = onPrevious) { Text(backLabel) }
                }
                Button(
                    onClick = onNext,
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = if (compact) 16.dp else 24.dp, vertical = 10.dp)
                ) {
                    Text(stringResource(action), modifier = Modifier.weight(1f, fill = false))
                    if (!compact) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            if (main && last) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                            null, Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Explanation(content: PageText, short: Boolean, onOpen: (Section) -> Unit) {
    val scroll = rememberScrollState()
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val accent = MaterialTheme.colorScheme.primary
    val typography = MaterialTheme.typography
    Column(
        Modifier.fillMaxWidth()
            .drawVerticalScrollbar(scroll, minAlpha = .5f)
            .drawWithContent {
                drawContent()
                if (scroll.canScrollForward) {
                    val start = size.height - 16.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface), start, size.height),
                        topLeft = Offset(0f, start),
                        size = Size(size.width, size.height - start)
                    )
                }
            }
            .padding(end = 8.dp)
            .verticalScroll(scroll)
            .semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Text(
            content.title,
            style = if (short) typography.titleMedium else typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(if (short) 4.dp else 8.dp))
        Text(
            text = remember(content.body, accent) {
                buildAnnotatedString {
                    append(shortSum.replace(content.body) { it.value.replace(' ', '\u00A0') })
                    for (match in numbers.findAll(content.body)) {
                        addStyle(
                            SpanStyle(accent, fontWeight = FontWeight.SemiBold),
                            match.range.first,
                            match.range.last + 1
                        )
                    }
                }
            },
            style = if (short) typography.bodyMedium else typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (content.detailAction != null || content.showEarlier) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (content.detailAction != null) {
                    TextButton(onClick = { onOpen(content.detailAction.section) }) {
                        Text(content.detailAction.label)
                    }
                }
                if (content.showEarlier) {
                    TextButton(onClick = { onOpen(Section.EARLIER) }) {
                        Text(stringResource(if (content.detailAction != null) R.string.hint_prior_short else R.string.hint_review_prior))
                    }
                }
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
        if (total > 12) {
            LinearProgressIndicator(progress = { (index + 1f) / total }, modifier = Modifier.weight(1f))
            return@Row
        }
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
private fun Unavailable(
    result: SmartHint.Unavailable,
    onEvent: (GameUiEvent) -> Unit,
    cellAction: String?,
    onInspect: () -> Unit
) {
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
        if (cellAction != null) {
            TextButton(onClick = onInspect) { Text(cellAction) }
        }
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
