package com.kaajjo.libresudoku.ui.settings.advanced_hint

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.core.hint.HintLevel
import com.kaajjo.libresudoku.core.hint.HintSettings
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
import com.kaajjo.libresudoku.ui.components.PreferenceRow
import com.kaajjo.libresudoku.ui.components.PreferenceRowSwitch
import com.kaajjo.libresudoku.ui.components.ScrollbarLazyColumn
import com.kaajjo.libresudoku.ui.settings.SettingsCategory
import com.kaajjo.libresudoku.ui.settings.SettingsScaffoldLazyColumn
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator

@Destination(style = AnimatedNavigation::class)
@Composable
fun SettingsAdvancedHintScreen(
    viewModel: SettingsAdvancedHintViewModel = hiltViewModel(),
    navigator: DestinationsNavigator
) {
    val disabled by viewModel.hintsDisabled.collectAsStateWithLifecycle(PreferencesConstants.DEFAULT_HINTS_DISABLED)
    val smart by viewModel.advancedHintEnabled.collectAsStateWithLifecycle(PreferencesConstants.DEFAULT_ADVANCED_HINT)
    val options by viewModel.advancedHintSettings.collectAsStateWithLifecycle(HintSettings())
    var showLevels by rememberSaveable { mutableStateOf(false) }

    SettingsScaffoldLazyColumn(navigator = navigator, titleText = stringResource(R.string.hint_title)) { padding ->
        ScrollbarLazyColumn(
            modifier = Modifier.fillMaxWidth(),
            scaffoldPadding = padding,
            blurTopEdge = true,
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                val background by animateColorAsState(
                    if (disabled) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.primaryContainer,
                    label = "Hint button background"
                )
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = background
                ) {
                    PreferenceRowSwitch(
                        title = stringResource(R.string.hint_enable),
                        titleColor = with(MaterialTheme.colorScheme) {
                            if (!disabled && surface.luminance() <= 0.5f) onPrimaryContainer else onSurface
                        },
                        painter = rememberVectorPainter(Icons.Outlined.Lightbulb),
                        checked = !disabled,
                        onClick = { viewModel.setHintsDisabled(!disabled) }
                    )
                }
            }
            item {
                AnimatedVisibility(
                    visible = !disabled,
                    enter = expandVertically(expandFrom = Alignment.Top),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top)
                ) {
                    PreferenceRowSwitch(
                        title = stringResource(R.string.hint_mode),
                        subtitle = stringResource(if (smart) R.string.hint_on else R.string.hint_off),
                        painter = rememberVectorPainter(Icons.Rounded.AutoAwesome),
                        checked = smart,
                        onClick = { viewModel.setAdvancedHintEnabled(!smart) }
                    )
                }
            }
            item {
                AnimatedVisibility(
                    visible = !disabled && smart,
                    enter = expandVertically(expandFrom = Alignment.Top),
                    exit = shrinkVertically(shrinkTowards = Alignment.Top)
                ) {
                    Column {
                        PreferenceRow(
                            title = stringResource(R.string.hint_level),
                            subtitle = stringResource(options.level.title),
                            painter = rememberVectorPainter(Icons.Rounded.Tune),
                            onClick = { showLevels = true }
                        )
                        PreferenceRowSwitch(
                            title = stringResource(R.string.hint_mistakes),
                            subtitle = stringResource(R.string.hint_mistakes_detail),
                            painter = rememberVectorPainter(Icons.Outlined.ErrorOutline),
                            checked = options.checkWrongValue,
                            onClick = {
                                viewModel.updateAdvancedHintSettings(options.copy(checkWrongValue = !options.checkWrongValue))
                            }
                        )
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        HintTechniqueOptions(options, viewModel::updateAdvancedHintSettings)
                    }
                }
            }
        }
    }

    if (showLevels) {
        HintLevelDialog(
            selected = options.level,
            onSelect = { level ->
                viewModel.updateAdvancedHintSettings(options.copy(level = level))
                showLevels = false
            },
            onDismiss = { showLevels = false }
        )
    }
}

private val HintLevel.title get() = when (this) {
    HintLevel.SINGLES -> R.string.hint_level_singles
    HintLevel.BASIC -> R.string.hint_level_basic
    HintLevel.ADVANCED -> R.string.hint_level_advanced
    HintLevel.CHAINS -> R.string.hint_level_chains
}

@Composable
private fun HintLevelDialog(selected: HintLevel, onSelect: (HintLevel) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.hint_level)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                HintLevel.entries.forEach { level ->
                    val detail = when (level) {
                        HintLevel.SINGLES -> R.string.hint_level_singles_detail
                        HintLevel.BASIC -> R.string.hint_level_basic_detail
                        HintLevel.ADVANCED -> R.string.hint_level_advanced_detail
                        HintLevel.CHAINS -> R.string.hint_level_chains_detail
                    }
                    val current = level == selected
                    Surface(
                        selected = current,
                        onClick = { onSelect(level) },
                        shape = MaterialTheme.shapes.large,
                        color = if (current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton }
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(selected = current, onClick = null)
                            Column {
                                Text(stringResource(level.title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
internal fun HintTechniqueOptions(options: HintSettings, onChange: (HintSettings) -> Unit) {
    val message = when {
        options.allowForcingChains -> R.string.hint_forcing_requires
        options.level == HintLevel.CHAINS -> R.string.hint_forcing_disabled
        options.level == HintLevel.SINGLES && !options.nakedSingle && !options.hiddenSingle && !options.fullHouse ->
            R.string.hint_none
        else -> null
    }
    Column {
        SettingsCategory(title = stringResource(R.string.hint_checks))
        Technique(R.string.hint_last, R.string.hint_last_detail, options.fullHouse) {
            onChange(options.copy(fullHouse = it))
        }
        Technique(R.string.hint_naked_single_title, R.string.hint_naked_detail, options.nakedSingle) {
            onChange(options.copy(nakedSingle = it))
        }
        Technique(R.string.hint_hidden_single_title, R.string.hint_hidden_detail, options.hiddenSingle) {
            onChange(options.copy(hiddenSingle = it))
        }
        if (message != null) {
            val error = message == R.string.hint_none
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                shape = MaterialTheme.shapes.large,
                color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(if (error) Icons.Outlined.ErrorOutline else Icons.Outlined.Info, null, Modifier.size(20.dp))
                    Text(stringResource(message), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Technique(@StringRes title: Int, @StringRes detail: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(24.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
