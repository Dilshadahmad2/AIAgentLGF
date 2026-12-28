package com.aiagent.core.security

import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Turns a password or recovery code into a key. Slow on purpose, so guessing is expensive. */
object PasswordKey {
    const val ITERATIONS = 600_000
    private const val KEY_BITS = 256
    private const val SALT_SIZE = 16

    fun newSalt(): ByteArray = ByteArray(SALT_SIZE).also { SecureRandom().nextBytes(it) }

    fun derive(
        secret: String,
        salt: ByteArray,
        iterations: Int,
    ): SecretKey {
        // Keyboards may type the same accented letter in different ways.
        val spec = PBEKeySpec(Normalizer.normalize(secret, Normalizer.Form.NFKC).toCharArray(), salt, iterations, KEY_BITS)
        return try {
            AesGcm.key(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded)
        } finally {
            spec.clearPassword()
        }
    }
}
