package com.aiagent.core.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import javax.inject.Inject

/** Takes the text stored in a PDF. Pages without usable text, like scans, are read as pictures. */
class PdfText
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val images: ImageText,
    ) {
        internal suspend fun read(bytes: ByteArray): FoundText {
            val (stored, total) = storedText(bytes)
            val pages = stored.toMutableList()
            val scans = pages.indices.filter { !isUsable(pages[it]) }
            if (scans.isNotEmpty()) {
                withRenderer(bytes) { renderer ->
                    scans.filter { it < renderer.pageCount }.forEach { index ->
                        currentCoroutineContext().ensureActive()
                        val seen = readPicture(renderer, index)
                        // Keep a short stored text if the picture shows nothing better.
                        if (seen.length > pages[index].trim().length) pages[index] = seen
                    }
                }
            }
            val note = "Only the first $MAX_PAGES of $total pages are used.".takeIf { total > MAX_PAGES }
            return FoundText("PDF", pages.joinToString("\n\n"), note)
        }

        private suspend fun storedText(bytes: ByteArray): Pair<List<String>, Int> {
            PDFBoxResourceLoader.init(context)
            val document =
                try {
                    PDDocument.load(bytes)
                } catch (_: InvalidPasswordException) {
                    throw IOException("This PDF is locked with a password. Remove it first.")
                } catch (_: IOException) {
                    throw IOException("This PDF is damaged and can't be read.")
                }
            return document.use {
                val pages =
                    (1..minOf(it.numberOfPages, MAX_PAGES)).map { page ->
                        currentCoroutineContext().ensureActive()
                        try {
                            PDFTextStripper()
                                .apply {
                                    sortByPosition = true
                                    startPage = page
                                    endPage = page
                                }.getText(it)
                        } catch (_: IOException) {
                            ""
                        } catch (_: RuntimeException) {
                            // Odd fonts can trip the parser. The page is read as a picture instead.
                            ""
                        }
                    }
                pages to it.numberOfPages
            }
        }

        /** Scans have no text or a few stray letters. Fonts without a letter table give unreadable signs. */
        private fun isUsable(text: String): Boolean {
            val visible = text.filterNot { it.isWhitespace() }
            val broken = visible.count { it == '\uFFFD' || it in '\uE000'..'\uF8FF' || it.isISOControl() }
            return visible.length >= MIN_CHARS && broken * 10 < visible.length
        }

        private suspend fun withRenderer(
            bytes: ByteArray,
            block: suspend (PdfRenderer) -> Unit,
        ) {
            val file = File.createTempFile("scan", null, context.cacheDir)
            // PdfRenderer needs a real file. It is deleted while still open, so no copy stays on the phone.
            val descriptor =
                try {
                    file.writeBytes(bytes)
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                } finally {
                    file.delete()
                }
            descriptor.use {
                val renderer =
                    try {
                        PdfRenderer(it)
                    } catch (_: SecurityException) {
                        throw IOException("This PDF is locked with a password. Remove it first.")
                    }
                renderer.use { open -> block(open) }
            }
        }

        private suspend fun readPicture(
            renderer: PdfRenderer,
            index: Int,
        ): String {
            val bitmap =
                renderer.openPage(index).use { page ->
                    val scale = LONG_SIDE.toFloat() / maxOf(page.width, page.height, 1)
                    val width = (page.width * scale).toInt().coerceAtLeast(MIN_SIDE)
                    val height = (page.height * scale).toInt().coerceAtLeast(MIN_SIDE)
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            return try {
                images.recognize(bitmap)
            } finally {
                bitmap.recycle()
            }
        }

        private companion object {
            const val MAX_PAGES = 50
            const val MIN_CHARS = 20
            const val LONG_SIDE = 2400
            const val MIN_SIDE = 32
        }
    }
