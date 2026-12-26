package com.kaajjo.libresudoku.data.backup

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kaajjo.libresudoku.data.datastore.AppSettingsManager
import com.kaajjo.libresudoku.domain.usecase.CreateBackupUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@HiltWorker
class BackupWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParameters: WorkerParameters,
    private val appSettingsManager: AppSettingsManager,
    private val createBackup: CreateBackupUseCase
) : CoroutineWorker(context, workerParameters) {

    override suspend fun doWork(): Result {
        var backupSuccessfull = false

        try {
            val backupUri = appSettingsManager.backupUri.first()

            if (backupUri.isEmpty()) {
                Log.i(
                    WORK_NAME_AUTO_BACKUP,
                    "Automatic backup skipped: URI is empty"
                )
                return Result.failure()
            }

            if (context.contentResolver.persistedUriPermissions.none { it.uri == backupUri.toUri() }) {
                Log.i(
                    WORK_NAME_AUTO_BACKUP,
                    "Automatic backup skipped: not persisted URI"
                )
                return Result.failure()
            }

            val documentFile = DocumentFile.fromTreeUri(context, backupUri.toUri())
            if (documentFile != null) {
                val backupJson = createBackup(includeSettings = true, skipIfEmpty = true)
                if (backupJson == null) {
                    Log.i(WORK_NAME_AUTO_BACKUP, "Automatic backup skipped: Nothing to backup")
                    return Result.failure()
                }

                val file = documentFile.createFile(
                    "application/json",
                    BackupData.nameAuto
                )

                if (file != null) {
                    val outputStream = context.contentResolver.openOutputStream(file.uri)
                    if (outputStream == null) {
                        Log.e(WORK_NAME_AUTO_BACKUP, "Automatic backup failed: could not open the file")
                        file.delete()
                        return Result.failure()
                    }
                    outputStream.use { it.write(backupJson.toByteArray()) }
                    backupSuccessfull = true

                    appSettingsManager.setLastBackupDate(ZonedDateTime.now())
                }
                val autoBackupsNumber = appSettingsManager.autoBackupsNumber.first()

                documentFile.listFiles()
                    .filter { BackupData.regexAuto.matches(it.name ?: "") }
                    .sortedByDescending { it.name }
                    .drop(autoBackupsNumber)
                    .forEach { it.delete() }
            }
        } catch (e: Exception) {
            Log.e(WORK_NAME_AUTO_BACKUP, e.message.toString())
            return Result.failure()
        }
        Log.i(
            WORK_NAME_AUTO_BACKUP,
            "Automatic backup created. T=${
                LocalDateTime.now().format(DateTimeFormatter.ISO_DATE_TIME)
            }"
        )
        return if (backupSuccessfull) Result.success() else Result.failure()
    }

    companion object {
        fun setupWorker(context: Context, intervalHours: Long) {
            if (intervalHours < 1) {
                cancelWorker(context)
                return
            }

            val periodicWorkRequest = PeriodicWorkRequest.Builder(
                BackupWorker::class.java,
                Duration.ofHours(intervalHours)
            ).build()

            val workManager = WorkManager.getInstance(context)
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME_AUTO_BACKUP,
                ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                periodicWorkRequest
            )
        }

        fun cancelWorker(context: Context) {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(WORK_NAME_AUTO_BACKUP)
        }
    }
}

private const val WORK_NAME_AUTO_BACKUP = "AutomaticBackupWorker"