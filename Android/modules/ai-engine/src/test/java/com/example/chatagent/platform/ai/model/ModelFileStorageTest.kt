package com.example.chatagent.platform.ai.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit

class ModelFileStorageTest {
    @Test fun downloadStaysInsideModelDirectory() {
        val dir = Files.createTempDirectory("model-destination-").toFile()
        try {
            assertEquals(File(dir, "model.GGUF"), ModelFileStorage.downloadTarget(dir, "model.GGUF"))
            for (name in listOf("../outside.gguf", "sub/model.gguf", "/tmp/model.gguf", "model.txt")) {
                assertTrue(name, runCatching { ModelFileStorage.downloadTarget(dir, name) }.isFailure)
            }
        } finally {
            dir.delete()
        }
    }

    @Test fun concurrentImportsPreserveBothModelsAndRetryReusesTheMatchingContent() = runBlocking {
        val dir = Files.createTempDirectory("model-import-").toFile()
        try {
            val inputs = listOf("GGUF-one", "GGUF-two").map(String::toByteArray)
            val ready = CyclicBarrier(inputs.size)
            val files = inputs.map { content ->
                async(Dispatchers.IO) {
                    ModelFileStorage.importModel(dir, "same.gguf", content.size.toLong()) {
                        ready.await(5, TimeUnit.SECONDS)
                        content.inputStream()
                    }
                }
            }.awaitAll()
            assertEquals(setOf("same.gguf", "same-2.gguf"), files.map { it.name }.toSet())
            files.zip(inputs).forEach { (file, content) ->
                assertArrayEquals(content, file.readBytes())
                val retried = ModelFileStorage.importModel(dir, "same.gguf", -1) { content.inputStream() }
                assertEquals(file, retried)
            }
            assertEquals(files.toSet(), dir.listFiles()!!.toSet())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun truncatedCopyCannotPublishAValidLookingHeader() = runBlocking {
        val dir = Files.createTempDirectory("model-incomplete-").toFile()
        try {
            val input = "GGUF".toByteArray()
            assertTrue(runCatching {
                ModelFileStorage.importModel(dir, "test.gguf", input.size + 1L) { input.inputStream() }
            }.isFailure)
            assertTrue(dir.listFiles()!!.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun modelSizeReadsGgufFilesOnly() {
        val file = Files.createTempFile("model-size-", ".gguf").toFile()
        try {
            file.writeBytes(ByteArray(17))
            assertTrue(ModelFileStorage.getModelSizeBytes(file) == 17L)
            assertTrue(ModelFileStorage.getModelSizeBytes(File(file.parentFile, "missing")) == 0L)
        } finally { file.delete() }
    }

    @Test
    fun visionProjectorIsNotAStandaloneModel() {
        assertTrue(ModelFileStorage.isVisionProjector(File("mmproj-gemma-4-Q8_0.gguf")))
        assertTrue(ModelFileStorage.isVisionProjector(File("Gemma-MMProj.gguf")))
        assertFalse(ModelFileStorage.isVisionProjector(File("nomic-embed-text.gguf")))
        assertFalse(ModelFileStorage.isVisionProjector(File("gemma-4-it.gguf")))
    }
}
