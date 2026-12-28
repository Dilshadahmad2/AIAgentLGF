package com.aiagent.feature.auth

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.aiagent.core.designsystem.component.BackupEmailField
import com.aiagent.core.designsystem.component.FormColumn
import com.aiagent.core.designsystem.component.NO_RECOVERY_WARNING
import com.aiagent.core.designsystem.component.NewPasswordFields
import com.aiagent.core.designsystem.component.PasswordField
import com.aiagent.core.designsystem.component.RecoveryCodePanel
import com.aiagent.core.model.PasswordRules

/** The steps after login: choose or enter the password that locks the chats. */
@Composable
internal fun VaultScreen(
    state: AuthUiState,
    viewModel: AuthViewModel,
) {
    Surface(Modifier.fillMaxSize()) {
        key(state.page) {
            FormColumn(
                Modifier
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
            ) {
                when (val page = state.page) {
                    AuthPage.Choose -> Unit
                    is AuthPage.NewPassword -> NewPassword(page, state, viewModel::createPassword)
                    is AuthPage.SaveCode -> {
                        Title("Your recovery code")
                        RecoveryCodePanel(page.code, page.backupEmail, page.email, state.busy, viewModel::codeSaved)
                    }
                    is AuthPage.Unlock -> Unlock(page, state, viewModel::unlock, viewModel::forgot)
                    is AuthPage.Forgot -> Forgot(state, viewModel::recover)
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(
                    onClick = viewModel::back,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Back") }
            }
        }
    }
}

// Passwords are kept only in memory: `rememberSaveable` would write them to disk.
@Composable
private fun NewPassword(
    page: AuthPage.NewPassword,
    state: AuthUiState,
    onCreate: (String, String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var backup by remember { mutableStateOf("") }
    Title("Create a password")
    Text("It locks your chats before they go to ${page.email.ifBlank { "your cloud account" }}. You need it on every new phone.")
    NewPasswordFields(password, repeated, { password = it }, { repeated = it })
    BackupEmailField(backup, page.email) { backup = it }
    Warning()
    BigButton(
        if (state.busy) "Making your key…" else "Continue",
        enabled =
            !state.busy &&
                PasswordRules.problem(password, repeated) == null &&
                PasswordRules.backupEmailProblem(backup, page.email) == null,
    ) { onCreate(password, backup) }
}

@Composable
private fun Unlock(
    page: AuthPage.Unlock,
    state: AuthUiState,
    onUnlock: (String) -> Unit,
    onForgot: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    Title("Enter your password")
    Text(
        if (page.late) {
            "Another phone just set up this account. Enter the password you made there. " +
                "The recovery code shown on this phone is not used, so throw it away."
        } else {
            "The one you made for your chats in ${page.email.ifBlank { "this account" }}. It's not your Google or Microsoft password."
        },
    )
    PasswordField(password, { password = it }, "Password")
    BigButton(if (state.busy) "Unlocking…" else "Unlock", enabled = !state.busy && password.isNotEmpty()) { onUnlock(password) }
    TextButton(onClick = onForgot, enabled = !state.busy) { Text("Forgot password") }
}

@Composable
private fun Forgot(
    state: AuthUiState,
    onRecover: (String, String) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    Title("Set a new password")
    Text("Enter the recovery code you saved. Look for it in your backup email.")
    OutlinedTextField(
        value = code,
        onValueChange = { code = it },
        label = { Text("Recovery code") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
    NewPasswordFields(password, repeated, { password = it }, { repeated = it })
    Text("No code? You can also change the password in Settings on a phone that is still signed in.")
    Warning()
    BigButton(
        if (state.busy) "Checking…" else "Set password",
        enabled = !state.busy && code.isNotBlank() && PasswordRules.problem(password, repeated) == null,
    ) { onRecover(code, password) }
}

@Composable
private fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun Warning() {
    Text(NO_RECOVERY_WARNING, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

@Composable
private fun BigButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) { Text(text) }
}
