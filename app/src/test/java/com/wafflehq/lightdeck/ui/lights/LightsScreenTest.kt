package com.wafflehq.lightdeck.ui.lights

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.data.repository.HomeData
import com.wafflehq.lightdeck.domain.light.LightColorMath
import com.wafflehq.lightdeck.domain.light.LightOptions
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.model.LightCommandDto
import com.wafflehq.homeserver.shared.model.PowerUpDto
import com.wafflehq.lightdeck.testutil.ServerTestData
import com.wafflehq.lightdeck.testutil.choose
import com.wafflehq.lightdeck.testutil.setThemedContent
import com.wafflehq.lightdeck.testutil.slideTo
import com.wafflehq.lightdeck.testutil.string
import com.wafflehq.lightdeck.testutil.tap
import com.wafflehq.lightdeck.ui.components.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LightsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent = mutableListOf<Pair<String, LightCommandDto>>()
    private val scenes = mutableListOf<String>()
    private var bridgeOpened = 0

    private fun show(data: HomeData) {
        rule.setThemedContent {
            LightsContent(
                Shell(), data, null, false,
                LightsActions(onSend = { target, cmd -> sent += target.id to cmd }, onScene = { scenes += it }, onOpenBridge = { bridgeOpened++ }),
            )
        }
    }

    @Test
    fun `lists groups lights and scenes`() {
        show(HomeData(ServerTestData.status, ServerTestData.snapshot))

        rule.onNodeWithText(string(R.string.group_home)).assertExists()
        rule.onNodeWithText(string(R.string.group_kind_zone)).assertExists()
        rule.onNodeWithText(string(R.string.lights_brightness_value, 60)).assertExists()
        rule.onNodeWithText(string(R.string.lights_unreachable)).assertExists()
        rule.onNodeWithText(string(R.string.lights_scene_active)).assertExists()

        rule.onNodeWithTag(LightsTags.groupSwitch("zone-1")).tap()
        rule.onNodeWithTag(LightsTags.lightSwitch("light-1")).tap()
        rule.onNodeWithTag(LightsTags.scene("scene-1")).tap()

        assertEquals(listOf("zone-1" to LightCommandDto(on = true), "light-1" to LightCommandDto(on = false)), sent)
        assertEquals(listOf("scene-1"), scenes)
    }

    @Test
    fun `light subtitles reflect state`() {
        val lights = listOf(ServerTestData.plainLight.copy(id = "a", on = true, reachable = true), ServerTestData.plainLight.copy(id = "b", reachable = true))
        show(HomeData(ServerTestData.status, HomeSnapshotDto(lights = lights)))

        rule.onNodeWithText(string(R.string.state_on)).assertExists()
        rule.onNodeWithText(string(R.string.state_off)).assertExists()
    }

    @Test
    fun `missing bridge and empty snapshot hints`() {
        show(HomeData(ServerTestData.unpairedStatus, null))
        rule.onNodeWithText(string(R.string.home_setup_bridge)).performClick()
        assertEquals(1, bridgeOpened)
    }

    @Test
    fun `empty snapshot shows hint`() {
        show(HomeData(ServerTestData.status, HomeSnapshotDto()))

        rule.onNodeWithText(string(R.string.lights_empty)).assertExists()
    }

    @Test
    fun `full light dialog sends every command`() {
        show(HomeData(ServerTestData.status, ServerTestData.snapshot))
        rule.onNodeWithTag(LightsTags.light("light-1")).tap()
        rule.onNodeWithTag(LightControlTags.DIALOG).assertExists()

        rule.onNodeWithTag(LightControlTags.POWER).tap()
        rule.onNodeWithTag(LightControlTags.BRIGHTNESS).slideTo(40f)
        rule.onNodeWithTag(LightControlTags.TEMPERATURE).slideTo(250f)
        rule.onNodeWithTag("swatch_0").tap()
        rule.onNodeWithTag(LightControlTags.gradient(0)).tap()
        rule.choose(LightControlTags.EFFECT, string(R.string.effect_candle))
        rule.onNodeWithTag(LightControlTags.DYNAMICS).slideTo(1f)
        rule.choose(LightControlTags.TIMED, string(R.string.effect_sunset))
        rule.onNodeWithTag(LightControlTags.TIMED_MINUTES).performTextReplacement("10")
        rule.onNodeWithTag(LightControlTags.TIMED_START).tap()
        rule.onNodeWithTag(LightControlTags.ALERT).tap()
        rule.choose(LightControlTags.SIGNAL, string(R.string.signal_alternating))
        rule.onNodeWithTag(LightControlTags.SIGNAL_START).tap()
        rule.choose(LightControlTags.POWER_UP, string(R.string.powerup_safety))

        val commands = sent.map { it.second }
        assertTrue(sent.all { it.first == "light-1" })
        assertEquals(
            listOf(
                LightCommandDto(on = false),
                LightCommandDto(on = true, brightness = 40.0),
                LightCommandDto(on = true, mirek = 250),
                LightCommandDto(on = true, xy = LightColorMath.hueToXy(0f)),
                LightCommandDto(on = true, gradient = LightOptions.gradientPalettes[0].points(5)),
                LightCommandDto(on = true, effect = "candle"),
                LightCommandDto(dynamicsSpeed = 1.0),
                LightCommandDto(timedEffect = "sunset", timedEffectDurationMs = 600_000),
                LightCommandDto(alert = "breathe"),
                LightCommandDto(signal = "alternating", signalDurationMs = 10_000),
                LightCommandDto(powerUp = PowerUpDto("safety")),
            ),
            commands,
        )

        rule.onNodeWithTag(LightControlTags.CLOSE).tap()
        rule.onNodeWithTag(LightControlTags.DIALOG).assertDoesNotExist()
    }

    @Test
    fun `group dialog shows aggregated controls`() {
        show(HomeData(ServerTestData.status, ServerTestData.snapshot))
        rule.onNodeWithTag(LightsTags.group("room-1")).tap()

        rule.onNodeWithTag(LightControlTags.BRIGHTNESS).assertExists()
        rule.onNodeWithTag(LightControlTags.EFFECT).assertDoesNotExist()
        rule.onNodeWithTag(LightControlTags.POWER).tap()

        assertEquals(listOf("room-1" to LightCommandDto(on = false)), sent)
    }

}
