package com.wafflehq.lightdeck.data.widget

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.testutil.FakeWidgetRefreshScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ScreenOnRefreshReceiverTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scheduler = FakeWidgetRefreshScheduler()
    private val receiver = ScreenOnRefreshReceiver(scheduler)

    @Test
    fun `screen on triggers an immediate widget refresh`() {
        receiver.onReceive(context, Intent(Intent.ACTION_SCREEN_ON))
        assertEquals(listOf(0L), scheduler.refreshes)
    }

    @Test
    fun `other broadcasts are ignored`() {
        receiver.onReceive(context, Intent(Intent.ACTION_SCREEN_OFF))
        assertTrue(scheduler.refreshes.isEmpty())
    }

    @Test
    fun `register listens for screen on`() {
        receiver.register(context)

        val registered = shadowOf(context).registeredReceivers.single { it.broadcastReceiver === receiver }
        assertTrue(registered.intentFilter.hasAction(Intent.ACTION_SCREEN_ON))
    }
}
