package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.ui.graphics.vector.ImageVector

object JarvisRoutes {
    const val ROUTE_COMMAND_HUB = "command_hub"
    const val ROUTE_MODELS_TOOLS = "models_tools"
    const val ROUTE_LIBRARY = "library_manager"
    const val ROUTE_SYSTEM_DOCTOR = "system_doctor"
}

data class JarvisNavDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

val jarvisDestinations = listOf(
    JarvisNavDestination(
        route = JarvisRoutes.ROUTE_COMMAND_HUB,
        label = "Hub",
        selectedIcon = Icons.Filled.Terminal,
        unselectedIcon = Icons.Outlined.Terminal,
        testTag = "nav_tab_hub"
    ),
    JarvisNavDestination(
        route = JarvisRoutes.ROUTE_MODELS_TOOLS,
        label = "Models & Tools",
        selectedIcon = Icons.Filled.Build,
        unselectedIcon = Icons.Outlined.Build,
        testTag = "nav_tab_tools"
    ),
    JarvisNavDestination(
        route = JarvisRoutes.ROUTE_LIBRARY,
        label = "Library",
        selectedIcon = Icons.AutoMirrored.Filled.MenuBook,
        unselectedIcon = Icons.AutoMirrored.Outlined.MenuBook,
        testTag = "nav_tab_library"
    ),
    JarvisNavDestination(
        route = JarvisRoutes.ROUTE_SYSTEM_DOCTOR,
        label = "Doctor",
        selectedIcon = Icons.Filled.HealthAndSafety,
        unselectedIcon = Icons.Outlined.HealthAndSafety,
        testTag = "nav_tab_doctor"
    )
)
