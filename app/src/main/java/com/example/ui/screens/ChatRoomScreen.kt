package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.ChatMessageUi
import com.example.data.QuickReactionEmojis
import com.example.data.TypingState
import com.example.data.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorStatePanel
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatMessageTime
import com.example.ui.theme.MetaBubbleGradientEnd
import com.example.ui.theme.MetaBubbleGradientStart
import com.example.utils.ImageUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatRoomScreen(
    title: String,
    subtitle: String,
    photoUrl: String?,
    emojiOverride: String?,
    isDirectChat: Boolean,
    pinnedMessageText: String?,
    pinnedByName: String?,
    currentUserId: String,
    messagesState: UiState<List<ChatMessageUi>>,
    typingUsers: List<TypingState>,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onSendMessage: (
        text: String,
        imageBase64: String?,
        replyTo: ChatMessageUi?,
        pollQuestion: String?,
        pollOptions: List<String>
    ) -> Unit,
    onEditMessage: (messageId: String, newText: String) -> Unit,
    onDeleteMessage: (messageId: String) -> Unit,
    onToggleReaction: (message: ChatMessageUi, emoji: String) -> Unit,
    onVotePoll: (messageId: String, optionIndex: Int) -> Unit,
    onPinMessage: (text: String?) -> Unit,
    onTypingChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var composerText by remember { mutableStateOf("") }
    var pendingImageBase64 by remember { mutableStateOf<String?>(null) }
    var isCompressingPhoto by remember { mutableStateOf(false) }
    var replyTarget by remember { mutableStateOf<ChatMessageUi?>(null) }
    var editingTarget by remember { mutableStateOf<ChatMessageUi?>(null) }
    var selectedMessageSheet by remember { mutableStateOf<ChatMessageUi?>(null) }
    var showPollDialog by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var zoomImageBase64 by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            isCompressingPhoto = true
            scope.launch {
                pendingImageBase64 = ImageUtils.compressUriToBase64(context, uri)
                isCompressingPhoto = false
            }
        }
    }

    val allMessages = (messagesState as? UiState.Success)?.data.orEmpty()
    val visibleMessages = remember(allMessages, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) allMessages
        else allMessages.filter {
            it.text.lowercase().contains(q) ||
                it.senderName.lowercase().contains(q) ||
                (it.pollQuestion?.lowercase()?.contains(q) == true)
        }
    }

    LaunchedEffect(visibleMessages.size) {
        if (visibleMessages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(visibleMessages.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("chat_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        UserAvatar(
                            name = title,
                            photoUrl = photoUrl,
                            size = 40.dp,
                            online = if (isDirectChat) true else null,
                            emojiOverride = emojiOverride
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        },
                        modifier = Modifier.testTag("chat_search_toggle")
                    ) {
                        Icon(
                            imageVector = if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = "Search messages"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding()
        ) {
            AnimatedVisibility(visible = searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.search_messages_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("chat_in_room_search_input")
                )
            }

            if (!pinnedMessageText.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pinned by ${pinnedByName ?: "Member"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = pinnedMessageText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { onPinMessage(null) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Unpin message",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (messagesState) {
                    is UiState.Loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    is UiState.Error -> {
                        ErrorStatePanel(message = messagesState.message)
                    }

                    is UiState.Success -> {
                        if (visibleMessages.isEmpty()) {
                            EmptyStatePanel(
                                icon = Icons.Filled.Forum,
                                title = stringResource(R.string.empty_messages_title),
                                subtitle = stringResource(R.string.empty_messages_body),
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(visibleMessages, key = { it.id }) { msg ->
                                    MessageBubbleItem(
                                        message = msg,
                                        isMine = msg.senderId == currentUserId,
                                        showSenderHeader = !isDirectChat && msg.senderId != currentUserId,
                                        currentUserId = currentUserId,
                                        onTapMessage = {
                                            if (!msg.deleted) selectedMessageSheet = msg
                                        },
                                        onTapReaction = { emoji -> onToggleReaction(msg, emoji) },
                                        onVotePoll = { optionIdx -> onVotePoll(msg.id, optionIdx) },
                                        onZoomImage = { b64 -> zoomImageBase64 = b64 }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Typing Indicator
            AnimatedVisibility(visible = typingUsers.isNotEmpty()) {
                val names = typingUsers.map { it.displayName }.distinct()
                val typingText = when (names.size) {
                    1 -> "${names[0]} is typing…"
                    2 -> "${names[0]} and ${names[1]} are typing…"
                    else -> "${names.size} people are typing…"
                }
                Text(
                    text = typingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            // Reply / Edit / Pending Photo Banner
            if (replyTarget != null || editingTarget != null || pendingImageBase64 != null || isCompressingPhoto) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when {
                            editingTarget != null -> {
                                Icon(Icons.Filled.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Editing message", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(editingTarget?.text.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                }
                            }

                            replyTarget != null -> {
                                Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Replying to ${replyTarget?.senderName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(replyTarget?.text.orEmpty().ifBlank { "Attachment" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                }
                            }

                            isCompressingPhoto -> {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Preparing photo…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            }

                            pendingImageBase64 != null -> {
                                val bmp = remember(pendingImageBase64) {
                                    pendingImageBase64?.let { ImageUtils.decodeBase64ToImageBitmap(it) }
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = "Selected photo preview",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text("Photo ready to send", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            }
                        }

                        IconButton(
                            onClick = {
                                replyTarget = null
                                editingTarget = null
                                pendingImageBase64 = null
                            }
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear attachment or reply")
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    IconButton(
                        onClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = editingTarget == null,
                        modifier = Modifier.testTag("composer_photo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = stringResource(R.string.composer_photo_desc),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    IconButton(
                        onClick = { showPollDialog = true },
                        enabled = editingTarget == null,
                        modifier = Modifier.testTag("composer_poll_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Poll,
                            contentDescription = stringResource(R.string.composer_poll_desc),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }

                    OutlinedTextField(
                        value = composerText,
                        onValueChange = { next ->
                            composerText = next.take(2000)
                            onTypingChanged(next.isNotBlank())
                        },
                        placeholder = { Text(stringResource(R.string.composer_placeholder)) },
                        maxLines = 4,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("composer_text_input")
                    )

                    Spacer(Modifier.width(6.dp))

                    val canSend = composerText.isNotBlank() || pendingImageBase64 != null
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable(enabled = canSend) {
                                val editing = editingTarget
                                if (editing != null) {
                                    onEditMessage(editing.id, composerText.trim())
                                    editingTarget = null
                                    composerText = ""
                                } else {
                                    onSendMessage(
                                        composerText,
                                        pendingImageBase64,
                                        replyTarget,
                                        null,
                                        emptyList()
                                    )
                                    composerText = ""
                                    pendingImageBase64 = null
                                    replyTarget = null
                                }
                            }
                            .testTag("composer_send_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.composer_send_desc),
                            tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // Message Action Bottom Sheet
    val actionMsg = selectedMessageSheet
    if (actionMsg != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedMessageSheet = null }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    QuickReactionEmojis.forEach { emoji ->
                        val isSelected = actionMsg.reactions[currentUserId] == emoji
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onToggleReaction(actionMsg, emoji)
                                    selectedMessageSheet = null
                                }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_reply)) },
                    leadingContent = { Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null) },
                    modifier = Modifier.clickable {
                        replyTarget = actionMsg
                        editingTarget = null
                        selectedMessageSheet = null
                    }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_pin)) },
                    leadingContent = { Icon(Icons.Filled.PushPin, contentDescription = null) },
                    modifier = Modifier.clickable {
                        val pinText = actionMsg.pollQuestion ?: actionMsg.text.ifBlank { "📷 Photo" }
                        onPinMessage(pinText)
                        selectedMessageSheet = null
                    }
                )
                if (actionMsg.text.isNotBlank()) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_copy)) },
                        leadingContent = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                        modifier = Modifier.clickable {
                            clipboard.setText(AnnotatedString(actionMsg.text))
                            selectedMessageSheet = null
                        }
                    )
                }
                if (actionMsg.senderId == currentUserId && actionMsg.messageType == "text") {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_edit)) },
                        leadingContent = { Icon(Icons.Filled.Edit, contentDescription = null) },
                        modifier = Modifier.clickable {
                            editingTarget = actionMsg
                            replyTarget = null
                            composerText = actionMsg.text
                            selectedMessageSheet = null
                        }
                    )
                }
                if (actionMsg.senderId == currentUserId) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                        leadingContent = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickable {
                            onDeleteMessage(actionMsg.id)
                            selectedMessageSheet = null
                        }
                    )
                }
            }
        }
    }

    if (showPollDialog) {
        CreatePollDialog(
            onDismiss = { showPollDialog = false },
            onCreatePoll = { question, options ->
                onSendMessage("", null, replyTarget, question, options)
                replyTarget = null
                showPollDialog = false
            }
        )
    }

    if (zoomImageBase64 != null) {
        val zoomBmp = remember(zoomImageBase64) {
            zoomImageBase64?.let { ImageUtils.decodeBase64ToImageBitmap(it) }
        }
        Dialog(onDismissRequest = { zoomImageBase64 = null }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.padding(8.dp)) {
                    if (zoomBmp != null) {
                        Image(
                            bitmap = zoomBmp,
                            contentDescription = "Full photo preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 460.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                    IconButton(
                        onClick = { zoomImageBase64 = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close preview", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubbleItem(
    message: ChatMessageUi,
    isMine: Boolean,
    showSenderHeader: Boolean,
    currentUserId: String,
    onTapMessage: () -> Unit,
    onTapReaction: (String) -> Unit,
    onVotePoll: (Int) -> Unit,
    onZoomImage: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        if (showSenderHeader) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)
            ) {
                Text(
                    text = message.senderName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                if (message.senderUsername.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "@${message.senderUsername}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val bubbleShape = RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = if (isMine) 20.dp else 6.dp,
            bottomEnd = if (isMine) 6.dp else 20.dp
        )

        val bubbleModifier = if (isMine && !message.deleted) {
            Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(MetaBubbleGradientStart, MetaBubbleGradientEnd)
                    )
                )
                .clickable(onClick = onTapMessage)
        } else {
            Modifier
                .widthIn(max = 310.dp)
                .clip(bubbleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), bubbleShape)
                .clickable(onClick = onTapMessage)
        }

        val textColor = if (isMine && !message.deleted) Color.White else MaterialTheme.colorScheme.onSurface
        val subtleColor = if (isMine && !message.deleted) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant

        Box(modifier = bubbleModifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Column {
                if (!message.deleted && !message.replyToText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMine) Color.White.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Text(
                                text = message.replyToSenderName ?: "Reply",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = message.replyToText,
                                style = MaterialTheme.typography.bodySmall,
                                color = subtleColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (!message.deleted && !message.imageBase64.isNullOrBlank()) {
                    val bmp = remember(message.imageBase64) {
                        ImageUtils.decodeBase64ToImageBitmap(message.imageBase64)
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Shared photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 140.dp, max = 230.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onZoomImage(message.imageBase64) }
                        )
                        if (message.text.isNotBlank()) Spacer(Modifier.height(6.dp))
                    }
                }

                if (!message.deleted && message.messageType == "poll" && message.pollOptions.isNotEmpty()) {
                    Text(
                        text = "📊 ${message.pollQuestion ?: message.text}",
                        style = MaterialTheme.typography.titleSmall,
                        color = textColor,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    val totalVotes = message.pollVotes.size
                    val myVote = message.pollVotes[currentUserId]
                    message.pollOptions.forEachIndexed { idx, opt ->
                        val count = message.pollVotes.values.count { it == idx.toString() }
                        val progress = if (totalVotes == 0) 0f else count.toFloat() / totalVotes.toFloat()
                        val selected = myVote == idx.toString()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isMine) Color.White.copy(alpha = if (selected) 0.28f else 0.14f)
                            else if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onVotePoll(idx) }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = if (selected) "✓ $opt" else opt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = textColor,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = subtleColor
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                                    trackColor = if (isMine) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape)
                                )
                            }
                        }
                    }
                    Text(
                        text = "$totalVotes vote${if (totalVotes == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = subtleColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                } else if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontStyle = if (message.deleted) FontStyle.Italic else FontStyle.Normal
                        ),
                        color = if (message.deleted) MaterialTheme.colorScheme.onSurfaceVariant else textColor
                    )
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    if (message.edited && !message.deleted) {
                        Text(
                            text = "Edited • ",
                            style = MaterialTheme.typography.labelSmall,
                            color = subtleColor
                        )
                    }
                    Text(
                        text = formatMessageTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = subtleColor
                    )
                }
            }
        }

        if (!message.deleted && message.reactions.isNotEmpty()) {
            val grouped = remember(message.reactions) {
                message.reactions.values.groupingBy { it }.eachCount()
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp)
            ) {
                grouped.forEach { (emoji, count) ->
                    val reactedByMe = message.reactions[currentUserId] == emoji
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (reactedByMe) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onTapReaction(emoji) }
                    ) {
                        Text(
                            text = "$emoji $count",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePollDialog(
    onDismiss: () -> Unit,
    onCreatePoll: (question: String, options: List<String>) -> Unit
) {
    var question by remember { mutableStateOf("") }
    val options = remember { mutableStateListOf("", "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Live Poll") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = question,
                    onValueChange = { question = it.take(200) },
                    label = { Text("Poll Question") },
                    placeholder = { Text("Where should we meet?") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("poll_question_input")
                )
                options.forEachIndexed { index, value ->
                    OutlinedTextField(
                        value = value,
                        onValueChange = { options[index] = it.take(80) },
                        label = { Text("Option ${index + 1}") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (options.size < 4) {
                    TextButton(onClick = { options.add("") }) {
                        Text("+ Add option")
                    }
                }
            }
        },
        confirmButton = {
            val validOptions = options.map { it.trim() }.filter { it.isNotEmpty() }
            Button(
                onClick = { onCreatePoll(question.trim(), validOptions) },
                enabled = question.trim().isNotEmpty() && validOptions.size >= 2,
                modifier = Modifier.testTag("poll_create_confirm_button")
            ) {
                Text("Post Poll")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
