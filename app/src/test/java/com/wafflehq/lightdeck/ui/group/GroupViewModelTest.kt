package com.wafflehq.lightdeck.ui.group

import androidx.lifecycle.SavedStateHandle
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.data.settings.SettingsRepository
import com.wafflehq.lightdeck.domain.model.BridgeConnection
import com.wafflehq.lightdeck.domain.model.ControlTarget
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.domain.model.LightCapabilities
import com.wafflehq.lightdeck.domain.model.LightColor
import com.wafflehq.lightdeck.domain.model.LightCommand
import com.wafflehq.lightdeck.domain.model.LightEffect
import com.wafflehq.lightdeck.domain.model.Preset
import com.wafflehq.lightdeck.testutil.FakeApiFactory
import com.wafflehq.lightdeck.testutil.workScope
import com.wafflehq.lightdeck.testutil.FakeHueApi
import com.wafflehq.lightdeck.testutil.FakePreferencesDataStore
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import com.wafflehq.lightdeck.testutil.SampleConnection
import com.wafflehq.lightdeck.testutil.homeRepository
import com.wafflehq.lightdeck.testutil.keepCollecting
import com.wafflehq.lightdeck.testutil.light
import com.wafflehq.lightdeck.testutil.preset
import com.wafflehq.lightdeck.testutil.presetRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GroupViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeHueApi()
    private val connection = MutableStateFlow<BridgeConnection?>(SampleConnection)
    private val presets = presetRepository()

    private fun TestScope.viewModel(groupId: String = "ceiling"): GroupViewModel {
        val home = homeRepository(workScope(), connection, FakeApiFactory(api), presets)
        return GroupViewModel(
            SavedStateHandle(mapOf(GroupViewModel.GROUP_ID_ARG to groupId)),
            home,
            presets,
            SettingsRepository(FakePreferencesDataStore()),
        ).also { keepCollecting(it.uiState) }
    }

    @Test
    fun `ready state contains lights presets scenes and color choices`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value as GroupUiState.Ready
        assertEquals("Ceiling", state.group.name)
        assertEquals(listOf("l1", "l2"), state.lights.map { it.id })
        assertEquals(4, state.presets.size)
        assertEquals(2, state.scenes.size)
        assertEquals(153..500, state.choices.mirekRange)
        assertTrue(state.choices.supportsColor)
    }

    @Test
    fun `unknown groups missing connection and failures are mapped`() = runTest {
        val missing = viewModel("nope")
        advanceUntilIdle()
        assertEquals(GroupUiState.Missing, missing.uiState.value)

        connection.value = null
        advanceUntilIdle()
        assertEquals(GroupUiState.Missing, missing.uiState.value)

        api.fetchError = HueException.Unauthorized()
        connection.value = SampleConnection
        advanceUntilIdle()
        assertEquals(GroupUiState.Failed(HueError.UNAUTHORIZED), missing.uiState.value)
    }

    @Test
    fun `group and light controls send commands`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        val lamp = light("l1")

        viewModel.setOn(false)
        viewModel.setBrightness(33f)
        viewModel.setColor(LightColor.Xy(0.3, 0.3))
        viewModel.setLightOn(lamp, true)
        viewModel.setLightBrightness(lamp, 20f)
        viewModel.setLightColor(lamp, LightColor.Temperature(400))
        viewModel.setLightEffect(lamp, LightEffect.FIRE)
        viewModel.applyPreset(preset(1, "ceiling", brightness = 70))
        viewModel.recallScene(com.wafflehq.lightdeck.testutil.scene("s1", "ceiling"))
        advanceUntilIdle()

        val group = ControlTarget.Group("gl-ceiling")
        val single = ControlTarget.SingleLight("l1")
        assertEquals(
            listOf(
                group to LightCommand(on = false),
                group to LightCommand(on = true, brightness = 70f, color = LightColor.Temperature(288)),
                single to LightCommand(on = true),
                single to LightCommand(on = true, brightness = 20f, color = LightColor.Temperature(400), effect = LightEffect.FIRE),
            ),
            api.commands.sortedBy { it.first is ControlTarget.SingleLight },
        )
        assertEquals(listOf("s1"), api.recalledScenes)
    }

    @Test
    fun `preset management is persisted for the group`() = runTest {
        val viewModel = viewModel("desk")
        advanceUntilIdle()

        viewModel.savePreset(preset(Preset.NEW_ID, "other", name = "Reading"))
        advanceUntilIdle()
        var stored = presets.presetsByGroup.first().getValue("desk")
        assertEquals("Reading", stored.last().name)

        viewModel.movePreset(stored.last(), -10)
        advanceUntilIdle()
        stored = presets.presetsByGroup.first().getValue("desk")
        assertEquals("Reading", stored.first().name)

        viewModel.deletePreset(stored.first())
        advanceUntilIdle()
        assertFalse(presets.presetsByGroup.first().getValue("desk").any { it.name == "Reading" })
    }

    @Test
    fun `drafts start empty or from the current state`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()

        val empty = viewModel.newPresetDraft(fromCurrent = false)
        assertEquals(100, empty.brightness)
        assertNull(empty.color)
        assertEquals("ceiling", empty.groupId)

        val current = viewModel.newPresetDraft(fromCurrent = true)
        assertEquals(60, current.brightness)
        assertEquals(LightColor.Temperature(370), current.color)
    }

    @Test
    fun `controls without loaded group do nothing and drafts fall back`() = runTest {
        connection.value = null
        val viewModel = viewModel()
        advanceUntilIdle()

        viewModel.setOn(true)
        advanceUntilIdle()

        assertTrue(api.commands.isEmpty())
        assertEquals(100, viewModel.newPresetDraft(fromCurrent = true).brightness)
    }

    @Test
    fun `refresh and auto refresh reach the bridge`() = runTest {
        val viewModel = viewModel()
        advanceUntilIdle()
        val start = api.fetchCount

        viewModel.refresh()
        advanceUntilIdle()
        val job = backgroundScope.launch { viewModel.autoRefresh() }
        advanceTimeBy(SettingsRepository.POLL_INTERVAL_DEFAULT * 1_000L + 1)
        job.cancel()

        assertEquals(start + 2, api.fetchCount)
    }

    @Test
    fun `color choices combine member capabilities`() {
        val choices = GroupViewModel.choicesOf(
            listOf(
                light("a", capabilities = LightCapabilities(true, 153..454, false, emptyList())),
                light("b", capabilities = LightCapabilities(true, 200..500, false, emptyList())),
                light("c", capabilities = LightCapabilities.OnOffOnly),
            ),
        )
        assertEquals(153..500, choices.mirekRange)
        assertFalse(choices.supportsColor)
        assertTrue(GroupViewModel.choicesOf(emptyList()).isEmpty)
    }
}
