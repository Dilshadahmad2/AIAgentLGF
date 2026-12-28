package com.aiagent.feature.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aiagent.core.model.AiModel
import com.aiagent.core.model.AiProvider
import com.aiagent.core.model.AppSettings

@Composable
internal fun AiSection(
    settings: AppSettings,
    local: LocalState,
    viewModel: SettingsViewModel,
) {
    val provider = settings.provider
    val hasKey = provider in settings.providersWithKey
    var pickingModel by remember { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(provider != AiProvider.OPENROUTER) }
    var seenLogins by remember { mutableIntStateOf(local.connected) }

    LaunchedEffect(local.connected) {
        if (local.connected != seenLogins) pickingModel = true
        seenLogins = local.connected
    }

    Section("AI") {
        OpenRouter(settings, local, viewModel)
        if (provider == AiProvider.OPENROUTER && hasKey) {
            ModelButton(settings.model, local.loadingModels) {
                pickingModel = true
                viewModel.loadModels(provider)
            }
        }
        TextButton(onClick = { showAdvanced = !showAdvanced }) {
            Text(if (showAdvanced) "Hide advanced" else "Advanced: use your own API key or server")
        }
        if (showAdvanced) {
            AiProvider.entries.filter { it != AiProvider.OPENROUTER }.forEach { option ->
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
            if (provider != AiProvider.OPENROUTER) {
                KeyForm(provider, settings, local.loadingModels, viewModel) { pickingModel = true }
                if (hasKey || (provider == AiProvider.CUSTOM && settings.customUrl.isNotBlank())) {
                    ModelButton(settings.model, local.loadingModels) {
                        pickingModel = true
                        viewModel.loadModels(provider)
                    }
                }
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
private fun OpenRouter(
    settings: AppSettings,
    local: LocalState,
    viewModel: SettingsViewModel,
) {
    val connected = AiProvider.OPENROUTER in settings.providersWithKey
    Text(
        "OpenRouter gives you ChatGPT, Claude, Gemini and many more with one login. You pay with your own OpenRouter credits. " +
            "Your messages pass through OpenRouter to the AI you pick, after your private details are hidden.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (local.connecting) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Finish the login in your browser", Modifier.weight(1f))
            TextButton(onClick = viewModel::cancelConnect) { Text("Cancel") }
        }
        return
    }
    if (!connected) {
        Button(
            onClick = viewModel::connectOpenRouter,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Connect AI") }
        return
    }
    Text(if (settings.provider == AiProvider.OPENROUTER) "OpenRouter is connected." else "OpenRouter is connected but not in use.")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (settings.provider != AiProvider.OPENROUTER) {
            Button(onClick = { viewModel.selectProvider(AiProvider.OPENROUTER) }) { Text("Use OpenRouter") }
        }
        TextButton(onClick = { viewModel.removeKey(AiProvider.OPENROUTER) }) { Text("Disconnect") }
    }
    Text(
        "Disconnect removes the login from this phone. To cancel it fully, also delete the key at ${AiProvider.OPENROUTER.keyHelp}.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun KeyForm(
    provider: AiProvider,
    settings: AppSettings,
    loading: Boolean,
    viewModel: SettingsViewModel,
    onSaved: () -> Unit,
) {
    var key by remember(provider) { mutableStateOf("") }
    var url by remember(provider, settings.customUrl) { mutableStateOf(settings.customUrl) }
    val hasKey = provider in settings.providersWithKey
    val isCustom = provider == AiProvider.CUSTOM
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
                onSaved()
            },
            enabled = !loading && if (isCustom) url.isNotBlank() else key.isNotBlank(),
        ) { Text("Save and check") }
        if (hasKey) TextButton(onClick = { viewModel.removeKey(provider) }) { Text("Remove key") }
    }
}

@Composable
private fun ModelButton(
    model: String?,
    loading: Boolean,
    onClick: () -> Unit,
) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !loading) {
        Text(
            when {
                loading -> "Loading models…"
                model != null -> "Model: $model"
                else -> "Choose a model"
            },
        )
    }
}

@Composable
private fun ModelPicker(
    models: List<AiModel>,
    onPick: (AiModel) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val found =
        remember(models, query) {
            val words = query.trim().split(' ').filter { it.isNotEmpty() }
            models.distinctBy { it.id }.filter { model ->
                words.all { model.name.contains(it, ignoreCase = true) || model.id.contains(it, ignoreCase = true) }
            }
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose a model") },
        text = {
            if (models.isEmpty()) {
                Text("This account has no chat models available.")
            } else {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (found.isEmpty()) Text("No model matches.", Modifier.padding(vertical = 14.dp))
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(found, key = { it.id }) { model ->
                            Column(Modifier.fillMaxWidth().clickable { onPick(model) }.padding(vertical = 12.dp)) {
                                Text(model.name)
                                if (model.name != model.id) {
                                    Text(
                                        model.id,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
