package com.aiagent.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aiagent.core.designsystem.component.BackupEmailField
import com.aiagent.core.designsystem.component.FormColumn
import com.aiagent.core.designsystem.component.NO_RECOVERY_WARNING
import com.aiagent.core.designsystem.component.NewPasswordFields
import com.aiagent.core.designsystem.component.RecoveryCodePanel
import com.aiagent.core.model.PasswordRules

@Composable
internal fun PasswordSection(onOpen: (VaultDialog) -> Unit) {
    Section("Password") {
        Text(NO_RECOVERY_WARNING, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { onOpen(VaultDialog.Password) }) { Text("Change password") }
            OutlinedButton(onClick = { onOpen(VaultDialog.BackupEmail) }) { Text("New recovery code") }
        }
    }
}

@Composable
internal fun VaultDialogs(
    dialog: VaultDialog,
    storageEmail: String,
    local: LocalState,
    viewModel: SettingsViewModel,
) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var backup by remember { mutableStateOf("") }
    val busy = local.savingVault

    AlertDialog(
        onDismissRequest = viewModel::closeVault,
        title = {
            Text(
                when (dialog) {
                    VaultDialog.Password -> "Change password"
                    VaultDialog.BackupEmail -> "New recovery code"
                    is VaultDialog.NewCode -> "Your new recovery code"
                    is VaultDialog.Done -> "Done"
                },
            )
        },
        text = {
            FormColumn(Modifier.verticalScroll(rememberScrollState())) {
                when (dialog) {
                    VaultDialog.Password -> NewPasswordFields(password, repeated, { password = it }, { repeated = it })
                    VaultDialog.BackupEmail -> {
                        Text("The old code stops working once you save the new one.")
                        BackupEmailField(backup, storageEmail) { backup = it }
                    }
                    is VaultDialog.NewCode ->
                        RecoveryCodePanel(dialog.code, dialog.backupEmail, storageEmail, busy) { viewModel.codeSaved(dialog.code) }
                    is VaultDialog.Done -> Text(dialog.message)
                }
                local.vaultError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            when (dialog) {
                VaultDialog.Password ->
                    TextButton(
                        onClick = { viewModel.changePassword(password) },
                        enabled = !busy && PasswordRules.problem(password, repeated) == null,
                    ) { Text(if (busy) "Saving…" else "Change") }
                VaultDialog.BackupEmail ->
                    TextButton(
                        onClick = { viewModel.makeCode(backup) },
                        enabled = PasswordRules.backupEmailProblem(backup, storageEmail) == null,
                    ) { Text("Make code") }
                is VaultDialog.NewCode -> Unit
                is VaultDialog.Done -> TextButton(onClick = viewModel::closeVault) { Text("Close") }
            }
        },
        dismissButton = {
            if (dialog !is VaultDialog.Done) TextButton(onClick = viewModel::closeVault, enabled = !busy) { Text("Cancel") }
        },
    )
}
