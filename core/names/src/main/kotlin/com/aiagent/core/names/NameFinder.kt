package com.aiagent.core.names

import ai.onnxruntime.OrtException
import com.aiagent.core.model.FoundName
import com.aiagent.core.model.NameModelState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Names can't be checked. The user must decide before anything is sent. */
class NamesUnavailableException :
    IOException("Names, companies and places can't be checked right now.")

/** Finds names, companies and places in text, fully on the phone. */
@Singleton
class NameFinder
    @Inject
    internal constructor(
        private val files: ModelFiles,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val mutex = Mutex()
        private val _state =
            MutableStateFlow(if (files.present) NameModelState.Ready else NameModelState.Missing)
        private var model: NameModel? = null
        private var closing: Job? = null
        private var downloading: Job? = null

        /** Text already looked at in this run of the app. Never written to disk. */
        private val seen =
            object : LinkedHashMap<String, List<FoundName>>(64, 0.75f, true) {
                override fun removeEldestEntry(eldest: Map.Entry<String, List<FoundName>>) = size > MAX_SEEN
            }

        val state: StateFlow<NameModelState> = _state.asStateFlow()

        fun download() {
            val previous = downloading
            if (previous?.isActive == true || _state.value == NameModelState.Ready) return
            _state.value = NameModelState.Downloading(0)
            downloading =
                scope.launch {
                    try {
                        // A cancelled download may still be writing to the same file.
                        previous?.join()
                        _state.value = NameModelState.Downloading(0)
                        if (reload()) {
                            _state.value = NameModelState.Ready
                            return@launch
                        }
                        files.download { _state.value = NameModelState.Downloading(it) }
                        _state.value = NameModelState.Ready
                    } catch (e: CancellationException) {
                        _state.value = NameModelState.Missing
                        throw e
                    } catch (e: IOException) {
                        _state.value = NameModelState.Failed(e.message ?: "The download failed.")
                    } catch (_: RuntimeException) {
                        _state.value = NameModelState.Failed("The downloaded files can't be used.")
                    }
                }
        }

        /** The files may be fine and the phone was only short of memory. If they don't load now, they are deleted. */
        private suspend fun reload(): Boolean =
            mutex.withLock {
                closeModel()
                if (!files.present) return@withLock false
                try {
                    model = NameModel(files)
                    closeWhenIdle()
                    true
                } catch (e: OutOfMemoryError) {
                    throw IOException("There is not enough free memory. Close other apps and try again.", e)
                } catch (e: LinkageError) {
                    throw IOException("Finding names doesn't work on this phone.", e)
                } catch (_: Exception) {
                    files.delete()
                    false
                }
            }

        fun cancelDownload() {
            downloading?.cancel()
        }

        /** Throws [NamesUnavailableException] if the model isn't there or doesn't work. Never returns a partial result. */
        suspend fun find(text: String): List<FoundName> =
            withContext(Dispatchers.Default) {
                TextParts.split(text).flatMap { part ->
                    val found = seenOrNew(part.text)
                    found.map { FoundName(it.start + part.start, it.end + part.start, it.kind) }
                }
            }

        private suspend fun seenOrNew(text: String): List<FoundName> =
            mutex.withLock {
                if (_state.value != NameModelState.Ready) throw NamesUnavailableException()
                seen[text]?.let { return@withLock it }
                try {
                    val model = model ?: NameModel(files).also { model = it }
                    TextParts.names(text, model).also { seen[text] = it }
                } catch (e: OrtException) {
                    throw broken(e)
                } catch (e: IOException) {
                    throw broken(e)
                } catch (e: LinkageError) {
                    throw broken(e)
                } catch (e: OutOfMemoryError) {
                    throw broken(e)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    throw broken(e)
                } finally {
                    closeWhenIdle()
                }
            }

        private fun broken(cause: Throwable): NamesUnavailableException {
            closeModel()
            _state.value = NameModelState.Failed("Finding names doesn't work on this phone right now.")
            return NamesUnavailableException().apply { initCause(cause) }
        }

        private fun closeWhenIdle() {
            closing?.cancel()
            closing =
                scope.launch {
                    delay(IDLE_MS)
                    mutex.withLock { closeModel() }
                }
        }

        private fun closeModel() {
            runCatching { model?.close() }
            model = null
        }

        private companion object {
            const val MAX_SEEN = 1_000
            const val IDLE_MS = 2 * 60 * 1000L
        }
    }
