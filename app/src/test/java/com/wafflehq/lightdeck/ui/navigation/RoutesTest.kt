package com.wafflehq.lightdeck.ui.navigation

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class RoutesTest {

    @Test
    fun `group route encodes the group id`() {
        assertEquals("group/abc-123", Routes.group("abc-123"))
        assertEquals("group/a%2Fb", Routes.group("a/b"))
    }

    @Test
    fun `color category route encodes the category key`() {
        assertEquals("settings_color_category/GLOBAL", Routes.colorCategory("GLOBAL"))
        assertEquals("settings_color_category/A%2FB", Routes.colorCategory("A/B"))
    }

    @Test
    fun `route patterns contain their argument placeholders`() {
        assertTrue(Routes.GROUP.endsWith("{groupId}"))
        assertTrue(Routes.SETTINGS_COLOR_CATEGORY.endsWith("{categoryKey}"))
    }

    @Test
    fun `all routes are distinct`() {
        val routes = listOf(
            Routes.HOME, Routes.SENSORS, Routes.HEATING, Routes.GROUP, Routes.SETUP, Routes.SETTINGS, Routes.SETTINGS_BRIDGE,
            Routes.SETTINGS_DISPLAY, Routes.SETTINGS_COLORS, Routes.SETTINGS_COLOR_CATEGORY,
        )
        assertEquals(routes.size, routes.toSet().size)
    }
}
