package com.wafflehq.lightdeck.ui.navigation

import com.wafflehq.lightdeck.ui.settings.HueBridgeSettingsRoute
import com.wafflehq.lightdeck.ui.settings.ConnectionSettingsRoute
import com.wafflehq.lightdeck.ui.settings.AboutSettingsScreen
import com.wafflehq.lightdeck.ui.blesensors.BleSensorsRoute
import com.wafflehq.lightdeck.ui.alexa.AlexaDeviceEditorRoute
import com.wafflehq.lightdeck.ui.alexa.AlexaDeviceEditorViewModel
import com.wafflehq.lightdeck.ui.alexa.AlexaRoute
import com.wafflehq.lightdeck.ui.variables.VariablesRoute
import com.wafflehq.lightdeck.ui.locks.HeatingLocksRoute
import com.wafflehq.lightdeck.ui.locks.HeatingLockEditorRoute
import com.wafflehq.lightdeck.ui.locks.HeatingLockEditorViewModel
import com.wafflehq.lightdeck.ui.components.Shell
import com.wafflehq.lightdeck.ui.events.EventsRoute
import com.wafflehq.lightdeck.ui.history.ServerHistoryRoute
import com.wafflehq.lightdeck.ui.lights.LightsRoute
import com.wafflehq.lightdeck.ui.routines.RoutineEditorRoute
import com.wafflehq.lightdeck.ui.routines.RoutineEditorViewModel
import com.wafflehq.lightdeck.ui.routines.RoutinesRoute
import com.wafflehq.lightdeck.ui.settings.GeminiSettingsRoute
import com.wafflehq.lightdeck.ui.settings.LicensesRoute
import com.wafflehq.lightdeck.ui.settings.ServerOptionsRoute
import com.wafflehq.lightdeck.ui.settings.SettingsNavigation
import com.wafflehq.lib.uicore.topbar.TopBarCollapseHost
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wafflehq.lightdeck.ui.components.AppDrawer
import com.wafflehq.lightdeck.ui.group.GroupRoute
import com.wafflehq.lightdeck.ui.group.GroupViewModel
import com.wafflehq.lightdeck.ui.heating.HeatingRoute
import com.wafflehq.lightdeck.ui.home.HomeRoute
import com.wafflehq.lightdeck.ui.sensors.SensorsRoute
import com.wafflehq.lightdeck.ui.statistics.StatisticsRoute
import com.wafflehq.lightdeck.ui.settings.ColorCategoryRoute
import com.wafflehq.lightdeck.ui.settings.ColorSettingsRoute
import com.wafflehq.lightdeck.ui.settings.DisplaySettingsScreen
import com.wafflehq.lightdeck.ui.settings.SettingsScreen
import com.wafflehq.lightdeck.ui.setup.SetupRoute
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val SENSORS = "sensors"
    const val STATISTICS = "statistics"
    const val HEATING = "heating"
    const val LIGHTS = "lights"
    const val ROUTINES = "routines"
    const val ROUTINE_EDITOR = "routine_editor/{${RoutineEditorViewModel.ARG_ID}}"
    const val EVENTS = "events"
    const val VARIABLES = "variables"
    const val BLE_SENSORS = "ble_sensors"
    const val HEATING_LOCKS = "heating_locks"
    const val HEATING_LOCK_EDITOR = "heating_lock/{${HeatingLockEditorViewModel.ARG_ID}}"
    const val ALEXA = "alexa"
    const val ALEXA_DEVICE = "alexa_device/{${AlexaDeviceEditorViewModel.ARG_ID}}"
    const val HISTORY = "history"
    const val GROUP = "group/{${GroupViewModel.GROUP_ID_ARG}}"
    const val SETUP = "setup"
    const val SETTINGS = "settings"
    const val SETTINGS_BRIDGE = "settings_bridge"
    const val SETTINGS_CONNECTION = "settings_connection"
    const val SETTINGS_ABOUT = "settings_about"
    const val SETTINGS_OPTIONS = "settings_options"
    const val SETTINGS_GEMINI = "settings_gemini"
    const val SETTINGS_LICENSES = "settings_licenses"
    const val SETTINGS_DISPLAY = "settings_display"
    const val SETTINGS_COLORS = "settings_colors"
    const val SETTINGS_COLOR_CATEGORY = "settings_color_category/{categoryKey}"

    fun group(groupId: String): String = "group/${Uri.encode(groupId)}"

    fun routineEditor(id: String): String = "routine_editor/${Uri.encode(id)}"

    fun heatingLockEditor(id: String): String = "heating_lock/${Uri.encode(id)}"

    fun alexaDevice(id: String): String = "alexa_device/${Uri.encode(id)}"

    fun colorCategory(categoryKey: String): String =
        "settings_color_category/${Uri.encode(categoryKey)}"
}

