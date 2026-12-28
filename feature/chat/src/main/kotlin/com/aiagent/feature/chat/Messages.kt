package com.aiagent.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import com.aiagent.core.designsystem.theme.AppTheme
import com.aiagent.core.model.ChatMessage

@Composable
internal fun UserMessage(
    message: ChatMessage,
    tokens: Map<String, String>,
) {
    var showSent by rememberSaveable(message.id) { mutableStateOf(false) }
    val sent = message.sentText
    val hasHidden = sent != null && sent != message.text
    val showingSent = showSent && sent != null
    val showing = if (showSent && sent != null) sent else message.text
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        message.files.forEach { FileLabel(it.name) }
        if (showing.isNotBlank()) SelectionContainer {
            Text(
                highlight(showing, if (showSent) tokens.keys else tokens.values),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier =
                    Modifier
                        .widthIn(max = 320.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                        // Text from files can be very long.
                        .then(if (showingSent) Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        if (hasHidden) {
            TextButton(onClick = { showSent = !showSent }) {
                Text(if (showSent) "Show my message" else "Show what the AI got")
            }
        }
    }
}

@Suppress("DEPRECATION") // The suspend replacement adds nothing for plain text.
@Composable
internal fun Reply(
    message: ChatMessage,
    onRetry: (() -> Unit)?,
) {
    val clipboard = LocalClipboardManager.current
    Column(Modifier.fillMaxWidth()) {
        if (message.text.isNotBlank()) SelectionContainer { MarkdownText(message.text) }
        message.error?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Row {
            if (message.text.isNotBlank()) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(message.text)) }) { Text("Copy") }
            }
            if (onRetry != null) TextButton(onClick = onRetry) { Text("Try again") }
        }
    }
}

@Composable
internal fun StreamingReply(text: String) {
    if (text.isBlank()) {
        Text("Thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        MarkdownText(text)
    }
}

/** Marks every occurrence of [values] with the "hidden from the AI" colour. */
@Composable
internal fun highlight(
    text: String,
    values: Collection<String>,
): AnnotatedString {
    val colors = AppTheme.protected
    return remember(text, values, colors) {
        buildAnnotatedString {
            append(text)
            val style = SpanStyle(background = colors.background, color = colors.text)
            values.filter { it.isNotEmpty() }.forEach { value ->
                var start = text.indexOf(value, ignoreCase = true)
                while (start >= 0) {
                    addStyle(style, start, start + value.length)
                    start = text.indexOf(value, start + value.length, ignoreCase = true)
                }
            }
        }
    }
}
