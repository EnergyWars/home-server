package com.wafflehq.lightdeck.domain.common

import androidx.annotation.StringRes

sealed interface UiText {
    data class Res(@param:StringRes val id: Int, val args: List<Any> = emptyList()) : UiText {
        constructor(@StringRes id: Int, vararg args: Any) : this(id, args.toList())
    }

    data class Plain(val text: String) : UiText

    data class Joined(val parts: List<UiText>) : UiText
}
