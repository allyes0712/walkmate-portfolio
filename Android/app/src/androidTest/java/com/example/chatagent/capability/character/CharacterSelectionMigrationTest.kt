package com.example.chatagent.capability.character

import androidx.test.platform.app.InstrumentationRegistry
import com.example.chatagent.capability.character.application.CharacterRepository
import com.example.chatagent.capability.character.data.SharedPreferencesCharacterSelectionStore
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class CharacterSelectionMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefix = "character_migration_test_${UUID.randomUUID()}"
    private val current = context.getSharedPreferences("${prefix}_current", 0)
    private val legacy = context.getSharedPreferences("${prefix}_legacy", 0)
    private fun store() = SharedPreferencesCharacterSelectionStore(current, legacy)
    @After fun cleanup() { current.edit().clear().commit(); legacy.edit().clear().commit() }

    @Test fun oldSelectionMigratesOnceAndLaterGardenWritesCannotRestoreTheOldCharacter() {
        legacy.edit().putString("selected_character", "guinea").putLong("coin_balance", 250).commit()
        val repository = CharacterRepository(store())
        assertEquals("guinea", repository.selectedId.value)
        assertEquals("guinea", current.getString("selected_character", null))
        assertTrue(repository.choose("rabbit"))
        legacy.edit().putString("selected_character", "guinea").putLong("coin_balance", 0).commit()
        assertEquals("rabbit", CharacterRepository(store()).selectedId.value)
        assertEquals(0L, legacy.getLong("coin_balance", -1))
    }

    @Test fun existingCommonSettingWinsOverTheLegacyGardenAndInvalidIdsFallBack() {
        current.edit().putString("selected_character", "guinea").commit()
        legacy.edit().putString("selected_character", "rabbit").commit()
        assertEquals("guinea", store().load())
        current.edit().putString("selected_character", "unknown").commit()
        assertEquals("rabbit", store().load())
        assertEquals("rabbit", current.getString("selected_character", null))
    }

    @Test fun changingCharacterDoesNotTouchTheGardenWalletOrSavedField() {
        legacy.edit().putString("garden", "existing-garden-data").putLong("coin_balance", 876)
            .putLong("energy_balance", 123).putString("selected_character", "rabbit").commit()
        val before = legacy.all
        assertTrue(CharacterRepository(store()).choose("guinea"))
        assertEquals(before, legacy.all)
        assertEquals("guinea", store().load())
    }
}
