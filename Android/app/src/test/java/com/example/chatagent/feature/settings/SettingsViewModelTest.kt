package com.example.chatagent.feature.settings

import com.example.chatagent.feature.history.data.*
import com.example.chatagent.feature.history.data.backup.BackupInspection
import com.example.chatagent.feature.history.data.backup.DataStats
import com.example.chatagent.feature.history.data.backup.RestoreResult
import com.example.chatagent.feature.settings.data.SettingsBackupService
import com.example.chatagent.feature.settings.presentation.SettingsViewModel
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private class Backup : SettingsBackupService {
        var creates = 0
        var restored: Pair<String, Boolean>? = null
        var failure = false
        var full = false
        val ready = CompletableDeferred<Unit>()
        override suspend fun stats() = DataStats(2, 3, 40)
        override suspend fun inspect(document: String) = BackupInspection(
            2, 3, "today", 40,
            version = if (full) 2 else 1,
            isFullBackup = full
        )
        override suspend fun create(): File {
            creates++
            ready.await()
            if (failure) error("disk full")
            return File("backup.zip")
        }
        override suspend fun restore(document: String, overwrite: Boolean): RestoreResult {
            if (failure) error("invalid backup")
            restored = document to overwrite
            return RestoreResult(2, 3, overwrite, requiresRestart = full)
        }
    }

    @Test fun duplicateRequestsAreRejectedAndShareSurvivesUntilConsumed() = runTest {
        val backup = Backup()
        val model = SettingsViewModel(backup, backgroundScope)
        model.createBackup()
        model.createBackup()
        runCurrent()
        assertEquals(1, backup.creates)
        assertTrue(model.uiState.value.isProcessing)
        backup.ready.complete(Unit)
        runCurrent()
        assertFalse(model.uiState.value.isProcessing)
        assertEquals(File("backup.zip"), model.uiState.value.shareFile)
        model.consumeShare()
        assertNull(model.uiState.value.shareFile)
    }

    @Test fun restoreFailureRetainsSelectionForRetryAndHonorsOverwrite() = runTest {
        val backup = Backup()
        val model = SettingsViewModel(backup, backgroundScope)
        model.inspect("content://backup")
        runCurrent()
        backup.failure = true
        model.restore(true)
        runCurrent()
        assertNotNull(model.uiState.value.pendingRestoreTarget)
        assertTrue(model.uiState.value.notice!!.contains("invalid backup"))
        assertFalse(model.uiState.value.isProcessing)
        backup.failure = false
        model.restore(true)
        runCurrent()
        assertEquals("content://backup" to true, backup.restored)
        assertNull(model.uiState.value.pendingRestoreTarget)
    }

    @Test fun createFailureClearsBusyStateAndAllowsRetry() = runTest {
        val backup = Backup().apply { failure = true; ready.complete(Unit) }
        val model = SettingsViewModel(backup, backgroundScope)
        model.createBackup()
        runCurrent()
        assertFalse(model.uiState.value.isProcessing)
        assertNull(model.uiState.value.shareFile)
        backup.failure = false
        model.createBackup()
        runCurrent()
        assertEquals(2, backup.creates)
        assertNotNull(model.uiState.value.shareFile)
    }

    @Test fun fullRestoreRequestsColdRestartWithoutReadingReplacedDatabase() = runTest {
        val backup = Backup().apply { full = true }
        val model = SettingsViewModel(backup, backgroundScope)
        model.inspect("content://full-backup")
        runCurrent()
        model.restore(true)
        runCurrent()
        assertEquals("content://full-backup" to true, backup.restored)
        assertTrue(model.uiState.value.restartRequired)
        assertTrue(model.uiState.value.notice!!.contains("완전히 종료"))
    }
}
