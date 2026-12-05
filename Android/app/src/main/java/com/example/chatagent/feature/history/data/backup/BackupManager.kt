package com.example.chatagent.feature.history.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.data.storage.HistoryRecordStore
import com.example.chatagent.platform.database.AppDatabase
import com.example.chatagent.platform.database.DatabaseIo
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DataStats(
    val recordCount: Int,
    val photoCount: Int,
    val totalPhotosSizeBytes: Long,
    val artworkCount: Int = 0,
    val analysisCount: Int = 0
) {
    val formattedSize: String
        get() = when {
            totalPhotosSizeBytes >= 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", totalPhotosSizeBytes / (1024.0 * 1024.0))
            totalPhotosSizeBytes >= 1024 -> String.format(Locale.getDefault(), "%.1f KB", totalPhotosSizeBytes / 1024.0)
            else -> "$totalPhotosSizeBytes B"
        }
}

data class BackupInspection(
    val recordCount: Int,
    val photoCount: Int,
    val backupDateString: String,
    val fileSizeBytes: Long,
    val version: Int = 1,
    val isFullBackup: Boolean = false,
    val artworkCount: Int = 0,
    val analysisCount: Int = 0
) {
    val formattedFileSize: String
        get() = when {
            fileSizeBytes >= 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f MB", fileSizeBytes / (1024.0 * 1024.0))
            fileSizeBytes >= 1024 -> String.format(Locale.getDefault(), "%.1f KB", fileSizeBytes / 1024.0)
            fileSizeBytes > 0 -> "$fileSizeBytes B"
            else -> "알 수 없음"
        }
}

data class RestoreResult(
    val restoredRecords: Int,
    val restoredPhotos: Int,
    val isOverwritten: Boolean,
    val restoredArtwork: Int = 0,
    val requiresRestart: Boolean = false
)

object BackupManager {

    /**
     * 현재 저장된 기록 수 및 사진 용량 통계를 조회합니다.
     */
    fun getDataStats(context: Context, repo: HistoryRecordStore = HistoryRepository.getInstance(context).recordStore): DataStats {
        repo.requireReadable()
        val records = repo.getAllRecords()
        val photosDir = File(context.filesDir, "history_photos")
        val photos = photosDir.listFiles { f -> f.isFile && !f.name.startsWith(".") } ?: emptyArray()
        val artworkDir = File(context.filesDir, "media_artwork")
        val artwork = artworkDir.listFiles { f -> f.isFile && !f.name.startsWith(".") } ?: emptyArray()
        val analysisCount = DatabaseIo.run {
            AppDatabase.getInstance(context).openHelper.readableDatabase
                .query("SELECT COUNT(*) FROM media_analysis_runs")
                .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
        }
        val totalSize = photos.sumOf { it.length() }
        return DataStats(
            recordCount = records.size,
            photoCount = photos.size,
            totalPhotosSizeBytes = totalSize,
            artworkCount = artwork.size,
            analysisCount = analysisCount
        )
    }

    /**
     * 통합 DB, 기록 사진, 앨범아트, 사용자 설정을 하나의 portable ZIP으로 생성합니다.
     * records.json은 구버전 앱과 백업 검사 호환성을 위해 함께 유지합니다.
     */
    suspend fun createBackupZip(context: Context, repo: HistoryRecordStore = HistoryRepository.getInstance(context).recordStore): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            repo.requireReadable()
            val recordsJson = HistoryJsonCodec().encode(repo.getAllRecords())
            val snapshotDir = File(context.cacheDir, "full-backup-${java.util.UUID.randomUUID()}")

