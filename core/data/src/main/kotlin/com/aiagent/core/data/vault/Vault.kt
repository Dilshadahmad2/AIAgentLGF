package com.aiagent.core.data.vault

import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.security.AesGcm
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Holds the key that encrypts all chats. One key per account, shared by the user's devices through
 * their own cloud folder, where it is locked with their password. On this phone it is stored sealed by the
 * Android Keystore.
 */
@Singleton
class Vault
    @Inject
    constructor(
        private val settings: SettingsStore,
    ) {
        private val mutex = Mutex()
        private var cached: List<ByteArray>? = null

        suspend fun key(): ByteArray = keys().firstOrNull() ?: throw GeneralSecurityException("No vault key")

        suspend fun hasKey(): Boolean = keys().isNotEmpty()

        /** The old key is kept so chats written before connecting an account stay readable. */
        suspend fun setKey(key: ByteArray) =
            mutex.withLock {
                val current = load()
                if (current.firstOrNull().contentEquals(key)) return@withLock
                current.firstOrNull()?.let { settings.putSecret(PREVIOUS, it) }
                settings.putSecret(CURRENT, key)
                cached = null
            }

        suspend fun forget() = mutex.withLock { cached = null }

        suspend fun seal(
            plain: String,
            context: String,
        ): ByteArray = AesGcm.seal(AesGcm.key(key()), plain.toByteArray(), context)

        suspend fun open(
            sealed: ByteArray,
            context: String,
        ): String {
            var failure: GeneralSecurityException? = null
            keys().forEach { key ->
                try {
                    return AesGcm.open(AesGcm.key(key), sealed, context).decodeToString()
                } catch (e: GeneralSecurityException) {
                    failure = e
                }
            }
            throw failure ?: GeneralSecurityException("No vault key")
        }

        private suspend fun keys(): List<ByteArray> = mutex.withLock { load() }

        private suspend fun load(): List<ByteArray> =
            cached ?: listOfNotNull(settings.secret(CURRENT), settings.secret(PREVIOUS)).also { cached = it }

        private companion object {
            const val CURRENT = "vault_key"
            const val PREVIOUS = "vault_key_previous"
        }
    }
