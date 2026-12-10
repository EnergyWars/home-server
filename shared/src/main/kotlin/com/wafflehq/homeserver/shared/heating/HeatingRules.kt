package com.wafflehq.homeserver.shared.heating

import com.wafflehq.homeserver.shared.model.HeatingLockDto
import com.wafflehq.homeserver.shared.model.HeatingMode
import com.wafflehq.homeserver.shared.model.ValveLimits
import com.wafflehq.homeserver.shared.model.ValveStatusDto
import com.wafflehq.homeserver.shared.routine.ConditionDto

sealed interface HeatingRequest {
    val heats: Boolean

    data class Target(val celsius: Double) : HeatingRequest {
        override val heats: Boolean get() = celsius > ValveLimits.MIN_CELSIUS
    }

    data class Stage(val level: Int) : HeatingRequest {
        override val heats: Boolean get() = level > 0
    }

    data class MinOpening(val percent: Int) : HeatingRequest {
        override val heats: Boolean get() = percent > 0
    }

    data class Position(val percent: Int) : HeatingRequest {
        override val heats: Boolean get() = percent > 0
    }

    data object Boost : HeatingRequest {
        override val heats: Boolean = true
    }

    data object ResumeThermostat : HeatingRequest {
        override val heats: Boolean = true
    }

    data object Calibrate : HeatingRequest {
        override val heats: Boolean = true
    }
}

object HeatingRules {
    fun isHeating(status: ValveStatusDto): Boolean = status.boostActive || when (status.mode) {
        HeatingMode.MANUAL -> (status.valvePercent ?: 0) > 0
        HeatingMode.STAGE -> (status.minValvePercent ?: 0) > 0
        HeatingMode.TEMPERATURE -> (status.targetCelsius ?: 0.0) > ValveLimits.MIN_CELSIUS
    }
}

enum class ConditionResult { MET, NOT_MET, UNKNOWN }

object HeatingLockEvaluator {
    suspend fun isTriggered(lock: HeatingLockDto, evaluate: suspend (ConditionDto) -> ConditionResult): Boolean {
        if (lock.conditions.isEmpty()) return false
        val results = lock.conditions.map { condition ->
            when (evaluate(condition)) {
                ConditionResult.MET -> true
                ConditionResult.NOT_MET -> false
                ConditionResult.UNKNOWN -> lock.lockWhenSensorMissing
            }
        }
        return if (lock.requireAll) results.all { it } else results.any { it }
    }
}
