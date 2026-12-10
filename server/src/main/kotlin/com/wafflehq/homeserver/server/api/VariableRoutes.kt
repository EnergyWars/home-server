package com.wafflehq.homeserver.server.api

import com.wafflehq.homeserver.server.ServerComponents
import com.wafflehq.homeserver.server.variables.VariableSaveResult
import com.wafflehq.homeserver.shared.ApiRoutes
import com.wafflehq.homeserver.shared.model.VariableDto
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put

internal fun Route.variableRoutes(c: ServerComponents) {
    get(ApiRoutes.VARIABLES) { call.respond(c.variables.all()) }
    put(ApiRoutes.VARIABLES) {
        when (val result = c.variables.save(call.receive<List<VariableDto>>())) {
            is VariableSaveResult.Saved -> call.respond(result.variables)
            is VariableSaveResult.Invalid -> throw ApiValidationException(result.details)
        }
    }
}
