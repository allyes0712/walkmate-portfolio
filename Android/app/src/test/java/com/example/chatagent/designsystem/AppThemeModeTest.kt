package com.example.chatagent.designsystem

import com.example.chatagent.designsystem.theme.AppThemeMode
import org.junit.Assert.*
import org.junit.Test

class AppThemeModeTest {
    @Test fun explicitModesOverrideSystemAndSystemModeTracksIt() {
        for (systemDark in listOf(false, true)) {
            assertEquals(systemDark, AppThemeMode.SYSTEM.isDark(systemDark))
            assertTrue(AppThemeMode.DARK.isDark(systemDark))
            assertFalse(AppThemeMode.LIGHT.isDark(systemDark))
        }
    }

    @Test fun savedModesRestoreAndMissingPreferencesFollowSystem() {
        AppThemeMode.entries.forEach { assertEquals(it, AppThemeMode.fromStorageId(it.storageId)) }
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageId(null))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromStorageId("unknown"))
    }
}
