package com.kaajjo.libresudoku.ui.settings.advanced_hint

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.core.PreferencesConstants
import com.kaajjo.libresudoku.core.hint.HintLevel
import com.kaajjo.libresudoku.core.hint.HintSettings
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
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

    SettingsScaffoldLazyColumn(navigator = navigator, titleText = stringResource(R.string.hint_title)) { padding ->
        ScrollbarLazyColumn(Modifier.padding(padding).fillMaxWidth()) {
            item {
                Surface(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Column {
                        OptionSwitch(stringResource(R.string.hint_enable), !disabled) {
                            viewModel.setHintsDisabled(!it)
                        }
                        if (!disabled) {
                            OptionSwitch(stringResource(R.string.hint_mode), smart, viewModel::setAdvancedHintEnabled)
                            Text(
                                stringResource(if (smart) R.string.hint_on else R.string.hint_off),
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }
            if (!disabled && smart) {
                item { SettingsCategory(title = stringResource(R.string.hint_level)) }
                item {
                    Surface(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Column(Modifier.selectableGroup().padding(vertical = 4.dp)) {
                            HintLevel.entries.forEach { level ->
                                LevelRow(level, options.level == level) {
                                    viewModel.updateAdvancedHintSettings(options.copy(level = level))
                                }
                            }
                        }
                    }
                }
                item { SettingsCategory(title = stringResource(R.string.hint_checks)) }
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Technique(stringResource(R.string.hint_mistakes), options.checkWrongValue) {
                            viewModel.updateAdvancedHintSettings(options.copy(checkWrongValue = it))
                        }
                        Technique(stringResource(R.string.hint_last), options.fullHouse) {
                            viewModel.updateAdvancedHintSettings(options.copy(fullHouse = it))
                        }
                        Technique(stringResource(R.string.hint_naked_single_title), options.nakedSingle) {
                            viewModel.updateAdvancedHintSettings(options.copy(nakedSingle = it))
                        }
                        Technique(stringResource(R.string.hint_hidden_single_title), options.hiddenSingle) {
                            viewModel.updateAdvancedHintSettings(options.copy(hiddenSingle = it))
                        }
                        if (options.level == HintLevel.SINGLES && !options.nakedSingle &&
                            !options.hiddenSingle && !options.fullHouse
                        ) {
                            Text(
                                stringResource(R.string.hint_none),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LevelRow(level: HintLevel, selected: Boolean, onClick: () -> Unit) {
    val (title, detail) = when (level) {
        HintLevel.SINGLES -> R.string.hint_level_singles to R.string.hint_level_singles_detail
        HintLevel.BASIC -> R.string.hint_level_basic to R.string.hint_level_basic_detail
        HintLevel.ADVANCED -> R.string.hint_level_advanced to R.string.hint_level_advanced_detail
        HintLevel.CHAINS -> R.string.hint_level_chains to R.string.hint_level_chains_detail
    }
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(detail), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Technique(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
