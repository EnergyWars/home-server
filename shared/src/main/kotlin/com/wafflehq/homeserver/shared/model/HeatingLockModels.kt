package com.wafflehq.homeserver.shared.model

import com.wafflehq.homeserver.shared.routine.ConditionDto
import com.wafflehq.homeserver.shared.routine.VariableBound
import kotlinx.serialization.Serializable

@Serializable
enum class LockOffMode { FROST, CLOSE }

@Serializable
data class HeatingLockDto(
    val id: String = "",
    val name: String,
    val enabled: Boolean = true,
    val conditions: List<ConditionDto> = emptyList(),
    val requireAll: Boolean = false,
    val valves: List<String> = emptyList(),
    val delaySeconds: Int = 0,
    val releaseDelaySeconds: Int = 0,
    val offMode: LockOffMode = LockOffMode.FROST,
    val restore: Boolean = true,
    val childLock: Boolean = false,
    val lockWhenSensorMissing: Boolean = false,
    override val vars: Map<String, String> = emptyMap(),
) : VariableBound {
    fun appliesTo(address: String): Boolean = valves.isEmpty() || valves.any { it.equals(address, ignoreCase = true) }
}

@Serializable
data class HeatingLockStatusDto(val active: List<HeatingLockDto> = emptyList()) {
    fun locksFor(address: String): List<HeatingLockDto> = active.filter { it.appliesTo(address) }
}
