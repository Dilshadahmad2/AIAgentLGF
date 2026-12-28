package com.aiagent.core.names

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.nio.LongBuffer
import kotlin.math.exp

/** How sure the model is that each piece of text is a name, company or place. */
internal class Scores(
    val pieces: Pieces,
    /** One row per piece, in the order of [Kind]. */
    val values: Array<FloatArray>,
)

/** [labels] are the model's own classes, see its `config.json`. Each has a "begins" and an "inside" form. */
internal enum class Kind(
    vararg val labels: Int,
) {
    NAME(35, 36, 67, 68),
    COMPANY(11, 12),
    PLACE(9, 10, 13, 14, 61, 62, 63, 64, 65, 66),
}

/** The loaded model. Uses about 180 MB of memory, so it is closed when idle. */
internal class NameModel(
    files: ModelFiles,
) : Closeable {
    private val words = WordPieces.load(files.words)
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession =
        OrtSession.SessionOptions().use { options ->
            // Less memory for a little less speed.
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
            options.setCPUArenaAllocator(false)
            options.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
            environment.createSession(files.model.path, options)
        }

    suspend fun score(text: String): Scores {
        val pieces = words.split(text)
        val values = Array(pieces.size) { FloatArray(Kind.entries.size) }
        var start = 0
        while (start < pieces.size) {
            currentCoroutineContext().ensureActive()
            val end = minOf(start + WINDOW, pieces.size)
            scoreWindow(pieces.ids, start, end, values)
            if (end == pieces.size) break
            // Windows overlap, so words at an edge are also seen with what follows.
            start = end - OVERLAP
        }
        return Scores(pieces, values)
    }

    private fun scoreWindow(
        ids: IntArray,
        start: Int,
        end: Int,
        values: Array<FloatArray>,
    ) {
        val length = end - start + 2
        val input = LongArray(length) { index -> if (index == 0) BEGIN else if (index == length - 1) END else ids[start + index - 1].toLong() }
        val shape = longArrayOf(1, length.toLong())
        OnnxTensor.createTensor(environment, LongBuffer.wrap(input), shape).use { tokens ->
            OnnxTensor.createTensor(environment, LongBuffer.wrap(LongArray(length) { 1 }), shape).use { mask ->
                session.run(mapOf("input_ids" to tokens, "attention_mask" to mask)).use { result ->
                    val output = result.get(0) as OnnxTensor
                    val all = output.floatBuffer
                    check(all.remaining() == length * LABELS) { "Unexpected model output" }
                    val row = FloatArray(LABELS)
                    for (index in start until end) {
                        all.position((index - start + 1) * LABELS)
                        all.get(row)
                        addScores(row, values[index])
                    }
                }
            }
        }
    }

    private fun addScores(
        row: FloatArray,
        into: FloatArray,
    ) {
        val top = row.max()
        var total = 0f
        for (index in row.indices) {
            row[index] = exp(row[index] - top)
            total += row[index]
        }
        Kind.entries.forEach { kind ->
            val share = kind.labels.sumOf { row[it].toDouble() }.toFloat() / total
            into[kind.ordinal] = maxOf(into[kind.ordinal], share)
        }
    }

    override fun close() = session.close()

    private companion object {
        const val LABELS = 81
        const val BEGIN = 2L
        const val END = 1L
        const val WINDOW = 254
        const val OVERLAP = 64
    }
}
