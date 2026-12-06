package com.wafflehq.homeserver.server.hue

import com.wafflehq.homeserver.core.hue.HueTypes
import com.wafflehq.homeserver.core.hue.bool
import com.wafflehq.homeserver.core.hue.double
import com.wafflehq.homeserver.core.hue.id
import com.wafflehq.homeserver.core.hue.int
import com.wafflehq.homeserver.core.hue.string
import com.wafflehq.homeserver.core.hue.type
import com.wafflehq.homeserver.server.events.HomeEvent
import com.wafflehq.homeserver.shared.model.HomeSnapshotDto
import com.wafflehq.homeserver.shared.routine.TargetType
import com.wafflehq.homeserver.shared.routine.TemperatureSource
import com.wafflehq.homeserver.shared.util.LightLevels
import kotlinx.serialization.json.JsonObject
import java.time.Instant

object HueEventTranslator {

    fun translate(update: JsonObject, snapshot: HomeSnapshotDto, at: Instant): HomeEvent? {
        val id = update.id ?: return null
        return when (update.type) {
            HueTypes.MOTION -> motion(update, id, snapshot, at)
            HueTypes.LIGHT_LEVEL -> lightLevel(update, id, snapshot, at)
            HueTypes.TEMPERATURE -> temperature(update, id, snapshot, at)
            HueTypes.BUTTON -> button(update, id, snapshot, at)
            HueTypes.LIGHT -> update.bool("on", "on")?.let { on ->
                HomeEvent.LightStateChanged(TargetType.LIGHT, id, snapshot.lights.firstOrNull { it.id == id }?.name.orEmpty(), on, at)
            }
            HueTypes.GROUPED_LIGHT -> update.bool("on", "on")?.let { on ->
                HomeEvent.LightStateChanged(TargetType.GROUP, id, snapshot.groups.firstOrNull { it.id == id }?.name.orEmpty(), on, at)
            }
            else -> null
        }
    }

    private fun motion(update: JsonObject, id: String, snapshot: HomeSnapshotDto, at: Instant): HomeEvent? {
        val motion = update.bool("motion", "motion_report", "motion") ?: update.bool("motion", "motion") ?: return null
        val name = snapshot.motionSensors.firstOrNull { it.id == id }?.name.orEmpty()
        return HomeEvent.MotionChanged(id, name, motion, at)
    }

    private fun lightLevel(update: JsonObject, id: String, snapshot: HomeSnapshotDto, at: Instant): HomeEvent? {
        val level = update.int("light", "light_level_report", "light_level") ?: update.int("light", "light_level") ?: return null
        val name = snapshot.motionSensors.firstOrNull { it.lightLevelId == id }?.name.orEmpty()
        return HomeEvent.LightLevelChanged(id, name, LightLevels.toLux(level), at)
    }

    private fun temperature(update: JsonObject, id: String, snapshot: HomeSnapshotDto, at: Instant): HomeEvent? {
        val celsius = update.double("temperature", "temperature_report", "temperature")
            ?: update.double("temperature", "temperature") ?: return null
        val name = snapshot.motionSensors.firstOrNull { it.temperatureId == id }?.name.orEmpty()
        return HomeEvent.TemperatureChanged(TemperatureSource.HUE_SENSOR, id, name, celsius, at)
    }

    private fun button(update: JsonObject, id: String, snapshot: HomeSnapshotDto, at: Instant): HomeEvent? {
        val event = update.string("button", "button_report", "event") ?: update.string("button", "last_event") ?: return null
        val name = snapshot.buttons.firstOrNull { it.id == id }?.name.orEmpty()
        return HomeEvent.ButtonPressed(id, name, event, at)
    }
}
