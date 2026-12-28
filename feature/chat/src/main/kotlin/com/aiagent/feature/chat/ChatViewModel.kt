package com.aiagent.feature.chat

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiagent.core.data.AiSettingsRepository
import com.aiagent.core.data.ChatRepository
import com.aiagent.core.data.ConversationRepository
import com.aiagent.core.data.PrivateWordsRepository
import com.aiagent.core.data.TextMasker
import com.aiagent.core.data.auth.AuthRepository
import com.aiagent.core.data.userMessage
import com.aiagent.core.model.AppSettings
import com.aiagent.core.model.AttachedText
import com.aiagent.core.model.Conversation
import com.aiagent.core.model.ConversationSummary
import com.aiagent.core.model.MaskResult
import com.aiagent.core.model.NameModelState
import com.aiagent.core.model.SyncState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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

/** Files that will go with the next message. */
data class DraftFiles(
    val ready: List<AttachedText> = emptyList(),
    /** How many are still being read. */
    val reading: Int = 0,
    /** A new file was read, so the user should see what the AI will get. */
    val toCheck: Boolean = false,
)

/** [mask] is the result for exactly this chat, text and files. */
data class DraftPreview(
    val conversationId: String,
    val text: String,
    val files: List<AttachedText>,
    val mask: MaskResult,
)

/** What to do once the user has decided about names. */
enum class NamesQuestion { SEND, RETRY }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        private val saved: SavedStateHandle,
        private val chats: ChatRepository,
        private val conversations: ConversationRepository,
        private val words: PrivateWordsRepository,
        private val masker: TextMasker,
        private val auth: AuthRepository,
        ai: AiSettingsRepository,
    ) : ViewModel() {
        private val conversationId: StateFlow<String> = saved.getStateFlow(ID, "")
        private val _draft = MutableStateFlow("")
        private val _error = MutableStateFlow<String?>(null)

        private val _files = MutableStateFlow(DraftFiles())

        val files: StateFlow<DraftFiles> = _files.asStateFlow()
        private val _askNames = MutableStateFlow<NamesQuestion?>(null)

        /** The user said it's fine to send without the name check, until the app is closed. */
        private var sendWithoutNames = false

        /** Set when something should be sent but names can't be checked. */
        val askNames: StateFlow<NamesQuestion?> = _askNames.asStateFlow()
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

        val nameModel: StateFlow<NameModelState> = masker.nameModel

        private val draftParts = combine(conversationId, _draft, _files) { id, text, files -> Triple(id, text, files.ready) }
        private val maskSettings =
            combine(words.words, words.shown, masker.nameModel) { hidden, shown, model ->
                Triple(hidden, shown, model == NameModelState.Ready)
            }.distinctUntilChanged()

        /** How the draft will look to the AI. Belongs to an older draft while the new one is being worked out. */
        val preview: StateFlow<DraftPreview?> =
            combine(draftParts, maskSettings, ::Pair)
                .mapLatest { (parts, _) ->
                    val (id, text, files) = parts
                    if (text.isBlank() && files.isEmpty()) {
                        null
                    } else {
                        // Finding names is slow. Wait for a pause in typing.
                        delay(TYPING_PAUSE_MS)
                        attempt { chats.preview(id, text, files) }?.let { DraftPreview(id, text, files, it) }
                    }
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

        /** Reads the text out of the picked files. */
        fun attach(picked: List<Uri>) {
            val current = _files.value
            val room = MAX_FILES - current.ready.size - current.reading
            if (picked.size > room) _error.value = "Up to $MAX_FILES files per message."
            val uris = picked.take(room.coerceAtLeast(0))
            _files.update { it.copy(reading = it.reading + uris.size) }
            viewModelScope.launch {
                uris.forEach { uri ->
                    val file = attempt { chats.read(uri) }
                    _files.update { before ->
                        val done = before.copy(reading = before.reading - 1)
                        when {
                            file == null -> done
                            before.ready.sumOf { it.text.length } + file.text.length > MAX_CHARS -> {
                                _error.value = "${file.name} doesn't fit. That's too much text for one message."
                                done
                            }
                            else -> done.copy(ready = before.ready + file, toCheck = true)
                        }
                    }
                }
            }
        }

        fun removeFile(id: String) = _files.update { it.copy(ready = it.ready.filter { file -> file.id != id }) }

        fun checkShown() = _files.update { it.copy(toCheck = false) }

        fun newChat() {
            saved[ID] = UUID.randomUUID().toString()
        }

        fun open(id: String) {
            saved[ID] = id
        }

        fun send() {
            val text = _draft.value.trim()
            val files = _files.value
            if ((text.isEmpty() && files.ready.isEmpty()) || files.reading > 0 || state.value.streaming != null) return
            if (!namesAllowSending(NamesQuestion.SEND)) return
            _draft.value = ""
            _files.value = DraftFiles()
            run(
                onFailure = {
                    _draft.value = text
                    _files.value = files
                    // The model may have just failed. Ask now instead of on the next try.
                    namesAllowSending(NamesQuestion.SEND)
                },
            ) { chats.send(conversationId.value, text, files.ready, skipNames()) }
        }

        fun retry() {
            if (!namesAllowSending(NamesQuestion.RETRY)) return
            run { chats.retry(conversationId.value, skipNames()) }
        }

        fun downloadNames() {
            _askNames.value = null
            masker.downloadNameModel()
        }

        fun cancelNamesDownload() = masker.cancelNameModelDownload()

        fun sendAnyway() {
            val question = _askNames.value ?: return
            _askNames.value = null
            sendWithoutNames = true
            if (question == NamesQuestion.SEND) send() else retry()
        }

        fun dismissNames() {
            _askNames.value = null
        }

        fun showName(name: String) = run { words.show(name) }

        /** Never uses the permission when the check works. */
        private fun skipNames() = sendWithoutNames && masker.nameModel.value != NameModelState.Ready

        private fun namesAllowSending(question: NamesQuestion): Boolean {
            if (masker.nameModel.value == NameModelState.Ready || sendWithoutNames) return true
            _askNames.value = question
            return false
        }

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
            const val TYPING_PAUSE_MS = 250L
            const val MAX_FILES = 5
            const val MAX_CHARS = 120_000
        }
    }
