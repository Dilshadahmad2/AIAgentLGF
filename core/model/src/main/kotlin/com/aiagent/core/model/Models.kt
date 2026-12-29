package com.aiagent.core.model

import kotlinx.serialization.Serializable

enum class AiProvider(
    val label: String,
    val keyHelp: String,
) {
    /** Login in the browser. The others need an API key from the user. */
    OPENROUTER("OpenRouter", "openrouter.ai/settings/keys"),
    OPENAI("ChatGPT (OpenAI)", "platform.openai.com/api-keys"),
    ANTHROPIC("Claude (Anthropic)", "platform.claude.com"),
    GEMINI("Gemini (Google)", "aistudio.google.com/apikey"),
    CUSTOM("My own server", "Ollama, LM Studio or any OpenAI-compatible server"),
}

data class AiModel(
    val id: String,
    val name: String,
)

enum class Role { USER, ASSISTANT }

/** Text taken from a file the user attached. The file itself is not kept or sent. */
@Serializable
data class AttachedText(
    val id: String,
    /** Shown to the user only. It may hold a real name, so the AI gets "File 1" instead. */
    val name: String,
    val kind: String,
    val text: String,
    val note: String? = null,
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: Role,
    val text: String,
    val createdAt: Long,
    /** Exactly what left the phone for this message. Null for replies. */
    val sentText: String? = null,
    val model: String? = null,
    val error: String? = null,
    val files: List<AttachedText> = emptyList(),
    /** The name model has read this message, and what it found is in the chat's placeholder map. */
    val namesChecked: Boolean = false,
) {
    /** The message as the AI should read it, before masking. */
    val prompt: String get() = promptOf(text, files)

    companion object {
        fun promptOf(
            text: String,
            files: List<AttachedText>,
        ): String =
            (
                listOf(text) +
                    files.mapIndexed { index, file ->
                        "--- File ${index + 1} (${file.kind}) ---\n${file.text}\n--- End of file ${index + 1} ---"
                    }
            ).filter { it.isNotBlank() }.joinToString("\n\n")
    }
}

/** Only ever stored encrypted. [tokens] maps placeholder -> real value and is never sent to an AI. */
@Serializable
data class Conversation(
    val id: String,
    val title: String,
    val messages: List<ChatMessage> = emptyList(),
    val tokens: Map<String, String> = emptyMap(),
    val updatedAt: Long,
)

data class ConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
)

data class ProtectedItem(
    val token: String,
    val value: String,
)

/** A name, company or place found by the on-device model. [end] is exclusive. */
data class FoundName(
    val start: Int,
    val end: Int,
    val kind: String,
) {
    companion object {
        /** The user may choose to show these. The model often hides well-known names too. */
        val KINDS = setOf("NAME", "COMPANY", "PLACE")
    }
}

/** The on-device model that finds names. */
sealed interface NameModelState {
    data object Missing : NameModelState

    data class Downloading(
        val percent: Int,
    ) : NameModelState

    data object Ready : NameModelState

    data class Failed(
        val message: String,
    ) : NameModelState
}

data class MaskResult(
    val text: String,
    val tokens: Map<String, String>,
    val items: List<ProtectedItem>,
)

enum class StorageType(
    val label: String,
) {
    DEVICE("This phone only"),
    GOOGLE_DRIVE("Google Drive"),
    ONEDRIVE("OneDrive"),
}

data class Account(
    val type: StorageType,
    val id: String,
    val email: String,
)

data class AppSettings(
    val account: Account? = null,
    val provider: AiProvider = AiProvider.OPENROUTER,
    val models: Map<AiProvider, String> = emptyMap(),
    val customUrl: String = "",
    val providersWithKey: Set<AiProvider> = emptySet(),
) {
    val model: String? get() = models[provider]

    val readyToChat: Boolean
        get() = model != null && (provider in providersWithKey || (provider == AiProvider.CUSTOM && customUrl.isNotBlank()))
}

sealed interface SyncState {
    data object Idle : SyncState

    data object Running : SyncState

    data class Done(
        val at: Long,
    ) : SyncState

    data class Failed(
        val message: String,
        val needsSignIn: Boolean = false,
    ) : SyncState
}
