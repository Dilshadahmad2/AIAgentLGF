package com.aiagent.core.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.aiagent.core.model.AttachedText
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

/** Text found in a file. [note] tells the user about anything that was left out. */
internal class FoundText(
    val kind: String,
    val text: String,
    val note: String? = null,
)

/** Turns a picked image, PDF or Word file into text. Everything happens on the phone. */
class FileReader
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val images: ImageText,
        private val pdfs: PdfText,
    ) {
        /** Throws an IOException with a readable message if there is nothing to use. */
        suspend fun read(uri: Uri): AttachedText =
            withContext(Dispatchers.IO) {
                val name = nameOf(uri)
                val bytes = load(uri, name)
                val found =
                    try {
                        when {
                            bytes.startsWith("%PDF") -> pdfs.read(bytes)
                            bytes.startsWith("PK") -> WordText.read(bytes)
                            bytes.startsWith("\u00D0\u00CF\u0011\u00E0") ->
                                throw IOException("Old Word files (.doc) can't be read. Save it as .docx first.")
                            else -> images.read(bytes)
                        }
                    } catch (_: OutOfMemoryError) {
                        throw IOException("$name is too big for this phone.")
                    }
                val text = tidy(found.text)
                if (text.isEmpty()) throw IOException("No text found in $name.")
                val cut = text.length > MAX_CHARS
                val notes = listOfNotNull(found.note, "Only the first part is used. The file is too long.".takeIf { cut })
                AttachedText(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    kind = found.kind,
                    text = if (cut) text.take(MAX_CHARS) else text,
                    note = notes.joinToString(" ").ifEmpty { null },
                )
            }

        private fun nameOf(uri: Uri): String =
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            } catch (_: RuntimeException) {
                // Some file apps don't answer. The name is only for display.
                null
            } ?: "File"

        private fun load(
            uri: Uri,
            name: String,
        ): ByteArray {
            val stream =
                try {
                    context.contentResolver.openInputStream(uri)
                } catch (_: SecurityException) {
                    null
                } ?: throw IOException("Can't open $name.")
            return stream.use { it.readAtMost(MAX_BYTES) } ?: throw IOException("$name is too big. The limit is 30 MB.")
        }

        private fun ByteArray.startsWith(magic: String) =
            size >= magic.length && magic.indices.all { this[it] == magic[it].code.toByte() }

        private fun tidy(text: String) =
            text
                .replace("\r\n", "\n")
                .replace('\u0000', ' ')
                .replace(Regex("[ \\t]+\\n"), "\n")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()

        private companion object {
            const val MAX_BYTES = 30 * 1024 * 1024
            const val MAX_CHARS = 60_000
        }
    }
