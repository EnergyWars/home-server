package com.wafflehq.lightdeck.ui.heating

import com.wafflehq.lightdeck.data.trv.Thermostat
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.core.valve.ValveError
import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.trv.TrvDevice
import com.wafflehq.lightdeck.testutil.TRV_ADDRESS
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.ui.components.LOADING_TAG
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w420dp-h2400dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeatingSectionTest {

    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(HeatingUiState())
    private val actions = HeatingActions(
        onRefresh = { calls += "refresh" },
        onWarmer = { calls += "warmer" },
        onColder = { calls += "colder" },
        onBoost = { calls += "boost" },
        onGrantPermission = { calls += "grant" },
    )

    private fun show() {
        rule.setThemedContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                HeatingSection(state, actions) { calls += "open" }
            }
        }
    }

    @Test
    fun `loading and missing thermostat`() {
        show()
        rule.onNodeWithTag(LOADING_TAG).assertIsDisplayed()

        state = HeatingUiState(loading = false)
        rule.onNodeWithText(string(R.string.heating_connect_hint)).assertIsDisplayed()
        rule.onNodeWithTag(HEATING_CONNECT_TAG).performClick()

        assertEquals(listOf("open"), calls)
    }

    @Test
    fun `a paired thermostat can be controlled directly`() {
        state = HeatingUiState(
            loading = false,
            selected = Thermostat(TrvDevice(TRV_ADDRESS, "Bath"), onServer = false, onPhone = true),
            status = ValveStatusDto(19.5, 21.0, 40, false),
        )
        show()

        rule.onNodeWithTag(HEATING_TARGET_TAG).assertTextEquals(string(R.string.heating_celsius, 21.0))
        rule.onNodeWithText(string(R.string.heating_colder)).performClick()
        rule.onNodeWithText(string(R.string.heating_warmer)).performClick()
        rule.onNodeWithText(string(R.string.heating_boost_start)).performClick()
        rule.onNodeWithContentDescription(string(R.string.heating_refresh)).performClick()
        rule.onNodeWithTag(HEATING_DETAILS_TAG).performClick()
        rule.onNodeWithTag(HEATING_REMOVE_TAG).assertDoesNotExist()

        assertEquals(listOf("colder", "warmer", "boost", "refresh", "open"), calls)
    }

    @Test
    fun `failures offer to grant the permission`() {
        state = HeatingUiState(
            loading = false,
            selected = Thermostat(TrvDevice(TRV_ADDRESS, "Bath"), onServer = false, onPhone = true),
            failure = TrvFailure(ValveError.PERMISSION_MISSING),
        )
        show()

        rule.onNodeWithText(string(R.string.heating_grant_permission)).performClick()

        assertEquals(listOf("grant"), calls)
    }
}
