package com.wafflehq.lightdeck.ui.setup

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.lightdeck.domain.model.DiscoveredBridge
import com.wafflehq.lightdeck.domain.model.HueError
import com.wafflehq.lightdeck.testutil.FakeBridgePairing
import com.wafflehq.lightdeck.testutil.MainDispatcherRule
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SetupViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val pairing = FakeBridgePairing()
    private val viewModel = SetupViewModel(pairing)

    @Test
    fun `discovery prefills a single bridge`() = runTest {
        pairing.discovered = listOf(DiscoveredBridge("abc", "192.168.1.50"))

        viewModel.discover()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals("192.168.1.50", state.host)
        assertTrue(state.discoverySearched)
        assertFalse(state.discovering)
        assertEquals(1, state.discovered.size)
    }

    @Test
    fun `discovery keeps typed hosts and reports failures`() = runTest {
        pairing.discovered = listOf(DiscoveredBridge("a", "10.0.0.1"))
        viewModel.onHostChange("10.0.0.5")
        viewModel.discover()
        advanceUntilIdle()
        assertEquals("10.0.0.5", viewModel.state.value.host)

        pairing.discoverError = HueException.Unreachable()
        viewModel.discover()
        advanceUntilIdle()
        assertEquals(HueError.UNREACHABLE, viewModel.state.value.error)
        assertFalse(viewModel.state.value.discovering)
    }

    @Test
    fun `invalid hosts are flagged and cleared on input`() = runTest {
        viewModel.onHostChange("not a host")
        viewModel.checkHost()
        assertTrue(viewModel.state.value.hostInvalid)
        assertTrue(pairing.inspectedHosts.isEmpty())

        viewModel.onHostChange("x".repeat(300))
        assertFalse(viewModel.state.value.hostInvalid)
        assertEquals(255, viewModel.state.value.host.length)
    }

    @Test
    fun `checking a host moves to the link button step`() = runTest {
        viewModel.onHostChange(" https://192.168.1.50/ ")
        viewModel.checkHost()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(SetupStep.LINK_BUTTON, state.step)
        assertEquals("192.168.1.50", state.bridge?.host)
        assertEquals(listOf("192.168.1.50"), pairing.inspectedHosts)
    }

    @Test
    fun `failed checks return to host entry with an error`() = runTest {
        pairing.inspectError = HueException.InvalidResponse()
        viewModel.selectBridge(DiscoveredBridge("a", "10.0.0.2"))
        advanceUntilIdle()

        assertEquals(SetupStep.ENTER_HOST, viewModel.state.value.step)
        assertEquals(HueError.INVALID_RESPONSE, viewModel.state.value.error)
    }

    @Test
    fun `pairing retries until the link button is pressed`() = runTest {
        toLinkStep()
        pairing.pairResults += HueException.LinkButtonNotPressed()
        pairing.pairResults += HueException.LinkButtonNotPressed()

        viewModel.startPairing()
        runCurrent()
        assertEquals(SetupStep.PAIRING, viewModel.state.value.step)
        assertEquals(SetupViewModel.PAIRING_SECONDS, viewModel.state.value.secondsLeft)

        advanceTimeBy(SetupViewModel.ATTEMPT_INTERVAL_MILLIS * 2 + 1)
        assertEquals(SetupStep.DONE, viewModel.state.value.step)
        assertEquals(3, pairing.pairAttempts)
    }

    @Test
    fun `pairing times out or stops on other errors`() = runTest {
        toLinkStep()
        repeat(SetupViewModel.PAIRING_SECONDS) { pairing.pairResults += HueException.LinkButtonNotPressed() }
        viewModel.startPairing()
        advanceUntilIdle()
        assertEquals(SetupStep.LINK_BUTTON, viewModel.state.value.step)
        assertEquals(HueError.LINK_BUTTON, viewModel.state.value.error)

        pairing.pairResults += HueException.Unreachable()
        viewModel.startPairing()
        advanceUntilIdle()
        assertEquals(HueError.UNREACHABLE, viewModel.state.value.error)
    }

    @Test
    fun `pairing can be cancelled`() = runTest {
        toLinkStep()
        repeat(5) { pairing.pairResults += HueException.LinkButtonNotPressed() }
        viewModel.startPairing()
        runCurrent()

        viewModel.cancelPairing()
        advanceUntilIdle()

        assertEquals(SetupStep.LINK_BUTTON, viewModel.state.value.step)
        assertEquals(1, pairing.pairAttempts)
    }

    @Test
    fun `existing keys can be used`() = runTest {
        toLinkStep()
        viewModel.connectWithKey()
        assertTrue(pairing.usedKeys.isEmpty())

        viewModel.onAppKeyChange("k".repeat(200))
        assertEquals(128, viewModel.state.value.appKey.length)
        pairing.keyError = HueException.Unauthorized()
        viewModel.connectWithKey()
        advanceUntilIdle()
        assertEquals(HueError.UNAUTHORIZED, viewModel.state.value.error)
        assertEquals(SetupStep.LINK_BUTTON, viewModel.state.value.step)

        pairing.keyError = null
        viewModel.onAppKeyChange("key")
        viewModel.connectWithKey()
        advanceUntilIdle()
        assertEquals(SetupStep.DONE, viewModel.state.value.step)
    }

    @Test
    fun `actions without a bridge are ignored and back resets`() = runTest {
        viewModel.startPairing()
        viewModel.connectWithKey()
        assertEquals(SetupStep.ENTER_HOST, viewModel.state.value.step)

        toLinkStep()
        viewModel.back()
        assertEquals(SetupStep.ENTER_HOST, viewModel.state.value.step)
        assertNull(viewModel.state.value.bridge)
    }

    private fun kotlinx.coroutines.test.TestScope.toLinkStep() {
        viewModel.onHostChange("192.168.1.50")
        viewModel.checkHost()
        advanceUntilIdle()
    }
}
