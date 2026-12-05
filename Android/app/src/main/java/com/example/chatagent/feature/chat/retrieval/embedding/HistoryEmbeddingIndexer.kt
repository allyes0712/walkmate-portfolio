package com.example.chatagent.feature.chat.retrieval.embedding

import com.example.chatagent.feature.chat.retrieval.HistorySearchTextBuilder
import com.example.chatagent.feature.history.data.db.HistoryEmbeddingEntity
import com.example.chatagent.feature.history.domain.HistoryItem
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** History 원본 저장과 독립적으로 embedding index를 재생성/갱신한다. */
class HistoryEmbeddingIndexer(
    private val database: com.example.chatagent.platform.database.AppDatabase,
    private val model: TextEmbeddingModel? = null
) {
    private val dao = database.historySearchDao()

    suspend fun rebuildEmbedding(history: HistoryItem) {
        val modelKey = model?.cacheKey ?: error("TextEmbeddingModel is required")
        val text = HistorySearchTextBuilder.build(history)
        val embeddingModel = model ?: error("TextEmbeddingModel is required to rebuild an embedding")
        val whole = embeddingModel.embedDocument(text.whole)
        val location = text.location?.let { embeddingModel.embedDocument(it) }
        val note = text.note?.let { embeddingModel.embedDocument(it) }
        val weather = text.weather?.let { embeddingModel.embedDocument(it) }
        val media = text.media?.let { embeddingModel.embedDocument(it) }
        database.runInTransaction {
        if (model?.cacheKey != modelKey || com.example.chatagent.platform.database.HistoryRecordMapping.read(database).none { it == history }) return@runInTransaction
        dao.upsertHistoryEmbedding(
            HistoryEmbeddingEntity(
                history.id,
                whole.toBytes(),
                location?.toBytes(),
                note?.toBytes(),
                weather?.toBytes(),
                media?.toBytes()
            )
        )
        database.openHelper.writableDatabase.execSQL(
            "INSERT OR REPLACE INTO history_embedding_stamps(historyId,modelKey,sourceHash) VALUES(?,?,?)",
            arrayOf(history.id, modelKey, sourceHash(history)))
        }
    }

    suspend fun rebuildAllEmbeddings(histories: List<HistoryItem>) {
        histories.forEach { rebuildEmbedding(it) }
    }

    fun deleteEmbedding(historyId: String) {
        dao.deleteHistoryEmbedding(historyId)
        database.openHelper.writableDatabase.execSQL("DELETE FROM history_embedding_stamps WHERE historyId=?", arrayOf(historyId))
    }

    fun loadAll(): List<StoredHistoryEmbedding> {
        val records = com.example.chatagent.platform.database.HistoryRecordMapping.read(database).associateBy { it.id }
        val valid = mutableMapOf<String, String>()
        database.openHelper.readableDatabase.query("SELECT historyId,modelKey,sourceHash FROM history_embedding_stamps").use { cursor ->
            while (cursor.moveToNext()) {
                val record = records[cursor.getString(0)] ?: continue
                if ((model == null || model.cacheKey == cursor.getString(1)) && sourceHash(record) == cursor.getString(2)) valid[record.id] = cursor.getString(1)
            }
        }
        return dao.findAllHistoryEmbeddings().filter { it.historyId in valid }.map { entity ->
        StoredHistoryEmbedding(
            entity.historyId,
            entity.wholeEmbedding.toFloatArray(),
            entity.locationEmbedding?.toFloatArray(),
            entity.noteEmbedding?.toFloatArray(),
            entity.weatherEmbedding?.toFloatArray(),
            entity.mediaEmbedding?.toFloatArray(),
            modelKey = valid.getValue(entity.historyId)
        )
    }
    }

    private fun sourceHash(history: HistoryItem): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(com.example.chatagent.feature.history.data.storage.HistoryJsonCodec().encode(listOf(history)).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    companion object {
        private fun FloatArray.toBytes(): ByteArray = ByteBuffer
            .allocate(size * Float.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
            .also { buffer -> forEach(buffer::putFloat) }
            .array()

        private fun ByteArray.toFloatArray(): FloatArray {
            if (isEmpty() || size % Float.SIZE_BYTES != 0) return floatArrayOf()
            val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(size / Float.SIZE_BYTES) { buffer.float }
        }
    }
}
