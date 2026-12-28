package com.aiagent.core.data

import com.aiagent.core.data.sync.SyncScheduler
import com.aiagent.core.data.vault.DocumentStore
import com.aiagent.core.data.vault.WordList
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
        private val stored: Flow<WordList> =
            dao.observe(DocumentStore.WORDS_ID).map { row -> row?.let { documents.words(it) } ?: WordList() }

        private val readable: Flow<WordList> =
            dao.observe(DocumentStore.WORDS_ID).map { row ->
                try {
                    row?.let { documents.words(it) } ?: WordList()
                } catch (_: GeneralSecurityException) {
                    WordList()
                }
            }

        val words: Flow<List<String>> = readable.map { it.words }

        /** Names the user wants the AI to see. */
        val shown: Flow<List<String>> = readable.map { it.shown }

        internal suspend fun current(): WordList = stored.first()

        /** Always hide [word], also if it was shown before. */
        suspend fun add(word: String) {
            val clean = word.trim()
            if (clean.isEmpty()) return
            change { list ->
                val known = list.words.any { it.equals(clean, ignoreCase = true) }
                list.copy(words = if (known) list.words else list.words + clean, shown = list.shown.without(clean))
            }
        }

        suspend fun remove(word: String) = change { it.copy(words = it.words - word) }

        /** Stop hiding a name the model found. */
        suspend fun show(name: String) = change { it.copy(shown = it.shown.without(name) + name) }

        private fun List<String>.without(word: String) = filterNot { it.equals(word, ignoreCase = true) }

        private suspend fun change(block: (WordList) -> WordList) {
            documents.updateWords(block)
            sync.request()
        }
    }
