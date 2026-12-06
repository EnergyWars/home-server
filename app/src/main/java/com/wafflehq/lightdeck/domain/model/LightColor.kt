package com.wafflehq.lightdeck.domain.model

sealed interface LightColor {
    data class Temperature(val mirek: Int) : LightColor {
        val kelvin: Int get() = MIREK_FACTOR / mirek

        companion object {
            const val MIREK_FACTOR = 1_000_000
            const val MIN_MIREK = 153
            const val MAX_MIREK = 500

            fun fromKelvin(kelvin: Int): Temperature =
                Temperature((MIREK_FACTOR / kelvin.coerceAtLeast(1)).coerceIn(MIN_MIREK, MAX_MIREK))
        }
    }

    data class Xy(val x: Double, val y: Double) : LightColor
}
