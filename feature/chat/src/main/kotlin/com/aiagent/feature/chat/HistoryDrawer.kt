package com.aiagent.feature.chat

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aiagent.core.model.Account
import com.aiagent.core.model.ConversationSummary
import com.aiagent.core.model.StorageType
import com.aiagent.core.model.SyncState

@Composable
internal fun HistoryDrawer(
    history: List<ConversationSummary>,
    currentId: String,
    account: Account?,
    syncState: SyncState,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onDelete: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<ConversationSummary?>(null) }
    val shown = remember(history, query) { history.filter { it.title.contains(query.trim(), ignoreCase = true) } }

    Column(Modifier.fillMaxHeight().padding(12.dp)) {
        NavigationDrawerItem(
            icon = { Icon(Icons.Default.Add, contentDescription = null) },
            label = { Text("New chat") },
            selected = false,
            onClick = onNew,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search chats") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        LazyColumn(Modifier.weight(1f)) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        if (history.isEmpty()) "Your chats will show up here." else "No chats match.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(shown, key = { it.id }) { chat ->
                NavigationDrawerItem(
                    label = {
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                DateUtils.getRelativeTimeSpanString(chat.updatedAt).toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    selected = chat.id == currentId,
                    onClick = { onOpen(chat.id) },
                    badge = {
                        IconButton(onClick = { deleting = chat }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete ${chat.title}")
                        }
                    },
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        NavigationDrawerItem(
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = {
                Column {
                    Text("Settings")
                    Text(
                        syncSummary(account, syncState),
                        style = MaterialTheme.typography.bodySmall,
                        color =
                            if (syncState is SyncState.Failed) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            },
            selected = false,
            onClick = onOpenSettings,
        )
    }

    deleting?.let { chat ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this chat?") },
            text = { Text("\"${chat.title}\" will be deleted from all your devices. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(chat.id)
                    deleting = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

private fun syncSummary(
    account: Account?,
    state: SyncState,
): String =
    when {
        account == null || account.type == StorageType.DEVICE -> "Saved on this phone only"
        state is SyncState.Running -> "Syncing with ${account.type.label}…"
        state is SyncState.Failed -> "Sync problem"
        else -> "Saved in ${account.type.label}"
    }
