package com.wafflehq.homeserver.server.alexa

import com.wafflehq.homeserver.shared.alexa.AlexaColors
import com.wafflehq.homeserver.shared.alexa.HueSaturation
import com.wafflehq.homeserver.shared.model.XyColor

enum class AlexaColorMode(val code: String) { XY("xy"), HS("hs"), CT("ct") }

data class AlexaStateRequest(
    val on: Boolean? = null,
    val brightness: Int? = null,
    val xy: XyColor? = null,
    val hue: Int? = null,
    val saturation: Int? = null,
    val mirek: Int? = null,
) {
    val hasHueSaturation: Boolean get() = hue != null || saturation != null

    val hasSettings: Boolean get() = brightness != null || xy != null || hasHueSaturation || mirek != null

    val isEmpty: Boolean get() = on == null && !hasSettings
}

data class AlexaLampState(
    val on: Boolean,
    val brightness: Int,
    val xy: XyColor? = null,
    val hueSaturation: HueSaturation? = null,
    val mirek: Int? = null,
    val colorMode: AlexaColorMode? = null,
) {
    val reportedXy: XyColor get() = xy ?: hueSaturation?.let { AlexaColors.xyOf(it) } ?: AlexaColors.WHITE

    val reportedHueSaturation: HueSaturation get() = hueSaturation ?: AlexaColors.hueSaturationOf(reportedXy)

    val reportedMirek: Int get() = mirek ?: AlexaColors.DEFAULT_MIREK
}

internal data class ColorSetting(val xy: XyColor?, val hueSaturation: HueSaturation?, val mirek: Int?, val mode: AlexaColorMode)

internal data class RequestedState(
    val on: Boolean?,
    val brightness: Int?,
    val color: ColorSetting?,
    val until: Long,
)

internal data class ActionInput(val percent: Double? = null, val xy: XyColor? = null, val mirek: Int? = null)
