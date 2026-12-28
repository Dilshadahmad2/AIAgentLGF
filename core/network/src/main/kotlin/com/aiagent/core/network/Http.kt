package com.aiagent.core.network

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

class HttpException(
    val code: Int,
    message: String,
) : IOException(message)

@Qualifier
annotation class AiHttp

@Qualifier
annotation class CloudHttp

// No logging interceptor on purpose: requests carry API keys and message text.
@Module
@InstallIn(SingletonComponent::class)
internal object HttpModule {
    /** Redirects are off so an API key or prompt can't be bounced to another host. */
    @Provides
    @Singleton
    @AiHttp
    fun ai(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .followRedirects(false)
            .build()

    @Provides
    @Singleton
    @CloudHttp
    fun cloud(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
}

internal val json = Json { ignoreUnknownKeys = true }

internal fun JsonObject.toBody(): RequestBody = toString().toRequestBody("application/json".toMediaType())

internal operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)

internal val JsonElement?.string: String? get() = (this as? JsonPrimitive)?.contentOrNull

internal fun parse(text: String): JsonElement? = runCatching { json.parseToJsonElement(text) }.getOrNull()

private fun Response.error(): HttpException {
    val text = runCatching { body.string() }.getOrDefault("")
    val error = parse(text)["error"]
    return HttpException(code, (error["message"].string ?: error.string ?: message).take(300))
}

internal suspend fun OkHttpClient.bytes(request: Request): ByteArray =
    runInterruptible(Dispatchers.IO) {
        newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw response.error()
            response.body.bytes()
        }
    }

internal suspend fun OkHttpClient.json(request: Request): JsonElement? = parse(bytes(request).decodeToString())

/** Emits the `data:` lines of a server-sent event stream. Cancelling the collector closes the connection. */
internal fun OkHttpClient.events(request: Request): Flow<String> =
    callbackFlow {
        val call = newCall(request)
        launch(Dispatchers.IO) {
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw response.error()
                    val source = response.body.source()
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        if (line.startsWith("data:")) send(line.removePrefix("data:").trim())
                    }
                }
                close()
            } catch (e: IOException) {
                close(e)
            }
        }
        awaitClose { call.cancel() }
    }
