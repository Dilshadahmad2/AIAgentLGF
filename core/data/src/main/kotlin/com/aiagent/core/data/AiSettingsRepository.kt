package com.aiagent.core.data

import com.aiagent.core.datastore.SettingsStore
import com.aiagent.core.model.AiModel
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.AppSettings
import com.aiagent.core.network.ai.AiClient
import com.aiagent.core.network.ai.AiEndpoint
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class AiSettingsRepository
    @Inject
    constructor(
        private val store: SettingsStore,
        private val client: AiClient,
    ) {
        val settings: Flow<AppSettings> = store.settings

        suspend fun setProvider(provider: AiProvider) = store.setProvider(provider)

        suspend fun setModel(
            provider: AiProvider,
            model: String,
        ) = store.setModel(provider, model)

        /** API keys stay on this phone. They are not synced. */
        suspend fun saveKey(
            provider: AiProvider,
            key: String,
        ) = store.putSecret(SettingsStore.apiKeyName(provider), key.trim().toByteArray())

        suspend fun removeKey(provider: AiProvider) = store.removeSecret(SettingsStore.apiKeyName(provider))

        /** Throws an IOException with a readable message if the address isn't acceptable. */
        suspend fun setCustomUrl(url: String) = store.setCustomUrl(AiClient.checkedCustomUrl(url))

        /** Asks the provider, so new models appear without an app update. */
        suspend fun models(provider: AiProvider): List<AiModel> = client.models(endpoint(provider))

        internal suspend fun endpoint(provider: AiProvider) =
            AiEndpoint(
                provider = provider,
                apiKey = store.secret(SettingsStore.apiKeyName(provider))?.decodeToString().orEmpty(),
                customUrl = store.current().customUrl,
            )
    }
