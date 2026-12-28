package com.aiagent.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiagent.core.data.AiSettingsRepository
import com.aiagent.core.data.ChatRepository
import com.aiagent.core.data.ConversationRepository
import com.aiagent.core.data.PrivateWordsRepository
import com.aiagent.core.data.auth.AuthRepository
import com.aiagent.core.data.userMessage
import com.aiagent.core.model.AppSettings
import com.aiagent.core.model.Conversation
import com.aiagent.core.model.ConversationSummary
import com.aiagent.core.model.MaskResult
import com.aiagent.core.model.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class ChatUiState(
    val conversationId: String = "",
    val conversation: Conversation? = null,
    /** Null when no reply is being written; empty while waiting for the first words. */
    val streaming: String? = null,
    val settings: AppSettings = AppSettings(),
    val loaded: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        private val saved: SavedStateHandle,
        private val chats: ChatRepository,
        private val conversations: ConversationRepository,
        private val words: PrivateWordsRepository,
        private val auth: AuthRepository,
        ai: AiSettingsRepository,
    ) : ViewModel() {
        private val conversationId: StateFlow<String> = saved.getStateFlow(ID, "")
        private val _draft = MutableStateFlow("")
        private val _error = MutableStateFlow<String?>(null)

        val draft: StateFlow<String> = _draft.asStateFlow()
        val error: StateFlow<String?> = _error.asStateFlow()

        val history: StateFlow<List<ConversationSummary>> =
            conversations.summaries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        val syncState: StateFlow<SyncState> = auth.syncState

        val state: StateFlow<ChatUiState> =
            conversationId
                .flatMapLatest { id ->
                    combine(conversations.conversation(id), chats.streaming, ai.settings) { chat, streaming, settings ->
                        ChatUiState(id, chat, streaming[id], settings, loaded = true)
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChatUiState())

        /** How the draft will look to the AI. Null while it is being worked out. */
        val preview: StateFlow<MaskResult?> =
            combine(conversationId, _draft, words.words) { id, text, _ -> id to text }
                .mapLatest { (id, text) ->
                    if (text.isBlank()) MaskResult("", emptyMap(), emptyList()) else attempt { chats.preview(id, text) }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

        init {
            if (conversationId.value.isEmpty()) newChat()
            auth.syncSoon()
            // The open chat was deleted on another device. Its id is retired, so start a fresh one.
            viewModelScope.launch {
                conversationId
                    .flatMapLatest { conversations.conversation(it) }
                    .distinctUntilChangedBy { it?.id }
                    .scan<Conversation?, Pair<Conversation?, Conversation?>>(null to null) { last, now -> last.second to now }
                    .collect { (before, now) ->
                        if (before != null && now == null && before.id == conversationId.value) newChat()
                    }
            }
        }

        fun onDraftChange(text: String) {
            _draft.value = text
        }

        fun newChat() {
            saved[ID] = UUID.randomUUID().toString()
        }

        fun open(id: String) {
            saved[ID] = id
        }

        fun send() {
            val text = _draft.value.trim()
            if (text.isEmpty() || state.value.streaming != null) return
            _draft.value = ""
            run(onFailure = { _draft.value = text }) { chats.send(conversationId.value, text) }
        }

        fun retry() = run { chats.retry(conversationId.value) }

        fun stop() = chats.stop(conversationId.value)

        fun delete(id: String) =
            run {
                chats.stop(id)
                conversations.delete(id)
            }

        fun hideWord(word: String) = run { words.add(word) }

        fun dismissError() {
            _error.value = null
        }

        private fun run(
            onFailure: () -> Unit = {},
            block: suspend () -> Unit,
        ) {
            viewModelScope.launch {
                attempt { block() } ?: onFailure()
            }
        }

        private suspend fun <T : Any> attempt(block: suspend () -> T): T? =
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.userMessage()
                null
            }

        private companion object {
            const val ID = "conversation_id"
        }
    }
