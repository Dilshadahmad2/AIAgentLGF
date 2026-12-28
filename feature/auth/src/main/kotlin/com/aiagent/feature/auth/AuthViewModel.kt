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

data class AuthUiState(
    val connecting: StorageType? = null,
    val launch: SignInStep? = null,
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
            attempt(type) {
                when (val step = auth.begin(type)) {
                    SignInStep.Done -> _state.update { it.copy(done = true) }
                    else -> _state.update { it.copy(launch = step) }
                }
            }
        }

        fun launched() = _state.update { it.copy(launch = null) }

        fun returned(data: Intent?) {
            val type = StorageType.entries.find { it.name == saved.get<String>(PENDING) } ?: return
            attempt(type) {
                auth.complete(type, data)
                _state.update { it.copy(done = true) }
            }
        }

        private fun attempt(
            type: StorageType,
            block: suspend () -> Unit,
        ) {
            _state.update { AuthUiState(connecting = type) }
            viewModelScope.launch {
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SignInCancelledException) {
                    _state.value = AuthUiState()
                } catch (e: Exception) {
                    _state.value = AuthUiState(error = e.userMessage())
                }
            }
        }

        private companion object {
            const val PENDING = "pending_type"
        }
    }
