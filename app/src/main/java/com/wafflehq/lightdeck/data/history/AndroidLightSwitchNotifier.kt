package com.wafflehq.lightdeck.data.history

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.wafflehq.lightdeck.R
import com.wafflehq.lightdeck.domain.history.ChangeSource
import com.wafflehq.lightdeck.domain.history.LightEvent

class AndroidLightSwitchNotifier(private val context: Context) : LightSwitchNotifier {

    private val manager = NotificationManagerCompat.from(context)

    @SuppressLint("MissingPermission")
    override fun notify(switches: List<LightEvent>) {
        if (switches.isEmpty() || !canPost()) return
        ensureChannel()
        switches.forEach { event ->
            val title = context.getString(if (event.isOn) R.string.notification_light_on else R.string.notification_light_off, event.lightName)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_widget_bulb)
                .setContentTitle(title)
                .setContentText(context.getString(sourceLabel(event.source)))
                .setWhen(event.timestamp)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()
            manager.notify(event.lightId.hashCode(), notification)
        }
    }

    private fun canPost(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled()

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
    }

    private fun sourceLabel(source: ChangeSource): Int = when (source) {
        ChangeSource.SWITCH -> R.string.notification_source_switch
        ChangeSource.MOTION -> R.string.notification_source_motion
        else -> R.string.notification_source_external
    }

    companion object {
        const val CHANNEL_ID = "light_switches"
    }
}