private fun NavController.switchTo(route: String) {
    navigate(route) {
        launchSingleTop = true
        restoreState = true
        popUpTo(Routes.HOME) { saveState = true }
    }
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val topBarViewModel: TopBarCollapseViewModel = hiltViewModel()
    val topBarSettings by topBarViewModel.settings.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val openMenu: () -> Unit = { scope.launch { drawerState.open() } }
    val navigateHome: () -> Unit = { navController.switchTo(Routes.HOME) }
    val openSettings: () -> Unit = {
        navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
    }
    val shell = Shell(openMenu, navigateHome, openSettings)
    val openSetup: () -> Unit = {
        navController.navigate(Routes.SETUP) { launchSingleTop = true }
    }

    val backHistory = remember { BackHistory() }

    CompositionLocalProvider(LocalBackHistory provides backHistory) {
        BackHistoryEffect(drawerState.isOpen) { scope.launch { drawerState.close() } }
        TopBarCollapseHost(settings = topBarSettings, menuOpen = drawerState.isOpen) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                gesturesEnabled = drawerState.isOpen,
                drawerContent = {
                    AppDrawer(
                        currentRoute = currentRoute,
                        onClose = { scope.launch { drawerState.close() } },
                        onSelect = { route ->
                            scope.launch { drawerState.close() }
                            if (route == Routes.SETTINGS) {
                                navController.navigate(route) { launchSingleTop = true }
                            } else {
                                navController.switchTo(route)
                            }
                        },
                    )
                },
            ) {
                Box {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME,
                    ) {
                        composable(Routes.HOME) {
                            HomeRoute(
                                onOpenMenu = openMenu,
                                onNavigateHome = navigateHome,
                                onOpenSettings = openSettings,
                                onOpenGroup = { navController.navigate(Routes.group(it)) },
                                onOpenSetup = openSetup,
                                onOpenHeating = { navController.switchTo(Routes.HEATING) },
                                onOpenHistory = { navController.switchTo(Routes.HISTORY) },
                            )
                        }
                        composable(Routes.SENSORS) {
                            SensorsRoute(
                                onOpenMenu = openMenu,
                                onNavigateHome = navigateHome,
                                onOpenSettings = openSettings,
                                onOpenSetup = openSetup,
                            )
                        }
                        composable(Routes.HEATING) {
                            HeatingRoute(
                                onOpenMenu = openMenu,
                                onNavigateHome = navigateHome,
                                onOpenSettings = openSettings,
                            )
                        }
                        composable(Routes.LIGHTS) {
                            LightsRoute(shell, onOpenBridge = { navController.navigate(Routes.SETTINGS) { launchSingleTop = true } })
                        }
                        composable(Routes.ROUTINES) {
                            RoutinesRoute(
                                shell = shell,
                                onOpen = { navController.navigate(Routes.routineEditor(it)) },
                                onCreate = { navController.navigate(Routes.routineEditor(RoutineEditorViewModel.NEW_ID)) },
                            )
                        }
                        composable(
                            route = Routes.ROUTINE_EDITOR,
                            arguments = listOf(navArgument(RoutineEditorViewModel.ARG_ID) { type = NavType.StringType }),
                        ) {
                            RoutineEditorRoute(onBack = { navController.popBackStack() })
                        }
                        composable(Routes.EVENTS) { EventsRoute(shell) }
                        composable(Routes.VARIABLES) { VariablesRoute(shell) }
                        composable(Routes.BLE_SENSORS) { BleSensorsRoute(shell) }
                        composable(Routes.HEATING_LOCKS) {
                            HeatingLocksRoute(
                                shell = shell,
                                onOpen = { navController.navigate(Routes.heatingLockEditor(it)) },
                                onCreate = { navController.navigate(Routes.heatingLockEditor(HeatingLockEditorViewModel.NEW_ID)) },
                            )
                        }
                        composable(
                            route = Routes.HEATING_LOCK_EDITOR,
                            arguments = listOf(navArgument(HeatingLockEditorViewModel.ARG_ID) { type = NavType.StringType }),
                        ) {
                            HeatingLockEditorRoute(onBack = { navController.popBackStack() })
                        }
                        composable(Routes.ALEXA) {
                            AlexaRoute(
                                shell = shell,
                                onOpen = { navController.navigate(Routes.alexaDevice(it.toString())) },
                                onCreate = { navController.navigate(Routes.alexaDevice(AlexaDeviceEditorViewModel.NEW_ID)) },
                            )
                        }
                        composable(
                            route = Routes.ALEXA_DEVICE,
                            arguments = listOf(navArgument(AlexaDeviceEditorViewModel.ARG_ID) { type = NavType.StringType }),
                        ) {
                            AlexaDeviceEditorRoute(onBack = { navController.popBackStack() })
                        }
                        composable(Routes.HISTORY) { ServerHistoryRoute(shell) }
                        composable(Routes.STATISTICS) {
                            StatisticsRoute(
                                onOpenMenu = openMenu,
                                onNavigateHome = navigateHome,
                                onOpenSettings = openSettings,
                            )
                        }
                        composable(
                            route = Routes.GROUP,
                            arguments = listOf(navArgument(GroupViewModel.GROUP_ID_ARG) { type = NavType.StringType }),
                        ) {
                            GroupRoute(
                                onBack = { navController.popBackStack() },
                                onOpenSetup = openSetup,
                            )
                        }
                        composable(Routes.SETUP) {
                            SetupRoute(
                                onBack = { navController.popBackStack() },
                                onDone = {
                                    navController.navigate(Routes.HOME) {
                                        launchSingleTop = true
                                        popUpTo(Routes.HOME) { inclusive = false }
                                    }
                                },
                            )
                        }
                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                SettingsNavigation(
                                    onBack = { navController.popBackStack() },
                                    onOpenConnection = { navController.navigate(Routes.SETTINGS_CONNECTION) },
                                    onOpenBridge = { navController.navigate(Routes.SETTINGS_BRIDGE) },
                                    onOpenOptions = { navController.navigate(Routes.SETTINGS_OPTIONS) },
                                    onOpenDisplay = { navController.navigate(Routes.SETTINGS_DISPLAY) },
                                    onOpenGemini = { navController.navigate(Routes.SETTINGS_GEMINI) },
                                    onOpenAbout = { navController.navigate(Routes.SETTINGS_ABOUT) },
                                ),
                            )
                        }
                        composable(Routes.SETTINGS_CONNECTION) { ConnectionSettingsRoute(onBack = { navController.popBackStack() }) }
                        composable(Routes.SETTINGS_ABOUT) {
                            AboutSettingsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenLicenses = { navController.navigate(Routes.SETTINGS_LICENSES) },
                            )
                        }
                        composable(Routes.SETTINGS_OPTIONS) { ServerOptionsRoute(onBack = { navController.popBackStack() }) }
                        composable(Routes.SETTINGS_GEMINI) { GeminiSettingsRoute(onBack = { navController.popBackStack() }) }
                        composable(Routes.SETTINGS_LICENSES) { LicensesRoute(onBack = { navController.popBackStack() }) }
                        composable(Routes.SETTINGS_BRIDGE) {
                            HueBridgeSettingsRoute(
                                onBack = { navController.popBackStack() },
                                onOpenSetup = openSetup,
                            )
                        }
                        composable(Routes.SETTINGS_DISPLAY) {
                            DisplaySettingsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenColors = { navController.navigate(Routes.SETTINGS_COLORS) },
                            )
                        }
                        composable(Routes.SETTINGS_COLORS) {
                            ColorSettingsRoute(
                                onBack = { navController.popBackStack() },
                                onNavigateToCategory = { categoryKey ->
                                    navController.navigate(Routes.colorCategory(categoryKey))
                                },
                            )
                        }
                        composable(
                            route = Routes.SETTINGS_COLOR_CATEGORY,
                            arguments = listOf(navArgument("categoryKey") { type = NavType.StringType }),
                        ) { entry ->
                            ColorCategoryRoute(
                                categoryKey = checkNotNull(entry.arguments?.getString("categoryKey")),
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                    BackHandler(enabled = backHistory.hasEntries) { backHistory.undoLast() }
                }
            }
        }
    }
}
