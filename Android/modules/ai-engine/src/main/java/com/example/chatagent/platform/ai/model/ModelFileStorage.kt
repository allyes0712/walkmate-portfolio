package com.example.chatagent.platform.ai.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** File discovery and import only; the host app owns model role selection. */
object ModelFileStorage {
    private const val IMPORT_BUFFER_BYTES = 1024 * 1024
    private const val STREAM_BUFFER_BYTES = 64 * 1024
    private const val FREE_SPACE_RESERVE_BYTES = 128L * 1024 * 1024
    private val publishMutex = Mutex()

    /** Multimodal projectors are GGUF files, but they are not standalone inference models. */
    fun isVisionProjector(file: File): Boolean =
        file.name.contains("mmproj", ignoreCase = true)

    fun getModelSizeBytes(model: File): Long = if (model.isFile) model.length().coerceAtLeast(0L) else 0L

    fun isInferenceModel(file: File): Boolean = !isVisionProjector(file) &&
        isGgufFileCandidate(file)

    fun isEmbeddingModel(file: File): Boolean = !isVisionProjector(file) &&
        isGgufFileCandidate(file)

    fun getExternalModelsDir(context: Context): File {
        val dir = context.getExternalFilesDir("models") ?: File(context.filesDir, "models")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getInternalModelsDir(context: Context): File {
        val dir = File(context.filesDir, "models")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getAvailableModels(context: Context): List<File> {
        val list = mutableListOf<File>()
        getExternalModelsDir(context)
            .listFiles { file -> isGgufFileCandidate(file) }
            ?.let { list.addAll(it) }
        getInternalModelsDir(context)
            .listFiles { file -> isGgufFileCandidate(file) }
            ?.let { list.addAll(it) }
        return list.distinctBy { it.absolutePath }
    }

    fun getAvailableInferenceModels(context: Context): List<File> =
        getAvailableModels(context).filter(::isInferenceModel)

    /** Only files inside the app's model directories may be removed. */
    suspend fun deleteModel(context: Context, model: File): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val target = model.canonicalFile
            val modelDirectories = listOf(getExternalModelsDir(context), getInternalModelsDir(context))
                .map { it.canonicalFile }
            require(target.parentFile?.let { it in modelDirectories } == true && isGgufFileCandidate(target)) {
                "앱 저장소에 있는 GGUF 모델만 삭제할 수 있습니다."
            }
            check(target.delete()) { "모델 파일을 삭제하지 못했습니다." }
        }
    }

    fun getDisplayName(context: Context, uri: Uri): String {
        val resolverName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()
        return sanitizeModelFileName(resolverName ?: uri.lastPathSegment ?: "custom_model.gguf")
    }

