package com.wafflehq.homeserver.core.hue

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

sealed class HueException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NotConfigured : HueException("Bridge not configured")
    class Unreachable(cause: Throwable? = null) : HueException("Bridge unreachable", cause)
    class CertificateMismatch(cause: Throwable? = null) : HueException("Bridge certificate changed", cause)
    class Unauthorized : HueException("App key rejected")
    class LinkButtonNotPressed : HueException("Link button not pressed")
    class Api(val description: String) : HueException(description)
    class InvalidResponse(cause: Throwable? = null) : HueException("Invalid response", cause)
    class NotFound(val resource: String) : HueException("Unknown resource $resource")
}

data class HueEndpoint(val host: String, val port: Int = DEFAULT_PORT, val scheme: String = "https") {
    fun url(vararg segments: String): HttpUrl {
        val builder = HttpUrl.Builder().scheme(scheme).host(host).port(port)
        segments.forEach { builder.addPathSegment(it) }
        return builder.build()
    }

    companion object {
        const val DEFAULT_PORT = 443
    }
}

class PinMismatchException : CertificateException("Bridge certificate does not match the stored pin")

class PinningTrustManager(
    private val expectedPin: String?,
    private val onPinObserved: (String) -> Unit,
) : X509TrustManager {

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are not supported")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("Empty certificate chain")
        leaf.checkValidity()
        val pin = pinOf(leaf)
        if (expectedPin != null && !MessageDigest.isEqual(pin.toByteArray(), expectedPin.toByteArray())) {
            throw PinMismatchException()
        }
        onPinObserved(pin)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    companion object {
        fun pinOf(certificate: X509Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(certificate.publicKey.encoded)
            return "sha256/" + Base64.getEncoder().encodeToString(digest)
        }
    }
}

class HueHttpClientFactory(private val baseClient: OkHttpClient = defaultClient()) {
    fun create(endpoint: HueEndpoint, pin: String?, onPinObserved: (String) -> Unit = {}): OkHttpClient {
        val trustManager = PinningTrustManager(pin, onPinObserved)
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf(trustManager), null)
        return baseClient.newBuilder()
            .sslSocketFactory(context.socketFactory, trustManager)
            .hostnameVerifier { hostname, _ -> hostname.equals(endpoint.host, ignoreCase = true) }
            .build()
    }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }
}

data class HttpResult(val code: Int, val body: String)

val JsonMediaType = "application/json; charset=utf-8".toMediaType()

fun String.toJsonBody(): RequestBody = toRequestBody(JsonMediaType)

suspend fun OkHttpClient.execute(request: Request): HttpResult = withContext(Dispatchers.IO) {
    try {
        newCall(request).execute().use { response -> HttpResult(response.code, response.body.string()) }
    } catch (error: IOException) {
        throw if (error.hasPinMismatch()) HueException.CertificateMismatch(error) else HueException.Unreachable(error)
    }
}

fun Throwable.hasPinMismatch(): Boolean =
    generateSequence(this as Throwable?) { it.cause }.any { it is PinMismatchException }
