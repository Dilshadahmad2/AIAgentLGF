package com.aiagent.core.names

import com.aiagent.core.model.FoundName

internal class TextPart(
    val start: Int,
    val text: String,
)

internal object TextParts {
    /** Recall matters more than precision here, so the bar is low. The value is from the model's own page. */
    private const val SURE = 0.25f

    /** For the copy with capital letters, which makes more words look like names. */
    private const val SURE_IN_COPY = 0.8f
    private const val PART_SIZE = 600
    private const val MAX_PART = 4_000
    private val WORD = Regex("""[\p{L}\p{M}\p{N}]+(?:['’][\p{L}\p{M}\p{N}]+)*""")
    private val LINE = Regex("""[^\n]+""")
    private val JOINS = setOf(" ", "-", ".", ". ", " & ")

    private class Hit(
        val start: Int,
        val end: Int,
        val kind: Kind,
    )

    /** Parts end at line breaks, so editing one paragraph leaves the others unchanged and already checked. */
    fun split(text: String): List<TextPart> {
        val parts = mutableListOf<TextPart>()
        var start = 0
        var index = 0
        while (index < text.length) {
            val size = index - start
            val lineEnd = text[index] == '\n'
            val blankLine = lineEnd && text.getOrNull(index + 1) == '\n'
            val space = text[index] == ' '
            if ((lineEnd && (blankLine || size >= PART_SIZE)) || (space && size >= MAX_PART)) {
                parts += TextPart(start, text.substring(start, index + 1))
                start = index + 1
            }
            index++
        }
        if (start < text.length) parts += TextPart(start, text.substring(start))
        return parts.filter { it.text.isNotBlank() }
    }

    suspend fun names(
        text: String,
        model: NameModel,
    ): List<FoundName> {
        val hits = hits(text, model.score(text), SURE).associateByTo(sortedMapOf()) { it.start }
        capitalized(text)?.let { copy ->
            hits(copy, model.score(copy), SURE_IN_COPY).forEach { hit ->
                // Lines that weren't changed were already judged above.
                if (text[hit.start] != copy[hit.start]) hits.putIfAbsent(hit.start, hit)
            }
        }
        return join(text, hits.values.filter { text.substring(it.start, it.end).lowercase() !in EVERYDAY_WORDS })
    }

    /** Whole words with a high enough score in any of their pieces. */
    private fun hits(
        text: String,
        scores: Scores,
        sure: Float,
    ): List<Hit> {
        val pieces = scores.pieces
        var first = 0
        return WORD
            .findAll(text)
            .mapNotNull { word ->
                val start = word.range.first
                val end = word.range.last + 1
                while (first < pieces.size && pieces.ends[first] <= start) first++
                val best = FloatArray(Kind.entries.size)
                var index = first
                while (index < pieces.size && pieces.starts[index] < end) {
                    for (kind in best.indices) best[kind] = maxOf(best[kind], scores.values[index][kind])
                    index++
                }
                val top = best.indices.maxBy { best[it] }
                val letters = word.value.count { it.isLetter() }
                if (letters > 0 && end - start > 1 && best[top] >= sure) Hit(start, end, Kind.entries[top]) else null
            }.toList()
    }

    /**
     * The model misses many names typed in small letters, like "call rahul". For lines without any capital letter
     * it also gets a copy where each word starts with one. Null if there is no such line.
     */
    private fun capitalized(text: String): String? {
        val copy = StringBuilder(text)
        LINE.findAll(text).forEach { line ->
            if (line.value.any { it.isUpperCase() }) return@forEach
            WORD.findAll(line.value).forEach { word ->
                val at = line.range.first + word.range.first
                if (text[at] in 'a'..'z') copy[at] = text[at].uppercaseChar()
            }
        }
        return copy.toString().takeIf { it != text }
    }

    /** "Asha" + "Verma" become one name. */
    private fun join(
        text: String,
        hits: List<Hit>,
    ): List<FoundName> {
        val names = mutableListOf<FoundName>()
        hits.forEach { hit ->
            val last = names.lastOrNull()
            if (last != null && last.kind == hit.kind.name && text.substring(last.end, hit.start) in JOINS) {
                names[names.lastIndex] = FoundName(last.start, hit.end, last.kind)
            } else {
                names += FoundName(hit.start, hit.end, hit.kind.name)
            }
        }
        return names
    }

    /** Common English and Hindi words that casual typing makes look like names. */
    private val EVERYDAY_WORDS =
        (
            "a an and are as at be but by can do for from good hello help hey hi how i if in is it me morning my no not of " +
                "off office ok okay on or our please pls sir madam so thank thanks that the this to today tomorrow was we " +
                "what when where which who why will with yes you your bank company invoice message meeting number bro " +
                "aa aai aaj aap aapka aapko aata aaya aayega aayenge ab abhi acha achha agar aise andar apna apne apni aur " +
                "baad baat bahar bahut banana banao batao bhai bhej bhi bola bolna bolo bolta chahiye chal cho " +
                "de dena di didi diya do dono dost ek gaya ghar gaye gayi hai hain haan har ho hoga hogi hoon hu hua hum " +
                "humara hun ja jab jaise jana jao ji jo ka kaam kab kaha kahan kahani kaisa kaise kaisi kal kar karna karo karta " +
                "karte karti kaun ke ki kitna kitne ko koi kuch kya kyon kyu kyun le lekin liye log mahine main mat mausam " +
                "mein mera mere meri mujhe na nahi nahin ne nhi pe par paisa paise pata phir raha rahe rahega rahi sab " +
                "sakta sakte sakti samjhao se sirf suna tak tarah tha the theek thi thoda tum tumhara unka uska uske usko wala " +
                "wale wali wo woh yaar yahan yeh ye"
        ).split(' ').toSet()
}
