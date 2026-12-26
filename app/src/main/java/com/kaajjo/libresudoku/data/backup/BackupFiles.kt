package com.kaajjo.libresudoku.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** Access to backup documents and directories selected through the system picker */
class BackupFiles @Inject constructor(@ApplicationContext context: Context) {
    private val resolver = context.contentResolver

    suspend fun read(uri: Uri): BackupData = withContext(Dispatchers.IO) {
        val input = resolver.openInputStream(uri) ?: throw IOException("Could not open the backup file")
        decodeBackup(input.bufferedReader().use { it.readText() })
    }

    suspend fun write(uri: Uri, json: String) = withContext(Dispatchers.IO) {
        val output = resolver.openOutputStream(uri) ?: throw IOException("Could not open the backup file")
        output.use { it.write(json.toByteArray()) }
    }

    suspend fun persistAccess(uri: Uri) = withContext(Dispatchers.IO) {
        resolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
    }

    suspend fun accessibleDirectories(): Set<String> = withContext(Dispatchers.IO) {
        resolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .mapTo(mutableSetOf()) { it.uri.toString() }
    }
}
