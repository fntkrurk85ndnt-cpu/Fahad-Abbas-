package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Channel
import com.example.data.ConversationKind
import com.example.data.DirectChat
import com.example.data.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorStatePanel
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatTimestampCompact

private enum class InboxFilter(val label: String) {
    ALL("All"),
    CHANNELS("Rooms"),
    DIRECT("Direct")
}

private sealed class UnifiedChatRow(val sortSeconds: Long) {
    data class ChannelRow(val channel: Channel) : UnifiedChatRow(
        (channel.lastMessageAt ?: channel.createdAt)?.seconds ?: 0L
    )

    data class DirectRow(val chat: DirectChat) : UnifiedChatRow(
        (chat.lastMessageAt ?: chat.createdAt)?.seconds ?: 0L
    )
}

@Composable
fun ChatsInboxTab(
    currentUserId: String,
    channelsState: UiState<List<Channel>>,
    directChatsState: UiState<List<DirectChat>>,
    selectedConversationId: String?,
    onOpenChannel: (Channel) -> Unit,
    onOpenDirectChat: (DirectChat) -> Unit,
    onCreateRoomClick: () -> Unit,
    onGoToPeople: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(InboxFilter.ALL) }

    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val directs = (directChatsState as? UiState.Success)?.data.orEmpty()

    val rows = remember(channels, directs, searchQuery, activeFilter, currentUserId) {
        val q = searchQuery.trim().lowercase()
        val combined = buildList {
            if (activeFilter == InboxFilter.ALL || activeFilter == InboxFilter.CHANNELS) {
                channels.filter {
                    q.isEmpty() || it.name.lowercase().contains(q) || it.topic.lowercase().contains(q)
                }.forEach { add(UnifiedChatRow.ChannelRow(it)) }
            }
            if (activeFilter == InboxFilter.ALL || activeFilter == InboxFilter.DIRECT) {
                directs.filter {
                    val partner = it.partnerName(currentUserId).lowercase()
                    val handle = it.partnerUsername(currentUserId).lowercase()
                    q.isEmpty() || partner.contains(q) || handle.contains(q)
                }.forEach { add(UnifiedChatRow.DirectRow(it)) }
            }
        }
        combined.sortedByDescending { it.sortSeconds }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateRoomClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("fab_new_room")
            ) {
                Icon(Icons.Filled.AddComment, contentDescription = stringResource(R.string.action_new_room))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.search_chats_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .testTag("chats_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InboxFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("inbox_filter_${filter.name.lowercase()}")
                    )
                }
            }

            if (channelsState is UiState.Error) {
                ErrorStatePanel(message = channelsState.message)
            } else if (directChatsState is UiState.Error) {
                ErrorStatePanel(message = directChatsState.message)
            } else if (rows.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Filled.Forum,
                    title = stringResource(R.string.empty_chats_title),
                    subtitle = stringResource(R.string.empty_chats_body),
                    actionLabel = "Browse People",
                    onAction = onGoToPeople
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(rows, key = { row ->
                        when (row) {
                            is UnifiedChatRow.ChannelRow -> "ch_${row.channel.id}"
                            is UnifiedChatRow.DirectRow -> "dm_${row.chat.id}"
                        }
                    }) { row ->
                        when (row) {
                            is UnifiedChatRow.ChannelRow -> {
                                val ch = row.channel
                                ConversationCard(
                                    title = ch.name,
                                    badge = ch.topic,
                                    preview = if (ch.lastMessageText.isNotBlank()) {
                                        if (ch.lastSenderName.isNotBlank()) "${ch.lastSenderName}: ${ch.lastMessageText}" else ch.lastMessageText
                                    } else {
                                        ch.description.ifBlank { "Open community room" }
                                    },
                                    timeLabel = formatTimestampCompact(ch.lastMessageAt ?: ch.createdAt),
                                    photoUrl = null,
                                    emojiOverride = ch.iconEmoji,
                                    online = null,
                                    selected = selectedConversationId == "${ConversationKind.CHANNEL.name}:${ch.id}",
                                    onClick = { onOpenChannel(ch) },
                                    testTag = "chat_row_channel_${ch.id}"
                                )
                            }

                            is UnifiedChatRow.DirectRow -> {
                                val chat = row.chat
                                val partnerName = chat.partnerName(currentUserId)
                                val preview = chat.lastMessageText.ifBlank { "Tap to start chatting" }
                                ConversationCard(
                                    title = partnerName,
                                    badge = "@${chat.partnerUsername(currentUserId).ifBlank { "user" }}",
                                    preview = preview,
                                    timeLabel = formatTimestampCompact(chat.lastMessageAt ?: chat.createdAt),
                                    photoUrl = chat.partnerPhotoUrl(currentUserId),
                                    emojiOverride = null,
                                    online = true,
                                    selected = selectedConversationId == "${ConversationKind.DIRECT.name}:${chat.id}",
                                    onClick = { onOpenDirectChat(chat) },
                                    testTag = "chat_row_direct_${chat.id}"
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
private fun ConversationCard(
    title: String,
    badge: String,
    preview: String,
    timeLabel: String,
    photoUrl: String?,
    emojiOverride: String?,
    online: Boolean?,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 2.dp else 0.5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UserAvatar(
                name = title,
                photoUrl = photoUrl,
                size = 52.dp,
                online = online,
                emojiOverride = emojiOverride
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun RoomsExplorerTab(
    channelsState: UiState<List<Channel>>,
    onOpenChannel: (Channel) -> Unit,
    onCreateRoomClick: () -> Unit
) {
    var selectedTopic by remember { mutableStateOf("All") }
    val topics = listOf("All", "Hangout", "Technology", "Lifestyle", "Gaming", "General")
    val channels = (channelsState as? UiState.Success)?.data.orEmpty()
    val filtered = remember(channels, selectedTopic) {
        if (selectedTopic == "All") channels
        else channels.filter { it.topic.equals(selectedTopic, ignoreCase = true) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateRoomClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("rooms_create_fab")
            ) {
                Icon(Icons.Filled.GroupAdd, contentDescription = stringResource(R.string.action_new_room))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Header Banner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Campaign,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Open Community Rooms",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Anyone on Meta can join a room or start a new one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                topics.forEach { topic ->
                    FilterChip(
                        selected = selectedTopic == topic,
                        onClick = { selectedTopic = topic },
                        label = { Text(topic) }
                    )
                }
            }

            if (channelsState is UiState.Error) {
                ErrorStatePanel(message = channelsState.message)
            } else if (filtered.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Filled.Forum,
                    title = "No rooms in $selectedTopic yet",
                    subtitle = "Create a public room so everyone can jump in and chat.",
                    actionLabel = stringResource(R.string.action_new_room),
                    onAction = onCreateRoomClick
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { channel ->
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onOpenChannel(channel) }
                                .testTag("room_card_${channel.id}")
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    UserAvatar(
                                        name = channel.name,
                                        photoUrl = null,
                                        size = 48.dp,
                                        emojiOverride = channel.iconEmoji
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.name,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "${channel.topic} • by ${channel.creatorName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Button(
                                        onClick = { onOpenChannel(channel) },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Join")
                                    }
                                }
                                if (channel.description.isNotBlank()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = channel.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }
}

@Composable
fun CreateRoomDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, topic: String, emoji: String) -> Unit
) {
    val emojiChoices = listOf("💬", "🚀", "🎧", "🎮", "⚽", "🔥", "🌍", "💡")
    val topicChoices = listOf("General", "Hangout", "Technology", "Gaming", "Lifestyle")

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedTopic by remember { mutableStateOf("General") }
    var selectedEmoji by remember { mutableStateOf("💬") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Public Room") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    emojiChoices.forEach { emoji ->
                        Surface(
                            shape = CircleShape,
                            color = if (selectedEmoji == emoji) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .clickable { selectedEmoji = emoji }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(emoji, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Room Name") },
                    placeholder = { Text("e.g., Karachi Tech Meetup") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_room_name_input")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(200) },
                    label = { Text("Description") },
                    placeholder = { Text("What is this room about?") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_room_desc_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    topicChoices.forEach { topic ->
                        FilterChip(
                            selected = selectedTopic == topic,
                            onClick = { selectedTopic = topic },
                            label = { Text(topic) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name.trim(), description.trim(), selectedTopic, selectedEmoji) },
                enabled = !isBusy && name.trim().length >= 2,
                modifier = Modifier.testTag("create_room_confirm_button")
            ) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}
