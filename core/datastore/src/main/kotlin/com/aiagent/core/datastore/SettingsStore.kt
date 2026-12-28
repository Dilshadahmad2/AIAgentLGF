package com.aiagent.core.datastore

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.aiagent.core.model.Account
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.AppSettings
import com.aiagent.core.model.StorageType
import com.aiagent.core.security.DeviceKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore("settings")

/** Settings plus small secrets. Secrets are sealed with [DeviceKey] and never leave this phone. */
@Singleton
class SettingsStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val deviceKey: DeviceKey,
    ) {
        val settings: Flow<AppSettings> = context.dataStore.data.map(::read).distinctUntilChanged()

        suspend fun current(): AppSettings = settings.first()

        suspend fun setAccount(account: Account) =
            edit {
                it[ACCOUNT_TYPE] = account.type.name
                it[ACCOUNT_ID] = account.id
                it[ACCOUNT_EMAIL] = account.email
            }

        suspend fun setProvider(provider: AiProvider) = edit { it[PROVIDER] = provider.name }

        suspend fun setModel(
            provider: AiProvider,
            model: String,
        ) = edit { it[modelKey(provider)] = model }

        suspend fun setCustomUrl(url: String) = edit { it[CUSTOM_URL] = url }

        suspend fun putSecret(
            name: String,
            value: ByteArray,
        ) {
            val sealed = Base64.encodeToString(deviceKey.seal(value, name), Base64.NO_WRAP)
            edit { it[secretKey(name)] = sealed }
        }

        suspend fun secret(name: String): ByteArray? {
            val sealed = context.dataStore.data.first()[secretKey(name)] ?: return null
            return try {
                deviceKey.open(Base64.decode(sealed, Base64.NO_WRAP), name)
            } catch (_: GeneralSecurityException) {
                null
            }
        }

        suspend fun removeSecret(name: String) = edit { it.remove(secretKey(name)) }

        suspend fun clear() = edit { it.clear() }

        private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
            context.dataStore.edit(block)
        }

        private fun read(prefs: Preferences): AppSettings {
            val type = StorageType.entries.find { it.name == prefs[ACCOUNT_TYPE] }
            return AppSettings(
                account = type?.let { Account(it, prefs[ACCOUNT_ID].orEmpty(), prefs[ACCOUNT_EMAIL].orEmpty()) },
                provider = AiProvider.entries.find { it.name == prefs[PROVIDER] } ?: AiProvider.OPENROUTER,
                models =
                    AiProvider.entries
                        .mapNotNull { provider -> prefs[modelKey(provider)]?.let { provider to it } }
                        .toMap(),
                customUrl = prefs[CUSTOM_URL].orEmpty(),
                providersWithKey = AiProvider.entries.filter { secretKey(apiKeyName(it)) in prefs }.toSet(),
            )
        }

        companion object {
            fun apiKeyName(provider: AiProvider) = "api_key_${provider.name}"

            private val ACCOUNT_TYPE = stringPreferencesKey("account_type")
            private val ACCOUNT_ID = stringPreferencesKey("account_id")
            private val ACCOUNT_EMAIL = stringPreferencesKey("account_email")
            private val PROVIDER = stringPreferencesKey("provider")
            private val CUSTOM_URL = stringPreferencesKey("custom_url")

            private fun modelKey(provider: AiProvider) = stringPreferencesKey("model_${provider.name}")

            private fun secretKey(name: String) = stringPreferencesKey("secret_$name")
        }
    }
