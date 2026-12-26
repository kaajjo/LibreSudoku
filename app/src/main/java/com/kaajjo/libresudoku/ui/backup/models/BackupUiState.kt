package com.kaajjo.libresudoku.ui.backup.models

import com.kaajjo.libresudoku.core.PreferencesConstants
import java.time.ZonedDateTime

/**
 * State of the backup and restore screen
 *
 * @property backupDirectory Saved directory URI while the app has access to it
 * @property autoBackupInterval Hours between automatic backups, or zero to disable them
 * @property autoBackupsNumber Maximum number of automatic backups to keep
 * @property lastBackupDate Time of the last successful backup
 * @property dateFormat User's date format for the last backup
 * @property isBusy Prevents overlapping backup and restore operations
 * @property dialog Currently visible dialog and its options
 */
data class BackupUiState(
    val backupDirectory: String? = null,
    val autoBackupInterval: Long = PreferencesConstants.DEFAULT_AUTOBACKUP_INTERVAL,
    val autoBackupsNumber: Int = PreferencesConstants.DEFAULT_AUTO_BACKUPS_NUMBER,
    val lastBackupDate: ZonedDateTime? = null,
    val dateFormat: String = "",
    val isBusy: Boolean = false,
    val dialog: BackupDialog? = null
)

/** Dialog shown on the backup screen, including any choices awaiting confirmation */
sealed interface BackupDialog {

    /**
     * Options for a manual backup. Game data is always included
     *
     * @property includeSettings Whether to include app and theme settings
     */
    data class Create(val includeSettings: Boolean = false) : BackupDialog

    /**
     * Confirmation before replacing the current game data
     *
     * @property restoreSettings Whether to apply the saved settings, or null if the file has none
     */
    data class Restore(val restoreSettings: Boolean?) : BackupDialog

    /**
     * Details of a failed read or restore operation
     *
     * @property message Error text shown in the dialog and available to copy
     */
    data class RestoreError(val message: String) : BackupDialog

    /**
     * Selects the time between automatic backups
     */
    data object AutoBackupInterval : BackupDialog

    /**
     * Selects how many automatic backup files to keep
     */
    data object AutoBackupsNumber : BackupDialog
}