            try {
                val databaseSnapshot = FullBackupArchive.createDatabaseSnapshot(context, snapshotDir)
                val backupDir = File(context.cacheDir, "backups").apply { if (!exists()) mkdirs() }
                val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
                val timestamp = dateFormat.format(Date())
                val zipFile = File(backupDir, "walkmate_full_backup_$timestamp.zip")

                val photosDir = File(context.filesDir, "history_photos")
                val photoFiles = photosDir.listFiles { f -> f.isFile && !f.name.startsWith(".") } ?: emptyArray()
                val artworkDir = File(context.filesDir, "media_artwork")
                val artworkFiles = artworkDir.listFiles { f -> f.isFile && !f.name.startsWith(".") } ?: emptyArray()
                val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
                val preferenceFiles = FullBackupArchive.preferenceFiles.map { File(prefsDir, it) }.filter(File::isFile)
                val analysisCount = DatabaseIo.run {
                    AppDatabase.getInstance(context).openHelper.readableDatabase
                        .query("SELECT COUNT(*) FROM media_analysis_runs")
                        .use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
                }

                ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                    val jsonEntry = ZipEntry("records.json")
                    zos.putNextEntry(jsonEntry)
                    zos.write(recordsJson.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    val metaObj = JSONObject().apply {
                        put("version", FullBackupArchive.VERSION)
                        put("fullBackup", true)
                        put("createdAt", System.currentTimeMillis())
                        put("sourcePackage", context.packageName)
                        put("sourceDataDir", context.applicationInfo.dataDir)
                        put("recordCount", repo.getAllRecords().size)
                        put("photoCount", photoFiles.size)
                        put("artworkCount", artworkFiles.size)
                        put("analysisCount", analysisCount)
                        put("preferenceCount", preferenceFiles.size)
                    }
                    val metaEntry = ZipEntry("meta.json")
                    zos.putNextEntry(metaEntry)
                    zos.write(metaObj.toString().toByteArray(Charsets.UTF_8))
                    zos.closeEntry()

                    FullBackupArchive.addFile(zos, FullBackupArchive.DATABASE_ENTRY, databaseSnapshot)
                    FullBackupArchive.addDirectory(zos, photosDir, FullBackupArchive.PHOTOS_PREFIX)
                    FullBackupArchive.addDirectory(zos, artworkDir, FullBackupArchive.ARTWORK_PREFIX)
                    preferenceFiles.forEach { preference ->
                        FullBackupArchive.addFile(
                            zos,
                            "${FullBackupArchive.PREFERENCES_PREFIX}${preference.name}",
                            preference
                        )
                    }
                }

                zipFile
            } finally {
                snapshotDir.deleteRecursively()
            }
        }
    }

    /**
     * 사용자가 선택한 ZIP 파일의 메타데이터와 내용을 미리 검사합니다.
     */
    suspend fun inspectBackupZip(context: Context, zipUri: Uri): Result<BackupInspection> = withContext(Dispatchers.IO) {
        runCatching {
            val contentResolver = context.contentResolver
            var recordCount = 0
            var photoCount = 0
            var createdAt = 0L
            var version = 1
            var isFullBackup = false
            var artworkCount = 0
            var analysisCount = 0

            var fileSize = 0L
            try {
                contentResolver.query(zipUri, null, null, null, null)?.use { cursor ->
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1 && cursor.moveToFirst()) {
                        fileSize = cursor.getLong(sizeIndex)
                    }
                }
            } catch (_: Exception) {}

            contentResolver.openInputStream(zipUri)?.use { inputStream ->
                ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "records.json") {
                            val jsonBytes = zis.readBytes()
                            val arr = JSONArray(String(jsonBytes, Charsets.UTF_8))
                            recordCount = arr.length()
                        } else if (entry.name == "meta.json") {
                            val metaBytes = zis.readBytes()
                            val obj = JSONObject(String(metaBytes, Charsets.UTF_8))
                            createdAt = obj.optLong("createdAt", 0L)
                            version = obj.optInt("version", 1)
                            isFullBackup = obj.optBoolean("fullBackup", false) && version >= FullBackupArchive.VERSION
                            artworkCount = obj.optInt("artworkCount", artworkCount)
                            analysisCount = obj.optInt("analysisCount", 0)
                        } else if (entry.name.startsWith("photos/") && !entry.isDirectory) {
                            photoCount++
                        } else if (entry.name.startsWith(FullBackupArchive.ARTWORK_PREFIX) && !entry.isDirectory) {
                            artworkCount++
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: throw IllegalStateException("ZIP 파일을 열 수 없습니다.")

            if (recordCount == 0 && photoCount == 0) {
                throw IllegalArgumentException("유효한 산책 기록 백업 파일이 아닙니다.")
            }

            val dateStr = if (createdAt > 0L) {
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(createdAt))
            } else {
                "알 수 없음"
            }

            BackupInspection(
                recordCount = recordCount,
                photoCount = photoCount,
                backupDateString = dateStr,
                fileSizeBytes = fileSize,
                version = version,
                isFullBackup = isFullBackup,
                artworkCount = artworkCount,
                analysisCount = analysisCount
            )
        }
    }

    /**
     * ZIP 파일로부터 기록과 사진을 복원합니다.
     */
    suspend fun restoreBackupZip(
        context: Context,
        zipUri: Uri,
        overwrite: Boolean,
        repo: HistoryRecordStore = HistoryRepository.getInstance(context).recordStore
    ): Result<RestoreResult> = withContext(Dispatchers.IO) {
        runCatching {
            val inspection = inspectBackupZip(context, zipUri).getOrThrow()
            if (inspection.isFullBackup) {
                require(overwrite) { "전체 백업은 기존 데이터를 완전히 교체하는 방식으로만 복원할 수 있습니다." }
                return@runCatching context.contentResolver.openInputStream(zipUri)?.use { input ->
                    val staged = FullBackupArchive.stageRestore(context, input)
                    RestoreResult(
                        restoredRecords = staged.recordCount,
                        restoredPhotos = staged.photoCount,
                        isOverwritten = true,
                        restoredArtwork = staged.artworkCount,
                        requiresRestart = true
                    )
                } ?: error("ZIP 파일을 열 수 없습니다.")
            }
            context.contentResolver.openInputStream(zipUri)?.use { input ->
                HistoryBackupArchive().restore(
                    input, File(context.filesDir, "history_photos"),
                    File(context.cacheDir, "history-restore-${java.util.UUID.randomUUID()}"), repo, overwrite
                )
            } ?: error("ZIP 파일을 열 수 없습니다.")
        }
    }

    /**
     * 시스템 공유 시트(Intent.ACTION_SEND)를 띄워 백업 ZIP 파일을 외부로 내보냅니다.
     */
    fun shareBackupZip(context: Context, zipFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            zipFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "ChatAgent 산책 기록 백업")
            putExtra(Intent.EXTRA_TEXT, "ChatAgent 앱에서 생성된 산책 기록 및 사진 백업 파일입니다.")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "백업 파일 저장 또는 공유")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
