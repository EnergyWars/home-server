package com.wafflehq.lightdeck.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Router
import androidx.compose.runtime.Composable
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lib.uicore.components.AppCircularProgress
import com.wafflehq.lib.uicore.components.AppEmptyState
import com.wafflehq.lib.uicore.components.AppSnackbarKind
import com.wafflehq.lib.uicore.components.AppSnackbarVisuals
import com.wafflehq.lib.uicore.theme.AppSpacing
import kotlinx.coroutines.flow.Flow

@Composable
fun LoadingContent(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AppCircularProgress(modifier = Modifier.testTag(LOADING_TAG))
    }
}

@Composable
fun NotConfiguredContent(onSetup: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().padding(AppSpacing.xl), contentAlignment = Alignment.Center) {
        AppEmptyState(
            text = stringResource(R.string.home_not_configured),
            icon = Icons.Outlined.Router,
            actionLabel = stringResource(R.string.action_connect_bridge),
            onAction = onSetup,
        )
    }
}

@Composable
fun FailedContent(error: HueError, onRetry: () -> Unit, onSetup: () -> Unit, modifier: Modifier = Modifier) {
    val needsSetup = error == HueError.UNAUTHORIZED || error == HueError.CERTIFICATE_CHANGED
    Box(modifier = modifier.fillMaxSize().padding(AppSpacing.xl), contentAlignment = Alignment.Center) {
        AppEmptyState(
            text = stringResource(error.messageRes()),
            icon = Icons.Outlined.CloudOff,
            actionLabel = stringResource(if (needsSetup) R.string.action_connect_bridge else R.string.action_retry),
            onAction = if (needsSetup) onSetup else onRetry,
        )
    }
}

@Composable
fun ErrorSnackbarEffect(errors: Flow<HueError>, hostState: SnackbarHostState) {
    val resources = LocalResources.current
    LaunchedEffect(errors, hostState) {
        errors.collect { error ->
            hostState.showSnackbar(AppSnackbarVisuals(resources.getString(error.messageRes()), AppSnackbarKind.Error))
        }
    }
}

const val LOADING_TAG = "loading"
