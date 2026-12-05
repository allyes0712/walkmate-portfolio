package com.example.chatagent.feature.history.domain

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Map
import androidx.compose.ui.graphics.vector.ImageVector

enum class HistorySubView(val label: String, val icon: ImageVector) {
    CALENDAR("캘린더 뷰", Icons.Outlined.CalendarMonth),
    LIST("리스트 뷰", Icons.AutoMirrored.Outlined.ViewList),
    MAP("지도 뷰", Icons.Outlined.Map)
}
