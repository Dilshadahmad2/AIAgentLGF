package com.aiagent.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiagent.core.data.AiSettingsRepository
import com.aiagent.core.data.PrivateWordsRepository
import com.aiagent.core.data.auth.AuthRepository
import com.aiagent.core.data.userMessage
import com.aiagent.core.model.AiModel
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.AppSettings
import com.aiagent.core.model.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: AppSettings? = null,
    val words: List<String> = emptyList(),
    val sync: SyncState = SyncState.Idle,
    val local: LocalState = LocalState(),
)

/** State that belongs to this screen only. */
data class LocalState(
    val models: List<AiModel> = emptyList(),
    val modelsFor: AiProvider? = null,
    val loadingModels: Boolean = false,
    val error: String? = null,
    /** Set while asking to confirm sign-out: how many changes would be lost. */
    val confirmSignOut: Int? = null,
    val signingOut: Boolean = false,
)

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val ai: AiSettingsRepository,
        private val words: PrivateWordsRepository,
        private val auth: AuthRepository,
    ) : ViewModel() {
        private val local = MutableStateFlow(LocalState())

        val state: StateFlow<SettingsUiState> =
            combine(ai.settings, words.words, auth.syncState, local, ::SettingsUiState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

        fun selectProvider(provider: AiProvider) = run { ai.setProvider(provider) }

        /** Saves the connection details, then checks them by loading the model list. */
        fun connect(
            provider: AiProvider,
            key: String,
            url: String,
        ) = run {
            local.update { it.copy(loadingModels = true, modelsFor = null) }
            if (provider == AiProvider.CUSTOM) ai.setCustomUrl(url)
            if (key.isNotBlank()) ai.saveKey(provider, key)
            fetchModels(provider)
        }

        fun loadModels(provider: AiProvider) = run { fetchModels(provider) }

        fun removeKey(provider: AiProvider) = run { ai.removeKey(provider) }

        fun selectModel(
            provider: AiProvider,
            model: String,
        ) = run { ai.setModel(provider, model) }

        fun addWord(word: String) = run { words.add(word) }

        fun removeWord(word: String) = run { words.remove(word) }

        fun syncNow() = run { auth.syncNow() }

        fun askSignOut() {
            if (local.value.signingOut) return
            local.update { it.copy(signingOut = true) }
            run {
                val lost = auth.unsyncedChanges()
                local.update { it.copy(confirmSignOut = lost) }
            }
        }

        fun cancelSignOut() = local.update { it.copy(confirmSignOut = null, signingOut = false) }

        fun signOut() {
            local.update { it.copy(confirmSignOut = null) }
            run { auth.signOut() }
        }

        fun dismissError() = local.update { it.copy(error = null) }

        private suspend fun fetchModels(provider: AiProvider) {
            local.update { it.copy(loadingModels = true, modelsFor = null, error = null) }
            val models = ai.models(provider)
            local.update { it.copy(models = models, modelsFor = provider, loadingModels = false) }
        }

        private fun run(block: suspend () -> Unit) {
            viewModelScope.launch {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    local.update { it.copy(error = e.userMessage(), loadingModels = false, signingOut = false) }
                }
            }
        }
    }
