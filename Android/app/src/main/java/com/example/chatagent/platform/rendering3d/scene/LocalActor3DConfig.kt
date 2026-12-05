package com.example.chatagent.platform.rendering3d.scene

import androidx.compose.runtime.staticCompositionLocalOf

/** The selected actor is shared by every map rendered inside the app navigation tree. */
val LocalActor3DConfig = staticCompositionLocalOf { Actor3DConfig.defaultActor() }
