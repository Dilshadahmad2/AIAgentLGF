package com.aiagent.core.data

import com.aiagent.core.model.MaskResult
import com.aiagent.core.model.NameModelState
import com.aiagent.core.names.NameFinder
import com.aiagent.core.privacy.PrivacyMasker
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** The one step that all text goes through before it may leave the phone: private words, patterns and names. */
class TextMasker
    @Inject
    constructor(
        private val words: PrivateWordsRepository,
        private val names: NameFinder,
    ) {
        val nameModel: StateFlow<NameModelState> = names.state

        fun downloadNameModel() = names.download()

        fun cancelNameModelDownload() = names.cancelDownload()

        /** Finds names ahead of time. The result is remembered, so masking right after is quick. */
        internal suspend fun prepare(text: String) {
            names.find(text)
        }

        /** Throws if names can't be checked, unless [findNames] is false. */
        internal suspend fun mask(
            text: String,
            tokens: Map<String, String>,
            findNames: Boolean,
        ): MaskResult {
            val list = words.current()
            val found = if (findNames) names.find(text) else emptyList()
            return PrivacyMasker.mask(text, tokens, list.words, found, list.shown)
        }
    }
