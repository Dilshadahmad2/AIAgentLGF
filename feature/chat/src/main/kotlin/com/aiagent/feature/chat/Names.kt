package com.aiagent.feature.chat

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aiagent.core.designsystem.component.NAME_MODEL_SIZE
import com.aiagent.core.designsystem.component.NameModelStatus
import com.aiagent.core.model.NameModelState

/** Stays above the text box until names can be hidden. */
@Composable
internal fun NamesBar(
    state: NameModelState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    if (state != NameModelState.Ready) NameModelStatus(state, onDownload, onCancel, Modifier.padding(start = 14.dp, bottom = 4.dp))
}

/** Asks before anything is sent without the name check. */
@Composable
internal fun NamesDialog(
    state: NameModelState,
    onDownload: () -> Unit,
    onSendAnyway: () -> Unit,
    onDismiss: () -> Unit,
) {
    val downloading = state is NameModelState.Downloading
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Names are not hidden") },
        text = {
            Text(
                when (state) {
                    is NameModelState.Failed -> "${state.message} "
                    is NameModelState.Downloading -> "The name finder is still downloading. "
                    else -> "The app needs one download ($NAME_MODEL_SIZE) to find names, companies and places. "
                } + "If you send now, the AI may see them. Emails, numbers and your private words are still hidden. " +
                    "If you choose to send anyway, the app won't ask again until you close it.",
            )
        },
        confirmButton = {
            if (downloading) {
                TextButton(onClick = onDismiss) { Text("Wait") }
            } else {
                TextButton(onClick = onDownload) { Text("Download") }
            }
        },
        dismissButton = {
            TextButton(onClick = onSendAnyway) { Text("Send anyway", color = MaterialTheme.colorScheme.error) }
        },
    )
}
