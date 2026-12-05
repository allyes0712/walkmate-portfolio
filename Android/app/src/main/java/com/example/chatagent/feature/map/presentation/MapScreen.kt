package com.example.chatagent.feature.map.presentation

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.chatagent.designsystem.components.IconViewSwitcher
import com.example.chatagent.designsystem.components.TopViewControls
import com.example.chatagent.designsystem.components.TopControlIconButton
import com.example.chatagent.feature.history.data.HistoryRepository
import com.example.chatagent.feature.history.data.stay.HiddenStaySuggestionStore
import com.example.chatagent.feature.walking.data.WalkTracker
import com.example.chatagent.feature.walking.presentation.HiddenStaySuggestionsDialog
import com.example.chatagent.feature.walking.presentation.WalkingScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class MapSubView(val label: String, val icon: ImageVector) {
    TERRITORY("영역 뷰", Icons.Outlined.Map),
    ROUTE("나만의 길 뷰", Icons.Outlined.Palette),
    FREQUENT("자주 다니는 길", Icons.Outlined.Route)
}

@Composable
fun MapScreen(
    historyRepository: HistoryRepository,
    walkTracker: WalkTracker,
    modifier: Modifier = Modifier,
    bottomNavigationPadding: Dp = 0.dp
) {
    val context = LocalContext.current
    val viewPreferences = remember(context) {
        context.applicationContext.getSharedPreferences("map_view", Context.MODE_PRIVATE)
    }
    var currentSubView by rememberSaveable {
        val savedName = viewPreferences.getString("last_sub_view", null)
        mutableStateOf(MapSubView.entries.firstOrNull { it.name == savedName } ?: MapSubView.TERRITORY)
    }
    val hiddenStayStore = remember(context) { HiddenStaySuggestionStore.getInstance(context) }
    val hiddenStaySuggestions by hiddenStayStore.items.collectAsState()
    val scope = rememberCoroutineScope()
    var moreMenuExpanded by remember { mutableStateOf(false) }
    var showHiddenStaySuggestions by remember { mutableStateOf(false) }
    var isRestoringSuggestion by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        if (currentSubView == MapSubView.FREQUENT) {
            FrequentRoutesScreen(historyRepository, walkTracker, bottomNavigationPadding)
        } else {
            WalkingScreen(
                walkTracker = walkTracker,
                historyRepository = historyRepository,
                showBackButton = false,
                bottomNavigationPadding = bottomNavigationPadding,
                isRouteOnly = currentSubView == MapSubView.ROUTE,
                customHeader = { _, _ -> },
                modifier = Modifier.fillMaxSize()
            )
        }
        TopViewControls(
            modifier = Modifier.align(Alignment.TopCenter).zIndex(200f),
            viewSwitcher = {
                IconViewSwitcher(
                    currentView = currentSubView,
                    onViewSelected = {
                        currentSubView = it
                        viewPreferences.edit().putString("last_sub_view", it.name).apply()
                    },
                    views = MapSubView.entries,
                    label = { it.label },
                    icon = { it.icon },
                    iconTint = MaterialTheme.colorScheme.secondary
                )
            },
            action = {
                Box {
                    TopControlIconButton(
                        icon = Icons.Outlined.MoreVert,
                        contentDescription = "더보기",
                        onClick = { moreMenuExpanded = true },
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    DropdownMenu(expanded = moreMenuExpanded, onDismissRequest = { moreMenuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("숨긴 제안 (${hiddenStaySuggestions.size})") },
                            onClick = {
                                moreMenuExpanded = false
                                showHiddenStaySuggestions = true
                            },
                            leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary) }
                        )
                    }
                }
            }
        )
    }
    if (showHiddenStaySuggestions) {
        HiddenStaySuggestionsDialog(
            items = hiddenStaySuggestions,
            isSaving = isRestoringSuggestion,
            onDismiss = { showHiddenStaySuggestions = false },
            onRestore = { id ->
                scope.launch {
                    isRestoringSuggestion = true
                    try {
                        hiddenStayStore.restore(id)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Toast.makeText(context, "제안을 다시 표시하지 못했습니다.", Toast.LENGTH_LONG).show()
                    } finally {
                        isRestoringSuggestion = false
                    }
                }
            }
        )
    }
}
