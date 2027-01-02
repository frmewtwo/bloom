package com.frmewtwo.bloom.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import com.frmewtwo.bloom.ui.components.FloatingNavItem

enum class BloomTab {
    HOME,
    APPS,
    SETTINGS,
}

sealed interface BloomRoute {
    data class Tab(val tab: BloomTab) : BloomRoute
    data object Appearance : BloomRoute
    data object StreamingIdentity : BloomRoute
    data object CustomStudio : BloomRoute
    data object AdvancedDiagnostics : BloomRoute
}

val BloomNavItems = listOf(
    FloatingNavItem(
        id = BloomTab.HOME,
        label = "Home",
        icon = Icons.Outlined.Home,
        selectedIcon = Icons.Rounded.Home,
    ),
    FloatingNavItem(
        id = BloomTab.APPS,
        label = "Apps",
        icon = Icons.Outlined.Apps,
        selectedIcon = Icons.Rounded.Apps,
    ),
    FloatingNavItem(
        id = BloomTab.SETTINGS,
        label = "Settings",
        icon = Icons.Outlined.Settings,
        selectedIcon = Icons.Rounded.Settings,
    ),
)
