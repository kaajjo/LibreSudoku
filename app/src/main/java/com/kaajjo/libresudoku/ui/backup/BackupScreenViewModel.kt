package com.kaajjo.libresudoku.ui.backup

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kaajjo.libresudoku.R
import com.kaajjo.libresudoku.data.backup.BackupData
import com.kaajjo.libresudoku.data.backup.BackupFiles
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.data.datastore.ThemeSettingsManager
import com.kaajjo.libresudoku.domain.repository.DatabaseRepository
import com.kaajjo.libresudoku.domain.usecase.CreateBackupUseCase
import com.kaajjo.libresudoku.ui.backup.models.BackupDialog
import com.kaajjo.libresudoku.ui.backup.models.BackupUiEvent
import com.kaajjo.libresudoku.ui.backup.models.BackupUiSideEffect
import com.kaajjo.libresudoku.ui.backup.models.BackupUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import javax.inject.Inject

@HiltViewModel
class BackupScreenViewModel @Inject constructor(
    private val appSettingsManager: AppSettingsManager,
    private val themeSettingsManager: ThemeSettingsManager,
    private val createBackupUseCase: CreateBackupUseCase,
    private val databaseRepository: DatabaseRepository,
    private val backupFiles: BackupFiles
) : ViewModel() {
    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState = _uiState.asStateFlow()

    private val effectChannel = Channel<BackupUiSideEffect>(Channel.BUFFERED)
    val effect = effectChannel.receiveAsFlow()

    private val state get() = _uiState.value
    private val accessibleDirectories = MutableStateFlow(emptySet<String>())
    private var directoryAccessJob: Job? = null
    private var backupJson: String? = null
    private var pendingRestore: BackupData? = null

    init {
        viewModelScope.launch {
            val directory = appSettingsManager.backupUri.combine(accessibleDirectories) { uri, grants ->
                uri.takeIf { it in grants }
            }
            combine(
                directory,
                appSettingsManager.autoBackupInterval,
                appSettingsManager.autoBackupsNumber,
                appSettingsManager.lastBackupDate,
                appSettingsManager.dateFormat
            ) { uri, interval, number, date, format ->
                { current: BackupUiState ->
                    current.copy(
                        backupDirectory = uri,
                        autoBackupInterval = interval,
                        autoBackupsNumber = number,
                        lastBackupDate = date,
                        dateFormat = format
                    )
                }
            }.collect { updateSettings ->
                _uiState.update(updateSettings)
            }
        }
    }

    fun sendEvent(event: BackupUiEvent) {
        if (state.isBusy && event != BackupUiEvent.ScreenResumed && event != BackupUiEvent.NavigateBack) return

        when (event) {
            BackupUiEvent.ScreenResumed -> refreshDirectoryAccess()
            BackupUiEvent.NavigateBack -> produceSideEffect(BackupUiSideEffect.NavigateBack)
            BackupUiEvent.DismissDialog -> dismissDialog()
            BackupUiEvent.ShowCreateDialog -> showDialog(BackupDialog.Create())
            is BackupUiEvent.SetIncludeSettings -> setIncludeSettings(event.enabled)
            BackupUiEvent.CreateBackup -> createBackup()
            is BackupUiEvent.SaveDestinationSelected -> saveBackup(event.uri)
            BackupUiEvent.SelectBackup -> produceSideEffect(BackupUiSideEffect.SelectBackup)
            is BackupUiEvent.BackupSelected -> prepareRestore(event.uri)
            is BackupUiEvent.SetRestoreSettings -> setRestoreSettings(event.enabled)
            BackupUiEvent.RestoreBackup -> restoreBackup()
            BackupUiEvent.CopyRestoreError -> copyRestoreError()
            BackupUiEvent.SelectDirectory -> produceSideEffect(BackupUiSideEffect.SelectDirectory)
            is BackupUiEvent.DirectorySelected -> setBackupDirectory(event.uri)
            BackupUiEvent.ShowAutoBackupInterval -> showDialog(BackupDialog.AutoBackupInterval)
            is BackupUiEvent.SetAutoBackupInterval -> setAutoBackupInterval(event.hours)
            BackupUiEvent.ShowAutoBackupsNumber -> showDialog(BackupDialog.AutoBackupsNumber)
            is BackupUiEvent.SetAutoBackupsNumber -> setAutoBackupsNumber(event.number)
        }
    }

    private fun showDialog(dialog: BackupDialog) {
        _uiState.update { it.copy(dialog = dialog) }
    }

    private fun dismissDialog() {
        pendingRestore = null
        _uiState.update { it.copy(dialog = null) }
    }

    private fun setIncludeSettings(enabled: Boolean) {
        val dialog = state.dialog as? BackupDialog.Create ?: return
        showDialog(dialog.copy(includeSettings = enabled))
    }

    private fun createBackup() {
        val dialog = state.dialog as? BackupDialog.Create ?: return
        runBackupOperation(onError = { showSnackbar(R.string.creating_backup_error) }) {
            backupJson = checkNotNull(createBackupUseCase(includeSettings = dialog.includeSettings))
            produceSideEffect(BackupUiSideEffect.SelectSaveDestination)
        }
    }

    private fun saveBackup(uri: Uri?) {
        val json = backupJson ?: return
        backupJson = null
        if (uri == null) return

        runBackupOperation(onError = { showSnackbar(R.string.save_backup_error) }) {
            backupFiles.write(uri, json)
            appSettingsManager.setLastBackupDate(ZonedDateTime.now())
            showSnackbar(R.string.save_backup_success)
        }
    }

    private fun prepareRestore(uri: Uri) {
        runBackupOperation(onError = ::showRestoreError) {
            val backup = backupFiles.read(uri)
            pendingRestore = backup
            showDialog(BackupDialog.Restore(restoreSettings = backup.settings?.let { true }))
        }
    }

    private fun setRestoreSettings(enabled: Boolean) {
        val dialog = state.dialog as? BackupDialog.Restore ?: return
        if (dialog.restoreSettings != null) showDialog(dialog.copy(restoreSettings = enabled))
    }

    private fun restoreBackup() {
        val dialog = state.dialog as? BackupDialog.Restore ?: return
        val backup = pendingRestore ?: return
        pendingRestore = null
        runBackupOperation(onError = ::showRestoreError) {
            databaseRepository.restore(backup)
            if (dialog.restoreSettings == true) {
                backup.settings?.setSettings(appSettingsManager, themeSettingsManager)
            }
            showSnackbar(R.string.restore_backup_success)
        }
    }

    private fun runBackupOperation(onError: (Exception) -> Unit, operation: suspend () -> Unit) {
        _uiState.update { it.copy(isBusy = true, dialog = null) }
        viewModelScope.launch {
            try {
                operation()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                onError(e)
            } finally {
                _uiState.update { it.copy(isBusy = false) }
            }
        }
    }

    private fun showRestoreError(error: Exception) {
        showDialog(BackupDialog.RestoreError(error.message ?: error.toString()))
    }

    private fun copyRestoreError() {
        val dialog = state.dialog as? BackupDialog.RestoreError ?: return
        produceSideEffect(BackupUiSideEffect.CopyRestoreError(dialog.message))
    }

    private fun refreshDirectoryAccess() {
        directoryAccessJob?.cancel()
        directoryAccessJob = viewModelScope.launch {
            accessibleDirectories.value = backupFiles.accessibleDirectories()
        }
    }

    private fun setBackupDirectory(uri: Uri) {
        viewModelScope.launch {
            try {
                backupFiles.persistAccess(uri)
                appSettingsManager.setBackupUri(uri.toString())
                refreshDirectoryAccess()
            } catch (e: SecurityException) {
                showSnackbar(R.string.auto_backup_folder_access_description)
            }
        }
    }

    private fun setAutoBackupInterval(hours: Long) {
        dismissDialog()
        viewModelScope.launch {
            appSettingsManager.setAutoBackupInterval(hours)
            produceSideEffect(BackupUiSideEffect.ScheduleAutoBackup(hours))
        }
    }

    private fun setAutoBackupsNumber(number: Int) {
        dismissDialog()
        viewModelScope.launch { appSettingsManager.setAutoBackupsNumber(number) }
    }

    private fun showSnackbar(@StringRes message: Int) {
        produceSideEffect(BackupUiSideEffect.ShowSnackbar(message))
    }

    private fun produceSideEffect(effect: BackupUiSideEffect) {
        viewModelScope.launch { effectChannel.send(effect) }
    }
}
