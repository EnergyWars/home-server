package com.wafflehq.lightdeck.domain.preset

enum class PresetNameError { EMPTY, TOO_LONG }

object PresetValidator {
    const val MAX_NAME_LENGTH = 40

    fun validateName(name: String): PresetNameError? {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> PresetNameError.EMPTY
            trimmed.length > MAX_NAME_LENGTH -> PresetNameError.TOO_LONG
            else -> null
        }
    }

    fun clampBrightness(value: Int): Int = value.coerceIn(1, 100)
}
