package com.aiagent.core.files

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** Reads a .docx file, which is a zip of XML parts. Pictures inside it are not read. */
internal object WordText {
    private const val MAIN = "word/document.xml"
    private const val MAX_XML = 40 * 1024 * 1024
    private val OTHER_PARTS = Regex("word/(?:header|footer|footnotes|endnotes)[0-9]*\\.xml")

    fun read(bytes: ByteArray): FoundText {
        val parts = sortedMapOf<String, String>()
        var hasPictures = false
        var room = MAX_XML
        try {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name.startsWith("word/media/")) hasPictures = true
                    if (entry.name != MAIN && !OTHER_PARTS.matches(entry.name)) continue
                    // A small zip can hide a huge file.
                    val xml = zip.readAtMost(room) ?: throw IOException("This Word file is too big.")
                    room -= xml.size
                    parts[entry.name] = text(xml)
                }
            }
        } catch (_: ZipException) {
            throw IOException("This file is damaged and can't be read.")
        } catch (_: XmlPullParserException) {
            throw IOException("This Word file is damaged and can't be read.")
        }
        val main = parts.remove(MAIN) ?: throw IOException("This file type can't be read. Use an image, PDF or .docx file.")
        return FoundText(
            kind = "Word",
            text = (listOf(main) + parts.values).filter { it.isNotBlank() }.joinToString("\n\n"),
            note = "Pictures inside the file are not read.".takeIf { hasPictures },
        )
    }

    private fun text(xml: ByteArray): String {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(xml.inputStream(), null)
        val out = StringBuilder()
        var inText = false
        while (true) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> return out.toString()
                XmlPullParser.START_TAG ->
                    when (parser.name) {
                        "t" -> inText = true
                        "tab" -> out.append('\t')
                        "br", "cr" -> out.append('\n')
                        "noBreakHyphen" -> out.append('-')
                        // The same text again, for old versions of Word.
                        "Fallback" -> skip(parser)
                    }
                XmlPullParser.END_TAG ->
                    when (parser.name) {
                        "t" -> inText = false
                        "p" -> out.append('\n')
                    }
                XmlPullParser.TEXT -> if (inText) out.append(parser.text)
            }
        }
    }

    private fun skip(parser: XmlPullParser) {
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }
}
