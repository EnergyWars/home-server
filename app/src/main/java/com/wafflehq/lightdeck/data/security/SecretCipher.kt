package com.wafflehq.lightdeck.data.security

import java.security.GeneralSecurityException
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SecretCipher {
    fun encrypt(plain: String): String

    fun decrypt(encoded: String): String?
}

fun interface SecretKeyProvider {
    fun key(): SecretKey
}

class AesGcmSecretCipher(private val keyProvider: SecretKeyProvider) : SecretCipher {

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider.key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(byteArrayOf(iv.size.toByte()) + iv + encrypted)
    }

    override fun decrypt(encoded: String): String? = try {
        val bytes = Base64.getDecoder().decode(encoded)
        val ivLength = bytes.first().toInt()
        require(ivLength in MIN_IV_LENGTH..MAX_IV_LENGTH && bytes.size > ivLength + 1)
        val iv = bytes.copyOfRange(1, 1 + ivLength)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider.key(), GCMParameterSpec(TAG_BITS, iv))
        String(cipher.doFinal(bytes.copyOfRange(1 + ivLength, bytes.size)), Charsets.UTF_8)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: NoSuchElementException) {
        null
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val MIN_IV_LENGTH = 12
        const val MAX_IV_LENGTH = 16
    }
}
