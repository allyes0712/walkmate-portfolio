package com.example.chatagent.platform.database.migration

import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.chatagent.feature.memory.data.db.ConversationFieldRecordRow
import org.json.JSONArray
import java.security.MessageDigest

/** Consolidates copies of the same extraction, retaining each field's value and target. */
internal object ConversationStatementMigration {
    private data class Fact(
        val sourceMessageId: String, val sourceMessageCreatedAt: Long, val expression: String,
        val sourceEvidence: String, val topic: String, val sentiment: String?, val createdAt: Long
    ) {
        fun values() = listOf(sourceMessageId, sourceMessageCreatedAt, expression, sourceEvidence, topic, sentiment, createdAt)
    }
    private data class Row(val id: String, val field: String, val fact: Fact,
                           val fieldValue: String, val entityKey: String?, val entityLabel: String?, val historyId: String?) {
        fun tagValues() = listOf(fieldValue, entityKey, entityLabel, historyId)
        fun baseId(): String {
            val base = id.removeSuffix(":$field")
            val index = base.removePrefix("${fact.sourceMessageId}:")
            return if (id.endsWith(":$field") && base.startsWith("${fact.sourceMessageId}:") && index.toIntOrNull() != null) base else id
        }
    }

    fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE conversation_statements (
            id TEXT NOT NULL PRIMARY KEY, sourceMessageId TEXT NOT NULL, sourceMessageCreatedAt INTEGER NOT NULL,
            expression TEXT NOT NULL, sourceEvidence TEXT NOT NULL, topic TEXT NOT NULL,
            sentiment TEXT, createdAt INTEGER NOT NULL
        )""".trimIndent())
        db.execSQL("CREATE INDEX index_conversation_statements_sourceMessageId ON conversation_statements(sourceMessageId)")
        db.execSQL("CREATE INDEX index_conversation_statements_createdAt ON conversation_statements(createdAt)")
        db.execSQL("""CREATE TABLE conversation_statement_fields (
            statementId TEXT NOT NULL, field TEXT NOT NULL, fieldValue TEXT NOT NULL, entityKey TEXT, entityLabel TEXT,
            PRIMARY KEY(statementId, field),
            FOREIGN KEY(statementId) REFERENCES conversation_statements(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )""".trimIndent())
        db.execSQL("CREATE INDEX index_conversation_statement_fields_statementId ON conversation_statement_fields(statementId)")
        db.execSQL("CREATE INDEX index_conversation_statement_fields_field_entityKey ON conversation_statement_fields(field,entityKey)")
        db.execSQL("""CREATE TABLE conversation_statement_history_links (
            statementId TEXT NOT NULL, field TEXT NOT NULL, historyId TEXT NOT NULL,
            PRIMARY KEY(statementId, field, historyId),
            FOREIGN KEY(statementId,field) REFERENCES conversation_statement_fields(statementId,field) ON UPDATE NO ACTION ON DELETE CASCADE
        )""".trimIndent())
        db.execSQL("CREATE INDEX index_conversation_statement_history_links_statementId_field ON conversation_statement_history_links(statementId,field)")
        db.execSQL("CREATE INDEX index_conversation_statement_history_links_historyId ON conversation_statement_history_links(historyId)")

        val fields = listOf("WEATHER", "LOCATION", "MEDIA", "ROUTE", "WALK")
        val rows = fields.flatMap { field ->
            db.query("SELECT * FROM conversation_${field.lowercase(java.util.Locale.ROOT)}_records ORDER BY id").use { cursor ->
                fun string(name: String) = cursor.getString(cursor.getColumnIndexOrThrow(name))
                fun long(name: String) = cursor.getLong(cursor.getColumnIndexOrThrow(name))
                buildList {
                    while (cursor.moveToNext()) add(Row(string("id"), field,
                        Fact(string("sourceMessageId"), long("sourceMessageCreatedAt"), string("expression"),
                            string("sourceEvidence"), string("topic"), string("sentiment"), long("createdAt")),
                        string("fieldValue"), string("entityKey"), string("entityLabel"), string("historyId")))
                }
            }
        }
        val usedIds = mutableSetOf<String>()
        rows.groupBy(Row::baseId).forEach { (base, copies) ->
            val facts = copies.groupBy(Row::fact)
            facts.forEach { (fact, factRows) ->
                // Nonstandard/imported IDs can collide. Keep conflicting facts/field values apart.
                val conflicts = factRows.groupBy(Row::field).values.any { sameField ->
                    sameField.map(Row::tagValues).distinct().size > 1
                }
                val groups = if (conflicts) factRows.map(::listOf) else listOf(factRows)
                groups.forEach { group ->
                    val id = if (facts.size == 1 && !conflicts) base else "$base:legacy:" + digest(
                        fact.values() + if (conflicts) listOf(group.single().id, group.single().field) + group.single().tagValues() else emptyList())
                    check(usedIds.add(id)) { "Conflicting conversation statement ID: $id" }
                    db.execSQL("INSERT INTO conversation_statements VALUES (?,?,?,?,?,?,?,?)", (listOf(id) + fact.values()).toTypedArray())
                    group.distinctBy(Row::field).forEach { row ->
                        db.execSQL("INSERT INTO conversation_statement_fields VALUES (?,?,?,?,?)",
                            arrayOf(id, row.field, row.fieldValue, row.entityKey, row.entityLabel))
                        row.historyId?.let { historyId ->
                            db.execSQL("INSERT INTO conversation_statement_history_links VALUES (?,?,?)", arrayOf(id, row.field, historyId))
                        }
                    }
                }
            }
        }
        db.execSQL("CREATE VIEW `conversation_field_records` AS " + ConversationFieldRecordRow.SELECT)
        fields.forEach { db.execSQL("DROP TABLE conversation_${it.lowercase(java.util.Locale.ROOT)}_records") }
    }

    private fun digest(values: List<Any?>): String = MessageDigest.getInstance("SHA-256")
        .digest(JSONArray(values).toString().toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
