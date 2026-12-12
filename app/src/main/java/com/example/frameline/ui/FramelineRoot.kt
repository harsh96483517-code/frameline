package com.example.frameline.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.frameline.FramelineApp
import com.example.frameline.R
import com.example.frameline.recorder.RecorderState

private data class Tab(val route: String, val labelRes: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", R.string.nav_record, Icons.Filled.Home),
    Tab("library", R.string.nav_library, Icons.Filled.List),
    Tab("settings", R.string.nav_settings, Icons.Filled.Settings),
)

@Composable
fun FramelineRoot(openRecordingId: MutableState<Long?>) {
    val context = LocalContext.current
    val app = context.applicationContext as FramelineApp
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val startRoute = remember { if (app.settings.current().disclaimerAccepted) "home" else "disclaimer" }

    LaunchedEffect(Unit) {
        RecorderState.messages.collect { snackbar.showSnackbar(context.getString(it)) }
    }
    val pending = openRecordingId.value
    LaunchedEffect(pending) {
        if (pending != null && app.settings.current().disclaimerAccepted) {
            nav.navigate("player/$pending")
            openRecordingId.value = null
        }
    }

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo("home") { saveState = true }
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
        NavHost(nav, startDestination = startRoute, modifier = Modifier.padding(padding)) {
            composable("disclaimer") {
                DisclaimerScreen(onAccept = {
                    app.settings.acceptDisclaimer()
                    nav.navigate("home") { popUpTo("disclaimer") { inclusive = true } }
                })
            }
            composable("home") { HomeScreen() }
            composable("library") { LibraryScreen(onOpen = { nav.navigate("player/$it") }) }
            composable("settings") { SettingsScreen() }
            composable("player/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                PlayerScreen(id = e.arguments?.getLong("id") ?: -1L, onBack = { nav.popBackStack() })
            }
        }
    }
}
