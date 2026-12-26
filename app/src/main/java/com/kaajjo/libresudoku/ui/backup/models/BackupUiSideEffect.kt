package com.kaajjo.libresudoku.ui.backup.models

import androidx.annotation.StringRes

/** One-time actions handled by the backup screen */
sealed interface BackupUiSideEffect {

    /**
     * Pops the backup screen from the navigation stack
     */
    data object NavigateBack : BackupUiSideEffect

    /**
     * Opens the create-document picker with a suggested file name for the prepared backup
     */
    data object SelectSaveDestination : BackupUiSideEffect

    /**
     * Opens the document picker for a JSON backup
     */
    data object SelectBackup : BackupUiSideEffect

    /**
     * Opens the directory picker for automatic backups
     */
    data object SelectDirectory : BackupUiSideEffect

    /**
     * Copies the restore error to the clipboard
     *
     * @property message Error details from the current dialog
     */
    data class CopyRestoreError(val message: String) : BackupUiSideEffect

    /**
     * Displays the result of a backup or restore action
     *
     * @property message String resource resolved by the screen in the current locale
     */
    data class ShowSnackbar(@StringRes val message: Int) : BackupUiSideEffect

    /**
     * Updates the periodic backup worker after the interval is saved
     *
     * @property hours Repeat interval in hours, or zero to cancel scheduled backups
     */
    data class ScheduleAutoBackup(val hours: Long) : BackupUiSideEffect
}
