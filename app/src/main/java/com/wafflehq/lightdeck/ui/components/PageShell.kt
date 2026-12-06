package com.wafflehq.lightdeck.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.wafflehq.lib.uicore.theme.AppSpacing
import kotlinx.coroutines.delay

data class Shell(
    val openMenu: () -> Unit = {},
    val home: () -> Unit = {},
    val settings: () -> Unit = {},
)

@Composable
fun PageScaffold(
    title: String,
    shell: Shell,
    activeItem: HeaderItem = HeaderItem.None,
    tag: String,
    floating: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    AppHeaderScaffold(
        title = title,
        activeItem = activeItem,
        onOpenMenu = shell.openMenu,
        onNavigateHome = shell.home,
        onOpenSettings = shell.settings,
    ) { padding: PaddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(AppSpacing.lg)
                    .testTag(tag),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.md),
            ) {
                content()
                Spacer(modifier = Modifier.height(FLOATING_CLEARANCE))
            }
            Box(modifier = Modifier.fillMaxWidth().padding(AppSpacing.lg).align(androidx.compose.ui.Alignment.BottomEnd)) {
                Box(modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd)) { floating() }
            }
        }
    }
}

private val FLOATING_CLEARANCE = 88.dp

@Composable
fun AutoRefresh(intervalMs: Long, onRefresh: () -> Unit) {
    if (intervalMs <= 0) return
    val refresh = rememberUpdatedState(onRefresh)
    LaunchedEffect(intervalMs) {
        while (true) {
            delay(intervalMs)
            refresh.value()
        }
    }
}
