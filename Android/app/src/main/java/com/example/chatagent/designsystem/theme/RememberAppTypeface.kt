package com.example.chatagent.designsystem.theme

import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Native Canvas text follows the same live font selection as Compose typography. */
@Composable
fun rememberAppTypeface(): Typeface {
    val context = LocalContext.current
    AppFonts.initialize(context)
    val fontId by AppFonts.selected.collectAsState()
    return remember(context, fontId) { AppFonts.typeface(context) }
}
