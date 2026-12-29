package com.aiagent.core.names

import android.content.Context
import com.aiagent.core.network.CloudHttp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject

/**
 * Gets the model once from Hugging Face and keeps it on the phone. No user text is ever part of these requests.
 * Model: https://huggingface.co/Wismut/nym-pii-multilingual-small (int8, MIT licence), fixed to one version.
 */
internal class ModelFiles
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @CloudHttp private val http: OkHttpClient,
    ) {
        private class Remote(
            val name: String,
            val size: Long,
            val sha256: String,
        )

        private val folder = File(context.filesDir, "names")

        val model = File(folder, "model.onnx")
        val words = File(folder, "words.bin")

        /** Files get these names only after their content was checked. */
        val present: Boolean get() = model.length() == MODEL.size && words.length() > 0

        suspend fun download(onProgress: (Int) -> Unit) {
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't make a folder for the download.")
            val total = MODEL.size + TOKENIZER.size
            if (folder.usableSpace < total * 2) throw IOException("Not enough free space. About 300 MB is needed.")
            val tokenizer = fetch(TOKENIZER) { onProgress(percent(it, total)) }
            val converted = File(folder, "words.tmp")
            WordPieces.convert(tokenizer, converted)
            move(converted, words)
            tokenizer.delete()
            move(fetch(MODEL) { onProgress(percent(TOKENIZER.size + it, total)) }, model)
        }

        fun delete() {
            folder.listFiles()?.forEach { it.delete() }
        }

        /** Goes on where a stopped download ended. */
        private suspend fun fetch(
            remote: Remote,
            onBytes: (Long) -> Unit,
        ): File {
            val part = File(folder, "${remote.name}.part")
            if (part.length() > remote.size) part.delete()
            if (part.length() < remote.size) {
                val request = Request.Builder().url("$SOURCE/${remote.name}")
                if (part.length() > 0) request.header("Range", "bytes=${part.length()}-")
                http.newCall(request.build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("The download failed (${response.code}). Try again later.")
                    val resumed = response.code == 206
                    var done = if (resumed) part.length() else 0
                    FileOutputStream(part, resumed).use { out ->
                        val input = response.body.byteStream()
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            done += count
                            if (done > remote.size) break
                            out.write(buffer, 0, count)
                            onBytes(done)
                        }
                    }
                }
            }
            if (part.length() != remote.size || sha256(part) != remote.sha256) {
                if (part.length() >= remote.size) part.delete()
                throw IOException("The download is not complete. Try again.")
            }
            return part
        }

        private fun move(
            from: File,
            to: File,
        ) {
            if (!from.renameTo(to)) throw IOException("The download can't be saved.")
        }

        private fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        }

        private fun percent(
            done: Long,
            total: Long,
        ) = (done * 100 / total).toInt()

        private companion object {
            const val SOURCE =
                "https://huggingface.co/Wismut/nym-pii-multilingual-small/resolve/" +
                    "4348999cd3c2e20c49615e9af7c6bbb45b64cd85/int8"
            val MODEL =
                Remote("model_int8.onnx", 138_730_982, "139006aea2cbd8e709d322f056232570de54661f624143be4893aaa387190286")
            val TOKENIZER =
                Remote("tokenizer.json", 12_389_891, "c299144e68dfec1dc536204a7ae3712710c5c6cade9269a83f5042250d47d8de")
        }
    }
