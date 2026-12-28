package com.aiagent.core.network.ai

import com.aiagent.core.model.AiModel
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.Role
import com.aiagent.core.network.AiHttp
import com.aiagent.core.network.events
import com.aiagent.core.network.get
import com.aiagent.core.network.json
import com.aiagent.core.network.parse
import com.aiagent.core.network.string
import com.aiagent.core.network.toBody
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject

class AiEndpoint(
    val provider: AiProvider,
    val apiKey: String,
    val customUrl: String,
)

/** Text here must already be masked. This class sends exactly what it is given. */
class AiTurn(
    val role: Role,
    val text: String,
)

sealed interface AiEvent {
    class Text(
        val delta: String,
    ) : AiEvent

    /** The reply ended early; [reason] is ready to show. */
    class Stopped(
        val reason: String,
    ) : AiEvent
}

class AiClient
    @Inject
    constructor(
        @AiHttp private val http: OkHttpClient,
    ) {
        fun stream(
            endpoint: AiEndpoint,
            model: String,
            system: String,
            turns: List<AiTurn>,
        ): Flow<AiEvent> =
            when (endpoint.provider) {
                AiProvider.OPENROUTER, AiProvider.OPENAI, AiProvider.CUSTOM -> openAi(endpoint, model, system, turns)
                AiProvider.ANTHROPIC -> anthropic(endpoint, model, system, turns)
                AiProvider.GEMINI -> gemini(endpoint, model, system, turns)
            }

        suspend fun models(endpoint: AiEndpoint): List<AiModel> =
            when (endpoint.provider) {
                AiProvider.OPENROUTER ->
                    items(http.json(openAiRequest(endpoint, "models").build())["data"]).mapNotNull {
                        val id = it["id"].string ?: return@mapNotNull null
                        val writesText = items(it["architecture"]["output_modalities"]).any { m -> m.string == "text" }
                        if (writesText) AiModel(id, it["name"].string ?: id) else null
                    }
                AiProvider.OPENAI -> openAiModels(endpoint).filter { isOpenAiChatModel(it.id) }.sortedByDescending { it.id }
                AiProvider.CUSTOM -> openAiModels(endpoint)
                AiProvider.ANTHROPIC ->
                    items(http.json(anthropicRequest(endpoint, "models?limit=1000").build())["data"]).mapNotNull {
                        val id = it["id"].string ?: return@mapNotNull null
                        AiModel(id, it["display_name"].string ?: id)
                    }
                AiProvider.GEMINI ->
                    items(http.json(geminiRequest(endpoint, "models?pageSize=1000").build())["models"]).mapNotNull {
                        val id = it["name"].string?.removePrefix("models/") ?: return@mapNotNull null
                        val canChat = items(it["supportedGenerationMethods"]).any { m -> m.string == "generateContent" }
                        if (canChat && id.startsWith("gemini")) AiModel(id, it["displayName"].string ?: id) else null
                    }
            }

        // region OpenAI and compatible servers

        private fun openAiRequest(
            endpoint: AiEndpoint,
            path: String,
        ): Request.Builder {
            val base =
                when (endpoint.provider) {
                    AiProvider.OPENROUTER -> "https://openrouter.ai/api/v1"
                    AiProvider.CUSTOM -> checkedCustomUrl(endpoint.customUrl)
                    else -> "https://api.openai.com/v1"
                }
            val builder = Request.Builder().url("$base/$path")
            if (endpoint.apiKey.isNotEmpty()) builder.header("Authorization", "Bearer ${endpoint.apiKey}")
            return builder
        }

        private suspend fun openAiModels(endpoint: AiEndpoint): List<AiModel> =
            items(http.json(openAiRequest(endpoint, "models").build())["data"])
                .mapNotNull { it["id"].string }
                .map { AiModel(it, it) }

        private fun openAi(
            endpoint: AiEndpoint,
            model: String,
            system: String,
            turns: List<AiTurn>,
        ): Flow<AiEvent> =
            flow {
                val body =
                    buildJsonObject {
                        put("model", model)
                        put("stream", true)
                        // Asks OpenAI not to keep the chat. Other servers may reject unknown fields.
                        if (endpoint.provider == AiProvider.OPENAI) put("store", false)
                        putJsonArray("messages") {
                            addJsonObject { message("system", system) }
                            turns.forEach { turn -> addJsonObject { message(turn.role.apiName, turn.text) } }
                        }
                    }
                var finish: String? = null
                http.events(openAiRequest(endpoint, "chat/completions").post(body.toBody()).build()).collect { data ->
                    if (data == "[DONE]") {
                        finish = finish ?: "stop"
                        return@collect
                    }
                    val event = parse(data)
                    event["error"]?.let { throw IOException(it["message"].string ?: "The AI service reported an error.") }
                    val choice = items(event["choices"]).firstOrNull()
                    choice["delta"]["content"].string?.let { if (it.isNotEmpty()) emit(AiEvent.Text(it)) }
                    choice["finish_reason"].string?.let { finish = it }
                }
                when (finish) {
                    "length" -> emit(AiEvent.Stopped(TOO_LONG))
                    "content_filter" -> emit(AiEvent.Stopped(DECLINED))
                    null -> emit(AiEvent.Stopped(CUT_OFF))
                }
            }

        // endregion

        // region Anthropic

        private fun anthropicRequest(
            endpoint: AiEndpoint,
            path: String,
        ) = Request
            .Builder()
            .url("https://api.anthropic.com/v1/$path")
            .header("x-api-key", endpoint.apiKey)
            .header("anthropic-version", "2026-10-21")

        private fun anthropic(
            endpoint: AiEndpoint,
            model: String,
            system: String,
            turns: List<AiTurn>,
        ): Flow<AiEvent> =
            flow {
                val body =
                    buildJsonObject {
                        put("model", model)
                        put("max_tokens", 16_000)
                        put("stream", true)
                        put("system", system)
                        putJsonArray("messages") {
                            turns.forEach { turn -> addJsonObject { message(turn.role.apiName, turn.text) } }
                        }
                    }
                var finish: String? = null
                http.events(anthropicRequest(endpoint, "messages").post(body.toBody()).build()).collect { data ->
                    val event = parse(data)
                    when (event["type"].string) {
                        "content_block_delta" ->
                            if (event["delta"]["type"].string == "text_delta") {
                                event["delta"]["text"].string?.let { emit(AiEvent.Text(it)) }
                            }
                        "message_delta" -> event["delta"]["stop_reason"].string?.let { finish = it }
                        "error" -> throw IOException(event["error"]["message"].string ?: "Claude reported an error.")
                    }
                }
                when (finish) {
                    "max_tokens", "model_context_window_exceeded" -> emit(AiEvent.Stopped(TOO_LONG))
                    "refusal" -> emit(AiEvent.Stopped(DECLINED))
                    null -> emit(AiEvent.Stopped(CUT_OFF))
                }
            }

        // endregion

        // region Gemini

        private fun geminiRequest(
            endpoint: AiEndpoint,
            path: String,
        ) = Request
            .Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/$path")
            .header("x-goog-api-key", endpoint.apiKey)

        private fun gemini(
            endpoint: AiEndpoint,
            model: String,
            system: String,
            turns: List<AiTurn>,
        ): Flow<AiEvent> =
            flow {
                val body =
                    buildJsonObject {
                        putJsonObject("systemInstruction") {
                            putJsonArray("parts") { addJsonObject { put("text", system) } }
                        }
                        putJsonArray("contents") {
                            turns.forEach { turn ->
                                addJsonObject {
                                    put("role", if (turn.role == Role.USER) "user" else "model")
                                    putJsonArray("parts") { addJsonObject { put("text", turn.text) } }
                                }
                            }
                        }
                    }
                var finish: String? = null
                val path = "models/$model:streamGenerateContent?alt=sse"
                http.events(geminiRequest(endpoint, path).post(body.toBody()).build()).collect { data ->
                    val event = parse(data)
                    event["error"]?.let { throw IOException(it["message"].string ?: "Gemini reported an error.") }
                    if (event["promptFeedback"]["blockReason"] != null) finish = "SAFETY"
                    val candidate = items(event["candidates"]).firstOrNull()
                    items(candidate["content"]["parts"]).forEach { part ->
                        val text = part["text"].string
                        if (!text.isNullOrEmpty() && part["thought"].string != "true") emit(AiEvent.Text(text))
                    }
                    candidate["finishReason"].string?.let { finish = it }
                }
                when (finish) {
                    "STOP" -> Unit
                    "MAX_TOKENS" -> emit(AiEvent.Stopped(TOO_LONG))
                    null -> emit(AiEvent.Stopped(CUT_OFF))
                    else -> emit(AiEvent.Stopped(DECLINED))
                }
            }

        // endregion

        private val Role.apiName get() = if (this == Role.USER) "user" else "assistant"

        private fun JsonObjectBuilder.message(
            role: String,
            text: String,
        ) {
            put("role", role)
            put("content", text)
        }

        private fun items(element: JsonElement?): List<JsonElement> = (element as? JsonArray).orEmpty()

        private fun isOpenAiChatModel(id: String): Boolean =
            Regex("^(gpt-|chatgpt-|o[0-9]).*").matches(id) &&
                listOf("audio", "realtime", "image", "tts", "transcribe", "instruct", "search", "embedding", "codex")
                    .none { it in id }

        companion object {
            private const val TOO_LONG = "The reply hit the length limit and stopped early."
            private const val DECLINED = "The AI declined to answer this."
            private const val CUT_OFF = "The connection closed before the reply finished."

            /** Plain http is allowed only to machines on the user's own network. */
            fun checkedCustomUrl(input: String): String {
                val url = input.trim().trimEnd('/')
                val parsed = url.toHttpUrlOrNull() ?: throw IOException("Enter a full address, like http://192.168.1.10:11434/v1")
                if (!parsed.isHttps && !parsed.isPrivateHost()) {
                    throw IOException("Use https for a server outside your own network.")
                }
                return url
            }

            private fun HttpUrl.isPrivateHost(): Boolean {
                if (host == "localhost" || host.endsWith(".local")) return true
                val parts = host.split('.').map { it.toIntOrNull() ?: return false }
                if (parts.size != 4) return false
                return parts[0] == 10 ||
                    parts[0] == 127 ||
                    (parts[0] == 192 && parts[1] == 168) ||
                    (parts[0] == 172 && parts[1] in 16..31)
            }
        }
    }
