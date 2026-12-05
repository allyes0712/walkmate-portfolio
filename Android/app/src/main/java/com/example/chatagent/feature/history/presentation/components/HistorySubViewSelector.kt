package com.example.chatagent.feature.history.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import com.example.chatagent.designsystem.components.IconViewSwitcher
import com.example.chatagent.feature.history.domain.HistorySubView

@Composable
fun HistorySubViewSelector(
    currentSubView: HistorySubView,
    onSubViewSelected: (HistorySubView) -> Unit,
    subViews: List<HistorySubView> = HistorySubView.entries,
    modifier: Modifier = Modifier
) {
    IconViewSwitcher(
        currentView = currentSubView,
        onViewSelected = onSubViewSelected,
        views = subViews,
        label = { it.label },
        icon = { it.icon },
        modifier = modifier,
        iconTint = MaterialTheme.colorScheme.secondary
    )
}
