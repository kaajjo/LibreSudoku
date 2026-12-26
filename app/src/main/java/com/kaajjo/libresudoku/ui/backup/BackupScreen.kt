package com.kaajjo.libresudoku.ui.backup

import android.net.Uri
import android.os.Environment
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.flowWithLifecycle
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.data.backup.BackupData
import com.kaajjo.libresudoku.data.backup.BackupWorker
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.ui.backup.models.BackupDialog
import com.kaajjo.libresudoku.ui.backup.models.BackupUiEvent
import com.kaajjo.libresudoku.ui.backup.models.BackupUiSideEffect
import com.kaajjo.libresudoku.ui.backup.models.BackupUiState
import com.kaajjo.libresudoku.ui.components.AnimatedNavigation
import com.kaajjo.libresudoku.ui.components.GrantPermissionCard
import com.kaajjo.libresudoku.ui.components.PreferenceRow
import com.kaajjo.libresudoku.ui.components.ScrollbarLazyColumn
import com.kaajjo.libresudoku.ui.components.SelectionDialog
import com.kaajjo.libresudoku.ui.components.collapsing_topappbar.CollapsingTitle
import com.kaajjo.libresudoku.ui.components.collapsing_topappbar.CollapsingTopAppBar
import com.kaajjo.libresudoku.ui.components.collapsing_topappbar.rememberTopAppBarScrollBehavior
import com.kaajjo.libresudoku.ui.settings.SettingsCategory
import com.kaajjo.libresudoku.ui.theme.ColorUtils.harmonizeWithPrimary
import com.kaajjo.libresudoku.ui.util.isScrolledToEnd
import com.kaajjo.libresudoku.ui.util.isScrolledToStart
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import kotlinx.coroutines.launch

private val autoBackupIntervalEntries = mapOf(
    0L to R.string.autobackup_never,
    24L to R.string.daily,
    48L to R.string.every_2_days,
    120L to R.string.every_5_days,
    168L to R.string.weekly,
)

@Destination(style = AnimatedNavigation::class)
@Composable
fun BackupScreen(
    navigator: DestinationsNavigator,
    viewModel: BackupScreenViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    val requestDirectoryAccess = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) viewModel.sendEvent(BackupUiEvent.DirectorySelected(uri))
    }
    val saveBackupFile = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        viewModel.sendEvent(BackupUiEvent.SaveDestinationSelected(uri))
    }
    val selectFileToRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.sendEvent(BackupUiEvent.BackupSelected(uri))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.sendEvent(BackupUiEvent.ScreenResumed)
    }

    LaunchedEffect(viewModel, lifecycleOwner, navigator, clipboardManager, context) {
        viewModel.effect
            .flowWithLifecycle(lifecycleOwner.lifecycle, Lifecycle.State.STARTED)
            .collect { effect ->
                when (effect) {
                    BackupUiSideEffect.NavigateBack -> navigator.popBackStack()
                    BackupUiSideEffect.SelectDirectory -> requestDirectoryAccess.launch(null)
                    BackupUiSideEffect.SelectSaveDestination -> saveBackupFile.launch(BackupData.nameManual)
                    BackupUiSideEffect.SelectBackup -> selectFileToRestore.launch(arrayOf("application/json"))
                    is BackupUiSideEffect.CopyRestoreError -> clipboardManager.setText(AnnotatedString(effect.message))
                    is BackupUiSideEffect.ScheduleAutoBackup -> BackupWorker.setupWorker(context, effect.hours)
                    is BackupUiSideEffect.ShowSnackbar -> launch {
                        snackbarHostState.showSnackbar(context.getString(effect.message))
                    }
                }
            }
    }

    BackupScreenContent(uiState, viewModel::sendEvent, snackbarHostState)
}

