package com.example.chatagent.feature.history.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.database.DatabaseIo
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONObject

internal object FullBackupArchive {
    const val VERSION = 2
    const val DATABASE_ENTRY = "database/app.db"
    const val PHOTOS_PREFIX = "photos/"
    const val ARTWORK_PREFIX = "media_artwork/"
    const val PREFERENCES_PREFIX = "preferences/"
    private const val PENDING_DIRECTORY = "pending-full-restore"
    private const val READY_FILE = "ready.json"
    private const val DATABASE_NAME = "app.db"
    private const val MAX_ENTRY_BYTES = 768L * 1024L * 1024L
    private const val MAX_ARCHIVE_BYTES = 2L * 1024L * 1024L * 1024L
    private const val TAG = "FullBackupArchive"

    val preferenceFiles = setOf(
        "appearance.xml",
        "settings_preference.xml",
        "map_theme_prefs.xml"
    )

    fun createDatabaseSnapshot(context: Context, outputDirectory: File): File {
        check(outputDirectory.mkdirs() || outputDirectory.isDirectory)
        val snapshot = File(outputDirectory, DATABASE_NAME)
        check(!snapshot.exists() || snapshot.delete())
        val escapedPath = snapshot.absolutePath.replace("'", "''")
        DatabaseIo.run {
            val database = AppDatabase.getInstance(context)
            val sqlite = database.openHelper.writableDatabase
            sqlite.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0)
            }
            sqlite.execSQL("VACUUM INTO '$escapedPath'")
        }
        check(snapshot.isFile && snapshot.length() > 0L) { "통합 데이터베이스 스냅샷을 만들지 못했습니다." }
        validateDatabase(snapshot)
        return snapshot
    }

    fun addFile(zip: ZipOutputStream, entryName: String, file: File) {
        if (!file.isFile || file.name.startsWith(".")) return
        zip.putNextEntry(ZipEntry(entryName))
        file.inputStream().buffered().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    fun addDirectory(zip: ZipOutputStream, directory: File, prefix: String): Int {
        val files = directory.listFiles { file -> file.isFile && !file.name.startsWith(".") }
            ?.sortedBy(File::getName)
            .orEmpty()
        files.forEach { addFile(zip, "$prefix${it.name}", it) }
        return files.size
    }

    fun stageRestore(context: Context, input: InputStream): FullRestoreStage {
        val pending = File(context.noBackupFilesDir, PENDING_DIRECTORY)
        val staging = File(context.noBackupFilesDir, "$PENDING_DIRECTORY-${UUID.randomUUID()}")
        check(staging.mkdir()) { "전체 복원 임시 폴더를 만들지 못했습니다." }
        try {
            val database = File(staging, DATABASE_NAME)
            val photos = File(staging, "history_photos")
            val artwork = File(staging, "media_artwork")
            val preferences = File(staging, "preferences")
            var meta: JSONObject? = null
            var recordCount = 0
            var photoCount = 0
            var artworkCount = 0
            var totalBytes = 0L

            ZipInputStream(input.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val target = when {
                            entry.name == "meta.json" -> File(staging, "meta.json")
                            entry.name == DATABASE_ENTRY -> database
                            entry.name.startsWith(PHOTOS_PREFIX) -> safeChild(photos, entry.name.removePrefix(PHOTOS_PREFIX))
                            entry.name.startsWith(ARTWORK_PREFIX) -> safeChild(artwork, entry.name.removePrefix(ARTWORK_PREFIX))
                            entry.name.startsWith(PREFERENCES_PREFIX) -> {
                                val name = entry.name.removePrefix(PREFERENCES_PREFIX)
                                if (name in preferenceFiles) safeChild(preferences, name) else null
                            }
                            else -> null
                        }
                        if (target != null) {
                            target.parentFile?.mkdirs()
                            val copied = target.outputStream().buffered().use { output ->
                                copyBounded(zip, output, MAX_ENTRY_BYTES)
                            }
                            totalBytes += copied
                            require(totalBytes <= MAX_ARCHIVE_BYTES) { "백업 파일이 허용 크기를 초과합니다." }
                            when {
                                entry.name.startsWith(PHOTOS_PREFIX) -> photoCount++
                                entry.name.startsWith(ARTWORK_PREFIX) -> artworkCount++
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }

            val metaFile = File(staging, "meta.json")
            require(metaFile.isFile) { "meta.json이 없습니다." }
            meta = JSONObject(metaFile.readText())
            require(meta.optInt("version") == VERSION && meta.optBoolean("fullBackup")) {
                "전체 백업 파일이 아닙니다."
            }
            recordCount = meta.optInt("recordCount")
            require(database.isFile) { "통합 데이터베이스가 없습니다." }
            validateDatabase(database)
            validateRoomDatabase(context, database)

            File(staging, READY_FILE).writeText(meta.toString())
            if (pending.exists()) pending.deleteRecursively()
            check(staging.renameTo(pending)) { "전체 복원 파일을 준비하지 못했습니다." }
            return FullRestoreStage(recordCount, photoCount, artworkCount)
        } catch (error: Throwable) {
            staging.deleteRecursively()
            throw error
        }
    }

    /** Runs before any database/preferences consumer; failures prevent opening feature storage. */
    fun applyPendingRestore(context: Context): Boolean {
        val pending = File(context.noBackupFilesDir, PENDING_DIRECTORY)
        val database = context.getDatabasePath(DATABASE_NAME)
        val targets = listOf(database, File(database.path + "-wal"), File(database.path + "-shm"), File(database.path + "-journal")) +
            listOf("history_photos", "media_artwork").map { File(context.filesDir, it) } +
            preferenceFiles.sorted().flatMap { listOf(File(context.applicationInfo.dataDir, "shared_prefs/$it"), File(context.applicationInfo.dataDir, "shared_prefs/$it.bak")) }
        val transaction = RestoreFileTransaction(File(context.noBackupFilesDir, "full-restore-journal"), targets)
        if (transaction.recover() == RestoreFileTransaction.Recovery.COMMITTED) {
            check(!pending.exists() || pending.deleteRecursively())
            transaction.finish()
            return true
        }
        val ready = File(pending, READY_FILE)
        if (!ready.isFile) return false
        val meta = JSONObject(ready.readText())
        val candidate = File(pending, DATABASE_NAME)
        validateDatabase(candidate)
        validateRoomDatabase(context, candidate)
        remapDatabasePaths(candidate, meta.optString("sourceDataDir"), context.applicationInfo.dataDir)
        val preparedPreferences = File(pending, "remapped-preferences").apply { mkdirs() }
        preferenceFiles.forEach { name ->
            val source = File(pending, "preferences/$name")
            if (source.isFile) {
                val old = meta.optString("sourceDataDir")
                File(preparedPreferences, name).writeText(
                    if (old.isBlank()) source.readText() else source.readText().replace(old, context.applicationInfo.dataDir)
                )
            }
        }
        val absent = File(pending, "absent-sidecar")
        val sources = listOf(candidate, absent, absent, absent) +
            listOf("history_photos", "media_artwork").map { File(pending, it) } +
            preferenceFiles.sorted().flatMap { listOf(File(preparedPreferences, it), absent) }
        transaction.execute(sources) { validateRoomDatabase(context, database) }
        check(pending.deleteRecursively())
        transaction.finish()
        return true
    }

    private fun validateRoomDatabase(context: Context, file: File) {
        val db = com.example.chatagent.platform.database.AppDatabaseProvider.openStandalone(context, file.absolutePath)
        try {
            db.openHelper.writableDatabase.query("PRAGMA foreign_key_check").use {
                require(!it.moveToFirst()) { "백업 데이터베이스의 연결 관계가 손상되었습니다." }
            }
        } finally { db.close() }
    }

    private fun validateDatabase(file: File) {
        val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                require(cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)) {
                    "백업 데이터베이스가 손상되었습니다."
                }
            }
            for (table in listOf("history_records", "music_tracks", "media_analysis_runs", "chat_messages")) {
                db.rawQuery("SELECT 1 FROM $table LIMIT 1", null).close()
            }
        } finally {
            db.close()
        }
    }

    private fun remapDatabasePaths(databaseFile: File, oldDataDir: String, newDataDir: String) {
        if (oldDataDir.isBlank() || oldDataDir == newDataDir) return
        val db = SQLiteDatabase.openDatabase(databaseFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            db.beginTransaction()
            for ((table, column) in listOf(
                "history_records" to "photoPath",
                "history_playlist_entries" to "artworkUrl",
                "music_tracks" to "artworkUrl"
            )) {
                db.execSQL(
                    "UPDATE $table SET $column=replace($column, ?, ?) WHERE $column LIKE ?",
                    arrayOf(oldDataDir, newDataDir, "$oldDataDir%")
                )
            }
            db.setTransactionSuccessful()
        } finally {
            if (db.inTransaction()) db.endTransaction()
            db.close()
        }
    }

    private fun safeChild(parent: File, name: String): File? {
        if (name.isBlank() || name == "." || name == ".." || '/' in name || '\\' in name) return null
        return File(parent, name)
    }

    private fun copyBounded(input: InputStream, output: java.io.OutputStream, maxBytes: Long): Long {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "백업 항목이 허용 크기를 초과합니다." }
            output.write(buffer, 0, count)
        }
        return total
    }
}

internal data class FullRestoreStage(
    val recordCount: Int,
    val photoCount: Int,
    val artworkCount: Int
)
