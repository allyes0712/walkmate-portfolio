package com.example.chatagent.app

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.chatagent.feature.chat.presentation.ChatViewModel
import com.example.chatagent.feature.settings.presentation.SettingsViewModel

/** Creates ViewModels from dependencies assembled by [AppContainer]. */
class AppViewModelFactory(private val application: Application) : ViewModelProvider.Factory {
    private val container = AppContainer.get(application)

    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val model: ViewModel = when (modelClass) {
            ChatViewModel::class.java -> ChatViewModel(container::createChatSession)
            SettingsViewModel::class.java -> SettingsViewModel(container.settingsBackupService)
            else -> error("Unsupported ViewModel: ${modelClass.name}")
        }
        @Suppress("UNCHECKED_CAST")
        return model as T
    }
}
