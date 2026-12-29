package com.aiagent.feature.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiagent.core.data.AiSettingsRepository
import com.aiagent.core.data.PrivateWordsRepository
import com.aiagent.core.data.TextMasker
import com.aiagent.core.data.auth.AuthRepository
import com.aiagent.core.data.auth.OpenRouterAuth
import com.aiagent.core.data.auth.SignInCancelledException
import com.aiagent.core.data.userMessage
import com.aiagent.core.model.AiModel
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.AppSettings
import com.aiagent.core.model.NameModelState
import com.aiagent.core.model.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    val words: WordsState = WordsState(),
    val sync: SyncState = SyncState.Idle,
    val local: LocalState = LocalState(),
)

data class WordsState(
    val hidden: List<String> = emptyList(),
    val shown: List<String> = emptyList(),
    val nameModel: NameModelState = NameModelState.Ready,
)

/** State that belongs to this screen only. */
data class LocalState(
    val models: List<AiModel> = emptyList(),
    val modelsFor: AiProvider? = null,
    val loadingModels: Boolean = false,
    /** Waiting for the user to finish the OpenRouter login in the browser. */
    val connecting: Boolean = false,
    val browser: Intent? = null,
    /** Goes up when a login finishes, to open the model list. */
    val connected: Int = 0,
    val error: String? = null,
    /** Set while asking to confirm sign-out: how many changes would be lost. */
    val confirmSignOut: Int? = null,
    val signingOut: Boolean = false,
    val vault: VaultDialog? = null,
    val savingVault: Boolean = false,
    val vaultError: String? = null,
)

/** Changing the password or recovery code. */
sealed interface VaultDialog {
    data object Password : VaultDialog

    data object BackupEmail : VaultDialog

    data class NewCode(
        val code: String,
        val backupEmail: String,
    ) : VaultDialog

    data class Done(
        val message: String,
    ) : VaultDialog
}

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val ai: AiSettingsRepository,
        private val words: PrivateWordsRepository,
        private val masker: TextMasker,
        private val auth: AuthRepository,
        private val openRouter: OpenRouterAuth,
    ) : ViewModel() {
        private var login: Job? = null

        private val local = MutableStateFlow(LocalState())

        private val wordsState = combine(words.words, words.shown, masker.nameModel, ::WordsState)

        val state: StateFlow<SettingsUiState> =
            combine(ai.settings, wordsState, auth.syncState, local, ::SettingsUiState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

        fun selectProvider(provider: AiProvider) = run { ai.setProvider(provider) }

        fun connectOpenRouter() {
            if (login?.isActive == true) return
            local.update { it.copy(connecting = true, error = null) }
            login =
                viewModelScope.launch {
                    try {
                        openRouter.connect { page -> local.update { it.copy(browser = page) } }
                        local.update { it.copy(connected = it.connected + 1) }
                        loadModels(AiProvider.OPENROUTER)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: SignInCancelledException) {
                        // The user said no. Nothing to report.
                    } catch (e: Exception) {
                        local.update { it.copy(error = e.userMessage()) }
                    } finally {
                        local.update { it.copy(connecting = false, browser = null) }
                    }
                }
        }

        fun cancelConnect() {
            login?.cancel()
        }

        fun browserOpened(failed: Boolean) {
            local.update { it.copy(browser = null, error = if (failed) "No browser found on this phone." else it.error) }
            if (failed) cancelConnect()
        }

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

        fun downloadNames() = masker.downloadNameModel()

        fun cancelNamesDownload() = masker.cancelNameModelDownload()

        fun syncNow() = run { auth.syncNow() }

        fun openVault(dialog: VaultDialog) = local.update { it.copy(vault = dialog, vaultError = null) }

        fun closeVault() = local.update { if (it.savingVault) it else it.copy(vault = null, vaultError = null) }

        fun changePassword(password: String) = saveVault("Password changed. Use it on your next phone.") { auth.changePassword(password) }

        fun makeCode(backupEmail: String) = openVault(VaultDialog.NewCode(auth.newRecoveryCode(), backupEmail.trim()))

        fun codeSaved(code: String) = saveVault("New recovery code is active. The old one no longer works.") { auth.useRecoveryCode(code) }

        private fun saveVault(
            message: String,
            block: suspend () -> Unit,
        ) {
            if (local.value.savingVault) return
            local.update { it.copy(savingVault = true, vaultError = null) }
            viewModelScope.launch {
                try {
                    block()
                    local.update { it.copy(savingVault = false, vault = VaultDialog.Done(message)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    local.update { it.copy(savingVault = false, vaultError = e.userMessage()) }
                }
            }
        }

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
