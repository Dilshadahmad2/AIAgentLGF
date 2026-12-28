package com.aiagent.core.data.vault

import com.aiagent.core.database.DocumentDao
import com.aiagent.core.database.DocumentEntity
import com.aiagent.core.model.Conversation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class WordList(
    val words: List<String> = emptyList(),
    /** Names the model finds but the user wants the AI to see. */
    val shown: List<String> = emptyList(),
    val updatedAt: Long = 0,
)

/** Encrypted storage for chats and the private word list. The only place that reads or writes them. */
@Singleton
class DocumentStore
    @Inject
    constructor(
        private val dao: DocumentDao,
        private val vault: Vault,
    ) {
        /** Guards read-modify-write, so a sync can't overwrite a message being added. */
        private val mutex = Mutex()

        internal suspend fun conversation(row: DocumentEntity): Conversation = json.decodeFromString(vault.open(row.payload, row.id))

        internal suspend fun words(row: DocumentEntity): WordList = json.decodeFromString(vault.open(row.payload, row.id))

        suspend fun conversation(id: String): Conversation? = live(id)?.let { conversation(it) }

        suspend fun updateConversation(
            id: String,
            change: suspend (Conversation?) -> Conversation?,
        ): Conversation? =
            mutex.withLock {
                val row = dao.get(id)
                // Deleted while a reply was still arriving: don't bring it back.
                if (row?.deleted == true) return@withLock null
                val next = change(row?.let { conversation(it) }) ?: return@withLock null
                val stamped = next.copy(updatedAt = nextTimestamp(row))
                write(row, stamped, dirty = true)
                stamped
            }

        internal suspend fun updateWords(change: (WordList) -> WordList) =
            mutex.withLock {
                val row = dao.get(WORDS_ID)
                val current = row?.let { words(it) } ?: WordList()
                val next = change(current)
                if (next != current) write(row, next.copy(updatedAt = nextTimestamp(row)), dirty = true)
            }

        suspend fun delete(id: String) = mutex.withLock { dao.markDeleted(id) }

        suspend fun purge(id: String) = mutex.withLock { dao.purge(id) }

        /** Switches to another account key and moves everything on this phone under it. */
        suspend fun changeKey(key: ByteArray) =
            mutex.withLock {
                // Only one old key is remembered, so nothing may still depend on the one before it.
                if (vault.hasKey()) sealAllAgain()
                vault.setKey(key)
                sealAllAgain()
            }

        private suspend fun sealAllAgain() =
            dao.liveIds().forEach { id ->
                val row = live(id) ?: return@forEach
                try {
                    val header = vault.open(row.header, headerContext(id))
                    val payload = vault.open(row.payload, id)
                    dao.replaceSealed(id, vault.seal(header, headerContext(id)), vault.seal(payload, id))
                } catch (_: GeneralSecurityException) {
                    // Already unreadable. Nothing to save.
                }
            }

        // region Sync

        /** Encrypted copy for upload, always under the current account key. */
        suspend fun export(id: String): Pair<ByteArray, Long>? {
            val row = live(id) ?: return null
            return vault.seal(vault.open(row.payload, id), id) to row.updatedAt
        }

        /** Merges a file from the cloud into the local copy. */
        suspend fun import(
            id: String,
            remoteId: String,
            rev: String,
            sealed: ByteArray,
        ) = mutex.withLock {
            val plain = vault.open(sealed, id)
            val row = dao.get(id)
            if (row?.deleted == true) return@withLock
            val base =
                DocumentEntity(id, EMPTY, EMPTY, row?.updatedAt ?: 0, remoteId = remoteId, remoteRev = rev)
            if (id == WORDS_ID) {
                val remote = json.decodeFromString<WordList>(plain)
                val local = row?.takeIf { it.dirty }?.let { words(it) }
                val keepLocal = local != null && local.updatedAt > remote.updatedAt
                write(base, if (keepLocal) local!! else remote, dirty = keepLocal)
            } else {
                val remote = json.decodeFromString<Conversation>(plain)
                val local = row?.takeIf { it.dirty }?.let { conversation(it) }
                if (local == null) write(base, remote, dirty = false) else write(base, merge(local, remote), dirty = true)
            }
        }

        // endregion

        private suspend fun live(id: String) = dao.get(id)?.takeUnless { it.deleted }

        /** Both devices changed the chat: keep every message. */
        private fun merge(
            local: Conversation,
            remote: Conversation,
        ): Conversation {
            // The two sides may have used one placeholder for different values. Masking always starts from
            // the real text again, so the local map can win; `sentText` is only a record. The names that drop
            // out of the map must be found again.
            val conflict = remote.tokens.any { (token, value) -> token in local.tokens && local.tokens[token] != value }
            val messages =
                (remote.messages + local.messages)
                    .associateBy { it.id }
                    .values
                    .sortedBy { it.createdAt }
                    .map { if (conflict) it.copy(namesChecked = false) else it }
            return local.copy(
                messages = messages,
                tokens = remote.tokens + local.tokens,
                updatedAt = maxOf(local.updatedAt, remote.updatedAt) + 1,
            )
        }

        private suspend fun write(
            row: DocumentEntity?,
            value: Conversation,
            dirty: Boolean,
        ) = write(row, value.id, value.title, json.encodeToString(value), value.updatedAt, dirty)

        private suspend fun write(
            row: DocumentEntity?,
            value: WordList,
            dirty: Boolean,
        ) = write(row, WORDS_ID, "", json.encodeToString(value), value.updatedAt, dirty)

        private suspend fun write(
            row: DocumentEntity?,
            id: String,
            title: String,
            payload: String,
            updatedAt: Long,
            dirty: Boolean,
        ) = dao.upsert(
            DocumentEntity(
                id = id,
                header = vault.seal(title, headerContext(id)),
                payload = vault.seal(payload, id),
                updatedAt = updatedAt,
                remoteId = row?.remoteId,
                remoteRev = row?.remoteRev,
                dirty = dirty,
            ),
        )

        private fun nextTimestamp(row: DocumentEntity?) = maxOf(System.currentTimeMillis(), (row?.updatedAt ?: 0) + 1)

        internal companion object {
            const val WORDS_ID = "private-words"
            private val EMPTY = ByteArray(0)
            private val json = Json { ignoreUnknownKeys = true }

            fun headerContext(id: String) = "$id/title"
        }
    }
