package com.example.chatagent.platform.ai.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ModelPathResolverTest {
    @Test fun resolvesReadableAbsoluteFileWithoutCopying() {
        val file = Files.createTempFile("ai-model-", ".gguf").toFile()
        try {
            file.writeText("GGUF")
            assertEquals(file.absolutePath, ModelPathResolver.resolve(file.absolutePath).getOrThrow().absolutePath)
        } finally {
            file.delete()
        }
    }

    @Test fun rejectsRelativeOrMissingPath() {
        assertTrue(ModelPathResolver.resolve("relative.gguf").isFailure)
        assertTrue(ModelPathResolver.resolve(File("/missing/ai-model.gguf").absolutePath).isFailure)
    }
}
