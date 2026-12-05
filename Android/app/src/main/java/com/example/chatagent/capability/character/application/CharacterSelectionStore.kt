package com.example.chatagent.capability.character.application

interface CharacterSelectionStore {
    fun load(): String
    fun save(characterId: String)
}
