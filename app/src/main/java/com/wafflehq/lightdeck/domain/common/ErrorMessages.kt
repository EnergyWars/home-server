package com.wafflehq.lightdeck.domain.common

import androidx.annotation.StringRes
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.homeserver.shared.model.ErrorCodes

object ErrorMessages {

    @StringRes
    fun forCode(code: String): Int = when (code) {
        ServerException.NOT_CONNECTED -> R.string.error_not_connected
        ServerException.NETWORK -> R.string.error_network
        ServerException.INVALID_RESPONSE -> R.string.error_server_invalid_response
        ErrorCodes.UNAUTHORIZED -> R.string.error_token_rejected
        ErrorCodes.BAD_REQUEST -> R.string.error_bad_request
        ErrorCodes.NOT_FOUND -> R.string.error_not_found
        ErrorCodes.VALIDATION -> R.string.error_validation
        ErrorCodes.BRIDGE_NOT_CONFIGURED -> R.string.error_bridge_not_configured
        ErrorCodes.BRIDGE_UNREACHABLE -> R.string.error_bridge_unreachable
        ErrorCodes.BRIDGE_UNAUTHORIZED -> R.string.error_bridge_unauthorized
        ErrorCodes.LINK_BUTTON_NOT_PRESSED -> R.string.error_server_link_button
        ErrorCodes.CERTIFICATE_MISMATCH -> R.string.error_certificate
        ErrorCodes.BLUETOOTH_UNAVAILABLE -> R.string.error_bluetooth
        ErrorCodes.VALVE_UNREACHABLE -> R.string.error_valve_unreachable
        ErrorCodes.VALVE_ERROR -> R.string.error_valve
        ErrorCodes.HEATING_LOCKED -> R.string.error_heating_locked
        ErrorCodes.BRIDGE_ERROR -> R.string.error_bridge
        else -> R.string.error_unknown
    }

    fun of(error: Throwable): UiText = when (error) {
        is ServerException -> UiText.Res(forCode(error.code))
        else -> UiText.Res(R.string.error_unknown)
    }
}
