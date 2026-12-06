package com.wafflehq.lightdeck.data.history

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.wafflehq.lightdeck.domain.history.ChangeSource
import com.wafflehq.lightdeck.domain.history.LightEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidLightSwitchNotifierTest {

    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val notifier = AndroidLightSwitchNotifier(app)

    private fun event(level: Int, source: ChangeSource, id: String = "l1") = LightEvent(id, "Lamp $id", 1L, level, source)

    @Test
    fun `posts one notification per switch when permitted`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.notify(listOf(event(80, ChangeSource.SWITCH), event(0, ChangeSource.MOTION, "l2"), event(0, ChangeSource.EXTERNAL, "l3")))
        assertEquals(3, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun `posts nothing without permission`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.notify(listOf(event(80, ChangeSource.SWITCH)))
        assertEquals(0, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun `posts nothing for empty list`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.notify(emptyList())
        assertEquals(0, shadowOf(manager).allNotifications.size)
    }
}
