package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.lightdeck.domain.model.HomeSnapshot
import com.wafflehq.lightdeck.domain.model.HueError

sealed interface HomeState {
    data object NotConfigured : HomeState

    data object Loading : HomeState

    data class Ready(
        val snapshot: HomeSnapshot,
        val refreshing: Boolean = false,
        val offline: Boolean = false,
    ) : HomeState

    data class Failed(val error: HueError) : HomeState
}

fun Throwable.toHueError(): HueError = when (this) {
    is HueException.Unreachable -> HueError.UNREACHABLE
    is HueException.CertificateMismatch -> HueError.CERTIFICATE_CHANGED
    is HueException.Unauthorized -> HueError.UNAUTHORIZED
    is HueException.LinkButtonNotPressed -> HueError.LINK_BUTTON
    is HueException.InvalidResponse -> HueError.INVALID_RESPONSE
    is ServerException -> serverHueError(code)
    else -> HueError.API
}

private fun serverHueError(code: String): HueError = when (code) {
    ServerException.NETWORK, ErrorCodes.BRIDGE_UNREACHABLE -> HueError.UNREACHABLE
    ErrorCodes.BRIDGE_UNAUTHORIZED -> HueError.UNAUTHORIZED
    ErrorCodes.CERTIFICATE_MISMATCH -> HueError.CERTIFICATE_CHANGED
    ErrorCodes.LINK_BUTTON_NOT_PRESSED -> HueError.LINK_BUTTON
    ServerException.INVALID_RESPONSE -> HueError.INVALID_RESPONSE
    ErrorCodes.UNAUTHORIZED, ErrorCodes.BRIDGE_NOT_CONFIGURED, ServerException.NOT_CONNECTED -> HueError.SERVER_REJECTED
    else -> HueError.API
}
