package com.wafflehq.homeserver.server.api

import com.wafflehq.homeserver.server.ServerComponents
import com.wafflehq.homeserver.server.config.ApiTokenStore
import com.wafflehq.homeserver.server.sensor.UnknownSensorException
import com.wafflehq.homeserver.server.valve.HeatingLockedException
import com.wafflehq.homeserver.core.hue.HueException
import com.wafflehq.homeserver.core.valve.ValveError
import com.wafflehq.homeserver.core.valve.ValveException
import com.wafflehq.homeserver.shared.ApiRoutes
import com.wafflehq.homeserver.shared.model.ErrorCodes
import com.wafflehq.homeserver.shared.model.ErrorDto
import com.wafflehq.homeserver.shared.util.ApiJson
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.UserIdPrincipal
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.bearer
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import org.slf4j.LoggerFactory
import org.slf4j.event.Level

class ApiNotFoundException(what: String) : Exception(what)

class ApiValidationException(val details: List<String>) : Exception("validation failed")

@Serializable
data class HealthDto(val status: String)

private const val AUTH = "api-token"

fun Application.homeServerModule(components: ServerComponents) {
    val log = LoggerFactory.getLogger("HomeServerApi")
    install(ContentNegotiation) { json(ApiJson) }
    install(SSE)
    install(CallLogging) {
        level = Level.INFO
        filter { call -> call.request.path().startsWith(ApiRoutes.PREFIX) }
    }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            val (status, error) = errorFor(cause)
            if (status == HttpStatusCode.InternalServerError) log.error("Unhandled API error", cause)
            if (cause is ValveException) log.warn("Valve request failed: {} {}", cause.error, cause.message)
            call.respond(status, error)
        }
    }
    install(Authentication) {
        bearer(AUTH) {
            authenticate { credential ->
                if (ApiTokenStore.matches(components.apiToken, credential.token)) UserIdPrincipal("api") else null
            }
        }
    }
    routing {
        get(ApiRoutes.HEALTH) { call.respond(HealthDto("ok")) }
        authenticate(AUTH) {
            statusRoutes(components)
            hueRoutes(components)
            valveRoutes(components)
            routineRoutes(components)
            eventRoutes(components)
            historyRoutes(components)
            sensorRoutes(components)
            heatingLockRoutes(components)
            alexaRoutes(components)
            variableRoutes(components)
        }
    }
}

internal fun errorFor(cause: Throwable): Pair<HttpStatusCode, ErrorDto> = when (cause) {
    is ApiNotFoundException -> HttpStatusCode.NotFound to ErrorDto(ErrorCodes.NOT_FOUND, cause.message.orEmpty())
    is ApiValidationException ->
        HttpStatusCode.UnprocessableEntity to ErrorDto(ErrorCodes.VALIDATION, "validation failed", cause.details)
    is BadRequestException, is SerializationException, is IllegalArgumentException ->
        HttpStatusCode.BadRequest to ErrorDto(ErrorCodes.BAD_REQUEST, cause.message ?: "bad request")
    is HueException -> hueError(cause)
    is ValveException -> valveError(cause)
    is HeatingLockedException ->
        HttpStatusCode.Conflict to ErrorDto(ErrorCodes.HEATING_LOCKED, cause.message.orEmpty(), cause.locks)
    is UnknownSensorException -> HttpStatusCode.NotFound to ErrorDto(ErrorCodes.NOT_FOUND, cause.message.orEmpty())
    else -> HttpStatusCode.InternalServerError to ErrorDto(ErrorCodes.INTERNAL, "internal error")
}

private fun hueError(cause: HueException): Pair<HttpStatusCode, ErrorDto> = when (cause) {
    is HueException.NotConfigured -> HttpStatusCode.Conflict to ErrorDto(ErrorCodes.BRIDGE_NOT_CONFIGURED, cause.message.orEmpty())
    is HueException.NotFound -> HttpStatusCode.NotFound to ErrorDto(ErrorCodes.NOT_FOUND, cause.message.orEmpty())
    is HueException.LinkButtonNotPressed ->
        HttpStatusCode.Conflict to ErrorDto(ErrorCodes.LINK_BUTTON_NOT_PRESSED, cause.message.orEmpty())
    is HueException.Unreachable -> HttpStatusCode.BadGateway to ErrorDto(ErrorCodes.BRIDGE_UNREACHABLE, cause.message.orEmpty())
    is HueException.Unauthorized -> HttpStatusCode.BadGateway to ErrorDto(ErrorCodes.BRIDGE_UNAUTHORIZED, cause.message.orEmpty())
    is HueException.CertificateMismatch ->
        HttpStatusCode.BadGateway to ErrorDto(ErrorCodes.CERTIFICATE_MISMATCH, cause.message.orEmpty())
    is HueException.Api, is HueException.InvalidResponse ->
        HttpStatusCode.BadGateway to ErrorDto(ErrorCodes.BRIDGE_ERROR, cause.message.orEmpty())
}

private fun valveError(cause: ValveException): Pair<HttpStatusCode, ErrorDto> = when (cause.error) {
    ValveError.BLUETOOTH_UNAVAILABLE, ValveError.BLUETOOTH_OFF, ValveError.PERMISSION_MISSING ->
        HttpStatusCode.ServiceUnavailable to ErrorDto(ErrorCodes.BLUETOOTH_UNAVAILABLE, cause.message.orEmpty())
    ValveError.UNKNOWN_VALVE -> HttpStatusCode.NotFound to ErrorDto(ErrorCodes.NOT_FOUND, cause.message.orEmpty())
    ValveError.UNREACHABLE -> HttpStatusCode.BadGateway to ErrorDto(ErrorCodes.VALVE_UNREACHABLE, cause.message.orEmpty())
    ValveError.LOCKED -> HttpStatusCode.Conflict to ErrorDto(ErrorCodes.HEATING_LOCKED, cause.message.orEmpty())
    ValveError.PAIRING_FAILED, ValveError.NOT_PAIRED, ValveError.PROTOCOL, ValveError.REJECTED ->
        HttpStatusCode.BadGateway to ErrorDto(ErrorCodes.VALVE_ERROR, "${cause.error}: ${cause.message}")
}
