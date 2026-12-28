package com.aiagent.core.data.sync

import com.aiagent.core.data.auth.CloudSession
import com.aiagent.core.data.auth.SignInNeededException
import com.aiagent.core.data.userMessage
import com.aiagent.core.data.vault.DocumentStore
import com.aiagent.core.database.DocumentDao
import com.aiagent.core.model.SyncState
import com.aiagent.core.network.cloud.CloudFile
import com.aiagent.core.network.cloud.CloudStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Two-way sync with the user's own cloud folder. Files there:
 * `vault.json` (the chat key, locked with the password), `c_<id>.enc` (an encrypted document), `d_<id>` (marks one as deleted).
 */
@Singleton
class SyncManager
    @Inject
    constructor(
        private val session: CloudSession,
        private val dao: DocumentDao,
        private val documents: DocumentStore,
        private val cloudVault: CloudVault,
    ) {
        private val mutex = Mutex()
        private val _state = MutableStateFlow<SyncState>(SyncState.Idle)
        val state: StateFlow<SyncState> = _state.asStateFlow()

        suspend fun sync(): SyncState =
            exclusive {
                val store = session.store() ?: return@exclusive SyncState.Idle.also { _state.value = it }
                _state.value = SyncState.Running
                val result =
                    try {
                        syncWith(store)
                        SyncState.Done(System.currentTimeMillis())
                    } catch (e: CancellationException) {
                        _state.value = SyncState.Idle
                        throw e
                    } catch (e: SignInNeededException) {
                        SyncState.Failed(e.message.orEmpty(), needsSignIn = true)
                    } catch (e: VaultReplacedException) {
                        SyncState.Failed(e.message.orEmpty(), needsSignIn = true)
                    } catch (e: DamagedVaultException) {
                        SyncState.Failed(e.message.orEmpty(), needsSignIn = true)
                    } catch (e: Exception) {
                        SyncState.Failed(e.userMessage())
                    }
                _state.value = result
                result
            }

        /** Runs [block] with no sync in progress. */
        suspend fun <T> exclusive(block: suspend () -> T): T = mutex.withLock { block() }

        fun reset() {
            _state.value = SyncState.Idle
        }

        internal suspend fun syncWith(store: CloudStore) {
            val files = store.list()
            // If the user wiped the app's cloud data, put everything this phone has back.
            cloudVault.check(store, files, onRestored = dao::markAllDirty)
            val remote = files.filter { it.name.startsWith(DOC) }.associateBy { it.name.removePrefix(DOC).removeSuffix(EXT) }
            val deleted = files.filter { it.name.startsWith(DELETED) }.map { it.name.removePrefix(DELETED) }.toMutableSet()

            pushDeletes(store, deleted)
            deleted.forEach { id ->
                documents.purge(id)
                remote[id]?.let { store.delete(it.id) }
            }
            pull(store, remote - deleted)
            push(store, remote - deleted)
        }

        private suspend fun pushDeletes(
            store: CloudStore,
            deleted: MutableSet<String>,
        ) = dao.deletedIds().forEach { id ->
            if (id !in deleted) store.create(DELETED + id, byteArrayOf(1))
            deleted += id
        }

        private suspend fun pull(
            store: CloudStore,
            remote: Map<String, CloudFile>,
        ) = remote.forEach { (id, file) ->
            if (dao.get(id)?.remoteRev == file.rev) return@forEach
            try {
                documents.import(id, file.id, file.rev, store.read(file.id))
            } catch (_: GeneralSecurityException) {
                // One damaged file shouldn't block the rest.
            } catch (_: SerializationException) {
                // Same.
            }
        }

        private suspend fun push(
            store: CloudStore,
            remote: Map<String, CloudFile>,
        ) = dao.dirtyIds().forEach { id ->
            val (content, updatedAt) = documents.export(id) ?: return@forEach
            val saved = remote[id]?.let { store.update(it, content) } ?: store.create(DOC + id + EXT, content)
            dao.markUploaded(id, saved.id, saved.rev, updatedAt)
        }

        private companion object {
            const val DOC = "c_"
            const val EXT = ".enc"
            const val DELETED = "d_"
        }
    }
