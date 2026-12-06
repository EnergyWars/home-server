package com.wafflehq.lightdeck.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64
import javax.crypto.KeyGenerator

class AesGcmSecretCipherTest {

    private fun softwareKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val key = softwareKey()
    private val cipher = AesGcmSecretCipher { key }

    @Test
    fun `round trip restores the secret`() {
        val encoded = cipher.encrypt("fictional-app-key-0123456789abcdef")

        assertNotEquals("fictional-app-key-0123456789abcdef", encoded)
        assertEquals("fictional-app-key-0123456789abcdef", cipher.decrypt(encoded))
    }

    @Test
    fun `every encryption uses a fresh iv`() {
        assertNotEquals(cipher.encrypt("same"), cipher.encrypt("same"))
    }

    @Test
    fun `tampered or foreign data cannot be decrypted`() {
        val bytes = Base64.getDecoder().decode(cipher.encrypt("secret"))
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()

        assertNull(cipher.decrypt(Base64.getEncoder().encodeToString(bytes)))
        assertNull(AesGcmSecretCipher { softwareKey() }.decrypt(cipher.encrypt("secret")))
    }

    @Test
    fun `malformed input is rejected`() {
        assertNull(cipher.decrypt("not base64 !!"))
        assertNull(cipher.decrypt(""))
        assertNull(cipher.decrypt(Base64.getEncoder().encodeToString(byteArrayOf(3, 1, 2))))
        assertNull(cipher.decrypt(Base64.getEncoder().encodeToString(byteArrayOf(12) + ByteArray(12))))
    }
}