@Composable
private fun BackupScreenContent(
    uiState: BackupUiState,
    onEvent: (BackupUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val scrollBehavior = rememberTopAppBarScrollBehavior()
    val autoBackupAvailable = uiState.backupDirectory != null
    val autoBackupInterval = uiState.autoBackupInterval

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CollapsingTopAppBar(
                surfaceColor = Color.Transparent,
                elevatedColor = Color.Transparent,
                collapsingTitle = CollapsingTitle.medium(titleText = stringResource(R.string.backup_restore_title)),
                navigationIcon = {
                    IconButton(onClick = { onEvent(BackupUiEvent.NavigateBack) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_round_arrow_back_24),
                            contentDescription = null
                        )
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { paddingValues ->
        ScrollbarLazyColumn(
            scaffoldPadding = paddingValues,
            blurTopEdge = true,
            contentPadding = PaddingValues(top = 8.dp)
        ) {
            uiState.lastBackupDate?.let { date ->
                item {
                    CardRow(
                        text = stringResource(
                            R.string.last_backup_date,
                            date.format(AppSettingsManager.dateFormat(uiState.dateFormat))
                        ),
                        icon = Icons.Rounded.History,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.action_create_backup),
                    subtitle = stringResource(R.string.create_backup_description),
                    painter = rememberVectorPainter(image = Icons.Rounded.FileUpload),
                    enabled = !uiState.isBusy,
                    onClick = { onEvent(BackupUiEvent.ShowCreateDialog) }
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.action_restore),
                    subtitle = stringResource(R.string.restore_description),
                    painter = rememberVectorPainter(image = Icons.Rounded.FileDownload),
                    enabled = !uiState.isBusy,
                    onClick = { onEvent(BackupUiEvent.SelectBackup) }
                )
            }
            item {
                SettingsCategory(title = stringResource(R.string.auto_backups))
            }
            if (!autoBackupAvailable) {
                item {
                    GrantPermissionCard(
                        title = stringResource(R.string.auto_backup_folder_access),
                        details = stringResource(R.string.auto_backup_folder_access_description),
                        painter = rememberVectorPainter(image = Icons.Outlined.Folder),
                        confirmButton = {
                            Button(
                                enabled = !uiState.isBusy,
                                onClick = { onEvent(BackupUiEvent.SelectDirectory) },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(stringResource(R.string.action_grant))
                            }
                        },
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    )
                }
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.auto_backups_frequency),
                    subtitle = autoBackupIntervalEntries[autoBackupInterval]?.let { stringResource(it) }
                        ?: pluralStringResource(
                            R.plurals.every_x_hours,
                            autoBackupInterval.toInt(),
                            autoBackupInterval.toInt()
                        ),
                    enabled = autoBackupAvailable && !uiState.isBusy,
                    onClick = { onEvent(BackupUiEvent.ShowAutoBackupInterval) }
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.auto_backups_directory),
                    subtitle = uiState.backupDirectory?.let { getReadableURI(it.toUri()) }.orEmpty(),
                    enabled = autoBackupAvailable && !uiState.isBusy,
                    onClick = {
                        onEvent(BackupUiEvent.SelectDirectory)
                    }
                )
            }
            item {
                PreferenceRow(
                    title = stringResource(R.string.auto_backups_max),
                    subtitle = uiState.autoBackupsNumber.toString(),
                    enabled = autoBackupAvailable && !uiState.isBusy,
                    onClick = {
                        onEvent(BackupUiEvent.ShowAutoBackupsNumber)
                    }
                )
            }
        }
    }

    val dismiss = { onEvent(BackupUiEvent.DismissDialog) }
    when (val dialog = uiState.dialog) {
        null -> Unit
        is BackupDialog.Create -> AlertDialog(
            title = {
                Text(
                    text = stringResource(R.string.action_create_backup),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column {
                    BackupOption(
                        text = stringResource(R.string.backup_option_games),
                        checked = true,
                        enabled = false,
                        onCheckedChange = {}
                    )
                    BackupOption(
                        text = stringResource(R.string.backup_option_settings),
                        checked = dialog.includeSettings,
                        onCheckedChange = { onEvent(BackupUiEvent.SetIncludeSettings(it)) }
                    )
                }
            },
            onDismissRequest = dismiss,
            confirmButton = {
                TextButton(onClick = { onEvent(BackupUiEvent.CreateBackup) }) {
                    Text(stringResource(R.string.action_create))
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
        BackupDialog.AutoBackupInterval -> SelectionDialog(
            selectedValue = autoBackupInterval,
            title = stringResource(R.string.auto_backups_frequency),
            onDismiss = dismiss,
            entries = autoBackupIntervalEntries.mapValues { stringResource(it.value) },
            onSelect = { onEvent(BackupUiEvent.SetAutoBackupInterval(it)) }
        )
        BackupDialog.AutoBackupsNumber -> SelectionDialog(
            selectedValue = uiState.autoBackupsNumber,
            title = stringResource(R.string.auto_backups_max),
            entries = (1..5).associateWith { it.toString() },
            onDismiss = dismiss,
            onSelect = { onEvent(BackupUiEvent.SetAutoBackupsNumber(it)) }
        )
        is BackupDialog.Restore -> AlertDialog(
            title = { Text(stringResource(R.string.restoring_backup)) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.restore_existing_data_alert),
                        fontWeight = FontWeight.SemiBold
                    )
                    dialog.restoreSettings?.let { checked ->
                        Spacer(modifier = Modifier.height(8.dp))
                        BackupOption(
                            text = stringResource(R.string.backup_restore_settings),
                            checked = checked,
                            onCheckedChange = { onEvent(BackupUiEvent.SetRestoreSettings(it)) }
                        )
                    }
                }
            },
            onDismissRequest = dismiss,
            confirmButton = {
                TextButton(onClick = { onEvent(BackupUiEvent.RestoreBackup) }) {
                    Text(stringResource(R.string.action_restore))
                }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
        is BackupDialog.RestoreError -> AlertDialog(
            title = {
                Text(stringResource(R.string.restore_backup_error))
            },
            text = {
                Column {
                    Box {
                        val lazyListState = rememberLazyListState()

                        if (!lazyListState.isScrolledToStart()) HorizontalDivider(
                            Modifier.align(
                                Alignment.TopCenter
                            )
                        )
                        if (!lazyListState.isScrolledToEnd()) HorizontalDivider(
                            Modifier.align(
                                Alignment.BottomCenter
                            )
                        )

                        ScrollbarLazyColumn(state = lazyListState) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                ) {
                                    Text(
                                        text = dialog.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        textAlign = TextAlign.Center,
                                        fontWeight = FontWeight(500),
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { onEvent(BackupUiEvent.CopyRestoreError) },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.export_string_copy))
                    }
                }
            },
            onDismissRequest = dismiss,
            confirmButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.dialog_ok))
                }
            }
        )
    }
}

@Composable
private fun BackupOption(
    text: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(48.dp), contentAlignment = Alignment.Center) {
            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun CardRow(
    text: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .padding(horizontal = 12.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(6.dp))
            .fillMaxWidth()
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.harmonizeWithPrimary())
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.padding(6.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

/**
 * Get readable path from URI
 */
private fun getReadableURI(uri: Uri): String {
    val path = uri.path.toString()
    return if (!path.contains("primary:")) {
        // TODO: readable name from other sources
        return path
    } else {
        Environment.getExternalStorageDirectory().absolutePath + "/" + path.split("primary:").last()
    }
}
