package com.kaajjo.libresudoku.ui.backup.models

import android.net.Uri

/** User actions and document picker results for the backup screen */
sealed interface BackupUiEvent {

    /**
     * Rechecks persisted folder permissions when the screen becomes active
     */
    data object ScreenResumed : BackupUiEvent

    /**
     * Requests navigation back from the backup screen
     */
    data object NavigateBack : BackupUiEvent

    /**
     * Closes the current dialog and discards any backup awaiting confirmation
     */
    data object DismissDialog : BackupUiEvent

    /**
     * Opens the backup options with only games selected
     */
    data object ShowCreateDialog : BackupUiEvent

    /**
     * Changes the settings checkbox for a new backup
     *
     * @property enabled Whether to include app and theme settings in the file
     */
    data class SetIncludeSettings(val enabled: Boolean) : BackupUiEvent

    /**
     * Builds the backup with the selected options before asking where to save it
     */
    data object CreateBackup : BackupUiEvent

    /**
     * Returns the result of the create-document picker
     *
     * @property uri Destination document, or null to discard the prepared backup on cancellation
     */
    data class SaveDestinationSelected(val uri: Uri?) : BackupUiEvent

    /**
     * Requests a JSON file to restore
     */
    data object SelectBackup : BackupUiEvent

    /**
     * Reads the selected backup before asking for confirmation
     *
     * @property uri Document returned by the open-document picker
     */
    data class BackupSelected(val uri: Uri) : BackupUiEvent

    /**
     * Changes the settings checkbox in the restore dialog
     *
     * @property enabled Whether to apply the saved settings after restoring the database
     */
    data class SetRestoreSettings(val enabled: Boolean) : BackupUiEvent

    /**
     * Confirms replacement of the game data using the current restore options
     */
    data object RestoreBackup : BackupUiEvent

    /**
     * Requests a copy of the details shown in the restore error dialog
     */
    data object CopyRestoreError : BackupUiEvent

    /**
     * Requests a folder for automatic backups
     */
    data object SelectDirectory : BackupUiEvent

    /**
     * Requests persistent read and write access to the selected folder
     *
     * @property uri Directory tree returned by the system picker
     */
    data class DirectorySelected(val uri: Uri) : BackupUiEvent

    /**
     * Opens the automatic backup frequency selector
     */
    data object ShowAutoBackupInterval : BackupUiEvent

    /**
     * Saves the selected frequency and requests a schedule update
     *
     * @property hours Hours between backups, or zero to turn off automatic backups
     */
    data class SetAutoBackupInterval(val hours: Long) : BackupUiEvent

    /**
     * Opens the selector for the number of automatic backups to keep
     */
    data object ShowAutoBackupsNumber : BackupUiEvent

    /**
     * Saves the retention limit for automatic backups
     *
     * @property number Maximum number of automatic backup files to keep
     */
    data class SetAutoBackupsNumber(val number: Int) : BackupUiEvent
}
