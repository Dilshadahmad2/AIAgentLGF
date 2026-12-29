package com.aiagent.core.data

import android.net.Uri
import com.aiagent.core.data.sync.SyncScheduler
import com.aiagent.core.data.vault.DocumentStore
import com.aiagent.core.files.FileReader
import com.aiagent.core.model.AttachedText
import com.aiagent.core.model.ChatMessage
import com.aiagent.core.model.Conversation
import com.aiagent.core.model.MaskResult
import com.aiagent.core.model.NameModelState
import com.aiagent.core.model.Role
import com.aiagent.core.network.ai.AiClient
import com.aiagent.core.network.ai.AiEvent
import com.aiagent.core.network.ai.AiTurn
import com.aiagent.core.privacy.PrivacyMasker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChatRepository
    @Inject
    constructor(
        private val documents: DocumentStore,
        private val masker: TextMasker,
        private val ai: AiSettingsRepository,
        private val client: AiClient,
        private val files: FileReader,
        private val sync: SyncScheduler,
        @AppScope private val scope: CoroutineScope,
    ) {
        private val jobs = ConcurrentHashMap<String, Job>()
        private val _streaming = MutableStateFlow<Map<String, String>>(emptyMap())

        /** Chat id -> reply so far, with real values already put back. Present while waiting too. */
        val streaming: StateFlow<Map<String, String>> = _streaming.asStateFlow()

        /** Takes the text out of an image, PDF or Word file, on the phone. */
        suspend fun read(file: Uri): AttachedText = files.read(file)

        /** What [text] and [attached] would look like to the AI. */
        suspend fun preview(
            conversationId: String,
            text: String,
            attached: List<AttachedText>,
        ): MaskResult =
            withContext(Dispatchers.Default) {
                masker.mask(
                    ChatMessage.promptOf(text, attached),
                    documents.conversation(conversationId)?.tokens.orEmpty(),
                    findNames = masker.nameModel.value == NameModelState.Ready,
                )
            }

        /** Throws [NamesUnavailableException] if names can't be checked, unless [withoutNames] is true. */
        suspend fun send(
            conversationId: String,
            text: String,
            attached: List<AttachedText>,
            withoutNames: Boolean,
        ) {
            if (conversationId in _streaming.value) return
            // Slow for long files, so it happens before the chat is locked for the change.
            if (!withoutNames) masker.prepare(ChatMessage.promptOf(text, attached))
            documents.updateConversation(conversationId) { existing ->
                val chat = existing ?: Conversation(conversationId, title = titleFor(text.ifBlank { attached.firstOrNull()?.name.orEmpty() }), updatedAt = 0)
                val message = ChatMessage(newId(), Role.USER, text, now(), files = attached, namesChecked = !withoutNames)
                val masked = masker.mask(message.prompt, chat.tokens, findNames = !withoutNames)
                chat.copy(
                    messages = chat.messages + message.copy(sentText = masked.text),
                    tokens = masked.tokens,
                )
            }
            reply(conversationId, withoutNames)
        }

        /** Drops a failed or unwanted last reply and asks again. */
        suspend fun retry(
            conversationId: String,
            withoutNames: Boolean,
        ) {
            if (conversationId in _streaming.value) return
            documents.updateConversation(conversationId) { chat ->
                chat?.copy(messages = chat.messages.dropLastWhile { it.role == Role.ASSISTANT })
            }
            reply(conversationId, withoutNames)
        }

        /** Keeps what has arrived so far. */
        fun stop(conversationId: String) {
            jobs[conversationId]?.cancel()
        }

        fun stopAll() = jobs.values.forEach { it.cancel() }

        private fun reply(
            conversationId: String,
            withoutNames: Boolean,
        ) {
            _streaming.update { it + (conversationId to "") }
            val job = scope.launch(start = CoroutineStart.LAZY) { runReply(conversationId, withoutNames) }
            jobs[conversationId] = job
            job.invokeOnCompletion {
                jobs.remove(conversationId, job)
                _streaming.update { it - conversationId }
            }
            job.start()
        }

        /** Replies need no check: a name in one is either already in the map or came from the AI itself. */
        private fun needsNameCheck(message: ChatMessage) = message.role == Role.USER && !message.namesChecked

        private suspend fun runReply(
            conversationId: String,
            withoutNames: Boolean,
        ) {
            val raw = StringBuilder()
            var tokens = emptyMap<String, String>()
            var model: String? = null
            var problem: String? = null
            try {
                val settings = ai.settings.first()
                model = settings.model ?: error("Choose a model in Settings first.")
                if (!withoutNames) {
                    val messages = documents.conversation(conversationId)?.messages.orEmpty()
                    messages.filter(::needsNameCheck).forEach { masker.prepare(it.prompt) }
                }
                var turns = emptyList<AiTurn>()
                // Every turn is masked again from the real text, so a word made private today
                // is also hidden in older messages. The map is saved before anything is sent.
                documents.updateConversation(conversationId) { chat ->
                    tokens = chat?.tokens.orEmpty()
                    turns =
                        chat?.messages.orEmpty().filter { it.prompt.isNotBlank() }.map { message ->
                            val masked = masker.mask(message.prompt, tokens, findNames = !withoutNames && needsNameCheck(message))
                            tokens = masked.tokens
                            AiTurn(message.role, masked.text)
                        }
                    chat?.copy(
                        tokens = tokens,
                        messages = chat.messages.map { if (withoutNames) it else it.copy(namesChecked = true) },
                    )
                } ?: return
                client.stream(ai.endpoint(settings.provider), model, SYSTEM_PROMPT, turns).collect { event ->
                    when (event) {
                        is AiEvent.Text -> {
                            raw.append(event.delta)
                            val visible = PrivacyMasker.restorePartial(raw.toString(), tokens)
                            _streaming.update { it + (conversationId to visible) }
                        }
                        is AiEvent.Stopped -> problem = event.reason
                    }
                }
                if (raw.isBlank() && problem == null) problem = "The AI sent an empty reply."
            } catch (e: CancellationException) {
                if (raw.isBlank()) problem = "Stopped."
                throw e
            } catch (e: Exception) {
                problem = e.userMessage()
            } finally {
                withContext(NonCancellable) {
                    val message =
                        ChatMessage(
                            id = newId(),
                            role = Role.ASSISTANT,
                            text = PrivacyMasker.restore(raw.toString(), tokens),
                            createdAt = now(),
                            model = model,
                            error = problem,
                        )
                    // Fails only if the user signed out meanwhile; there is nothing left to save to then.
                    runCatching {
                        documents.updateConversation(conversationId) { it?.copy(messages = it.messages + message) }
                        sync.request()
                    }
                }
            }
        }

        private fun titleFor(text: String) = text.trim().replace(Regex("\\s+"), " ").take(60)

        private fun newId() = UUID.randomUUID().toString()

        private fun now() = System.currentTimeMillis()

        private companion object {
            const val SYSTEM_PROMPT =
                "You are a helpful assistant. To protect privacy, some values in the user's messages were replaced " +
                    "with placeholders such as [EMAIL_1], [NAME_2] or [PRIVATE_1]. Treat each placeholder as the real " +
                    "value it stands for, and the same placeholder as the same value. When you need to mention one, " +
                    "copy it exactly, including the square brackets. Never invent new placeholders, guess the hidden " +
                    "value, or ask the user to reveal it."
        }
    }
