package com.aiagent.feature.settings

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aiagent.core.model.Account
import com.aiagent.core.model.AiModel
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.AppSettings
import com.aiagent.core.model.StorageType
import com.aiagent.core.model.SyncState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onConnectStorage: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val local = state.local

    LaunchedEffect(local.error) {
        local.error?.let {
            snackbar.showSnackbar(it, withDismissAction = true)
            viewModel.dismissError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
    ) { padding ->
        val settings = state.settings ?: return@Scaffold
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            AiSection(settings, local, viewModel)
            HorizontalDivider()
            WordsSection(state.words, viewModel::addWord, viewModel::removeWord)
            HorizontalDivider()
            settings.account?.let {
                StorageSection(it, state.sync, local.signingOut, viewModel::syncNow, onConnectStorage, viewModel::askSignOut)
                if (it.type != StorageType.DEVICE) PasswordSection(viewModel::openVault)
            }
        }
    }

    local.vault?.let { VaultDialogs(it, state.settings?.account?.email.orEmpty(), local, viewModel) }

    local.confirmSignOut?.let { lost ->
        AlertDialog(
            onDismissRequest = viewModel::cancelSignOut,
            title = { Text("Sign out?") },
            text = {
                Text(
                    if (lost > 0) {
                        "$lost ${if (lost == 1) "change hasn't" else "changes haven't"} been uploaded and will be lost. " +
                            "Cancel and sync first to keep them."
                    } else {
                        "Your chats stay in your cloud account. You need your password or recovery code to open them again. " +
                            "This phone's copy and your saved API keys will be removed."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::signOut) { Text("Sign out", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelSignOut) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AiSection(
    settings: AppSettings,
    local: LocalState,
    viewModel: SettingsViewModel,
) {
    val provider = settings.provider
    var key by remember(provider) { mutableStateOf("") }
    var url by remember(provider, settings.customUrl) { mutableStateOf(settings.customUrl) }
    var pickingModel by remember { mutableStateOf(false) }
    val hasKey = provider in settings.providersWithKey
    val isCustom = provider == AiProvider.CUSTOM

    Section("AI") {
        AiProvider.entries.forEach { option ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(option == provider, role = Role.RadioButton) { viewModel.selectProvider(option) }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RadioButton(selected = option == provider, onClick = null)
                Text(option.label)
            }
        }
        if (isCustom) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Server address") },
                placeholder = { Text("http://192.168.1.10:11434/v1") },
                supportingText = { Text(provider.keyHelp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = key,
            onValueChange = { key = it },
            label = { Text(if (isCustom) "API key (if it needs one)" else "API key") },
            placeholder = { Text(if (hasKey) "Saved. Enter a new one to replace it" else "Paste your key") },
            supportingText = { Text(if (isCustom) "Stays on this phone." else "Get one at ${provider.keyHelp}. It stays on this phone.") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    viewModel.connect(provider, key, url)
                    key = ""
                    pickingModel = true
                },
                enabled = !local.loadingModels && if (isCustom) url.isNotBlank() else key.isNotBlank(),
            ) { Text("Save and check") }
            if (hasKey) TextButton(onClick = { viewModel.removeKey(provider) }) { Text("Remove key") }
        }
        if (hasKey || (isCustom && settings.customUrl.isNotBlank())) {
            OutlinedButton(
                onClick = {
                    pickingModel = true
                    viewModel.loadModels(provider)
                },
                enabled = !local.loadingModels,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(
                    when {
                        local.loadingModels -> "Loading models…"
                        settings.model != null -> "Model: ${settings.model}"
                        else -> "Choose a model"
                    },
                )
            }
        }
    }

    if (pickingModel && !local.loadingModels && local.modelsFor == provider) {
        ModelPicker(
            models = local.models,
            onPick = {
                viewModel.selectModel(provider, it.id)
                pickingModel = false
            },
            onDismiss = { pickingModel = false },
        )
    }
}

@Composable
private fun ModelPicker(
    models: List<AiModel>,
    onPick: (AiModel) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a model") },
        text = {
            if (models.isEmpty()) {
                Text("This account has no chat models available.")
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(models, key = { it.id }) { model ->
                        Text(
                            model.name,
                            Modifier
                                .fillMaxWidth()
                                .clickable { onPick(model) }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordsSection(
    words: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var word by remember { mutableStateOf("") }
    Section("Private words") {
        Text(
            "Names, companies or projects to hide from every AI. Emails, numbers and passwords are found automatically, " +
                "but names often aren't, so add the ones that matter.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
                    onAdd(word)
                    word = ""
                },
                enabled = word.isNotBlank(),
            ) { Text("Add") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            words.forEach { item ->
                InputChip(
                    selected = false,
                    onClick = { onRemove(item) },
                    label = { Text(item) },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = "Remove $item") },
                )
            }
        }
    }
}

@Composable
private fun StorageSection(
    account: Account,
    sync: SyncState,
    signingOut: Boolean,
    onSync: () -> Unit,
    onConnect: () -> Unit,
    onSignOut: () -> Unit,
) {
    Section("Chat storage") {
        Text(if (account.email.isBlank()) account.type.label else "${account.type.label}, ${account.email}")
        if (account.type == StorageType.DEVICE) {
            Text(
                "Chats are lost if you lose this phone or uninstall the app. Connect an account to back them up and use them elsewhere.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onConnect) { Text("Connect Google Drive or OneDrive") }
            return@Section
        }
        val failed = sync as? SyncState.Failed
        Text(
            when (sync) {
                SyncState.Idle -> "Waiting to sync"
                SyncState.Running -> "Syncing…"
                is SyncState.Done -> "Last synced at ${time(sync.at)}"
                is SyncState.Failed -> sync.message
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (failed?.needsSignIn == true) {
                Button(onClick = onConnect) { Text("Sign in again") }
            } else {
                OutlinedButton(onClick = onSync, enabled = sync != SyncState.Running) { Text("Sync now") }
            }
            TextButton(onClick = onSignOut, enabled = !signingOut) { Text(if (signingOut) "Signing out…" else "Sign out") }
        }
    }
}

@Composable
private fun time(at: Long): String =
    DateUtils.formatDateTime(androidx.compose.ui.platform.LocalContext.current, at, DateUtils.FORMAT_SHOW_TIME)

@Composable
internal fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        content()
    }
}
