package com.aiagent.core.security

import java.security.SecureRandom

/** 20 random characters, about 99 bits. Leaves out 0, O, 1, I and L, which are easy to mix up. */
object RecoveryCode {
    private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private const val LENGTH = 20
    private const val GROUP = 4

    /** Like `7KQM-X2RD-9HVT-C4WP-J8NF`. */
    fun create(): String {
        val random = SecureRandom()
        val code = String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        return code.chunked(GROUP).joinToString("-")
    }

    /** Accepts small letters and any spaces or dashes. */
    fun normalize(input: String): String = input.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
}
