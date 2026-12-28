package com.aiagent.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Singleton

/** Key held in Android Keystore. It can't leave this phone, and protects everything stored in settings. */
@Singleton
class DeviceKey
    @Inject
    constructor() {
        private val key: SecretKey by lazy { load() ?: create() }

        fun seal(
            plain: ByteArray,
            context: String,
        ): ByteArray = AesGcm.seal(key, plain, context)

        fun open(
            sealed: ByteArray,
            context: String,
        ): ByteArray = AesGcm.open(key, sealed, context)

        private fun load(): SecretKey? =
            KeyStore.getInstance(PROVIDER).apply { load(null) }.getKey(ALIAS, null) as? SecretKey

        private fun create(): SecretKey =
            KeyGenerator
                .getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
                .apply {
                    init(
                        KeyGenParameterSpec
                            .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build(),
                    )
                }.generateKey()

        private companion object {
            const val PROVIDER = "AndroidKeyStore"
            const val ALIAS = "aiagent_device_key"
        }
    }
