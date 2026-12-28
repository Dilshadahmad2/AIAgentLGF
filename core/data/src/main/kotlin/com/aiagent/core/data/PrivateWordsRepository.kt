package com.aiagent.core.data

import com.aiagent.core.data.sync.SyncScheduler
import com.aiagent.core.data.vault.DocumentStore
import com.aiagent.core.database.DocumentDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.GeneralSecurityException
import javax.inject.Inject

/** Names and phrases the user always wants hidden. Synced, so a new phone protects them too. */
class PrivateWordsRepository
    @Inject
    constructor(
        dao: DocumentDao,
        private val documents: DocumentStore,
        private val sync: SyncScheduler,
    ) {
        /** Fails rather than returning an empty list: sending with the words missing would leak them. */
        private val stored: Flow<List<String>> =
            dao.observe(DocumentStore.WORDS_ID).map { row -> row?.let { documents.words(it).words }.orEmpty() }

        val words: Flow<List<String>> =
            dao.observe(DocumentStore.WORDS_ID).map { row ->
                try {
                    row?.let { documents.words(it).words }.orEmpty()
                } catch (_: GeneralSecurityException) {
                    emptyList()
                }
            }

        suspend fun current(): List<String> = stored.first()

        suspend fun add(word: String) {
            val clean = word.trim()
            val existing = current()
            if (clean.isEmpty() || existing.any { it.equals(clean, ignoreCase = true) }) return
            documents.saveWords(existing + clean)
            sync.request()
        }

        suspend fun remove(word: String) {
            documents.saveWords(current() - word)
            sync.request()
        }
    }
