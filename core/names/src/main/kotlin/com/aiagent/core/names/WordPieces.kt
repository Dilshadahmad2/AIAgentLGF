package com.aiagent.core.names

import android.util.JsonReader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

/** Token ids, and which characters of the text each one covers. */
internal class Pieces(
    val ids: IntArray,
    val starts: IntArray,
    val ends: IntArray,
) {
    val size get() = ids.size
}

/**
 * Cuts text into the pieces the model knows. The model's word list is ordered, so joining the neighbours whose
 * result comes first in the list gives the same pieces as its full list of merge rules.
 */
internal class WordPieces(
    private val vocabulary: Map<String, Int>,
) {
    private class Piece(
        val text: String,
        val start: Int,
        val end: Int,
    )

    fun split(text: String): Pieces {
        val pieces = mutableListOf<Piece>()
        var position = 0
        while (position < text.length) {
            position = if (text[position] == '\n') lineBreaks(text, position, pieces) else word(text, position, pieces)
        }
        val ids = ArrayList<Int>(pieces.size)
        val spans = ArrayList<Piece>(pieces.size)
        pieces.forEach { piece ->
            val known = vocabulary[piece.text]
            if (known != null) {
                ids += known
                spans += piece
            } else {
                // Unknown signs are spelled out byte by byte.
                piece.text.toByteArray().forEach { byte ->
                    ids += vocabulary["<0x%02X>".format(byte.toInt() and 0xFF)] ?: UNKNOWN
                    spans += piece
                }
            }
        }
        return Pieces(
            ids.toIntArray(),
            IntArray(spans.size) { spans[it].start },
            IntArray(spans.size) { spans[it].end },
        )
    }

    private fun lineBreaks(
        text: String,
        start: Int,
        out: MutableList<Piece>,
    ): Int {
        var end = start
        while (end < text.length && text[end] == '\n' && end - start < MAX_BREAKS) end++
        out += Piece(text.substring(start, end), start, end)
        return end
    }

    /** One word with the space before it. Very long runs are cut, or joining them would take too long. */
    private fun word(
        text: String,
        start: Int,
        out: MutableList<Piece>,
    ): Int {
        val body = if (text[start] == ' ') start + 1 else start
        val parts = mutableListOf(Piece(SPACE, start, body))
        var end = body
        while (end < text.length && text[end] != ' ' && text[end] != '\n' && parts.size < MAX_WORD) {
            val next = end + Character.charCount(text.codePointAt(end))
            parts += Piece(text.substring(end, next), end, next)
            end = next
        }
        while (parts.size > 1) {
            var best = Int.MAX_VALUE
            var at = -1
            for (index in 0 until parts.size - 1) {
                val rank = vocabulary[parts[index].text + parts[index + 1].text] ?: continue
                if (rank < best) {
                    best = rank
                    at = index
                }
            }
            if (at < 0) break
            val left = parts[at]
            val right = parts.removeAt(at + 1)
            parts[at] = Piece(left.text + right.text, left.start, right.end)
        }
        out += parts
        return end
    }

    companion object {
        private const val SPACE = "\u2581"
        private const val UNKNOWN = 3
        private const val MAX_BREAKS = 31
        private const val MAX_WORD = 100

        /** Keeps only the word list from the model's `tokenizer.json`, in a form that loads fast. */
        fun convert(
            tokenizer: File,
            target: File,
        ) {
            val words = readWords(tokenizer)
            DataOutputStream(target.outputStream().buffered()).use { out ->
                out.writeInt(words.size)
                words.forEach { (word, id) ->
                    out.writeUTF(word)
                    out.writeInt(id)
                }
            }
        }

        fun load(file: File): WordPieces =
            DataInputStream(file.inputStream().buffered(1 shl 16)).use { input ->
                val count = input.readInt()
                if (count !in 1..1_000_000) throw IOException("Bad word list")
                val words = HashMap<String, Int>(count * 4 / 3 + 1)
                repeat(count) { words[input.readUTF()] = input.readInt() }
                WordPieces(words)
            }

        private fun readWords(tokenizer: File): Map<String, Int> {
            JsonReader(tokenizer.bufferedReader()).use { reader ->
                reader.beginObject()
                while (reader.hasNext()) {
                    if (reader.nextName() != "model") {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    while (reader.hasNext()) {
                        if (reader.nextName() != "vocab") {
                            reader.skipValue()
                            continue
                        }
                        val words = LinkedHashMap<String, Int>()
                        reader.beginObject()
                        while (reader.hasNext()) words[reader.nextName()] = reader.nextInt()
                        return words
                    }
                }
            }
            throw IOException("No word list in the model files")
        }
    }
}
