package com.aiagent.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aiagent.core.designsystem.theme.AppTheme
import com.aiagent.core.model.ChatMessage
import com.aiagent.core.model.MaskResult
import com.aiagent.core.model.NameModelState
import com.aiagent.core.model.Role
import kotlinx.coroutines.launch

private val FILE_TYPES =
    arrayOf("image/*", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")

@Composable
fun ChatRoute(
    onOpenSettings: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val files by viewModel.files.collectAsStateWithLifecycle()
    val latest by viewModel.preview.collectAsStateWithLifecycle()
    val nameModel by viewModel.nameModel.collectAsStateWithLifecycle()
    val askNames by viewModel.askNames.collectAsStateWithLifecycle()
    // Null while the current draft is still being checked. An older result must not pass for this one.
    val preview =
        latest?.takeIf { it.conversationId == state.conversationId && it.text == draft && it.files == files.ready }?.mask
    val history by viewModel.history.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showPreview by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { viewModel.attach(it) }

    LaunchedEffect(files.toCheck, files.reading) {
        if (files.toCheck && files.reading == 0) {
            showPreview = true
            viewModel.checkShown()
        }
    }

    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissError()
        }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                HistoryDrawer(
                    history = history,
                    currentId = state.conversationId,
                    account = state.settings.account,
                    syncState = syncState,
                    onOpen = {
                        viewModel.open(it)
                        scope.launch { drawer.close() }
                    },
                    onNew = {
                        viewModel.newChat()
                        scope.launch { drawer.close() }
                    },
                    onDelete = viewModel::delete,
                    onOpenSettings = {
                        scope.launch { drawer.close() }
                        onOpenSettings()
                    },
                )
            }
        },
    ) {
        ChatScreen(
            state = state,
            draft = draft,
            files = files,
            preview = preview,
            nameModel = nameModel,
            onDownloadNames = viewModel::downloadNames,
            onCancelNames = viewModel::cancelNamesDownload,
            snackbar = snackbar,
            onDraftChange = viewModel::onDraftChange,
            onAttach = { picker.launch(FILE_TYPES) },
            onRemoveFile = viewModel::removeFile,
            onSend = viewModel::send,
            onStop = viewModel::stop,
            onRetry = viewModel::retry,
            onNewChat = viewModel::newChat,
            onOpenHistory = { scope.launch { drawer.open() } },
            onOpenSettings = onOpenSettings,
            onOpenPreview = { showPreview = true },
        )
    }

    if (showPreview && (draft.isNotBlank() || files.ready.isNotEmpty())) {
        PreviewSheet(
            preview,
            namesChecked = nameModel == NameModelState.Ready,
            onHideWord = viewModel::hideWord,
            onShowName = viewModel::showName,
            onDismiss = { showPreview = false },
        )
    }

    if (askNames != null) {
        NamesDialog(nameModel, viewModel::downloadNames, viewModel::sendAnyway, viewModel::dismissNames)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScreen(
    state: ChatUiState,
    draft: String,
    files: DraftFiles,
    preview: MaskResult?,
    nameModel: NameModelState,
    onDownloadNames: () -> Unit,
    onCancelNames: () -> Unit,
    snackbar: SnackbarHostState,
    onDraftChange: (String) -> Unit,
    onAttach: () -> Unit,
    onRemoveFile: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onRetry: () -> Unit,
    onNewChat: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPreview: () -> Unit,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenHistory) { Icon(Icons.Default.Menu, contentDescription = "Chat history") }
                },
                title = {
                    Column(
                        Modifier.clickable(onClickLabel = "Change AI", onClick = onOpenSettings).padding(vertical = 4.dp),
                    ) {
                        Text(state.settings.provider.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            state.settings.model ?: "Choose a model",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onNewChat) { Icon(Icons.Default.Create, contentDescription = "New chat") }
                },
            )
        },
        bottomBar = {
            Composer(
                nameModel = nameModel,
                onDownloadNames = onDownloadNames,
                onCancelNames = onCancelNames,
                draft = draft,
                files = files,
                preview = preview,
                replying = state.streaming != null,
                enabled = state.settings.readyToChat,
                onDraftChange = onDraftChange,
                onAttach = onAttach,
                onRemoveFile = onRemoveFile,
                onSend = onSend,
                onStop = onStop,
                onOpenPreview = onOpenPreview,
            )
        },
    ) { padding ->
        val messages = state.conversation?.messages.orEmpty()
        when {
            !state.loaded -> Unit
            messages.isEmpty() -> EmptyChat(state.settings.readyToChat, onOpenSettings, Modifier.padding(padding))
            else -> MessageList(state, messages, onRetry, padding)
        }
    }
}

