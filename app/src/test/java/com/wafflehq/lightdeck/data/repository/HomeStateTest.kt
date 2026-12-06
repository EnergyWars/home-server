package com.wafflehq.lightdeck.data.repository

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.model.HueError
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStateTest {

    @Test
    fun `exceptions map to hue errors`() {
        assertEquals(HueError.UNREACHABLE, HueException.Unreachable().toHueError())
        assertEquals(HueError.CERTIFICATE_CHANGED, HueException.CertificateMismatch().toHueError())
        assertEquals(HueError.UNAUTHORIZED, HueException.Unauthorized().toHueError())
        assertEquals(HueError.LINK_BUTTON, HueException.LinkButtonNotPressed().toHueError())
        assertEquals(HueError.INVALID_RESPONSE, HueException.InvalidResponse().toHueError())
        assertEquals(HueError.API, HueException.Api("x").toHueError())
        assertEquals(HueError.API, IllegalStateException().toHueError())
    }
}
