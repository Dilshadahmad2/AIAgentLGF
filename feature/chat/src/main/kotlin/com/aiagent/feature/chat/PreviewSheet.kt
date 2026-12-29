package com.aiagent.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aiagent.core.model.FoundName
import com.aiagent.core.model.MaskResult

/** Shows the exact text that will leave the phone, and lets the user hide something that was missed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PreviewSheet(
    /** Null while it is being worked out. */
    preview: MaskResult?,
    namesChecked: Boolean,
    onHideWord: (String) -> Unit,
    onShowName: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var word by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("What the AI will get", style = MaterialTheme.typography.titleLarge)
            if (preview == null) {
                Text("Looking for private details…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            if (!namesChecked) {
                Text("Names, companies and places are not checked. Look for them yourself.", color = MaterialTheme.colorScheme.error)
            }
            Text(
                highlight(preview.text, preview.items.map { it.token }),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
                        .padding(16.dp),
            )
            if (preview.items.isNotEmpty()) {
                Text("Hidden", style = MaterialTheme.typography.titleSmall)
                preview.items.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(item.value, Modifier.weight(1f))
                        Text(item.token, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (item.token.trim('[').substringBeforeLast('_') in FoundName.KINDS) {
                            TextButton(onClick = { onShowName(item.value) }) { Text("Don't hide") }
                        }
                    }
                }
            }
            Text("Something missed? Add it and it will always be hidden.", style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = word,
                    onValueChange = { word = it },
                    label = { Text("Name or phrase") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        onHideWord(word)
                        word = ""
                    },
                    enabled = word.isNotBlank(),
                ) { Text("Hide") }
            }
        }
    }
}
