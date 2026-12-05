package com.example.chatagent.feature.history

import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.platform.database.AppDatabaseProvider
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class FullRestoreCompatibilityTest {
    @Test fun futureSchemaIsRejectedBeforeItCanReplaceLiveDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "future-restore-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                db.execSQL("CREATE TABLE history_records (id TEXT PRIMARY KEY)")
                db.version = 999
            }
            val candidate = AppDatabaseProvider.openStandalone(context, file.absolutePath)
            try {
                assertTrue(runCatching { candidate.openHelper.writableDatabase }.isFailure)
            } finally { candidate.close() }
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { assertEquals(999, it.version) }
        } finally { context.deleteDatabase(name) }
    }
}
