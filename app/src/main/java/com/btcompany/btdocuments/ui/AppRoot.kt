package com.btcompany.btdocuments.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.btcompany.btdocuments.BTApp
import com.btcompany.btdocuments.R
import com.btcompany.btdocuments.data.files.OpenRequest
import com.btcompany.btdocuments.ui.home.HomeScreen
import com.btcompany.btdocuments.ui.reading.ReadingScreen
import com.btcompany.btdocuments.ui.settings.SettingsScreen
import com.btcompany.btdocuments.ui.theme.BtDocumentsTheme
import com.btcompany.btdocuments.ui.viewer.ViewerScreen

object Routes {
    const val HOME = "home"
    const val READING = "reading"
    const val SETTINGS = "settings"
    const val VIEWER = "viewer"
    val topLevel = setOf(HOME, READING, SETTINGS)
}

private data class Tab(val route: String, val labelRes: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, R.string.tab_files, Icons.Outlined.Folder),
    Tab(Routes.READING, R.string.tab_reading, Icons.Outlined.MenuBook),
    Tab(Routes.SETTINGS, R.string.tab_settings, Icons.Outlined.Settings),
)

/**
 * Root composable: 3-tab bottom navigation + full-screen viewer pushed on top.
 * ACTION_VIEW requests and in-app taps funnel through [DocumentOpenBus].
 */
@Composable
fun BtDocumentsApp(intentRequest: MutableState<OpenRequest?>) {
    BtDocumentsTheme {
        val navController = rememberNavController()
        val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as BTApp
        val bus = app.container.openBus

        val backStackEntry by navController.currentBackStackEntryAsState()
        val route = backStackEntry?.destination?.route

        fun openDocument(request: OpenRequest) {
            bus.submit(request)
            navController.navigate(Routes.VIEWER)
        }

        // System "Open with…" intents → viewer (fresh entry so its VM consumes the bus)
        LaunchedEffect(intentRequest.value) {
            val request = intentRequest.value ?: return@LaunchedEffect
            intentRequest.value = null
            openDocument(request)
        }

        Scaffold(
            bottomBar = {
                AnimatedVisibility(
                    visible = route != null && route in Routes.topLevel,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                ) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(stringResource(tab.labelRes)) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                modifier = Modifier.padding(padding),
            ) {
                composable(Routes.HOME) { HomeScreen(onOpen = ::openDocument) }
                composable(Routes.READING) { ReadingScreen(onOpen = ::openDocument) }
                composable(Routes.SETTINGS) { SettingsScreen() }
                composable(Routes.VIEWER) {
                    ViewerScreen(onBack = { navController.popBackStack() })
                }
            }
        }
    }
}
