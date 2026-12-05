package com.example.chatagent.app.lifecycle

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 현재 앱 UI가 사용자에게 보이는지 백그라운드 서비스에 전달한다. */
object AppVisibilityState {
    private val _isForeground = MutableStateFlow(false)
    val isForeground = _isForeground.asStateFlow()

    fun setForeground(isForeground: Boolean) {
        _isForeground.value = isForeground
    }
}