    /** SAF URIs are copied into app storage before being passed to the native loader. */
    suspend fun copyModelFromUri(
        context: Context,
        sourceUri: Uri,
        targetFileName: String,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val totalBytes = context.contentResolver.openFileDescriptor(sourceUri, "r")
                ?.use { it.statSize }
                ?.takeIf { it > 0L } ?: -1L
            importModel(getExternalModelsDir(context), targetFileName, totalBytes, onProgress) {
                context.contentResolver.openInputStream(sourceUri)
                    ?: error("Cannot open input stream for $sourceUri")
            }
        }.onFailure { if (it is CancellationException) throw it }
    }

    internal suspend fun importModel(
        directory: File,
        fileName: String,
        totalBytes: Long,
        onProgress: (Float) -> Unit = {},
        openInput: () -> InputStream
    ): File {
        if (totalBytes > 0) require(totalBytes <= directory.usableSpace - FREE_SPACE_RESERVE_BYTES) {
            "저장 공간이 부족합니다. 모델 복사와 압축 해제에 필요한 여유 공간을 확보해주세요."
        }
        // 진행 중인 복사는 서로 다른 임시 파일에 쓰고, 검증된 파일만 모델 목록에 노출한다.
        val tempFile = File.createTempFile("model-", ".importing", directory)
        try {
            var copied = 0L
            openInput().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(IMPORT_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        copied += count
                        if (totalBytes > 0) onProgress((copied.toFloat() / totalBytes).coerceIn(0f, 1f))
                    }
                    output.fd.sync()
                }
            }
            check(totalBytes <= 0 || copied == totalBytes) { "모델 파일 복사가 중단되었습니다." }
            require(isGgufFile(tempFile)) { "올바른 GGUF 모델 파일이 아닙니다." }
            val imported = publishMutex.withLock {
                currentCoroutineContext().ensureActive()
                publishImport(directory, sanitizeModelFileName(fileName), tempFile)
            }
            onProgress(1f)
            return imported
        } finally {
            tempFile.delete()
        }
    }

    private fun sanitizeModelFileName(rawName: String): String {
        val leafName = rawName.substringAfterLast('/').substringAfterLast(':')
        val sanitized = leafName.replace(Regex("[^가-힣A-Za-z0-9._-]"), "_")
            .trim('.', '_')
            .ifBlank { "custom_model.gguf" }
        return when {
            sanitized.endsWith(".gguf", ignoreCase = true) -> sanitized
            else -> "$sanitized.gguf"
        }
    }

    private suspend fun publishImport(directory: File, name: String, staged: File): File {
        val base = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.')
        var target = File(directory, name)
        var index = 2
        while (target.exists()) {
            // 이름과 용량이 같은 다른 모델도 있으므로, 재시도 시 실제 내용이 일치할 때만 재사용한다.
            if (target.isFile && target.length() == staged.length() && sameContents(staged, target)) return target
            target = File(directory, "$base-${index++}.$extension")
        }
        check(staged.renameTo(target)) { "모델 파일을 저장하지 못했습니다." }
        return target
    }

    private suspend fun sameContents(first: File, second: File): Boolean {
        first.inputStream().use { left ->
            DataInputStream(second.inputStream()).use { right ->
                val a = ByteArray(STREAM_BUFFER_BYTES)
                val b = ByteArray(a.size)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = left.read(a)
                    if (count < 0) return true
                    right.readFully(b, 0, count)
                    for (i in 0 until count) if (a[i] != b[i]) return false
                }
            }
        }
    }

    private fun isGgufFile(file: File): Boolean {
        if (file.length() < 4L) return false
        return file.inputStream().use { input ->
            val magic = ByteArray(4)
            input.read(magic) == 4 && magic.contentEquals(
                byteArrayOf('G'.code.toByte(), 'G'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte())
            )
        }
    }

    private fun isGgufFileCandidate(file: File): Boolean =
        file.isFile && file.name.endsWith(".gguf", ignoreCase = true)

    internal fun downloadTarget(directory: File, name: String): File {
        // 다운로드는 카탈로그의 GGUF 파일명을 그대로 사용하되 모델 폴더 밖을 가리키는 경로를 거절한다.
        require(File(name).name == name && name.endsWith(".gguf", ignoreCase = true)) {
            "모델 다운로드에는 GGUF 파일 이름이 필요합니다."
        }
        val target = File(directory, name)
        require(target.canonicalFile.parentFile == directory.canonicalFile) {
            "모델 폴더 밖에 다운로드할 수 없습니다."
        }
        return target
    }

    fun downloadModel(context: Context, downloadUrl: String, targetFileName: String): Flow<Float> = flow {
        val targetDir = getExternalModelsDir(context)
        val targetFile = downloadTarget(targetDir, targetFileName)
        val connection = URL(downloadUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        val tempFile = File.createTempFile("model-", ".download", targetDir)
        try {
            connection.connect()
            check(connection.responseCode in 200..299) {
                "HTTP Error: ${connection.responseCode} ${connection.responseMessage}"
            }
            val totalBytes = connection.contentLengthLong
            var downloadedBytes = 0L
            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_BYTES)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val bytesRead = input.read(buffer)
                        if (bytesRead == -1) break
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead
                        if (totalBytes > 0) emit((downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f))
                    }
                }
            }
            check(downloadedBytes > 0 && (totalBytes <= 0 || downloadedBytes == totalBytes)) {
                "모델 다운로드가 중단되었습니다."
            }
            check(isGgufFile(tempFile)) { "유효한 GGUF 모델이 아닙니다." }
            publishMutex.withLock {
                currentCoroutineContext().ensureActive()
                check(tempFile.renameTo(targetFile)) { "모델 파일을 저장하지 못했습니다." }
            }
            emit(1.0f)
        } finally {
            connection.disconnect()
            tempFile.delete()
        }
    }.flowOn(Dispatchers.IO)
}
