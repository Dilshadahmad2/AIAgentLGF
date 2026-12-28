package com.aiagent.core.data.auth

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Waits on 127.0.0.1 for the browser to come back from a login page. Only this phone can reach it.
 * Other apps on the phone could too, so anything without the secret [path] and `state` is ignored.
 */
internal class LoopbackListener(
    private val path: String,
    private val state: String,
) : Closeable {
    private val server = ServerSocket(0, 5, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))

    val url = "http://127.0.0.1:${server.localPort}/$path"

    /** Returns the login code. Runs until it arrives, the user refuses, or the caller is cancelled. */
    suspend fun awaitCode(): String =
        withContext(Dispatchers.IO) {
            server.soTimeout = POLL_MS
            var code: String? = null
            while (code == null) {
                currentCoroutineContext().ensureActive()
                val socket =
                    try {
                        server.accept()
                    } catch (_: SocketTimeoutException) {
                        continue
                    }
                code =
                    try {
                        socket.use(::answer)
                    } catch (e: SignInCancelledException) {
                        throw e
                    } catch (_: IOException) {
                        // A dropped connection says nothing about the login.
                        null
                    }
            }
            code
        }

    private fun answer(socket: Socket): String? {
        socket.soTimeout = READ_MS
        val target = readTarget(socket)?.let { Uri.parse("http://127.0.0.1$it") }
        if (target == null || target.path != "/$path") {
            reply(socket, "404 Not Found", "Not found.")
            return null
        }
        val code = target.getQueryParameter("code")
        if (code.isNullOrEmpty()) {
            // OpenRouter leaves out `state` when the user refuses. The secret path shows this is still our login.
            reply(socket, "200 OK", "Not connected. You can close this page and go back to AI Agent.")
            throw SignInCancelledException()
        }
        if (target.getQueryParameter("state") != state) {
            reply(socket, "400 Bad Request", "This login doesn't match. Go back to AI Agent and try again.")
            return null
        }
        // Not "connected" yet: the code still has to be exchanged for a key.
        reply(socket, "200 OK", "Almost done. Close this page and go back to AI Agent.")
        return code
    }

    /** The path and query of a GET request. Reads to the end of the headers, up to a small limit. */
    private fun readTarget(socket: Socket): String? {
        val input = socket.getInputStream().buffered()
        val head = StringBuilder()
        while (head.length < MAX_HEAD && !head.endsWith("\r\n\r\n")) {
            val next = input.read()
            if (next < 0) break
            head.append(next.toChar())
        }
        val parts = head.lineSequence().first().split(' ')
        return parts.getOrNull(1)?.takeIf { parts[0] == "GET" && it.startsWith("/") }
    }

    private fun reply(
        socket: Socket,
        status: String,
        text: String,
    ) {
        val page =
            "<!doctype html><meta name=viewport content=\"width=device-width\"><title>AI Agent</title>" +
                "<body style=\"font:18px sans-serif;margin:3em 1.5em\">$text</body>"
        val body = page.toByteArray()
        val head =
            "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(head.toByteArray() + body)
            flush()
        }
    }

    override fun close() = server.close()

    private companion object {
        const val POLL_MS = 500
        const val READ_MS = 3_000
        const val MAX_HEAD = 16_384
    }
}
