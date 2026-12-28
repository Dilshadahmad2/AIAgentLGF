package com.aiagent.core.network.ai

import com.aiagent.core.network.AiHttp
import com.aiagent.core.network.HttpException
import com.aiagent.core.network.get
import com.aiagent.core.network.json
import com.aiagent.core.network.string
import com.aiagent.core.network.toBody
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject

/** OpenRouter's OAuth PKCE login. See https://openrouter.ai/docs/guides/overview/auth/oauth */
class OpenRouterLogin
    @Inject
    constructor(
        @AiHttp private val http: OkHttpClient,
    ) {
        fun pageUrl(
            callback: String,
            challenge: String,
            state: String,
        ): String =
            "https://openrouter.ai/auth"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter("callback_url", callback)
                .addQueryParameter("code_challenge", challenge)
                .addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("state", state)
                .addQueryParameter("key_label", "AI Agent")
                .build()
                .toString()

        /** Swaps the one-time [code] for an API key that belongs to the user. */
        suspend fun exchange(
            code: String,
            verifier: String,
        ): String {
            val body =
                buildJsonObject {
                    put("code", code)
                    put("code_verifier", verifier)
                    put("code_challenge_method", "S256")
                }
            val request = Request.Builder().url("https://openrouter.ai/api/v1/auth/keys").post(body.toBody()).build()
            val reply =
                try {
                    http.json(request)
                } catch (e: HttpException) {
                    throw IOException("OpenRouter didn't accept the login. Try again. (${e.message})")
                }
            return reply["key"].string?.takeIf { it.isNotBlank() } ?: throw IOException("OpenRouter didn't return a key. Try again.")
        }
    }
