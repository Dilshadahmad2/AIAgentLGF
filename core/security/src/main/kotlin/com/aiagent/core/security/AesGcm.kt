package com.aiagent.core.security

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** AES-256-GCM. Layout: version (1) | iv (12) | ciphertext + tag. */
object AesGcm {
    private const val VERSION: Byte = 1
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val KEY_SIZE = 32

    fun newKey(): ByteArray = ByteArray(KEY_SIZE).also { SecureRandom().nextBytes(it) }

    fun key(bytes: ByteArray): SecretKey {
        require(bytes.size == KEY_SIZE) { "Bad key size" }
        return SecretKeySpec(bytes, "AES")
    }

    /** [context] is authenticated but not stored, so a file can't be passed off as a different one. */
    fun seal(
        key: SecretKey,
        plain: ByteArray,
        context: String,
    ): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // No IV passed: the provider generates a fresh random one (required by Android Keystore keys).
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        check(iv.size == IV_SIZE)
        cipher.updateAAD(context.toByteArray())
        return byteArrayOf(VERSION) + iv + cipher.doFinal(plain)
    }

    fun open(
        key: SecretKey,
        sealed: ByteArray,
        context: String,
    ): ByteArray {
        if (sealed.size <= 1 + IV_SIZE || sealed[0] != VERSION) throw GeneralSecurityException("Unknown format")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 1, IV_SIZE))
        cipher.updateAAD(context.toByteArray())
        return cipher.doFinal(sealed, 1 + IV_SIZE, sealed.size - 1 - IV_SIZE)
    }
}
