package com.example.chatagent.platform.map.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 홈 지도(GoogleMap)에 적용되는 커스텀 사진 테마 상태 및 영속성 관리
 */
class MapThemeRepository private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("map_theme_prefs", Context.MODE_PRIVATE)

    private val _activeThemeJson = MutableStateFlow<String?>(prefs.getString("active_map_json", null))
    val activeThemeJson: StateFlow<String?> = _activeThemeJson.asStateFlow()

    private val _activePhotoPath = MutableStateFlow<String?>(prefs.getString("active_photo_path", null))
    val activePhotoPath: StateFlow<String?> = _activePhotoPath.asStateFlow()

    private val _activeAccentColor = MutableStateFlow<Long?>(
        if (prefs.contains("active_accent_color")) prefs.getLong("active_accent_color", 0L) else null
    )
    val activeAccentColor: StateFlow<Long?> = _activeAccentColor.asStateFlow()

    fun applyPhotoTheme(photoPath: String, mapJson: String, accentColor: Long) {
        prefs.edit()
            .putString("active_photo_path", photoPath)
            .putString("active_map_json", mapJson)
            .putLong("active_accent_color", accentColor)
            .apply()

        _activePhotoPath.value = photoPath
        _activeThemeJson.value = mapJson
        _activeAccentColor.value = accentColor
    }

    fun resetToDefaultTheme() {
        prefs.edit()
            .remove("active_photo_path")
            .remove("active_map_json")
            .remove("active_accent_color")
            .apply()

        _activePhotoPath.value = null
        _activeThemeJson.value = null
        _activeAccentColor.value = null
    }

    companion object {
        @Volatile
        private var INSTANCE: MapThemeRepository? = null

        fun getInstance(context: Context): MapThemeRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MapThemeRepository(context).also { INSTANCE = it }
            }
        }
    }
}
