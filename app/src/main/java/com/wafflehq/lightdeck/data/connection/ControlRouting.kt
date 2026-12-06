package com.wafflehq.lightdeck.data.connection

import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.lightdeck.data.api.ServerException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ConnectionMode {
    AUTO,
    SERVER,
    DIRECT,
    ;

    companion object {
        fun fromName(name: String?): ConnectionMode = entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class ControlRoute { SERVER, DIRECT }

class RouteState(
    private val clock: () -> Long = System::currentTimeMillis,
    private val serverRetryMillis: Long = SERVER_RETRY_MILLIS,
) {
    private val active = MutableStateFlow<ControlRoute?>(null)
    val route: StateFlow<ControlRoute?> = active.asStateFlow()

    @Volatile
    private var serverBlockedUntil = Long.MIN_VALUE

    fun order(server: Boolean, direct: Boolean): List<ControlRoute> = when {
        server && direct && clock() < serverBlockedUntil -> listOf(ControlRoute.DIRECT, ControlRoute.SERVER)
        server && direct -> listOf(ControlRoute.SERVER, ControlRoute.DIRECT)
        server -> listOf(ControlRoute.SERVER)
        direct -> listOf(ControlRoute.DIRECT)
        else -> emptyList()
    }

    fun succeeded(route: ControlRoute) {
        if (route == ControlRoute.SERVER) serverBlockedUntil = Long.MIN_VALUE
        active.value = route
    }

    fun skipped(route: ControlRoute) {
        if (route == ControlRoute.SERVER) serverBlockedUntil = clock() + serverRetryMillis
    }

    fun reset() {
        serverBlockedUntil = Long.MIN_VALUE
        active.value = null
    }

    suspend fun <G, T> call(routes: Map<ControlRoute, G>, block: suspend (G) -> T): T {
        val order = order(ControlRoute.SERVER in routes, ControlRoute.DIRECT in routes)
        check(order.isNotEmpty()) { "no route configured" }
        order.forEachIndexed { index, route ->
            try {
                return block(routes.getValue(route)).also { succeeded(route) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                if (index == order.lastIndex || !error.allowsFallback()) throw error
                skipped(route)
            }
        }
        error("unreachable")
    }

    companion object {
        const val SERVER_RETRY_MILLIS = 60_000L
    }
}

fun Throwable.allowsFallback(): Boolean = when (this) {
    is ServerException -> code !in setOf(ErrorCodes.BAD_REQUEST, ErrorCodes.VALIDATION, ErrorCodes.NOT_FOUND)
    is HueException.Unreachable, is HueException.CertificateMismatch, is HueException.Unauthorized,
    is HueException.NotConfigured -> true
    is ValveException -> error != ValveError.REJECTED && error != ValveError.PROTOCOL
    else -> false
}
