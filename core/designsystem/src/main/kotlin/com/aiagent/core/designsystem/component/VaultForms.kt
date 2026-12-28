package com.aiagent.core.designsystem.component

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aiagent.core.model.PasswordRules

const val NO_RECOVERY_WARNING =
    "We can't reset your password. If you lose the password, the recovery code and every signed-in phone, " +
        "your chats are gone for good."

@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    isError: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        supportingText = supporting?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        modifier = modifier.fillMaxWidth(),
    )
}

/** A new password, typed twice. */
@Composable
fun NewPasswordFields(
    password: String,
    repeated: String,
    onPasswordChange: (String) -> Unit,
    onRepeatedChange: (String) -> Unit,
) {
    val problem = PasswordRules.problem(password, repeated)
    val tooShort = password.length < PasswordRules.MIN_LENGTH
    PasswordField(
        password,
        onPasswordChange,
        "New password",
        supporting = "At least ${PasswordRules.MIN_LENGTH} characters",
    )
    PasswordField(
        repeated,
        onRepeatedChange,
        "Type it again",
        supporting = problem.takeIf { !tooShort && repeated.isNotEmpty() },
        isError = !tooShort && repeated.isNotEmpty() && problem != null,
    )
}

@Composable
fun BackupEmailField(
    email: String,
    storageEmail: String,
    onEmailChange: (String) -> Unit,
) {
    val problem = PasswordRules.backupEmailProblem(email, storageEmail).takeIf { '@' in email && '.' in email.substringAfter('@') }
    OutlinedTextField(
        value = email,
        onValueChange = onEmailChange,
        label = { Text("Backup email") },
        supportingText = { Text(problem ?: "We'll help you send the recovery code there. Not the account that keeps your chats.") },
        isError = problem != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Shows a new recovery code. Going on needs the user to say it is saved. */
@Composable
fun RecoveryCodePanel(
    code: String,
    backupEmail: String,
    storageEmail: String,
    busy: Boolean,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    var saved by remember(code) { mutableStateOf(false) }
    var noMailApp by remember { mutableStateOf(false) }

    Text("If you forget your password, this code lets you set a new one. Keep it somewhere safe. We won't show it again.")
    Text(
        code,
        style = MaterialTheme.typography.titleLarge,
        fontFamily = FontFamily.Monospace,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
                .padding(20.dp),
    )
    Button(
        onClick = { noMailApp = !context.sendMail(backupEmail, code) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text("Email it to $backupEmail") }
    OutlinedButton(
        onClick = { context.copySecret(code) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text("Copy") }
    if (noMailApp) {
        Text("No email app found. Copy the code instead.", color = MaterialTheme.colorScheme.error)
    }
    Text(
        "Your email app keeps a copy in the Sent folder. Send it from an account other than " +
            "${storageEmail.ifBlank { "the one that keeps your chats" }}. If you can't, delete the sent email and empty the trash. " +
            "Anyone with that account and this code can read your chats.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
        Modifier.fillMaxWidth().toggleable(saved, role = Role.Checkbox) { saved = it }.heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = saved, onCheckedChange = null)
        Text("I saved the code")
    }
    Button(
        onClick = onSaved,
        enabled = saved && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) { Text(if (busy) "Saving…" else "Continue") }
}

/** Spacing for the forms above. */
@Composable
fun FormColumn(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) { content() }
}

private fun Context.sendMail(
    to: String,
    code: String,
): Boolean {
    val subject = Uri.encode("AI Agent recovery code")
    val body = Uri.encode("My AI Agent recovery code:\n\n$code\n\nIt sets a new password if I forget mine. Keep it private.")
    val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Uri.encode(to.trim(), "@")}?subject=$subject&body=$body"))
    return try {
        startActivity(mail)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun Context.copySecret(text: String) {
    val clip = ClipData.newPlainText("Recovery code", text)
    // Hides it from the clipboard preview on Android 13 and later. The named constant needs API 33.
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
