package com.aiagent.core.data

import com.aiagent.core.network.HttpException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.GeneralSecurityException

/** Plain wording for the user. */
fun Throwable.userMessage(): String =
    when (this) {
        is HttpException ->
            when (code) {
                401, 403 -> "Access was refused. Check your AI login or key. ($message)"
                402 -> "Your AI account needs more credit. ($message)"
                404 -> "Not found. The model or address may be wrong. ($message)"
                429 -> "Rate limit or quota reached. ($message)"
                in 300..399 -> "The server tried to redirect. Check the address."
                in 500..599 -> "The service is having problems. Try again shortly."
                else -> message ?: "The request failed ($code)."
            }
        is UnknownHostException, is ConnectException -> "Can't connect. Check your internet or the server address."
        is SocketTimeoutException -> "The connection timed out."
        is IOException -> message ?: "The connection failed."
        is GeneralSecurityException -> "Your encrypted data couldn't be opened. Sign out and in again."
        else -> message ?: "Something went wrong."
    }
