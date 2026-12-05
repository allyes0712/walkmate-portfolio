package com.example.chatagent.platform.database

import android.content.Context
import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.music.data.db.MediaAnalysisRunEntity
import com.example.chatagent.feature.chat.data.db.ConversationEntity

import com.example.chatagent.feature.chat.retrieval.embedding.EmbeddingHistorySearch
import com.example.chatagent.feature.chat.retrieval.embedding.HistoryEmbeddingIndexer
import com.example.chatagent.feature.chat.retrieval.embedding.TextEmbeddingModel
import com.example.chatagent.feature.history.data.HistoryMediaSynchronizer
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.domain.HistoryItem

import com.example.chatagent.platform.database.migration.LegacyDatabaseImporter
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseIntegrationTest {
    private fun fixture(block: (Context, AppDatabase, File) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        check(base.packageName.endsWith(".refactor")) { "Use -PisolatedRefactorTests=true" }
        val id = UUID.randomUUID().toString()
        val root = File(base.cacheDir, "app-db-test-$id").apply { check(mkdir()) }
        val prefs = base.getSharedPreferences("fixture-$id", Context.MODE_PRIVATE)
        prefs.edit().putString("history_items_v1", HistoryJsonCodec().encode(listOf(HistoryItem(id="h", timestamp=1000, note="keep")))).commit()
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getDatabasePath(name: String): File = File(root, name)
            override fun getSharedPreferences(name: String, mode: Int) = prefs
            override fun getFilesDir() = root
        }
        val db = Room.inMemoryDatabaseBuilder(base, AppDatabase::class.java).allowMainThreadQueries().build()
        try { block(context, db, root) }
        finally { db.close(); prefs.edit().clear().commit(); root.deleteRecursively() }
    }

    private fun media(context: Context, version: Int) {
        val schema = InstrumentationRegistry.getInstrumentation().context.assets
            .open("com.example.chatagent.capability.music.data.db.MediaAnalysisDatabase/3.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database").getJSONArray("entities") }
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("media_analysis.db"), null).use { source ->
            val entities = (0 until schema.length()).map(schema::getJSONObject)
            for (entity in entities) {
                var create = entity.getString("createSql").replace("${'$'}{TABLE_NAME}", entity.getString("tableName"))
                if (version == 1) create = create.replace("music_tracks", "media_analysis_tracks")
                    .replace("`historyId` TEXT, ", "").replace("`contextType` TEXT NOT NULL, ", "")
                    .replace("`observedPlayCount` INTEGER NOT NULL, ", "").replace("`playCount` INTEGER NOT NULL, ", "")
                source.execSQL(create)
            }
            fun insert(table: String, values: Map<String, Any?>) {
                val entity = entities.first { it.getString("tableName") == table }
                val actual = if (table == "music_tracks" && version == 1) "media_analysis_tracks" else table
                val columns = mutableSetOf<String>()
                source.rawQuery("PRAGMA table_info($actual)", null).use { while(it.moveToNext()) columns.add(it.getString(1)) }
                val fields = entity.getJSONArray("fields")
                val chosen = (0 until fields.length()).map(fields::getJSONObject).filter {
                    it.getString("columnName") in columns && (it.getBoolean("notNull") || it.getString("columnName") in values)
                }
                val args = chosen.map { field -> val name = field.getString("columnName")
                    if (name in values) values[name] else if(field.getString("affinity")=="TEXT") "" else 0
                }.toTypedArray()
                source.execSQL("INSERT INTO $actual (${chosen.joinToString { it.getString("columnName") }}) VALUES (${chosen.joinToString { "?" }})", args)
            }
            insert("music_tracks", mapOf("id" to "track", "title" to "preserve", "playbackCount" to 4, "analysisCount" to 1))
            insert("media_playbacks", mapOf("id" to "play", "trackId" to "track", "historyId" to "h", "contextType" to "WALK", "playCount" to 4, "observedPlayCount" to 4))
            insert("media_analysis_runs", mapOf("id" to "analysis", "trackId" to "track"))
            source.version = version
        }
    }

    private fun migrationVersion(version: Int) = fixture { context, db, _ ->
        media(context, version)
        val sourceBefore = context.getDatabasePath("media_analysis.db").readBytes()
        File(context.getDatabasePath("ai_memory.db").absolutePath).writeText("unreadable AI intentionally ignored")
        LegacyDatabaseImporter(context, db).migrate()
        assertEquals("keep", HistoryRecordMapping.read(db).single().note)
        assertEquals("preserve", db.mediaAnalysisDao().findTrack("track").title)
        assertEquals(4, db.mediaAnalysisDao().findTrack("track").playbackCount)
        db.openHelper.readableDatabase.query("SELECT count(*) FROM media_analysis_runs").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
        db.openHelper.readableDatabase.query("SELECT count(*) FROM conversations").use { assertTrue(it.moveToFirst()); assertEquals(0,it.getInt(0)) }
        assertArrayEquals(sourceBefore, context.getDatabasePath("media_analysis.db").readBytes())
        db.aiMemoryDao().insertConversation(ConversationEntity("new", 10, null, null))
        LegacyDatabaseImporter(context, db).migrate()
        db.openHelper.readableDatabase.query("SELECT count(*) FROM conversations WHERE id='new'").use { assertTrue(it.moveToFirst()); assertEquals(1,it.getInt(0)) }
    }
    @Test fun mediaV1CopiesWithoutBrokenRenameMigration() = migrationVersion(1)
    @Test fun mediaV2PreservesAnalysisInsteadOfResettingIt() = migrationVersion(2)
    @Test fun mediaV3PreservesSourceAndDoesNotResetNewMemoryOnRetry() = migrationVersion(3)

    @Test fun failureBeforeReadyRollsBackAndRetrySucceeds() = fixture { context, db, _ ->
        media(context, 3)
        assertTrue(runCatching { LegacyDatabaseImporter(context, db) { error("simulated interruption") }.migrate() }.isFailure)
        assertTrue(db.historyRecordDao().records().isEmpty())
        assertNull(db.mediaAnalysisDao().findTrack("track"))
        LegacyDatabaseImporter(context, db).migrate()
        assertEquals(1, db.historyRecordDao().records().size)
    }

    @Test fun malformedHistoryNeverMarksTargetReady() = fixture { context, db, _ ->
        context.getSharedPreferences("history_records_prefs",0).edit().putString("history_items_v1", "broken").commit()
        assertTrue(runCatching { LegacyDatabaseImporter(context, db).migrate() }.isFailure)
        db.openHelper.readableDatabase.query("SELECT count(*) FROM storage_state").use { assertTrue(it.moveToFirst()); assertEquals(0,it.getInt(0)) }
    }

    @Test fun readySurvivesCloseAndReopenWithoutImportingAgain() = fixture { context, _, root ->
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val filename = File(root,"persistent-app.db").absolutePath
        fun open() = Room.databaseBuilder(base,AppDatabase::class.java,filename).allowMainThreadQueries().build()
        val first = open()
        try {
            LegacyDatabaseImporter(context,first).migrate()
            first.aiMemoryDao().insertConversation(ConversationEntity("after-ready",10,null,null))
            HistoryTransactions.replace(first,emptyList())
        } finally { first.close() }
        context.getSharedPreferences("history_records_prefs",0).edit().putString("history_items_v1","broken old source").commit()
        val reopened = open()
        try {
            LegacyDatabaseImporter(context,reopened).migrate()
            assertTrue(reopened.historyRecordDao().records().isEmpty())
            reopened.openHelper.readableDatabase.query("SELECT id FROM conversations WHERE id='after-ready'").use { assertTrue(it.moveToFirst()) }
        } finally { reopened.close() }
    }

    @Test fun recaptureDeletionRollsBackMusicAndHistoryTogether() = fixture { context, db, _ ->
        LegacyDatabaseImporter(context,db).migrate()
        val item = HistoryRecordMapping.read(db).single().copy(playlist=listOf(com.example.chatagent.capability.music.CapturedMedia(title="song",artist="artist",hasMedia=true,playCount=2)))
        HistoryMediaSynchronizer(db).replace(listOf(item))
        assertEquals(1,db.mediaAnalysisDao().findPlaybacksForHistory("h").size)
        val trackId = db.mediaAnalysisDao().findPlaybacksForHistory("h").single().trackId
        db.mediaAnalysisDao().upsertAnalysis(MediaAnalysisRunEntity("analysis-keep",trackId,1L,0L,"TEST",null,0f,0L,0))
        assertTrue(runCatching { db.runInTransaction {
            HistoryMediaSynchronizer(db).deleteRecapturedMusic("h",null)
            error("interrupted")
        } }.isFailure)
        assertEquals(1,HistoryRecordMapping.read(db).single().playlist.size)
        assertEquals(1,db.mediaAnalysisDao().findPlaybacksForHistory("h").size)
        HistoryMediaSynchronizer(db).deleteRecapturedMusic("h",null)
        assertTrue(HistoryRecordMapping.read(db).single().playlist.isEmpty())
        assertTrue(db.mediaAnalysisDao().findPlaybacksForHistory("h").isEmpty())
        assertNotNull(db.mediaAnalysisDao().findTrack(trackId))
        assertEquals(1, db.mediaAnalysisDao().findAnalyses(trackId).size)
    }

    @Test fun deletingHistoryKeepsMusicMasterEvenWithoutAnalysis() = fixture { context, db, _ ->
        LegacyDatabaseImporter(context,db).migrate()
        val item = HistoryRecordMapping.read(db).single().copy(playlist=listOf(com.example.chatagent.capability.music.CapturedMedia(title="song",artist="artist",hasMedia=true,playCount=1)))
        HistoryMediaSynchronizer(db).replace(listOf(item))
        val trackId = db.mediaAnalysisDao().findPlaybacksForHistory("h").single().trackId
        HistoryMediaSynchronizer(db).replace(emptyList())
        assertTrue(db.mediaAnalysisDao().findPlaybacksForHistory("h").isEmpty())
        assertNotNull(db.mediaAnalysisDao().findTrack(trackId))
        assertEquals(0, db.mediaAnalysisDao().findTrack(trackId).playbackCount)
    }

    @Test fun sourceAndSearchProjectionRollbackTogether() = fixture { context, db, _ ->
        LegacyDatabaseImporter(context, db).migrate()
        assertTrue(runCatching { db.runInTransaction {
            HistoryTransactions.replace(db, listOf(HistoryItem(id="replacement",timestamp=2000)))
            error("abort")
        } }.isFailure)
        assertEquals("h", db.historyRecordDao().records().single().id)
        assertEquals(listOf("h"),db.historySearchDao().findTimestampCandidateIds(0,2000,-1,-1,-1,-1,"","",100))
        HistoryTransactions.replace(db, emptyList())
        assertTrue(db.historySearchDao().findTimestampCandidateIds(0,2000,-1,-1,-1,-1,"","",100).isEmpty())
    }

    @Test fun staleEmbeddingCannotReappearAfterRecordEdit() = fixture { context, db, _ -> runBlocking {
        LegacyDatabaseImporter(context, db).migrate()
        val old = HistoryRecordMapping.read(db).single()
        val model = object : TextEmbeddingModel {
            override suspend fun embed(text: String): FloatArray {
                HistoryTransactions.replace(db,listOf(old.copy(note="changed")))
                return floatArrayOf(1f,0f)
            }
        }
        HistoryEmbeddingIndexer(db,model).rebuildEmbedding(old)
        assertNull(db.historySearchDao().findHistoryEmbedding("h"))
    } }

    @Test fun vectorsFromAnotherModelAreNotUsed() = fixture { context, db, _ -> runBlocking {
        LegacyDatabaseImporter(context, db).migrate()
        fun model(key: String) = object : TextEmbeddingModel {
            override val cacheKey = key
            override suspend fun embed(text: String) = floatArrayOf(1f,0f)
        }
        HistoryEmbeddingIndexer(db,model("one")).rebuildEmbedding(HistoryRecordMapping.read(db).single())
        assertEquals(1,HistoryEmbeddingIndexer(db,model("one")).loadAll().size)
        assertTrue(HistoryEmbeddingIndexer(db,model("two")).loadAll().isEmpty())
        val unfiltered = HistoryEmbeddingIndexer(db).loadAll()
        assertEquals("one", unfiltered.single().modelKey)
        assertTrue(EmbeddingHistorySearch(model("two")).search("query", HistoryRecordMapping.read(db), unfiltered).isEmpty())
    } }

    @Test fun indexingUsesDocumentRoleAndRebuildReplacesOldModelStamp() = fixture { context, db, _ -> runBlocking {
        LegacyDatabaseImporter(context, db).migrate()
        val record = HistoryRecordMapping.read(db).single()
        val old = object : TextEmbeddingModel {
            override val cacheKey = "old"
            override suspend fun embed(text: String) = floatArrayOf(1f, 0f)
        }
        var documentCalls = 0
        val replacement = object : TextEmbeddingModel {
            override val cacheKey = "embeddinggemma"
            override suspend fun embed(text: String): FloatArray = error("Missing document role")
            override suspend fun embedQuery(text: String) = floatArrayOf(0f, 1f)
            override suspend fun embedDocument(text: String): FloatArray { documentCalls++; return floatArrayOf(0f, 1f) }
        }
        HistoryEmbeddingIndexer(db, old).rebuildEmbedding(record)
        HistoryEmbeddingIndexer(db, replacement).rebuildEmbedding(record)
        assertTrue(documentCalls > 0)
        assertTrue(HistoryEmbeddingIndexer(db, old).loadAll().isEmpty())
        val indexed = HistoryEmbeddingIndexer(db, replacement).loadAll().single()
        assertEquals("embeddinggemma", indexed.modelKey)
        assertArrayEquals(floatArrayOf(0f, 1f), indexed.wholeEmbedding, 0f)
        assertEquals(record, HistoryRecordMapping.read(db).single())
    } }
}
