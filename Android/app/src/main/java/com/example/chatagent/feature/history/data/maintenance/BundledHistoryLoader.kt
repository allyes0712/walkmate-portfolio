package com.example.chatagent.feature.history.data.maintenance

import android.content.Context
import android.util.Log
import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.domain.HistoryItem
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

class BundledHistoryLoader(private val appContext: Context) {
    private val TAG = "BundledHistoryLoader"
    private val BUNDLED_HISTORY_BACKUP = "initial_history_backup.zip"
    /** APK에 포함된 JSON+사진 ZIP을 앱 데이터가 전혀 없는 최초 실행에만 복원한다. */
    fun load(): List<HistoryItem>? = try {
        val photosDir = File(appContext.filesDir, "history_photos").apply { mkdirs() }
        var recordsJson: String? = null

        appContext.assets.open(BUNDLED_HISTORY_BACKUP).use { assetInput ->
            ZipInputStream(BufferedInputStream(assetInput)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    when {
                        entry.name == "records.json" -> {
                            recordsJson = String(zip.readBytes(), Charsets.UTF_8)
                        }
                        entry.name.startsWith("photos/") && !entry.isDirectory -> {
                            val filename = File(entry.name).name
                            if (filename.isNotBlank()) {
                                val target = File(photosDir, filename)
                                if (!target.exists()) {
                                    FileOutputStream(target).use { output -> zip.copyTo(output) }
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }

        val json = recordsJson ?: error("Bundled backup has no records.json")
        HistoryJsonCodec().decode(json).map { item ->
            val originalPhotoPath = item.photoPath ?: return@map item
            val restoredPhoto = File(photosDir, File(originalPhotoPath).name)
            item.copy(photoPath = restoredPhoto.takeIf { it.isFile }?.absolutePath)
        }.also { records ->
            Log.i(TAG, "Restored ${records.size} bundled History records on first install")
        }
    } catch (error: Exception) {
        Log.w(TAG, "Bundled History backup was not restored: ${error.message}")
        null
    }

}
