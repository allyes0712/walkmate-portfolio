package com.example.chatagent.platform.ai.model

import java.io.File

/** Resolves a caller-supplied local path without importing or copying the model. */
object ModelPathResolver {
    fun resolve(path: String): Result<File> = runCatching {
        require(path.isNotBlank()) { "모델 경로가 비어 있습니다." }
        val file = File(path)
        require(file.isAbsolute) { "모델의 절대경로가 필요합니다: $path" }
        require(file.isFile && file.length() > 0L && file.canRead() &&
            file.extension.equals("gguf", ignoreCase = true)) {
            "GGUF 모델 파일을 읽을 수 없습니다: ${file.absolutePath}"
        }
        file
    }
}
