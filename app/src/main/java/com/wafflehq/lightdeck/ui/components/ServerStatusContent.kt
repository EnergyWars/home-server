package com.wafflehq.lightdeck.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText
import com.wafflehq.lib.uicore.button.AppButtonRole
import com.wafflehq.lib.uicore.button.AppButtonVariant
import com.wafflehq.lib.uicore.button.AppButton
import com.wafflehq.lib.uicore.components.AppBanner
import com.wafflehq.lib.uicore.components.AppBannerRole
import com.wafflehq.lib.uicore.components.AppBannerVariant
import com.wafflehq.lib.uicore.components.AppEmptyState
import com.wafflehq.lib.uicore.components.AppLinearProgress
import com.wafflehq.lib.uicore.theme.AppSpacing

object StatusTags {
    const val ERROR = "status_error"
    const val BUSY = "status_busy"
    const val NOT_CONNECTED = "status_not_connected"
}

@Composable
fun ErrorBanner(error: UiText?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (error == null) return
    AppBanner(
        text = error.resolve(),
        role = AppBannerRole.Error,
        variant = AppBannerVariant.Card,
        icon = Icons.Outlined.ErrorOutline,
        onClick = onDismiss,
        modifier = modifier.fillMaxWidth().testTag(StatusTags.ERROR),
    )
}

@Composable
fun BusyIndicator(busy: Boolean, modifier: Modifier = Modifier) {
    if (busy) AppLinearProgress(modifier = modifier.fillMaxWidth().testTag(StatusTags.BUSY))
}

@Composable
fun NotConnectedState(onOpenSettings: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(AppSpacing.lg).testTag(StatusTags.NOT_CONNECTED), contentAlignment = Alignment.Center) {
        AppEmptyState(
            text = stringResource(R.string.not_connected_text),
            icon = Icons.Outlined.CloudOff,
            actionLabel = stringResource(R.string.not_connected_action),
            onAction = onOpenSettings,
        )
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier = modifier.fillMaxWidth().padding(AppSpacing.lg), verticalArrangement = Arrangement.spacedBy(AppSpacing.md)) {
        Text(text = text)
        if (actionLabel != null && onAction != null) {
            AppButton(text = actionLabel, role = AppButtonRole.Primary, variant = AppButtonVariant.Tonal, onClick = onAction)
        }
    }
}
