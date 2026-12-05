package com.example.chatagent.feature.history

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.data.backup.BackupManager
import com.example.chatagent.feature.history.data.backup.HistoryBackupArchive
import com.example.chatagent.feature.history.data.storage.HistoryJsonStorage
import com.example.chatagent.feature.history.data.storage.JsonHistoryRecordStore
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryBackupInstrumentedTest {

    @Test
    fun bundledBackupRestoresRecordsAndPhotosOnCleanInstall() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val records = HistoryRepository.getInstance(context).getAllRecords()
        val photoRecords = records.filter { it.photoPath != null }

        assertTrue("Expected 13 bundled History records, actual=${records.size}", records.size == 13)
        assertTrue("Expected 17 restored photo files", BackupManager.getDataStats(context).photoCount == 17)
        assertTrue("A restored History photo path is broken", photoRecords.all { File(it.photoPath!!).isFile })
    }

    @Test
    fun exportCurrentHistoryBackupToExternalFiles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val stats = BackupManager.getDataStats(context)
        assertTrue("No History records to back up", stats.recordCount > 0)

        val source = BackupManager.createBackupZip(context).getOrThrow()
        val outputDir = context.getExternalFilesDir("backups")
            ?: error("External backup directory is unavailable")
        outputDir.mkdirs()
        val output = File(outputDir, "initial_history_backup.zip")
        source.copyTo(output, overwrite = true)

        Log.i(
            TAG,
            "Exported ${stats.recordCount} records and ${stats.photoCount} photos to ${output.absolutePath}"
        )
        assertTrue(output.isFile && output.length() > 0L)
    }

    @Test
    fun currentAppDbExportRoundTripsIntoAnIndependentStore() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val sourceRecords = HistoryRepository.getInstance(context).getAllRecords()
        val zip = BackupManager.createBackupZip(context).getOrThrow()
        var restoredJson: String? = null
        val target = JsonHistoryRecordStore(object : HistoryJsonStorage {
            override fun read(): String? = restoredJson
            override fun write(json: String) { restoredJson = json }
        })
        val photoDir = File(context.cacheDir, "backup-roundtrip-photos-${System.nanoTime()}")
        val tempDir = File(context.cacheDir, "backup-roundtrip-temp-${System.nanoTime()}")

        val result = zip.inputStream().use {
            HistoryBackupArchive().restore(it, photoDir, tempDir, target, overwrite = true)
        }
        val restored = target.getAllRecords()
        assertTrue("Record count changed", restored.size == sourceRecords.size)
        assertTrue("Record IDs/order changed", restored.map { it.id } == sourceRecords.map { it.id })
        assertTrue("Reported restore count differs", result.restoredRecords == sourceRecords.size)
        assertTrue("Restored photo path is broken", restored.filter { it.photoPath != null }
            .all { File(checkNotNull(it.photoPath)).isFile })
    }

    companion object {
        private const val TAG = "HistoryBackupTest"
    }
}
