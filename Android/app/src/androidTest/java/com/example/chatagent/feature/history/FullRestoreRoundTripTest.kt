package com.example.chatagent.feature.history

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.feature.history.data.backup.FullBackupArchive
import com.example.chatagent.feature.history.domain.HistoryItem
import com.example.chatagent.platform.database.AppDatabaseProvider
import com.example.chatagent.platform.database.HistoryRecordMapping
import com.example.chatagent.platform.database.HistoryTransactions
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class FullRestoreRoundTripTest {
    @Test fun validatedRestoreReplacesDatabasePhotosAndPreferencesTogether() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "restore-roundtrip-${UUID.randomUUID()}").apply { mkdirs() }
        val context = IsolatedStorageContext(base, root)
        try {
            AppDatabaseProvider.openStandalone(context, context.getDatabasePath("app.db").path).useDatabase { db ->
                HistoryTransactions.replace(db, listOf(HistoryItem(id = "old")))
            }
            File(context.filesDir, "history_photos/old.jpg").apply { parentFile!!.mkdirs(); writeText("old photo") }
            File(root, "shared_prefs/appearance.xml.bak").apply { parentFile!!.mkdirs(); writeText("stale preferences") }
            val source = context.getDatabasePath("incoming.db")
            AppDatabaseProvider.openStandalone(context, source.path).useDatabase { db ->
                HistoryTransactions.replace(db, listOf(HistoryItem(id = "new", note = "restored")))
            }
            val bytes = ByteArrayOutputStream()
            ZipOutputStream(bytes).use { zip ->
                fun entry(name: String, data: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() }
                entry("meta.json", """{"version":2,"fullBackup":true,"recordCount":1}""".toByteArray())
                entry("database/app.db", source.readBytes())
                entry("photos/new.jpg", "new photo".toByteArray())
                entry("preferences/appearance.xml", "<?xml version=\"1.0\"?><map/>".toByteArray())
            }
            val stage = FullBackupArchive.stageRestore(context, bytes.toByteArray().inputStream())
            assertEquals(1, stage.photoCount)
            assertTrue(FullBackupArchive.applyPendingRestore(context))
            assertFalse(FullBackupArchive.applyPendingRestore(context))
            AppDatabaseProvider.openStandalone(context, context.getDatabasePath("app.db").path).useDatabase { db ->
                assertEquals(listOf("new"), HistoryRecordMapping.read(db).map { it.id })
            }
            assertEquals("new photo", File(context.filesDir, "history_photos/new.jpg").readText())
            assertFalse(File(context.filesDir, "history_photos/old.jpg").exists())
            assertFalse(File(root, "shared_prefs/appearance.xml.bak").exists())
            assertTrue(File(root, "shared_prefs/appearance.xml").isFile)
        } finally { root.deleteRecursively() }
    }

    private fun <T> com.example.chatagent.platform.database.AppDatabase.useDatabase(block: (com.example.chatagent.platform.database.AppDatabase) -> T): T =
        try { block(this) } finally { close() }

    private class IsolatedStorageContext(base: Context, private val root: File) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }
        override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }
        override fun getDatabasePath(name: String): File =
            (if (File(name).isAbsolute) File(name) else File(root, "databases/$name")).apply { parentFile!!.mkdirs() }
        override fun getApplicationInfo(): ApplicationInfo = ApplicationInfo(super.getApplicationInfo()).apply { dataDir = root.path }
    }
}
