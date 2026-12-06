package com.wafflehq.lightdeck.domain.common

import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.api.ServerException
import com.wafflehq.homeserver.shared.model.ErrorCodes
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMessagesTest {
    @Test
    fun `maps every known code`() {
        val expected = mapOf(
            ServerException.NOT_CONNECTED to R.string.error_not_connected,
            ServerException.NETWORK to R.string.error_network,
            ServerException.INVALID_RESPONSE to R.string.error_server_invalid_response,
            ErrorCodes.UNAUTHORIZED to R.string.error_token_rejected,
            ErrorCodes.BAD_REQUEST to R.string.error_bad_request,
            ErrorCodes.NOT_FOUND to R.string.error_not_found,
            ErrorCodes.VALIDATION to R.string.error_validation,
            ErrorCodes.BRIDGE_NOT_CONFIGURED to R.string.error_bridge_not_configured,
            ErrorCodes.BRIDGE_UNREACHABLE to R.string.error_bridge_unreachable,
            ErrorCodes.BRIDGE_UNAUTHORIZED to R.string.error_bridge_unauthorized,
            ErrorCodes.LINK_BUTTON_NOT_PRESSED to R.string.error_server_link_button,
            ErrorCodes.CERTIFICATE_MISMATCH to R.string.error_certificate,
            ErrorCodes.BLUETOOTH_UNAVAILABLE to R.string.error_bluetooth,
            ErrorCodes.VALVE_UNREACHABLE to R.string.error_valve_unreachable,
            ErrorCodes.VALVE_ERROR to R.string.error_valve,
            ErrorCodes.BRIDGE_ERROR to R.string.error_bridge,
            ErrorCodes.INTERNAL to R.string.error_unknown,
        )
        expected.forEach { (code, res) -> assertEquals(code, res, ErrorMessages.forCode(code)) }
    }

    @Test
    fun `wraps throwables`() {
        assertEquals(UiText.Res(R.string.error_network), ErrorMessages.of(ServerException(ServerException.NETWORK)))
        assertEquals(UiText.Res(R.string.error_unknown), ErrorMessages.of(IllegalStateException()))
    }

    @Test
    fun `vararg constructor collects args`() {
        assertEquals(UiText.Res(1, listOf("a", 2)), UiText.Res(1, "a", 2))
    }
}
