package com.example.chatagent.architecture

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryFeatureBoundaryTest {
    private val sources = File("src/main/java/com/example/chatagent")

    @Test fun memoryDoesNotDependOnChatExecutionOrUi() {
        // Source messages remain chat-owned evidence; their stored types are shared deliberately.
        reject("feature/memory", Regex("com\\.example\\.chatagent\\.feature\\.chat\\.(?!data\\.db\\.)"))
    }

    @Test fun commonAiDoesNotDependOnFeatures() {
        reject("capability/ai", Regex("com\\.example\\.chatagent\\.feature\\."))
    }

    private fun reject(path: String, forbidden: Regex) {
        val directory = File(sources, path)
        assertTrue("Missing sources: $directory", directory.isDirectory)
        val violations = directory.walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") }
            .filter { forbidden.containsMatchIn(it.readText()) }
            .map { it.relativeTo(sources).path }.toList()
        assertTrue("Feature ownership violation: $violations", violations.isEmpty())
    }
}
