package com.wafflehq.lightdeck.ui.components

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.common.UiText

fun UiText.resolve(resources: Resources): String = when (this) {
    is UiText.Plain -> text
    is UiText.Res -> resources.getString(id, *args.map { if (it is UiText) it.resolve(resources) else it }.toTypedArray())
    is UiText.Joined -> parts.joinToString(resources.getString(R.string.list_separator)) { it.resolve(resources) }
}

@Composable
@ReadOnlyComposable
fun UiText.resolve(): String {
    LocalConfiguration.current
    return resolve(LocalContext.current.resources)
}
