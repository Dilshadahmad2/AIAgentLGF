package com.aiagent.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

internal sealed interface Block {
    data class Paragraph(
        val text: String,
    ) : Block

    data class Heading(
        val text: String,
    ) : Block

    data class Bullet(
        val marker: String,
        val text: String,
        val depth: Int,
    ) : Block

    data class Code(
        val text: String,
    ) : Block
}

/**
 * The markdown AIs use most. Links and images stay plain text on purpose: loading or opening one could
 * carry a restored private value to another site.
 */
@Composable
internal fun MarkdownText(text: String) {
    val blocks = remember(text) { parseBlocks(text) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEach { block ->
            when (block) {
                is Block.Paragraph -> Text(inline(block.text))
                is Block.Heading ->
                    Text(inline(block.text), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                is Block.Bullet ->
                    Row(Modifier.padding(start = (block.depth * 16).dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(block.marker)
                        Text(inline(block.text))
                    }
                is Block.Code ->
                    Text(
                        block.text,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                                .horizontalScroll(rememberScrollState())
                                .padding(14.dp),
                    )
            }
        }
    }
}

private val HEADING = Regex("""^#{1,6}\s+(.*)$""")
private val BULLET = Regex("""^(\s*)([-*+]|\d+[.)])\s+(.*)$""")
private val INLINE = Regex("""`([^`\n]+)`|\*\*(.+?)\*\*""")

internal fun parseBlocks(text: String): List<Block> {
    val blocks = mutableListOf<Block>()
    val paragraph = mutableListOf<String>()
    var code: MutableList<String>? = null

    fun flush() {
        if (paragraph.isNotEmpty()) blocks += Block.Paragraph(paragraph.joinToString("\n"))
        paragraph.clear()
    }
    text.lines().forEach { line ->
        val openCode = code
        val heading = HEADING.find(line)
        val bullet = BULLET.find(line)
        when {
            line.trimStart().startsWith("```") -> {
                flush()
                if (openCode != null) blocks += Block.Code(openCode.joinToString("\n"))
                code = if (openCode == null) mutableListOf() else null
            }
            openCode != null -> openCode += line
            line.isBlank() -> flush()
            heading != null -> {
                flush()
                blocks += Block.Heading(heading.groupValues[1])
            }
            bullet != null -> {
                flush()
                val (indent, marker, content) = bullet.destructured
                blocks += Block.Bullet(if (marker[0].isDigit()) marker else "•", content, indent.length / 2)
            }
            else -> paragraph += line
        }
    }
    flush()
    code?.let { blocks += Block.Code(it.joinToString("\n")) }
    return blocks
}

private fun inline(text: String): AnnotatedString =
    buildAnnotatedString {
        var position = 0
        INLINE.findAll(text).forEach { match ->
            append(text.substring(position, match.range.first))
            val code = match.groups[1]
            if (code != null) {
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code.value) }
            } else {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(match.groupValues[2]) }
            }
            position = match.range.last + 1
        }
        append(text.substring(position))
    }
