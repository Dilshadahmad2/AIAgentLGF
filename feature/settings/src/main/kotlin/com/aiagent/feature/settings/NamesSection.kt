package com.aiagent.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.aiagent.core.designsystem.component.NameModelStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NamesSection(
    state: WordsState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onHide: (String) -> Unit,
) {
    Section("Names, companies and places") {
        NameModelStatus(state.nameModel, onDownload, onCancel)
        Text(
            "It can miss some, above all in mixed Hindi-English. Check the lock line before you send something private.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.shown.isNotEmpty()) {
            // Taking a name off this list makes it a private word, so older messages hide it again too.
            Text("You chose to show these. Tap one to always hide it.", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.shown.forEach { name ->
                    InputChip(
                        selected = false,
                        onClick = { onHide(name) },
                        label = { Text(name) },
                        trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Hide $name") },
                    )
                }
            }
        }
    }
}
