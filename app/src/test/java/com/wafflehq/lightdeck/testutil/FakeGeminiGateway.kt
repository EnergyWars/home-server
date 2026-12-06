package com.wafflehq.lightdeck.testutil

import com.wafflehq.lib.gemini.GeminiGateway
import com.wafflehq.lib.gemini.GeminiRequest
import com.wafflehq.lib.gemini.GeminiResult
import kotlinx.coroutines.flow.MutableStateFlow

class FakeGeminiGateway(configured: Boolean = true, var result: GeminiResult<String> = GeminiResult.Success("{}")) : GeminiGateway {
    override val isConfigured = MutableStateFlow(configured)
    val requests = mutableListOf<GeminiRequest>()

    override suspend fun generate(request: GeminiRequest): GeminiResult<String> {
        requests += request
        return result
    }
}

object PlainCipher : com.wafflehq.lightdeck.data.security.SecretCipher {
    override fun encrypt(plain: String) = "enc:$plain"
    override fun decrypt(encoded: String) = encoded.removePrefix("enc:").takeIf { encoded.startsWith("enc:") }
}
