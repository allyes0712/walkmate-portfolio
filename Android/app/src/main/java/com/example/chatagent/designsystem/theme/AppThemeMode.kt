package com.example.chatagent.designsystem.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val storageId: String, val label: String) {
    SYSTEM("system", "시스템 설정"), LIGHT("light", "라이트"), DARK("dark", "다크");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromStorageId(id: String?): AppThemeMode = entries.firstOrNull { it.storageId == id } ?: SYSTEM
    }
}

object AppThemePreference {
    private val mode = MutableStateFlow(AppThemeMode.SYSTEM)
    val selected = mode.asStateFlow()
    private var initialized = false

    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return
        mode.value = AppThemeMode.fromStorageId(context.applicationContext
            .getSharedPreferences("appearance", Context.MODE_PRIVATE).getString("theme_mode", null))
        initialized = true
    }

    @Synchronized
    fun select(context: Context, value: AppThemeMode) {
        initialize(context)
        context.applicationContext.getSharedPreferences("appearance", Context.MODE_PRIVATE)
            .edit().putString("theme_mode", value.storageId).apply()
        mode.value = value
    }
}
