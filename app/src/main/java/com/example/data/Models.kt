package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

@Keep
@IgnoreExtraProperties
data class PrivateUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val countryCode: String = "+92",
    val phoneNumber: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val statusLabel: String = "Available",
    val photoUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val bio: String = "",
    val statusLabel: String = "Available",
    val photoUrl: String? = null,
    val discoverable: Boolean = true,
    val online: Boolean = true,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Channel(
    @DocumentId val id: String = "",
    val name: String = "",
    val description: String = "",
    val topic: String = "General",
    val iconEmoji: String = "💬",
    val visibility: String = "public",
    val creatorId: String = "",
    val creatorName: String = "",
    val lastMessageText: String = "",
    val lastSenderName: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val pinnedMessageText: String? = null,
    val pinnedByName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectChat(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val memberUsernames: Map<String, String> = emptyMap(),
    val memberPhotos: Map<String, String> = emptyMap(),
    val lastMessageText: String = "",
    val lastSenderId: String = "",
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    val pinnedMessageText: String? = null,
    val pinnedByName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun partnerUid(myUid: String): String =
        memberUids.firstOrNull { it != myUid } ?: myUid

    fun partnerName(myUid: String): String =
        memberNames[partnerUid(myUid)].orEmpty().ifBlank { "Meta User" }

    fun partnerUsername(myUid: String): String =
        memberUsernames[partnerUid(myUid)].orEmpty()

    fun partnerPhotoUrl(myUid: String): String? =
        memberPhotos[partnerUid(myUid)]?.takeIf { it.isNotBlank() }
}

@Keep
@IgnoreExtraProperties
data class ChannelMessage(
    @DocumentId val id: String = "",
    val channelId: String = "",
    val channelVisibility: String = "public",
    val senderId: String = "",
    val senderName: String = "",
    val senderUsername: String = "",
    val senderPhotoUrl: String? = null,
    val messageType: String = "text",
    val text: String = "",
    val imageBase64: String? = null,
    val replyToId: String? = null,
    val replyToSenderName: String? = null,
    val replyToText: String? = null,
    val pollQuestion: String? = null,
    val pollOptions: List<String> = emptyList(),
    val pollVotes: Map<String, String> = emptyMap(),
    val reactions: Map<String, String> = emptyMap(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectMessage(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val memberUids: List<String> = emptyList(),
    val senderId: String = "",
    val senderName: String = "",
    val senderUsername: String = "",
    val senderPhotoUrl: String? = null,
    val messageType: String = "text",
    val text: String = "",
    val imageBase64: String? = null,
    val replyToId: String? = null,
    val replyToSenderName: String? = null,
    val replyToText: String? = null,
    val pollQuestion: String? = null,
    val pollOptions: List<String> = emptyList(),
    val pollVotes: Map<String, String> = emptyMap(),
    val reactions: Map<String, String> = emptyMap(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TypingState(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val typing: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class ChatMessageUi(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderUsername: String,
    val senderPhotoUrl: String?,
    val messageType: String,
    val text: String,
    val imageBase64: String?,
    val replyToId: String?,
    val replyToSenderName: String?,
    val replyToText: String?,
    val pollQuestion: String?,
    val pollOptions: List<String>,
    val pollVotes: Map<String, String>,
    val reactions: Map<String, String>,
    val edited: Boolean,
    val deleted: Boolean,
    val createdAt: Timestamp?,
    val updatedAt: Timestamp?
)

fun ChannelMessage.toUi(): ChatMessageUi = ChatMessageUi(
    id = id,
    senderId = senderId,
    senderName = senderName,
    senderUsername = senderUsername,
    senderPhotoUrl = senderPhotoUrl,
    messageType = messageType,
    text = text,
    imageBase64 = imageBase64,
    replyToId = replyToId,
    replyToSenderName = replyToSenderName,
    replyToText = replyToText,
    pollQuestion = pollQuestion,
    pollOptions = pollOptions,
    pollVotes = pollVotes,
    reactions = reactions,
    edited = edited,
    deleted = deleted,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun DirectMessage.toUi(): ChatMessageUi = ChatMessageUi(
    id = id,
    senderId = senderId,
    senderName = senderName,
    senderUsername = senderUsername,
    senderPhotoUrl = senderPhotoUrl,
    messageType = messageType,
    text = text,
    imageBase64 = imageBase64,
    replyToId = replyToId,
    replyToSenderName = replyToSenderName,
    replyToText = replyToText,
    pollQuestion = pollQuestion,
    pollOptions = pollOptions,
    pollVotes = pollVotes,
    reactions = reactions,
    edited = edited,
    deleted = deleted,
    createdAt = createdAt,
    updatedAt = updatedAt
)

enum class ConversationKind {
    CHANNEL,
    DIRECT
}

data class ActiveConversation(
    val kind: ConversationKind,
    val id: String
)

data class CountryDialCode(
    val flag: String,
    val name: String,
    val code: String
)

val PopularCountryCodes = listOf(
    CountryDialCode("🇵🇰", "Pakistan", "+92"),
    CountryDialCode("🇮🇳", "India", "+91"),
    CountryDialCode("🇺🇸", "United States", "+1"),
    CountryDialCode("🇬🇧", "United Kingdom", "+44"),
    CountryDialCode("🇦🇪", "UAE", "+971"),
    CountryDialCode("🇸🇦", "Saudi Arabia", "+966"),
    CountryDialCode("🇨🇦", "Canada", "+1"),
    CountryDialCode("🇦🇺", "Australia", "+61"),
    CountryDialCode("🇩🇪", "Germany", "+49"),
    CountryDialCode("🇹🇷", "Turkey", "+90")
)

val QuickReactionEmojis = listOf("❤️", "👍", "😂", "🔥", "😮", "🙏")

val StatusLabelOptions = listOf(
    "Available",
    "In a Meeting",
    "Gaming",
    "At Work",
    "Busy"
)
