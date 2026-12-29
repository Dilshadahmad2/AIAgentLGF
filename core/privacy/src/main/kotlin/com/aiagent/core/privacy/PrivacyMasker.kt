package com.aiagent.core.privacy

import com.aiagent.core.model.FoundName
import com.aiagent.core.model.MaskResult
import com.aiagent.core.model.ProtectedItem

/**
 * Swaps sensitive values for placeholders such as `[EMAIL_1]` before text leaves the phone, and swaps
 * them back in replies. Runs fully offline. The same value keeps the same placeholder within a chat,
 * so the AI can still follow who or what is meant.
 *
 * Patterns find structured data. [FoundName]s from the on-device model add names, companies and places. Anything
 * neither recognises is NOT hidden. It prefers hiding too much.
 */
object PrivacyMasker {
    private class Span(
        val start: Int,
        val end: Int,
        val kind: String,
    )

    fun mask(
        text: String,
        tokens: Map<String, String> = emptyMap(),
        privateWords: List<String> = emptyList(),
        names: List<FoundName> = emptyList(),
        /** Names the user chose to show. Private words still win. */
        shown: List<String> = emptyList(),
    ): MaskResult {
        // Same length as text, so spans line up. Makes non-Latin digits visible to the patterns.
        val scan = String(CharArray(text.length) { asciiDigit(text[it]) })
        val oneLine = scan.replace('\n', ' ')
        val taken = mutableListOf<Span>()

        val showing = shown.mapTo(HashSet()) { sameValue(it) }

        fun mayShow(
            kind: String,
            value: String,
        ) = kind in FoundName.KINDS && sameValue(value) in showing

        fun take(span: Span) {
            if (mayShow(span.kind, text.substring(span.start, span.end))) return
            if (span.end > span.start && taken.none { span.start < it.end && it.start < span.end }) taken += span
        }

        privateWords
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }
            .forEach { word -> wordRegex(word).findAll(text).forEach { take(it.range.toSpan("PRIVATE")) } }
        // Structured data goes before known values, so a known short value can't split a longer secret.
        Detectors.all.forEach { detector ->
            val wrapped = if (detector.wraps) detector.regex.findAll(oneLine) else emptySequence()
            (detector.regex.findAll(scan) + wrapped).forEach { match ->
                val group = match.groups[detector.group] ?: return@forEach
                if (detector.accept(group.value)) take(group.range.toSpan(detector.kind))
            }
        }
        // Before known values, so a known "Asha" can't leave "Verma" of a new "Asha Verma" readable.
        names.forEach { name ->
            if (!mayShow(name.kind, text.substring(name.start, name.end))) {
                uncovered(text, name, taken.map { it.start until it.end }).forEach { take(it.toSpan(name.kind)) }
            }
        }
        tokens.entries
            .sortedByDescending { it.value.length }
            .forEach { (token, value) ->
                val kind = token.trim('[', ']').substringBeforeLast('_')
                wordRegex(value).findAll(text).forEach { take(it.range.toSpan(kind)) }
            }

        val allTokens = LinkedHashMap(tokens)
        val byValue = tokens.entries.associateTo(HashMap()) { sameValue(it.value) to it.key }
        val used = LinkedHashMap<String, ProtectedItem>()
        val out = StringBuilder()
        var position = 0
        taken.sortedBy { it.start }.forEach { span ->
            val value = text.substring(span.start, span.end)
            val token =
                byValue.getOrPut(sameValue(value)) {
                    nextToken(span.kind, allTokens.keys).also { allTokens[it] = value }
                }
            used[token] = ProtectedItem(token, value)
            out.append(text, position, span.start).append(token)
            position = span.end
        }
        out.append(text, position, text.length)
        return MaskResult(out.toString(), allTokens, used.values.toList())
    }

    fun restore(
        text: String,
        tokens: Map<String, String>,
    ): String = TOKEN.replace(text) { match -> tokens["[${match.groupValues[1]}]"] ?: match.value }

    /** For text still streaming in: hides a placeholder that has only half arrived. */
    fun restorePartial(
        text: String,
        tokens: Map<String, String>,
    ): String = restore(HALF_TOKEN.replace(text, ""), tokens)

    /** The words of [name] that no other rule has taken yet. */
    private fun uncovered(
        text: String,
        name: FoundName,
        taken: List<IntRange>,
    ): List<IntRange> {
        val left = mutableListOf<IntRange>()
        var start = -1
        for (index in name.start..name.end) {
            val free = index < name.end && taken.none { index in it }
            if (free && start < 0) start = index
            if (!free && start >= 0) {
                left += start until index
                start = -1
            }
        }
        return left.mapNotNull { range ->
            val first = range.firstOrNull { text[it].isLetterOrDigit() } ?: return@mapNotNull null
            val last = range.last { !text[it].isWhitespace() && text[it] !in ".-&" }
            first..last
        }
    }

    private fun nextToken(
        kind: String,
        existing: Set<String>,
    ): String {
        var index = 1
        while ("[${kind}_$index]" in existing) index++
        return "[${kind}_$index]"
    }

    private fun sameValue(value: String) = value.lowercase().replace(SPACES, " ")

    /** Any space may also be a line break, as in text from files. */
    private fun wordRegex(value: String): Regex {
        val words = value.trim().split(SPACES).joinToString("\\s+") { Regex.escape(it) }
        return Regex("(?<![\\p{L}\\p{N}])$words(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
    }

    private fun asciiDigit(char: Char): Char = if (char > '9' && char.isDigit()) '0' + char.digitToInt() else char

    private fun IntRange.toSpan(kind: String) = Span(first, last + 1, kind)

    private val SPACES = Regex("\\s+")

    // Models sometimes escape the brackets as markdown.
    private val TOKEN = Regex("""\\?\[([A-Z]+_[0-9]+)\\?\]""")
    private val HALF_TOKEN = Regex("""\\?\[[A-Z]*(_[0-9]*)?\\?$""")
}
