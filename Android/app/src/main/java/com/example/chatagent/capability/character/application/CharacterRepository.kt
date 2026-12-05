package com.example.chatagent.capability.character.application

import com.example.chatagent.capability.character.domain.CharacterCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** App-wide selection; rendering, dialogue and the shop share this single state owner. */
class CharacterRepository(private val store: CharacterSelectionStore) {
    private val selection = MutableStateFlow(CharacterCatalog.resolve(store.load()).id)
    val selectedId = selection.asStateFlow()
    val selectedCharacter get() = CharacterCatalog.resolve(selection.value)

    fun choose(id: String): Boolean {
        if (CharacterCatalog.find(id) == null) return false
        if (selection.value == id) return true
        store.save(id)
        selection.value = id
        return true
    }
}
