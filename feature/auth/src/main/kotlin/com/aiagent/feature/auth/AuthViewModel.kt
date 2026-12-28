package com.aiagent.feature.auth

import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiagent.core.data.auth.AuthRepository
import com.aiagent.core.data.auth.SignInCancelledException
import com.aiagent.core.data.auth.SignInStep
import com.aiagent.core.data.userMessage
import com.aiagent.core.model.StorageType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AuthPage {
    data object Choose : AuthPage

    data class NewPassword(
        val email: String,
    ) : AuthPage

    data class SaveCode(
        val email: String,
        val code: String,
        val backupEmail: String,
    ) : AuthPage

    data class Unlock(
        val email: String,
        /** Another phone set up the account while this one was choosing a password. */
        val late: Boolean = false,
    ) : AuthPage

    data class Forgot(
        val email: String,
    ) : AuthPage
}

data class AuthUiState(
    val page: AuthPage = AuthPage.Choose,
    val connecting: StorageType? = null,
    val launch: SignInStep? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val done: Boolean = false,
)

@HiltViewModel
class AuthViewModel
    @Inject
    constructor(
        private val auth: AuthRepository,
        private val saved: SavedStateHandle,
    ) : ViewModel() {
        private val _state = MutableStateFlow(AuthUiState())
        val state: StateFlow<AuthUiState> = _state.asStateFlow()

        fun choose(type: StorageType) {
            if (_state.value.connecting != null) return
            // Survives the app being killed while the browser is in front.
            saved[PENDING] = type.name
            attempt(AuthUiState(connecting = type)) { show(auth.begin(type)) }
        }

        fun launched() = _state.update { it.copy(launch = null) }

        fun returned(data: Intent?) {
            val type = StorageType.entries.find { it.name == saved.get<String>(PENDING) } ?: return
            attempt(AuthUiState(connecting = type)) { show(auth.complete(type, data)) }
        }

        fun createPassword(
            password: String,
            backupEmail: String,
        ) {
            val page = _state.value.page as? AuthPage.NewPassword ?: return
            attempt {
                val code = auth.prepareVault(password)
                _state.value = AuthUiState(AuthPage.SaveCode(page.email, code, backupEmail.trim()))
            }
        }

        fun codeSaved() =
            attempt {
                val step = auth.createVault()
                if (step is SignInStep.Unlock) {
                    _state.value = AuthUiState(AuthPage.Unlock(step.email, late = true))
                } else {
                    show(step)
                }
            }

        fun unlock(password: String) =
            attempt {
                auth.unlock(password)
                show(SignInStep.Done)
            }

        fun forgot() =
            _state.update {
                val page = it.page as? AuthPage.Unlock ?: return@update it
                AuthUiState(AuthPage.Forgot(page.email))
            }

        fun recover(
            code: String,
            newPassword: String,
        ) = attempt {
            auth.recover(code, newPassword)
            show(SignInStep.Done)
        }

        fun back() {
            val current = _state.value
            if (current.busy) return
            when (val page = current.page) {
                AuthPage.Choose -> Unit
                is AuthPage.Forgot -> _state.value = AuthUiState(AuthPage.Unlock(page.email))
                is AuthPage.SaveCode -> _state.value = AuthUiState(AuthPage.NewPassword(page.email))
                is AuthPage.NewPassword, is AuthPage.Unlock -> attempt {
                    auth.cancelPending()
                    _state.value = AuthUiState()
                }
            }
        }

        private fun show(step: SignInStep) =
            _state.update {
                when (step) {
                    SignInStep.Done -> it.copy(done = true)
                    is SignInStep.NewPassword -> AuthUiState(AuthPage.NewPassword(step.email))
                    is SignInStep.Unlock -> AuthUiState(AuthPage.Unlock(step.email))
                    is SignInStep.OpenPicker, is SignInStep.OpenScreen -> it.copy(launch = step)
                }
            }

        /** Runs [block], going back to the page it started from if it fails. */
        private fun attempt(
            during: AuthUiState = _state.value.copy(busy = true, error = null),
            block: suspend () -> Unit,
        ) {
            if (_state.value.busy) return
            _state.value = during
            viewModelScope.launch {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SignInCancelledException) {
                    _state.value = AuthUiState(during.page)
                } catch (e: Exception) {
                    _state.value = AuthUiState(during.page, error = e.userMessage())
                }
            }
        }

        private companion object {
            const val PENDING = "pending_type"
        }
    }
