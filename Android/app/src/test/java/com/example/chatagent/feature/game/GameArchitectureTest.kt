package com.example.chatagent.feature.game

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class GameArchitectureTest {
    private val root = File("src/main/java/com/example/chatagent/feature/game")

    @Test fun rulesAndApplicationDoNotDependOnStorageUiOrHistory() {
        val forbidden = Regex("^import (?:android\\.|androidx\\.|com\\.example\\.chatagent\\.feature\\.(?:history\\.|game\\.(?:data|presentation|scene)\\.))", RegexOption.MULTILINE)
        val violations = listOf("domain", "application").flatMap { directory ->
            File(root, directory).walkTopDown().filter { it.isFile && it.extension == "kt" }
                .filter { forbidden.containsMatchIn(it.readText()) }.map { it.name }.toList()
        }
        assertTrue(root.isDirectory)
        assertTrue("Game rules depend on implementation details: $violations", violations.isEmpty())
    }

    @Test fun presentationDoesNotReadOrWritePersistenceDirectly() {
        val forbidden = Regex("getSharedPreferences|GardenSaveCodec|rewarded_walk_ids|coin_balance")
        val violations = File(root, "presentation").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { forbidden.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertTrue(root.isDirectory)
        assertTrue("Presentation owns saved data: $violations", violations.isEmpty())
    }
}
