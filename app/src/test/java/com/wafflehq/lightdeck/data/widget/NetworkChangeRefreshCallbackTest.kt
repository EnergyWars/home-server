package com.wafflehq.lightdeck.data.widget

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.testutil.FakeWidgetRefreshScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NetworkChangeRefreshCallbackTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val scheduler = FakeWidgetRefreshScheduler()
    private val callback = NetworkChangeRefreshCallback(scheduler)

    @Test
    fun `new and lost default networks trigger an immediate widget refresh`() {
        callback.onAvailable(ShadowNetwork.newInstance(1))
        callback.onLost(ShadowNetwork.newInstance(1))

        assertEquals(listOf(0L, 0L), scheduler.refreshes)
    }

    @Test
    fun `register listens for default network changes`() {
        callback.register(context)

        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        assertTrue(callback in shadowOf(manager).networkCallbacks)
    }
}
