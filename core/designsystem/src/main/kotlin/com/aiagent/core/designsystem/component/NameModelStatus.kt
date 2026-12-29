package com.aiagent.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aiagent.core.model.NameModelState

const val NAME_MODEL_SIZE = "151 MB"

/** Says whether names are being hidden, with the button that fits. */
@Composable
fun NameModelStatus(
    state: NameModelState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            when (state) {
                NameModelState.Ready -> "Names, companies and places are found on this phone."
                NameModelState.Missing -> "Names are not hidden yet. The app needs one download ($NAME_MODEL_SIZE)."
                is NameModelState.Downloading -> "Getting the name finder: ${state.percent}%"
                is NameModelState.Failed -> "Names are not hidden. ${state.message}"
            },
            style = MaterialTheme.typography.bodyMedium,
            color =
                when (state) {
                    NameModelState.Missing, is NameModelState.Failed -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            modifier = Modifier.weight(1f),
        )
        when (state) {
            NameModelState.Ready -> Unit
            NameModelState.Missing -> TextButton(onClick = onDownload) { Text("Download") }
            is NameModelState.Downloading -> TextButton(onClick = onCancel) { Text("Cancel") }
            is NameModelState.Failed -> TextButton(onClick = onDownload) { Text("Download again") }
        }
    }
}
