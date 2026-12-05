package com.example.chatagent.designsystem

import com.example.chatagent.designsystem.components.AppCardDefaults
import com.example.chatagent.designsystem.theme.AppDarkColorScheme
import com.example.chatagent.designsystem.theme.AppLightColorScheme
import org.junit.Assert.assertEquals
import org.junit.Test

class AppCardDefaultsTest {
    @Test fun baseInsetAndSelectedCardsUseTheirThemeRoles() {
        for (scheme in listOf(AppLightColorScheme, AppDarkColorScheme)) {
            assertEquals(scheme.surfaceContainer, AppCardDefaults.containerColor(scheme))
            assertEquals(scheme.surfaceContainerLow, AppCardDefaults.containerColor(scheme, inset = true))
            assertEquals(scheme.primaryContainer, AppCardDefaults.containerColor(scheme, selected = true))
        }
    }
}
