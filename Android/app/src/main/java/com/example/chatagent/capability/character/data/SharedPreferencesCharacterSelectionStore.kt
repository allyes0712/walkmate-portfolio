package com.example.chatagent.capability.character.data

import android.content.Context
import android.content.SharedPreferences
import com.example.chatagent.capability.character.application.CharacterSelectionStore
import com.example.chatagent.capability.character.domain.CharacterCatalog

class SharedPreferencesCharacterSelectionStore internal constructor(
    private val preferences: SharedPreferences,
    private val legacy: SharedPreferences
) : CharacterSelectionStore {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences("character_settings", 0),
        context.applicationContext.getSharedPreferences("merge_garden_test", 0))

    override fun load(): String {
        // Import the old garden-owned setting once; subsequent garden writes cannot overwrite it.
        val saved = if (preferences.contains("selected_character"))
            preferences.getString("selected_character", null)
        else legacy.getString("selected_character", null)
        val selected = CharacterCatalog.resolve(saved.orEmpty()).id
        if (!preferences.contains("selected_character") || saved != selected) save(selected)
        return selected
    }

    override fun save(characterId: String) {
        preferences.edit().putString("selected_character", characterId).apply()
    }
}
