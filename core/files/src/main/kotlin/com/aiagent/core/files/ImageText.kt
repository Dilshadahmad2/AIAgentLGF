package com.aiagent.core.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.tasks.await
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Reads text in pictures with the model bundled in the app. It knows both Devanagari and Latin letters. */
@Singleton
class ImageText
    @Inject
    constructor() {
        private val recognizer by lazy { TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build()) }

        internal suspend fun read(bytes: ByteArray): FoundText {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            if (size.outWidth <= 0) throw IOException("This file type can't be read. Use an image, PDF or .docx file.")
            var sample = 1
            while (maxOf(size.outWidth, size.outHeight) / sample > MAX_SIDE) sample *= 2
            val bitmap =
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                    ?: throw IOException("This image can't be read.")
            return try {
                FoundText("image", recognize(bitmap, rotation(bytes)))
            } finally {
                bitmap.recycle()
            }
        }

        internal suspend fun recognize(
            bitmap: Bitmap,
            rotation: Int = 0,
        ): String =
            try {
                recognizer.process(InputImage.fromBitmap(bitmap, rotation)).await().text
            } catch (_: MlKitException) {
                throw IOException("Reading the text in the picture failed. Try again.")
            }

        private fun rotation(bytes: ByteArray): Int =
            try {
                when (
                    ExifInterface(ByteArrayInputStream(bytes))
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } catch (_: IOException) {
                0
            }

        private companion object {
            const val MAX_SIDE = 4096
        }
    }
