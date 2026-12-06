package com.wafflehq.lightdeck.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.color.LightColorMath
import com.wafflehq.lightdeck.domain.color.RgbColor
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightColor
import kotlin.math.roundToInt

fun RgbColor.toComposeColor(): Color = Color(red, green, blue)

fun LightColor?.previewColor(): Color = LightColorMath.previewOf(this).toComposeColor()

fun Float.toPercent(): Int = roundToInt().coerceIn(0, 100)

@Composable
fun brightnessLabel(brightness: Float): String = stringResource(R.string.value_percent, brightness.toPercent())

@Composable
fun colorLabel(color: LightColor?): String? = when (color) {
    is LightColor.Temperature -> stringResource(R.string.value_kelvin, color.kelvin)
    is LightColor.Xy -> stringResource(R.string.color_mode_color)
    null -> null
}

@Composable
fun presetSummary(brightness: Float, color: LightColor?): String {
    val bright = brightnessLabel(brightness)
    val tone = colorLabel(color) ?: return bright
    return stringResource(R.string.summary_separator, bright, tone)
}

fun HueError.messageRes(): Int = when (this) {
    HueError.UNREACHABLE -> R.string.error_unreachable
    HueError.CERTIFICATE_CHANGED -> R.string.error_certificate_changed
    HueError.UNAUTHORIZED -> R.string.error_unauthorized
    HueError.LINK_BUTTON -> R.string.error_link_button
    HueError.API -> R.string.error_api
    HueError.INVALID_RESPONSE -> R.string.error_invalid_response
    HueError.SERVER_REJECTED -> R.string.error_server_rejected
}
