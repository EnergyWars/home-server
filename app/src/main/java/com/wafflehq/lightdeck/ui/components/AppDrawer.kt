package com.wafflehq.lightdeck.ui.components

import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SensorDoor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.ui.navigation.Routes
import com.wafflehq.lib.navigation.shell.AppNavItem
import com.wafflehq.lib.navigation.shell.AppNavSection
import com.wafflehq.lib.navigation.shell.AppSideNavDrawer

internal data class DrawerPage(
    val route: String,
    val icon: ImageVector,
    val labelRes: Int
)

internal val DrawerPages = listOf(
    DrawerPage(Routes.HOME, Icons.Outlined.Home, R.string.header_home),
    DrawerPage(Routes.LIGHTS, Icons.Outlined.Lightbulb, R.string.nav_lights),
    DrawerPage(Routes.HEATING, Icons.Outlined.Thermostat, R.string.heating_title),
    DrawerPage(Routes.HEATING_LOCKS, Icons.Outlined.Lock, R.string.nav_heating_locks),
    DrawerPage(Routes.ALEXA, Icons.Outlined.RecordVoiceOver, R.string.nav_alexa),
    DrawerPage(Routes.SENSORS, Icons.Outlined.Sensors, R.string.sensors_title),
    DrawerPage(Routes.BLE_SENSORS, Icons.Outlined.SensorDoor, R.string.nav_ble_sensors),
    DrawerPage(Routes.STATISTICS, Icons.Outlined.BarChart, R.string.statistics_title),
    DrawerPage(Routes.HISTORY, Icons.Outlined.Timeline, R.string.nav_history),
    DrawerPage(Routes.ROUTINES, Icons.Outlined.AutoMode, R.string.nav_routines),
    DrawerPage(Routes.VARIABLES, Icons.Outlined.DataObject, R.string.nav_variables),
    DrawerPage(Routes.EVENTS, Icons.Outlined.History, R.string.nav_events),
    DrawerPage(Routes.SETTINGS, Icons.Outlined.Settings, R.string.label_settings)
)

@Composable
fun AppDrawer(
    currentRoute: String?,
    onSelect: (String) -> Unit,
    onClose: () -> Unit
) {
    AppSideNavDrawer(
        title = stringResource(R.string.app_name),
        searchPlaceholder = stringResource(R.string.nav_search_placeholder),
        closeDescription = stringResource(R.string.label_close),
        onClose = onClose,
        sections = listOf(
            AppNavSection(
                label = stringResource(R.string.nav_section_pages),
                items = DrawerPages.map { page ->
                    AppNavItem(
                        label = stringResource(page.labelRes),
                        icon = page.icon,
                        selected = currentRoute == page.route,
                        onClick = { onSelect(page.route) }
                    )
                }
            )
        )
    )
}
