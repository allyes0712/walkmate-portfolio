package com.example.chatagent.architecture

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** These package rules must remain true even while features share the :app Gradle module. */
class ArchitectureBoundaryTest {
    private val sources = File("src/main/java/com/example/chatagent")
    @Test fun platformDoesNotDependOnFeaturePresentation() = reject("platform", Regex("\\bcom\\.example\\.chatagent\\.feature\\.[^.]+\\.presentation\\."))
    @Test fun designSystemDoesNotDependOnFeatures() = reject("designsystem", Regex("\\bcom\\.example\\.chatagent\\.feature\\."))
    @Test fun designSystemDoesNotDependOnAppNavigation() = reject("designsystem", Regex("\\bcom\\.example\\.chatagent\\.app\\."))
    @Test fun featureScreensDoNotLocateDatabaseOrAiSingletons() = reject("feature",
        Regex("(?:AppDatabase|MediaAnalysisDatabase|HistoryRepository|LlamaEngineManager)\\.getInstance"), presentationOnly = true)

    @Test fun reusableModulesDoNotDependOnAppOrFeatures() {
        val forbidden = Regex("\\bcom\\.example\\.chatagent\\.(?:app|feature)\\.")
        for (module in listOf("ai-engine", "music", "colorfind", "rendering3d")) {
            val directory = File("../modules/$module/src/main")
            assertTrue("Missing module sources: $directory", directory.isDirectory)
            val violations = sourceFiles(directory)
                .filter { forbidden.containsMatchIn(it.readText()) }
                .map { it.relativeTo(directory).path }.toList()
            assertTrue("$module depends on app internals: $violations", violations.isEmpty())
        }
    }

    private fun reject(directory: String, forbidden: Regex, presentationOnly: Boolean = false) {
        assertTrue("Run from the app Gradle project", sources.isDirectory)
        val violations = sourceFiles(File(sources, directory))
            .filter { !presentationOnly || "/presentation/" in it.path }
            .filter { forbidden.containsMatchIn(it.readText()) }
            .map { it.relativeTo(sources).path }.toList()
        assertTrue("Forbidden dependency: $violations", violations.isEmpty())
    }

    private fun sourceFiles(directory: File): Sequence<File> = directory.walkTopDown().filter {
        it.isFile && it.extension in setOf("kt", "java")
    }
}
