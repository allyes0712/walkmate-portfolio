package com.example.chatagent.app.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.ripple
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private data class NavigationItem(val screen: AppScreen, val icon: ImageVector)

// App destinations and their display order belong to the navigation host.
private val navigationItems = listOf(
    NavigationItem(AppScreen.MAP, Icons.Default.Map),
    NavigationItem(AppScreen.HISTORY, Icons.Default.History),
    NavigationItem(AppScreen.HOME, Icons.Default.Home),
    NavigationItem(AppScreen.CHAT, Icons.Default.ChatBubbleOutline),
    NavigationItem(AppScreen.SETTING, Icons.Default.Settings)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppBottomNavigationBar(
    currentScreen: AppScreen,
    onTabSelected: (AppScreen) -> Unit,
    modifier: Modifier = Modifier
) {
    val background = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.88f)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = background,
        tonalElevation = 0.dp,
        shadowElevation = 6.dp
    ) {
        NavigationBar(
            containerColor = background,
            contentColor = MaterialTheme.colorScheme.secondary,
            tonalElevation = 0.dp
        ) {
            navigationItems.forEach { item ->
                val selected = currentScreen == item.screen ||
                    (currentScreen == AppScreen.STATUS && item.screen == AppScreen.SETTING) ||
                    (currentScreen == AppScreen.GAME && item.screen == AppScreen.HOME)
                val isHome = item.screen == AppScreen.HOME
                val interactionSource = remember { MutableInteractionSource() }
                // Home owns a circular ripple; the other items retain their pill ripple.
                CompositionLocalProvider(
                    LocalRippleConfiguration provides if (isHome) null else LocalRippleConfiguration.current
                ) {
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onTabSelected(item.screen) },
                        label = { Text(item.screen.label) },
                        icon = {
                            if (isHome) HomeNavigationIcon(selected, interactionSource)
                            else NavigationIcon(item, selected)
                        },
                        interactionSource = interactionSource,
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color.Transparent,
                            selectedIconColor = MaterialTheme.colorScheme.secondary,
                            selectedTextColor = MaterialTheme.colorScheme.secondary,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun NavigationIcon(item: NavigationItem, selected: Boolean) {
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 350f),
        label = "navigationSelection"
    )
    Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
        // Keep the icon's measured size stable while the highlight unfolds behind it.
        Box(
            Modifier.requiredSize(52.dp, 32.dp)
                .graphicsLayer {
                    alpha = progress
                    scaleX = 0.65f + 0.35f * progress
                    scaleY = 0.85f + 0.15f * progress
                }
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
        )
        Icon(item.icon, contentDescription = item.screen.label, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun HomeNavigationIcon(selected: Boolean, interactionSource: MutableInteractionSource) {
    val background by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = tween(280), label = "homeBackground"
    )
    val foreground by animateColorAsState(
        MaterialTheme.colorScheme.secondary,
        animationSpec = tween(280), label = "homeForeground"
    )
    val scale by animateFloatAsState(
        if (selected) 1f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 350f),
        label = "homeSelection"
    )
    Surface(
        modifier = Modifier.size(46.dp).graphicsLayer { scaleX = scale; scaleY = scale },
        shape = CircleShape,
        color = background,
        contentColor = foreground,
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier.clip(CircleShape).indication(interactionSource, ripple()),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Home, contentDescription = AppScreen.HOME.label)
        }
    }
}
