package com.example.chatagent.feature.settings.data

import android.content.Context
import android.net.Uri
import com.example.chatagent.feature.history.data.backup.BackupInspection
import com.example.chatagent.feature.history.data.backup.BackupManager
import com.example.chatagent.feature.history.data.backup.DataStats
import com.example.chatagent.feature.history.data.backup.RestoreResult
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** URI is an opaque document identifier; only the Android adapter resolves it. */
interface SettingsBackupService {
    suspend fun stats(): DataStats
    suspend fun inspect(document: String): BackupInspection
    suspend fun create(): File
    suspend fun restore(document: String, overwrite: Boolean): RestoreResult
}

class AndroidSettingsBackupService(context: Context) : SettingsBackupService {
    private val context = context.applicationContext
    override suspend fun stats() = withContext(Dispatchers.IO) { BackupManager.getDataStats(context) }
    override suspend fun inspect(document: String) =
        BackupManager.inspectBackupZip(context, Uri.parse(document)).getOrThrow()
    override suspend fun create() = BackupManager.createBackupZip(context).getOrThrow()
    override suspend fun restore(document: String, overwrite: Boolean) =
        BackupManager.restoreBackupZip(context, Uri.parse(document), overwrite).getOrThrow()
}
