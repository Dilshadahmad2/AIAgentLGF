package com.aiagent.core.data.sync

import com.aiagent.core.security.AesGcm
import com.aiagent.core.security.PasswordKey
import com.aiagent.core.security.RecoveryCode
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.util.Base64

/** The chat key locked with a password or recovery code. */
@Serializable
internal data class LockedKey(
    val salt: String,
    val iterations: Int,
    val key: String,
)

/**
 * `vault.json` in the user's cloud folder. Holds the chat key twice, locked with the password and with the
 * recovery code. The key itself never leaves the phone readable.
 *
 * Changing the password or code locks the same key again. It doesn't re-encrypt the chats.
 */
@Serializable
internal data class VaultFile(
    val version: Int,
    /** Identifies the chat key without revealing it, so a phone notices when the vault was replaced. */
    val fingerprint: String,
    val password: LockedKey,
    val recovery: LockedKey,
    /** Made with the chat key. Shows the file was written by a phone that has it, and isn't damaged. */
    val proof: String,
) {
    fun encode(): ByteArray = json.encodeToString(this).toByteArray()

    /** Null if [input] is wrong. */
    fun openWithPassword(input: String): ByteArray? = open(password, input, PASSWORD)

    /** Null if [input] is wrong. */
    fun openWithCode(input: String): ByteArray? = open(recovery, RecoveryCode.normalize(input), RECOVERY)

    fun withPassword(
        key: ByteArray,
        input: String,
    ): VaultFile = seal(key, lock(key, input, PASSWORD), recovery)

    fun withCode(
        key: ByteArray,
        code: String,
    ): VaultFile = seal(key, password, lock(key, RecoveryCode.normalize(code), RECOVERY))

    fun isFor(key: ByteArray): Boolean = fingerprint == fingerprintOf(key)

    fun isIntact(key: ByteArray): Boolean =
        isFor(key) &&
            try {
                AesGcm.open(AesGcm.key(key), decode64(proof), PROOF).contentEquals(digest(fingerprint, password, recovery))
            } catch (_: GeneralSecurityException) {
                false
            } catch (_: IllegalArgumentException) {
                false
            }

    private fun open(
        locked: LockedKey,
        secret: String,
        context: String,
    ): ByteArray? {
        val key =
            try {
                if (locked.iterations !in PasswordKey.ITERATIONS..MAX_ITERATIONS) throw DamagedVaultException()
                val lock = PasswordKey.derive(secret, decode64(locked.salt), locked.iterations)
                AesGcm.open(lock, decode64(locked.key), context)
            } catch (_: GeneralSecurityException) {
                return null
            } catch (_: IllegalArgumentException) {
                throw DamagedVaultException()
            }
        if (!isIntact(key)) throw DamagedVaultException()
        return key
    }

    companion object {
        const val NAME = "vault.json"
        private const val VERSION = 1
        private const val MAX_ITERATIONS = 10_000_000
        private const val PASSWORD = "vault/password"
        private const val RECOVERY = "vault/recovery"
        private const val PROOF = "vault/proof"
        private val json = Json { ignoreUnknownKeys = true }

        fun create(
            key: ByteArray,
            password: String,
            code: String,
        ): VaultFile = seal(key, lock(key, password, PASSWORD), lock(key, RecoveryCode.normalize(code), RECOVERY))

        fun decode(bytes: ByteArray): VaultFile {
            val file =
                try {
                    json.decodeFromString<VaultFile>(bytes.decodeToString())
                } catch (_: SerializationException) {
                    throw DamagedVaultException()
                }
            if (file.version != VERSION) throw IOException("Your chats were saved by a newer version. Update the app.")
            return file
        }

        private fun seal(
            key: ByteArray,
            password: LockedKey,
            recovery: LockedKey,
        ): VaultFile {
            val fingerprint = fingerprintOf(key)
            val proof = AesGcm.seal(AesGcm.key(key), digest(fingerprint, password, recovery), PROOF)
            return VaultFile(VERSION, fingerprint, password, recovery, encode64(proof))
        }

        private fun lock(
            key: ByteArray,
            secret: String,
            context: String,
        ): LockedKey {
            val salt = PasswordKey.newSalt()
            val lock = PasswordKey.derive(secret, salt, PasswordKey.ITERATIONS)
            return LockedKey(encode64(salt), PasswordKey.ITERATIONS, encode64(AesGcm.seal(lock, key, context)))
        }

        private fun fingerprintOf(key: ByteArray) = encode64(sha256("aiagent vault key".toByteArray() + key))

        private fun digest(
            fingerprint: String,
            password: LockedKey,
            recovery: LockedKey,
        ) = sha256(
            listOf(password, recovery)
                .joinToString("|", prefix = "$fingerprint|") { "${it.salt}|${it.iterations}|${it.key}" }
                .toByteArray(),
        )

        private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

        private fun encode64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

        private fun decode64(text: String) = Base64.getDecoder().decode(text)
    }
}

class DamagedVaultException :
    IOException("The password file in your cloud folder is damaged. Open the app on a phone that is still signed in to repair it.")

/** The cloud folder now belongs to a different chat key. Syncing must stop until the user unlocks it. */
class VaultReplacedException :
    IOException("Your cloud storage was set up again on another phone. Sign in and enter its password to keep syncing.")
