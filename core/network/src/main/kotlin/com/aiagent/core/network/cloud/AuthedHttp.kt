package com.aiagent.core.network.cloud

import com.aiagent.core.network.HttpException
import com.aiagent.core.network.bytes
import okhttp3.OkHttpClient
import okhttp3.Request

internal class AuthedHttp(
    private val http: OkHttpClient,
    private val tokens: TokenSource,
) {
    /** Retries once with a fresh token if the first was rejected. */
    suspend fun bytes(request: Request.Builder): ByteArray =
        try {
            http.bytes(request.header("Authorization", "Bearer ${tokens.token(false)}").build())
        } catch (e: HttpException) {
            if (e.code != 401) throw e
            http.bytes(request.header("Authorization", "Bearer ${tokens.token(true)}").build())
        }
}
