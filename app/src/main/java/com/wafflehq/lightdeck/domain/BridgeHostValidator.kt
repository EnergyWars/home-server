package com.wafflehq.lightdeck.domain

object BridgeHostValidator {
    private const val MAX_HOST_LENGTH = 253
    private val ipv4 = Regex("""^(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)(\.(25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)){3}$""")
    private val hostLabel = Regex("""^[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?$""")
    private val ipv6 = Regex("""^[0-9A-Fa-f:]{2,39}$""")

    fun normalize(input: String): String? {
        val host = input.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
            .removeSurrounding("[", "]")
        if (host.isEmpty() || host.length > MAX_HOST_LENGTH) return null
        return when {
            ipv4.matches(host) -> host
            host.contains(':') -> host.takeIf { ipv6.matches(it) && it.count { c -> c == ':' } >= 2 }?.lowercase()
            host.all { it.isDigit() || it == '.' } -> null
            host.split('.').all { hostLabel.matches(it) } -> host.lowercase()
            else -> null
        }
    }
}