@Composable
private fun MessageList(
    state: ChatUiState,
    messages: List<ChatMessage>,
    onRetry: () -> Unit,
    padding: PaddingValues,
) {
    val list = rememberLazyListState()
    val newestFirst = remember(messages) { messages.asReversed() }
    // Reversed layout keeps the latest text in view while a reply grows, unless the user scrolled up.
    LaunchedEffect(messages.last().id) { list.scrollToItem(0) }
    LazyColumn(
        state = list,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 12.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        state.streaming?.let { text ->
            item(key = "streaming") { StreamingReply(text) }
        }
        items(newestFirst, key = { it.id }) { message ->
            if (message.role == Role.USER) {
                UserMessage(message, state.conversation?.tokens.orEmpty())
            } else {
                val isLast = message.id == messages.last().id && state.streaming == null
                Reply(message, onRetry = onRetry.takeIf { isLast })
            }
        }
    }
}

@Composable
private fun EmptyChat(
    ready: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (ready) "What do you want to ask?" else "Connect an AI to start",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            if (ready) {
                "Names, emails, phone numbers, cards, IDs and passwords are swapped out before sending. " +
                    "Tap the lock line above the text box to check what the AI will see."
            } else {
                "Log in to OpenRouter once and pick from many AIs. No API key to copy."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        if (!ready) Button(onClick = onOpenSettings) { Text("Connect AI") }
    }
}

@Composable
private fun Composer(
    nameModel: NameModelState,
    onDownloadNames: () -> Unit,
    onCancelNames: () -> Unit,
    draft: String,
    files: DraftFiles,
    preview: MaskResult?,
    replying: Boolean,
    enabled: Boolean,
    onDraftChange: (String) -> Unit,
    onAttach: () -> Unit,
    onRemoveFile: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onOpenPreview: () -> Unit,
) {
    Column(
        Modifier
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (enabled) NamesBar(nameModel, onDownloadNames, onCancelNames)
        DraftFileList(files, onRemoveFile)
        val hasContent = draft.isNotBlank() || files.ready.isNotEmpty()
        if (hasContent) PrivacyLine(preview?.items?.size, onOpenPreview)
        Row(verticalAlignment = Alignment.Bottom) {
            IconButton(onClick = onAttach, enabled = enabled, modifier = Modifier.padding(bottom = 4.dp).size(48.dp)) {
                Icon(Icons.Default.Add, contentDescription = "Attach an image, PDF or Word file")
            }
            OutlinedTextField(
                value = draft,
                onValueChange = onDraftChange,
                enabled = enabled,
                placeholder = { Text("Message") },
                maxLines = 6,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            if (replying) {
                FilledIconButton(onClick = onStop, modifier = Modifier.padding(bottom = 4.dp).size(48.dp)) {
                    Box(
                        Modifier
                            .size(14.dp)
                            .background(MaterialTheme.colorScheme.onPrimary, RoundedCornerShape(3.dp)),
                    )
                }
            } else {
                FilledIconButton(
                    onClick = onSend,
                    enabled = enabled && hasContent && files.reading == 0,
                    modifier = Modifier.padding(bottom = 4.dp).size(48.dp),
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send") }
            }
        }
    }
}

@Composable
private fun PrivacyLine(
    count: Int?,
    onClick: () -> Unit,
) {
    val colors = AppTheme.protected
    val highlighted = count != null && count > 0
    val content = if (highlighted) colors.text else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(if (highlighted) colors.background else MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "See what the AI gets", onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            when (count) {
                null -> "Looking for private details…"
                0 -> "Nothing hidden"
                1 -> "1 detail hidden"
                else -> "$count details hidden"
            },
            color = content,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text("Check", color = content, style = MaterialTheme.typography.labelLarge)
    }
}
