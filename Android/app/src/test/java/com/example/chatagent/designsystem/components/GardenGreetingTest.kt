package com.example.chatagent.designsystem.components

import com.example.chatagent.capability.character.domain.CharacterCatalog
import org.junit.Assert.*
import org.junit.Test

class GardenGreetingTest {
    @Test fun changingCharacterUsesOnlyTheNewCharactersGreetingsWithoutImmediateRepeats() {
        val state = GardenGreetingState()
        val rabbit = CharacterCatalog.resolve("rabbit").messages.touchGreetings
        val guinea = CharacterCatalog.resolve("guinea").messages.touchGreetings
        state.greet(rabbit)
        assertTrue(state.text in rabbit)
        repeat(10) {
            val previous = state.text
            state.greet(guinea)
            assertTrue(state.text in guinea)
            assertNotEquals(previous, state.text)
            assertFalse(state.text!!.contains("깡충"))
        }
    }

    @Test fun emptyOrSingleGreetingListDoesNotFail() {
        val state = GardenGreetingState()
        state.greet(emptyList())
        assertNull(state.text)
        state.greet(listOf("한 문구", "한 문구", " "))
        state.greet(listOf("한 문구"))
        assertEquals("한 문구", state.text)
    }
}
