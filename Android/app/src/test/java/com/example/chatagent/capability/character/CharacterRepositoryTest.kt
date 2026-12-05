package com.example.chatagent.capability.character

import com.example.chatagent.capability.character.application.CharacterRepository
import com.example.chatagent.capability.character.application.CharacterSelectionStore
import org.junit.Assert.*
import org.junit.Test

class CharacterRepositoryTest {
    private class Store(var selected: String = "rabbit") : CharacterSelectionStore {
        var writes = 0
        var failSave = false
        override fun load() = selected
        override fun save(characterId: String) {
            check(!failSave)
            selected = characterId
            writes++
        }
    }

    @Test fun selectionPersistsAndAllConsumersReadTheSameCharacter() {
        val store = Store()
        val repository = CharacterRepository(store)
        assertTrue(repository.choose("guinea"))
        assertEquals("guinea", repository.selectedId.value)
        assertEquals("기니피그", repository.selectedCharacter.name)
        assertTrue(repository.selectedCharacter.stylePrompt.contains("기니피그"))
        assertEquals(repository.selectedCharacter.messages, CharacterRepository(store).selectedCharacter.messages)
        assertEquals("guinea", CharacterRepository(store).selectedId.value)
        assertTrue(repository.choose("rabbit"))
        assertEquals("rabbit", store.selected)
    }

    @Test fun unknownAndRepeatedSelectionsDoNotMutateOrWrite() {
        val store = Store("guinea")
        val repository = CharacterRepository(store)
        assertFalse(repository.choose("unknown"))
        assertTrue(repository.choose("guinea"))
        assertEquals("guinea", repository.selectedId.value)
        assertEquals(0, store.writes)
        assertEquals("rabbit", CharacterRepository(Store("removed-character")).selectedId.value)
    }

    @Test fun failedPersistenceDoesNotPublishTheNewSelection() {
        val store = Store().apply { failSave = true }
        val repository = CharacterRepository(store)
        assertTrue(runCatching { repository.choose("guinea") }.isFailure)
        assertEquals("rabbit", repository.selectedId.value)
        assertEquals("rabbit", store.selected)
    }
}
