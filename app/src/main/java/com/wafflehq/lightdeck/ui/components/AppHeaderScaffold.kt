package com.wafflehq.lightdeck.ui.components

import com.wafflehq.lib.uicore.topbar.CollapsibleAppScaffold
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.wafflehq.lightdeck.R
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppIconButton
import com.wafflehq.lib.uicore.button.AppIconButtonVariant
import com.wafflehq.lib.uicore.scaffold.AppScaffoldDefaults
import com.wafflehq.lib.uicore.scaffold.AppScaffoldTestTags
import com.wafflehq.lib.uicore.scaffold.AppTopBar

enum class HeaderItem { Home, Settings, None }

@Composable
fun AppHeaderScaffold(
    title: String,
    activeItem: HeaderItem,
    onOpenMenu: () -> Unit,
    onNavigateHome: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    CollapsibleAppScaffold(
        topBar = {
            AppTopBar(
                title = {
                    Text(
                        text = title,
                        style = AppScaffoldDefaults.topBarTitleStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(AppScaffoldTestTags.TITLE)
                    )
                },
                navigation = {
                    AppIconButton(
                        icon = Icons.Outlined.Menu,
                        contentDescription = stringResource(R.string.cd_menu),
                        role = AppButtonRole.Neutral,
                        onClick = onOpenMenu,
                        modifier = Modifier.testTag(AppScaffoldTestTags.BACK)
                    )
                },
                actions = {
                    actions()
                    HeaderAction(
                        selected = activeItem == HeaderItem.Home,
                        onClick = onNavigateHome,
                        icon = Icons.Outlined.Home,
                        description = stringResource(R.string.cd_home)
                    )
                    HeaderAction(
                        selected = activeItem == HeaderItem.Settings,
                        onClick = onOpenSettings,
                        icon = Icons.Outlined.Settings,
                        description = stringResource(R.string.cd_open_settings)
                    )
                }
            )
        },
        modifier = modifier,
        snackbarHost = snackbarHost,
        content = content
    )
}

@Composable
private fun RowScope.HeaderAction(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    description: String
) {
    AppIconButton(
        icon = icon,
        contentDescription = description,
        role = if (selected) AppButtonRole.Primary else AppButtonRole.Neutral,
        variant = if (selected) AppIconButtonVariant.Tonal else AppIconButtonVariant.Standard,
        onClick = onClick
    )
}
