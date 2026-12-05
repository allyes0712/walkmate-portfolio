package com.example.chatagent.feature.game.data

import android.content.Context

internal class GardenGamePreferences(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("garden_game_preferences", Context.MODE_PRIVATE)

    // 기존 설치의 진동 설정을 유지하도록 홈과 게임이 사용하던 키와 기본값을 함께 관리한다.
    var hapticsEnabled: Boolean
        get() = preferences.getBoolean(HAPTICS_KEY, true)
        set(value) { preferences.edit().putBoolean(HAPTICS_KEY, value).apply() }

    private companion object {
        const val HAPTICS_KEY = "haptic_feedback_enabled"
    }
}
