package com.wafflehq.homeserver.server.api

import com.wafflehq.homeserver.server.ServerComponents
import com.wafflehq.homeserver.shared.ApiRoutes
import com.wafflehq.homeserver.shared.alexa.AlexaConfigDto
import com.wafflehq.homeserver.shared.alexa.AlexaValidator
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put

internal fun Route.alexaRoutes(c: ServerComponents) {
    get(ApiRoutes.ALEXA) { call.respond(c.alexa.state()) }
    put(ApiRoutes.ALEXA) {
        val config = call.receive<AlexaConfigDto>()
        val problems = AlexaValidator.validate(config)
        if (problems.isNotEmpty()) throw ApiValidationException(problems)
        call.respond(c.alexa.save(config))
    }
}
