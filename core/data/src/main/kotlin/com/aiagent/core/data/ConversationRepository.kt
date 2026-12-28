package com.aiagent.core.data

import com.aiagent.core.data.sync.SyncScheduler
import com.aiagent.core.data.vault.DocumentStore
import com.aiagent.core.data.vault.Vault
import com.aiagent.core.database.DocumentDao
import com.aiagent.core.model.Conversation
import com.aiagent.core.model.ConversationSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.security.GeneralSecurityException
import javax.inject.Inject

class ConversationRepository
    @Inject
    constructor(
        private val dao: DocumentDao,
        private val documents: DocumentStore,
        private val vault: Vault,
        private val sync: SyncScheduler,
    ) {
        /** Newest first. */
        val summaries: Flow<List<ConversationSummary>> =
            dao
                .headers()
                .map { rows ->
                    rows.filter { it.id != DocumentStore.WORDS_ID }.mapNotNull { row ->
                        readable { vault.open(row.header, DocumentStore.headerContext(row.id)) }
                            ?.let { ConversationSummary(row.id, it, row.updatedAt) }
                    }
                }.flowOn(Dispatchers.Default)

        fun conversation(id: String): Flow<Conversation?> =
            dao
                .observe(id)
                .map { row -> row?.let { readable { documents.conversation(it) } } }
                .flowOn(Dispatchers.Default)

        suspend fun delete(id: String) {
            documents.delete(id)
            sync.request()
        }

        /** Null during sign-out, when the key is gone moments before the rows are. */
        private inline fun <T> readable(block: () -> T): T? =
            try {
                block()
            } catch (_: GeneralSecurityException) {
                null
            }
    }
