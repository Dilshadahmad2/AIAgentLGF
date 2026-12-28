package com.aiagent.feature.auth

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aiagent.core.data.auth.SignInStep
import com.aiagent.core.designsystem.theme.AppTheme
import com.aiagent.core.model.StorageType

/** @param onBack null on first launch, where there is nothing to go back to. */
@Composable
fun AuthRoute(
    onDone: () -> Unit,
    onBack: (() -> Unit)?,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val screen =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { viewModel.returned(it.data) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { viewModel.returned(it.data) }

    LaunchedEffect(state.launch) {
        when (val step = state.launch) {
            is SignInStep.OpenScreen -> screen.launch(step.intent)
            is SignInStep.OpenPicker -> picker.launch(IntentSenderRequest.Builder(step.sender).build())
            else -> return@LaunchedEffect
        }
        viewModel.launched()
    }
    LaunchedEffect(state.done) { if (state.done) onDone() }

    BackHandler(enabled = state.page != AuthPage.Choose, onBack = viewModel::back)
    if (state.page == AuthPage.Choose) {
        AuthScreen(state, onChoose = viewModel::choose, onBack = onBack)
    } else {
        VaultScreen(state, viewModel)
    }
}

@Composable
private fun AuthScreen(
    state: AuthUiState,
    onChoose: (StorageType) -> Unit,
    onBack: (() -> Unit)?,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            Text("Ask any AI.\nKeep your details.", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(24.dp))
            Example()
            Spacer(Modifier.height(32.dp))
            Text("Where should your chats be kept?", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "They're locked with your password and saved in your own account. Sign in with the same account and " +
                    "password on another phone to get them back.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
            }
            val enabled = state.connecting == null
            Button(
                onClick = { onChoose(StorageType.GOOGLE_DRIVE) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Label("Continue with Google Drive", state.connecting == StorageType.GOOGLE_DRIVE) }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { onChoose(StorageType.ONEDRIVE) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Label("Continue with OneDrive", state.connecting == StorageType.ONEDRIVE) }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { if (onBack != null) onBack() else onChoose(StorageType.DEVICE) },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text(if (onBack != null) "Not now" else "Keep them on this phone only") }
        }
    }
}

@Composable
private fun Label(
    text: String,
    busy: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(if (busy) "Connecting…" else text)
    }
}

/** Shows the core idea instead of describing it. */
@Composable
private fun Example() {
    val mark = SpanStyle(background = AppTheme.protected.background, color = AppTheme.protected.text)
    Column(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(20.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Caption("You type")
        Text(
            buildAnnotatedString {
                append("Write to ")
                withStyle(mark) { append("asha@mail.com") }
                append(" about card ")
                withStyle(mark) { append("4111 1111 1111 1111") }
            },
        )
        Spacer(Modifier.height(8.dp))
        Caption("The AI gets")
        Text(
            buildAnnotatedString {
                append("Write to ")
                withStyle(mark) { append("[EMAIL_1]") }
                append(" about card ")
                withStyle(mark) { append("[CARD_1]") }
            },
        )
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
