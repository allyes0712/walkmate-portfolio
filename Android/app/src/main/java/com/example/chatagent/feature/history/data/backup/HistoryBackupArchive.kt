package com.example.chatagent.feature.history.data.backup

import com.example.chatagent.feature.history.data.storage.HistoryJsonCodec
import com.example.chatagent.feature.history.data.storage.HistoryRecordStore
import java.io.File
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream

/** Stages untrusted archives before touching live photos or source records. */
class HistoryBackupArchive(private val codec: HistoryJsonCodec = HistoryJsonCodec()) {
    fun restore(input: InputStream, photosDir: File, stagingDir: File,
                store: HistoryRecordStore, overwrite: Boolean): RestoreResult {
        store.requireReadable()
        require(stagingDir.mkdir()) { "복원 임시 폴더를 생성하지 못했습니다." }
        try {
            var json: String? = null
            val photos = linkedMapOf<String, File>()
            ZipInputStream(input.buffered()).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "records.json") {
                        require(json == null) { "중복 records.json입니다." }
                        json = zip.readBytes().toString(Charsets.UTF_8)
                    } else if (entry.name.startsWith("photos/") && !entry.isDirectory) {
                        val name = File(entry.name).name
                        require(name.isNotBlank() && name != "." && name != ".." && name !in photos)
                        val target = File(stagingDir, UUID.randomUUID().toString())
                        target.outputStream().use { zip.copyTo(it) }
                        photos[name] = target
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            val records = codec.decode(requireNotNull(json) { "records.json이 없습니다." })
            require(records.map { it.id }.distinct().size == records.size) { "중복 기록 ID입니다." }
            check(photosDir.isDirectory || photosDir.mkdirs())
            val destinations = photos.mapValues { (name, source) ->
                File(photosDir, "restored-${UUID.randomUUID()}-$name").also { source.copyTo(it) }
            }
            val remapped = records.map { item ->
                val original = item.photoPath
                if (original == null) item else {
                    val filename = File(original).name
                    val local = destinations[filename] ?: File(photosDir, filename).takeIf { it.isFile }
                    item.copy(photoPath = local?.absolutePath ?: original)
                }
            }
            store.importRecords(remapped, overwrite)
            return RestoreResult(remapped.size, destinations.size, overwrite)
        } finally {
            // Only this call's newly created staging directory; never live photos/source DBs.
            stagingDir.deleteRecursively()
        }
    }
}
