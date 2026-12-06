package com.wafflehq.lightdeck.domain.model

enum class LightEffect(val apiValue: String) {
    NONE("no_effect"),
    CANDLE("candle"),
    FIRE("fire"),
    PRISM("prism"),
    SPARKLE("sparkle"),
    OPAL("opal"),
    GLISTEN("glisten"),
    UNDERWATER("underwater"),
    COSMOS("cosmos"),
    SUNBEAM("sunbeam"),
    ENCHANT("enchant");

    companion object {
        fun fromApi(value: String?): LightEffect? = entries.firstOrNull { it.apiValue == value }
    }
}
