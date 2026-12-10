package com.wafflehq.homeserver.server.alexa

class SsdpResponder(private val service: AlexaService) {

    fun replies(request: String, host: String): List<String> {
        if (!service.enabled) return emptyList()
        val lines = request.lines()
        if (lines.firstOrNull()?.trim()?.uppercase()?.startsWith("M-SEARCH") != true) return emptyList()
        val headers = lines.drop(1).mapNotNull { line ->
            val index = line.indexOf(':')
            if (index <= 0) null else line.substring(0, index).trim().lowercase() to line.substring(index + 1).trim()
        }.toMap()
        if (headers["man"]?.trim('"')?.lowercase() != "ssdp:discover") return emptyList()
        val target = headers["st"] ?: return emptyList()
        val identity = service.identity
        return targets(identity).filter { (st, _) -> target.equals("ssdp:all", true) || target.equals(st, true) }
            .map { (st, usn) -> response(host, st, usn, identity.bridgeId) }
    }

    private fun targets(identity: BridgeIdentity): List<Pair<String, String>> = listOf(
        "upnp:rootdevice" to "${identity.udn}::upnp:rootdevice",
        identity.udn to identity.udn,
        "urn:schemas-upnp-org:device:basic:1" to identity.udn,
    )

    private fun response(host: String, st: String, usn: String, bridgeId: String): String {
        val location = "http://$host:${service.port}/description.xml"
        return listOf(
            "HTTP/1.1 200 OK",
            "HOST: 239.255.255.250:1900",
            "EXT:",
            "CACHE-CONTROL: max-age=100",
            "LOCATION: $location",
            "SERVER: Linux/3.14.0 UPnP/1.0 IpBridge/1.26.0",
            "hue-bridgeid: $bridgeId",
            "ST: $st",
            "USN: $usn",
            "",
            "",
        ).joinToString("\r\n")
    }
}
